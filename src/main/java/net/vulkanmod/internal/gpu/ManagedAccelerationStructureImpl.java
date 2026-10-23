package net.vulkanmod.internal.gpu;

import net.vulkanmod.Initializer;
import net.vulkanmod.api.raytracing.*;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static net.vulkanmod.internal.gpu.RayTracingManager.*;
import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT;

/** Static structures, with build inputs owned until the build fence and BLAS references until TLAS retirement. */
final class ManagedAccelerationStructureImpl implements ManagedAccelerationStructure {
    final RayTracingManager manager;
    final String owner;
    final Set<ManagedAccelerationStructureImpl> dependencies = new LinkedHashSet<>();
    private final AccelerationStructureType type;
    private volatile RayTracingResourceState state = RayTracingResourceState.PENDING;
    private String diagnostic = "";
    private Storage storage;
    private Storage scratch;
    private Storage input;
    private long handle;
    private long deviceAddress;
    private int dependents;
    private boolean buildInFlight;
    private boolean retirementScheduled;

    private ManagedAccelerationStructureImpl(RayTracingManager manager, String owner, AccelerationStructureType type) {
        this.manager = manager;
        this.owner = owner;
        this.type = type;
    }

    static ManagedAccelerationStructureImpl bottomLevel(RayTracingManager manager, String owner,
                                                         RayTracingTriangleGeometry value) {
        if (value == null) throw failure(RayTracingFailure.INVALID_GEOMETRY, "Triangle geometry is required");
        // Reapply the public bounds contract after accepting only core-owned buffers.
        var vertices = manager.geometryBuffer(owner, value.vertexBuffer());
        var indices = manager.geometryBuffer(owner, value.indexBuffer());
        var geometry = new RayTracingTriangleGeometry(vertices, value.vertexOffset(), value.vertexCount(),
                value.vertexStride(), indices, value.indexOffset(), value.indexCount());
        int primitives = geometry.indexCount() / 3;
        var result = new ManagedAccelerationStructureImpl(manager, owner, AccelerationStructureType.BOTTOM_LEVEL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var properties = manager.properties();
            if (Long.compareUnsigned(primitives, properties.maxPrimitiveCount) > 0) {
                throw failure(RayTracingFailure.INVALID_GEOMETRY, "Triangle count exceeds the device limit");
            }
            result.input = snapshot(manager, geometry, (Buffer) vertices.backendBuffer(), (Buffer) indices.backendBuffer());
            long address = manager.address(result.input, stack);
            long indexOffset = Math.multiplyExact((long) geometry.vertexCount(), 12L);
            requireAligned(address, 4L, "BLAS vertex build-input address");
            requireAligned(Math.addExact(address, indexOffset), 4L, "BLAS index build-input address");
            requireRange(indexOffset, Math.multiplyExact((long) geometry.indexCount(), 4L),
                    result.input.getBufferSize(), "BLAS index build-input range");
            if (indexOffset % 4L != 0L) {
                throw failure(RayTracingFailure.INVALID_GEOMETRY, "BLAS index offset is not uint32 aligned");
            }
            var nativeGeometry = VkAccelerationStructureGeometryKHR.calloc(1, stack);
            nativeGeometry.get(0).sType$Default().geometryType(VK_GEOMETRY_TYPE_TRIANGLES_KHR)
                    .flags(VK_GEOMETRY_OPAQUE_BIT_KHR);
            var triangles = nativeGeometry.get(0).geometry().triangles().sType$Default()
                    .vertexFormat(VK_FORMAT_R32G32B32_SFLOAT).vertexStride(12)
                    .maxVertex(Math.max(0, geometry.vertexCount() - 1)).indexType(VK_INDEX_TYPE_UINT32);
            triangles.vertexData().deviceAddress(address);
            triangles.indexData().deviceAddress(Math.addExact(address, indexOffset));
            result.build(nativeGeometry, primitives, stack);
            Initializer.LOGGER.info("[RT_BLAS_BUILD] owner={} triangles={} state={}", owner, primitives, result.state);
            return result;
        } catch (RuntimeException cause) {
            result.abort();
            throw failure(RayTracingFailure.AS_BUILD_FAILED, "Build static triangle BLAS", cause);
        }
    }

    /** Read on the upload queue, then snapshot into private addressable storage. */
    private static Storage snapshot(RayTracingManager manager, RayTracingTriangleGeometry geometry,
                                    Buffer vertices, Buffer indices) {
        long vertexBytes = Math.multiplyExact((long) geometry.vertexCount(), 12L);
        long indexBytes = Math.multiplyExact((long) geometry.indexCount(), 4L);
        long total = Math.addExact(vertexBytes, indexBytes);
        Storage readback = new Storage(total, VK_BUFFER_USAGE_TRANSFER_DST_BIT, true, RayTracingFailure.AS_BUILD_FAILED);
        Storage snapshot = null;
        try {
            if (total != 0) {
                manager.submit(DeviceManager.getTransferQueue(), command -> {
                    try (MemoryStack stack = MemoryStack.stackPush()) {
                        barrier(command, stack, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT,
                                VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_READ_BIT);
                        var copy = VkBufferCopy.calloc(1, stack);
                        if (vertexBytes != 0) {
                            copy.srcOffset(geometry.vertexOffset()).dstOffset(0).size(vertexBytes);
                            vkCmdCopyBuffer(command, vertices.getId(), readback.getId(), copy);
                        }
                        if (indexBytes != 0) {
                            copy.srcOffset(geometry.indexOffset()).dstOffset(vertexBytes).size(indexBytes);
                            vkCmdCopyBuffer(command, indices.getId(), readback.getId(), copy);
                        }
                        barrier(command, stack, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT,
                                VK_PIPELINE_STAGE_HOST_BIT, VK_ACCESS_HOST_READ_BIT);
                    }
                }, () -> { }, true, RayTracingFailure.AS_BUILD_FAILED);
            }
            long pointer = readback.getDataPtr();
            for (long offset = 0; offset < vertexBytes; offset += 4) {
                if (!Float.isFinite(MemoryUtil.memGetFloat(pointer + offset))) {
                    throw failure(RayTracingFailure.INVALID_GEOMETRY, "Vertex coordinates must be finite");
                }
            }
            for (int i = 0; i < geometry.indexCount(); i++) {
                long index = Integer.toUnsignedLong(MemoryUtil.memGetInt(pointer + vertexBytes + (long) i * 4));
                if (index >= geometry.vertexCount()) {
                    throw failure(RayTracingFailure.INVALID_GEOMETRY, "Triangle index is outside the declared vertex range");
                }
            }
            snapshot = new Storage(total,
                    VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR
                            | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT,
                    true, RayTracingFailure.AS_BUILD_FAILED);
            MemoryUtil.memCopy(pointer, snapshot.getDataPtr(), total);
            snapshot.flushHostWrites();
            return snapshot;
        } catch (RuntimeException cause) {
            if (snapshot != null) snapshot.destroy();
            throw cause;
        } finally {
            readback.destroy();
        }
    }

    static ManagedAccelerationStructureImpl topLevel(RayTracingManager manager, String owner,
                                                      List<RayTracingInstance> values) {
        if (values == null || values.isEmpty() || values.stream().anyMatch(value -> value == null)) {
            throw failure(RayTracingFailure.INVALID_GEOMETRY,
                    "A nonempty instance list with nonnull entries is required");
        }
        List<RayTracingInstance> instances = List.copyOf(values);
        var result = new ManagedAccelerationStructureImpl(manager, owner, AccelerationStructureType.TOP_LEVEL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (Long.compareUnsigned(instances.size(), manager.properties().maxInstanceCount) > 0) {
                throw failure(RayTracingFailure.INVALID_GEOMETRY, "Instance count exceeds the device limit");
            }
            // Validate the entire list before retaining references or allocating native storage.
            for (var instance : instances) {
                manager.structure(owner, instance.bottomLevel(), AccelerationStructureType.BOTTOM_LEVEL);
            }
            for (var instance : instances) {
                var blas = (ManagedAccelerationStructureImpl) instance.bottomLevel();
                if (result.dependencies.add(blas)) blas.dependents++;
            }
            long bytes = Math.multiplyExact((long) instances.size(), VkAccelerationStructureInstanceKHR.SIZEOF);
            result.input = new Storage(bytes,
                    VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT
                            | VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR,
                    true, RayTracingFailure.AS_BUILD_FAILED);
            long pointer = result.input.getDataPtr();
            var nativeInstance = VkAccelerationStructureInstanceKHR.calloc(stack);
            for (int i = 0; i < instances.size(); i++) {
                var instance = instances.get(i);
                var blas = (ManagedAccelerationStructureImpl) instance.bottomLevel();
                float[] transform = instance.transform();
                long reference = blas.deviceAddress;
                for (int element = 0; element < 12; element++) nativeInstance.transform().matrix(element, transform[element]);
                nativeInstance.instanceCustomIndex(instance.customIndex()).mask(instance.mask())
                        .instanceShaderBindingTableRecordOffset(0)
                        .flags(VK_GEOMETRY_INSTANCE_TRIANGLE_FACING_CULL_DISABLE_BIT_KHR)
                        .accelerationStructureReference(reference);
                verifyInstanceBytes(nativeInstance.address(), transform, instance.customIndex(), instance.mask(),
                        VK_GEOMETRY_INSTANCE_TRIANGLE_FACING_CULL_DISABLE_BIT_KHR, reference);
                long destination = pointer + (long) i * VkAccelerationStructureInstanceKHR.SIZEOF;
                MemoryUtil.memCopy(nativeInstance.address(), destination, VkAccelerationStructureInstanceKHR.SIZEOF);
                verifyInstanceBytes(destination, transform, instance.customIndex(), instance.mask(),
                        VK_GEOMETRY_INSTANCE_TRIANGLE_FACING_CULL_DISABLE_BIT_KHR, reference);
            }
            result.input.flushHostWrites();
            long aligned = manager.address(result.input, stack);
            requireAligned(aligned, 16L, "TLAS instance build-input address");
            var geometry = VkAccelerationStructureGeometryKHR.calloc(1, stack);
            geometry.get(0).sType$Default().geometryType(VK_GEOMETRY_TYPE_INSTANCES_KHR);
            geometry.get(0).geometry().instances().sType$Default().arrayOfPointers(false).data().deviceAddress(aligned);
            result.build(geometry, instances.size(), stack);
            Initializer.LOGGER.info("[RT_TLAS_BUILD] owner={} instances={} state={}", owner, instances.size(), result.state);
            return result;
        } catch (RuntimeException cause) {
            result.abort();
            throw failure(RayTracingFailure.AS_BUILD_FAILED, "Build static TLAS", cause);
        }
    }

    private void build(VkAccelerationStructureGeometryKHR.Buffer geometry, int primitives, MemoryStack stack) {
        int nativeType = type == AccelerationStructureType.BOTTOM_LEVEL
                ? VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR : VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR;
        var info = VkAccelerationStructureBuildGeometryInfoKHR.calloc(1, stack);
        info.get(0).sType$Default().type(nativeType).flags(VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR)
                .mode(VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR)
                // LWJGL's pGeometries(Buffer) setter writes only the pointer. The
                // Vulkan geometryCount field must be set explicitly for both BLAS
                // and TLAS builds.
                .geometryCount(geometry.remaining()).pGeometries(geometry);
        var sizes = VkAccelerationStructureBuildSizesInfoKHR.calloc(stack).sType$Default();
        vkGetAccelerationStructureBuildSizesKHR(manager.device(), VK_ACCELERATION_STRUCTURE_BUILD_TYPE_DEVICE_KHR,
                info.get(0), stack.ints(primitives), sizes);
        if (sizes.accelerationStructureSize() <= 0 || sizes.buildScratchSize() < 0) {
            throw failure(RayTracingFailure.AS_BUILD_FAILED, "Device returned invalid acceleration structure build sizes");
        }
        storage = new Storage(sizes.accelerationStructureSize(), VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR
                | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, false, RayTracingFailure.AS_BUILD_FAILED);
        var create = VkAccelerationStructureCreateInfoKHR.calloc(stack).sType$Default().buffer(storage.getId())
                .offset(0).size(sizes.accelerationStructureSize()).type(nativeType);
        var out = stack.callocLong(1);
        checked(vkCreateAccelerationStructureKHR(manager.device(), create, null, out),
                RayTracingFailure.AS_BUILD_FAILED, "Create acceleration structure");
        handle = out.get(0);
        deviceAddress = queryDeviceAddress(stack);
        long alignment = manager.properties().scratchAlignment;
        scratch = new Storage(Math.addExact(Math.max(1, sizes.buildScratchSize()), alignment - 1),
                VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, false, RayTracingFailure.AS_BUILD_FAILED);
        info.get(0).dstAccelerationStructure(handle).scratchData()
                .deviceAddress(RayTracingDeviceProperties.align(manager.address(scratch, stack), alignment));
        var range = VkAccelerationStructureBuildRangeInfoKHR.calloc(1, stack)
                .primitiveCount(primitives).primitiveOffset(0).firstVertex(0).transformOffset(0);
        var ranges = stack.pointers(range.address());
        requireRange(0, sizes.accelerationStructureSize(), storage.getBufferSize(), "AS storage");
        buildInFlight = true;
        manager.structures.add(this);
        manager.submit(DeviceManager.getGraphicsQueue(), command -> {
            // Captured stack structs are consumed synchronously by submit's record callback only.
            // Geometry and instance inputs are shader reads by the AS build, not AS-object reads.
            barrier(command, stack, VK_PIPELINE_STAGE_HOST_BIT, VK_ACCESS_HOST_WRITE_BIT,
                    VK_PIPELINE_STAGE_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                    VK_ACCESS_SHADER_READ_BIT);
            // A BLAS has no prior AS object write.  A TLAS consumes the BLAS
            // object written by the completed earlier submission; keep this
            // dependency scoped to that real producer rather than issuing a
            // cargo-cult AS_WRITE -> AS_READ barrier for every build.
            if (type == AccelerationStructureType.TOP_LEVEL) {
                barrier(command, stack, VK_PIPELINE_STAGE_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                        VK_ACCESS_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
                        VK_PIPELINE_STAGE_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                        VK_ACCESS_ACCELERATION_STRUCTURE_READ_BIT_KHR);
            }
            long scratchAddress = info.get(0).scratchData().deviceAddress();
            requireAligned(scratchAddress, alignment, "AS scratch address");
            requireRange(scratchAddress - manager.address(scratch, stack), sizes.buildScratchSize(),
                    scratch.getBufferSize(), "AS scratch range");
            vkCmdBuildAccelerationStructuresKHR(command, info, ranges);
            barrier(command, stack, VK_PIPELINE_STAGE_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                    VK_ACCESS_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
                    VK_PIPELINE_STAGE_ACCELERATION_STRUCTURE_BUILD_BIT_KHR | VK_PIPELINE_STAGE_RAY_TRACING_SHADER_BIT_KHR,
                    VK_ACCESS_ACCELERATION_STRUCTURE_READ_BIT_KHR);
        }, this::buildComplete, false, RayTracingFailure.AS_BUILD_FAILED);
    }

    private static void requireAligned(long address, long alignment, String resource) {
        if (alignment <= 0 || Math.floorMod(address, alignment) != 0) {
            throw failure(RayTracingFailure.AS_BUILD_FAILED, resource + " is not aligned to " + alignment + " bytes");
        }
    }

    private static void requireRange(long offset, long length, long capacity, String resource) {
        if (offset < 0 || length < 0 || capacity < 0 || offset > capacity || length > capacity - offset) {
            throw failure(RayTracingFailure.AS_BUILD_FAILED, resource + " exceeds its backing allocation");
        }
    }

    private static void verifyInstanceBytes(long address, float[] transform, int customIndex, int mask,
                                            int flags, long blasAddress) {
        for (int element = 0; element < 12; element++) {
            int actual = MemoryUtil.memGetInt(address + (long) element * 4L);
            int expected = Float.floatToRawIntBits(transform[element]);
            if (actual != expected) throw failure(RayTracingFailure.INVALID_GEOMETRY,
                    "TLAS instance transform bytes do not match the public row-major transform");
        }
        int expectedCustomAndMask = (customIndex & 0x00FF_FFFF) | ((mask & 0xFF) << 24);
        int expectedOffsetAndFlags = (flags & 0xFF) << 24;
        if (MemoryUtil.memGetInt(address + 48) != expectedCustomAndMask
                || MemoryUtil.memGetInt(address + 52) != expectedOffsetAndFlags
                || MemoryUtil.memGetLong(address + 56) != blasAddress) {
            throw failure(RayTracingFailure.INVALID_GEOMETRY, "TLAS instance raw layout is not KHR compliant");
        }
    }

    private void buildComplete() {
        buildInFlight = false;
        releaseBuildStorage();
        if (state == RayTracingResourceState.PENDING) state = RayTracingResourceState.READY;
        Initializer.LOGGER.info("[RT_AS_READY] owner={} type={} state={}", owner, type, state);
        retireIfReady();
    }

    private long queryDeviceAddress(MemoryStack stack) {
        var addressInfo = VkAccelerationStructureDeviceAddressInfoKHR.calloc(stack)
                .sType$Default().accelerationStructure(handle);
        long address = vkGetAccelerationStructureDeviceAddressKHR(manager.device(), addressInfo);
        if (address == 0) throw failure(RayTracingFailure.AS_BUILD_FAILED,
                "Acceleration structure has no device address");
        return address;
    }

    long handle() {
        return handle;
    }

    @Override
    public AccelerationStructureType type() {
        return type;
    }

    @Override
    public RayTracingResourceState state() {
        return state;
    }

    @Override
    public Optional<String> failureDiagnostic() {
        return diagnostic.isEmpty() ? Optional.empty() : Optional.of(diagnostic);
    }

    @Override
    public void close() {
        requireRenderThread();
        if (state == RayTracingResourceState.CLOSED || state == RayTracingResourceState.CLOSING) return;
        state = RayTracingResourceState.CLOSING;
        manager.disableDependents(this);
        retireIfReady();
    }

    private void retireIfReady() {
        if (state != RayTracingResourceState.CLOSING || buildInFlight || dependents != 0 || retirementScheduled) return;
        retirementScheduled = true;
        manager.retire(() -> {
            destroyNative();
            state = RayTracingResourceState.CLOSED;
            manager.structures.remove(this);
        });
    }

    private void releaseBuildStorage() {
        if (scratch != null) { scratch.destroy(); scratch = null; }
        if (input != null) { input.destroy(); input = null; }
    }

    private void destroyNative() {
        if (handle != 0) {
            vkDestroyAccelerationStructureKHR(manager.device(), handle, null);
            handle = deviceAddress = 0;
        }
        if (storage != null) { storage.destroy(); storage = null; }
        releaseBuildStorage();
        for (var dependency : dependencies) {
            dependency.dependents--;
            dependency.retireIfReady();
        }
        dependencies.clear();
    }

    private void abort() {
        // submit() drains any successfully submitted work before propagating a failure.
        buildInFlight = false;
        diagnostic = "Acceleration structure creation failed";
        state = RayTracingResourceState.FAILED;
        destroyNative();
        manager.structures.remove(this);
    }
}
