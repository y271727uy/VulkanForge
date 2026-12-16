package net.vulkanmod.internal.gpu;

import net.vulkanmod.Initializer;
import net.vulkanmod.api.raytracing.ManagedRayTracingPipeline;
import net.vulkanmod.api.raytracing.RayTracingException;
import net.vulkanmod.api.raytracing.RayTracingFailure;
import net.vulkanmod.api.raytracing.RayTracingPipelineDescriptor;
import net.vulkanmod.api.raytracing.RayTracingResourceState;
import net.vulkanmod.internal.raytracing.ShaderBindingTableLayout;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkRayTracingPipelineCreateInfoKHR;
import org.lwjgl.vulkan.VkRayTracingShaderGroupCreateInfoKHR;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.Optional;

import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.*;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT;

/** Core-owned fixed three-stage RT pipeline and private shader binding table. */
final class ManagedRayTracingPipelineImpl implements ManagedRayTracingPipeline {
    final RayTracingManager manager;
    final String owner;
    private volatile RayTracingResourceState state = RayTracingResourceState.PENDING;
    private String diagnostic = "";
    private long pipeline;
    private long pipelineLayout;
    private long descriptorSetLayout;
    private RayTracingManager.Storage sbt;
    private ShaderBindingTableLayout.Layout sbtLayout;
    private long sbtBaseAddress;
    private boolean retirementScheduled;

    private ManagedRayTracingPipelineImpl(RayTracingManager manager, String owner) {
        this.manager = manager;
        this.owner = owner;
    }

    static ManagedRayTracingPipelineImpl create(RayTracingManager manager, String owner,
                                                 RayTracingPipelineDescriptor descriptor) {
        if (descriptor == null) {
            throw RayTracingManager.failure(RayTracingFailure.INVALID_SHADER, "Pipeline descriptor is required");
        }
        var result = new ManagedRayTracingPipelineImpl(manager, owner);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var properties = manager.properties();
            if (properties.maxRayRecursionDepth < 1) {
                throw RayTracingManager.failure(RayTracingFailure.CAPABILITY_NOT_ENABLED,
                        "The selected device cannot support recursion depth one");
            }

            long raygenModule = 0;
            long missModule = 0;
            long hitModule = 0;
            try {
                raygenModule = createShaderModule(manager, descriptor.raygen().spirv(), stack);
                missModule = createShaderModule(manager, descriptor.miss().spirv(), stack);
                hitModule = createShaderModule(manager, descriptor.closestHit().spirv(), stack);

                var stages = VkPipelineShaderStageCreateInfo.calloc(3, stack);
                stage(stages.get(0), VK_SHADER_STAGE_RAYGEN_BIT_KHR, raygenModule,
                        descriptor.raygen().entryPoint(), stack);
                stage(stages.get(1), VK_SHADER_STAGE_MISS_BIT_KHR, missModule,
                        descriptor.miss().entryPoint(), stack);
                stage(stages.get(2), VK_SHADER_STAGE_CLOSEST_HIT_BIT_KHR, hitModule,
                        descriptor.closestHit().entryPoint(), stack);

                var groups = VkRayTracingShaderGroupCreateInfoKHR.calloc(3, stack);
                groups.get(0).sType$Default().type(VK_RAY_TRACING_SHADER_GROUP_TYPE_GENERAL_KHR)
                        .generalShader(0).closestHitShader(VK_SHADER_UNUSED_KHR)
                        .anyHitShader(VK_SHADER_UNUSED_KHR).intersectionShader(VK_SHADER_UNUSED_KHR);
                groups.get(1).sType$Default().type(VK_RAY_TRACING_SHADER_GROUP_TYPE_GENERAL_KHR)
                        .generalShader(1).closestHitShader(VK_SHADER_UNUSED_KHR)
                        .anyHitShader(VK_SHADER_UNUSED_KHR).intersectionShader(VK_SHADER_UNUSED_KHR);
                groups.get(2).sType$Default().type(VK_RAY_TRACING_SHADER_GROUP_TYPE_TRIANGLES_HIT_GROUP_KHR)
                        .generalShader(VK_SHADER_UNUSED_KHR).closestHitShader(2)
                        .anyHitShader(VK_SHADER_UNUSED_KHR).intersectionShader(VK_SHADER_UNUSED_KHR);

                createFixedLayout(result, stack);
                var create = VkRayTracingPipelineCreateInfoKHR.calloc(1, stack).sType$Default()
                        .pStages(stages)
                        .pGroups(groups)
                        .maxPipelineRayRecursionDepth(1).layout(result.pipelineLayout);
                var out = stack.callocLong(1);
                RayTracingManager.checked(org.lwjgl.vulkan.KHRRayTracingPipeline.vkCreateRayTracingPipelinesKHR(
                                manager.device(), VK_NULL_HANDLE, VK_NULL_HANDLE, create, null, out),
                        RayTracingFailure.PIPELINE_CREATION_FAILED, "Create ray tracing pipeline");
                result.pipeline = out.get(0);
                result.createSbt(properties, stack);
                result.state = RayTracingResourceState.READY;
                manager.pipelines.add(result);
                Initializer.LOGGER.info("[RT_PIPELINE_READY] owner={} recursion={} sbtSize={}",
                        owner, 1, result.sbtLayout.totalSize());
                return result;
            } finally {
                if (raygenModule != 0) vkDestroyShaderModule(manager.device(), raygenModule, null);
                if (missModule != 0) vkDestroyShaderModule(manager.device(), missModule, null);
                if (hitModule != 0) vkDestroyShaderModule(manager.device(), hitModule, null);
            }
        } catch (RuntimeException cause) {
            result.destroyNative();
            throw RayTracingManager.failure(RayTracingFailure.PIPELINE_CREATION_FAILED,
                    "Create fixed ray tracing pipeline", cause);
        }
    }

    private static long createShaderModule(RayTracingManager manager, byte[] bytes, MemoryStack stack) {
        ByteBuffer code = MemoryUtil.memAlloc(bytes.length);
        try {
            code.put(bytes).flip();
            var create = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code);
            var out = stack.callocLong(1);
            RayTracingManager.checked(vkCreateShaderModule(manager.device(), create, null, out),
                    RayTracingFailure.INVALID_SHADER, "Create SPIR-V shader module");
            return out.get(0);
        } finally {
            MemoryUtil.memFree(code);
        }
    }

    private static void stage(VkPipelineShaderStageCreateInfo stage, int shaderStage,
                              long module, String entryPoint, MemoryStack stack) {
        stage.sType$Default().stage(shaderStage).module(module).pName(stack.UTF8(entryPoint));
    }

    private static void createFixedLayout(ManagedRayTracingPipelineImpl result, MemoryStack stack) {
        var bindings = VkDescriptorSetLayoutBinding.calloc(2, stack);
        int stages = VK_SHADER_STAGE_RAYGEN_BIT_KHR | VK_SHADER_STAGE_MISS_BIT_KHR
                | VK_SHADER_STAGE_CLOSEST_HIT_BIT_KHR;
        bindings.get(0).binding(0).descriptorType(VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR)
                .descriptorCount(1).stageFlags(stages);
        bindings.get(1).binding(1).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE)
                .descriptorCount(1).stageFlags(stages);
        var layoutInfo = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(bindings);
        var setLayout = stack.callocLong(1);
        RayTracingManager.checked(vkCreateDescriptorSetLayout(result.manager.device(), layoutInfo, null, setLayout),
                RayTracingFailure.PIPELINE_CREATION_FAILED, "Create fixed RT descriptor set layout");
        result.descriptorSetLayout = setLayout.get(0);
        var pipelineLayoutInfo = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                .pSetLayouts(stack.longs(result.descriptorSetLayout));
        var pipelineLayout = stack.callocLong(1);
        try {
            RayTracingManager.checked(vkCreatePipelineLayout(result.manager.device(), pipelineLayoutInfo, null,
                            pipelineLayout), RayTracingFailure.PIPELINE_CREATION_FAILED,
                    "Create fixed RT pipeline layout");
            result.pipelineLayout = pipelineLayout.get(0);
        } catch (RuntimeException failure) {
            vkDestroyDescriptorSetLayout(result.manager.device(), result.descriptorSetLayout, null);
            result.descriptorSetLayout = 0;
            throw failure;
        }
    }

    private void createSbt(RayTracingDeviceProperties properties, MemoryStack stack) {
        sbtLayout = ShaderBindingTableLayout.calculate(properties.handleSize,
                properties.handleAlignment, properties.baseAlignment);
        if (sbtLayout.raygen().stride() > properties.maxStride
                || sbtLayout.miss().stride() > properties.maxStride
                || sbtLayout.triangleHit().stride() > properties.maxStride) {
            throw RayTracingManager.failure(RayTracingFailure.PIPELINE_CREATION_FAILED,
                    "Shader binding table stride exceeds the device limit");
        }
        long handlesBytes = Math.multiplyExact((long) properties.handleSize, 3L);
        ByteBuffer handles = MemoryUtil.memAlloc(Math.toIntExact(handlesBytes));
        try {
            RayTracingManager.checked(vkGetRayTracingShaderGroupHandlesKHR(manager.device(), pipeline,
                            0, 3, handles), RayTracingFailure.PIPELINE_CREATION_FAILED,
                    "Get ray tracing shader group handles");
            long allocationSize = Math.addExact(sbtLayout.totalSize(), properties.baseAlignment - 1);
            sbt = new RayTracingManager.Storage(allocationSize,
                    VK_BUFFER_USAGE_SHADER_BINDING_TABLE_BIT_KHR | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT,
                    true, RayTracingFailure.PIPELINE_CREATION_FAILED);
            long raw = manager.address(sbt, stack);
            sbtBaseAddress = RayTracingDeviceProperties.align(raw, properties.baseAlignment);
            long delta = sbtBaseAddress - raw;
            if (delta < 0 || sbtBaseAddress % properties.baseAlignment != 0
                    || sbtLayout.totalSize() > sbt.getBufferSize() - delta) {
                throw RayTracingManager.failure(RayTracingFailure.PIPELINE_CREATION_FAILED,
                        "Shader binding table base alignment or backing range is invalid");
            }
            long availableFromAlignedBase = sbt.getBufferSize() - delta;
            verifyRegion(sbtBaseAddress, availableFromAlignedBase, sbtLayout.raygen(), properties);
            verifyRegion(sbtBaseAddress, availableFromAlignedBase, sbtLayout.miss(), properties);
            verifyRegion(sbtBaseAddress, availableFromAlignedBase, sbtLayout.triangleHit(), properties);
            copyHandle(handles, 0, sbt.getDataPtr() + delta + sbtLayout.raygen().offset(), properties.handleSize);
            copyHandle(handles, properties.handleSize,
                    sbt.getDataPtr() + delta + sbtLayout.miss().offset(), properties.handleSize);
            copyHandle(handles, properties.handleSize * 2,
                    sbt.getDataPtr() + delta + sbtLayout.triangleHit().offset(), properties.handleSize);
            sbt.flushHostWrites();
            verifyHandle(sbt.getDataPtr() + delta + sbtLayout.raygen().offset(), handles, 0, properties.handleSize);
            verifyHandle(sbt.getDataPtr() + delta + sbtLayout.miss().offset(), handles,
                    properties.handleSize, properties.handleSize);
            verifyHandle(sbt.getDataPtr() + delta + sbtLayout.triangleHit().offset(), handles,
                    properties.handleSize * 2, properties.handleSize);
        } finally {
            MemoryUtil.memFree(handles);
        }
    }

    private static void verifyRegion(long base, long backingSize, ShaderBindingTableLayout.Region region,
                                     RayTracingDeviceProperties properties) {
        if (region.offset() < 0 || region.stride() <= 0 || region.size() <= 0
                || base % properties.baseAlignment != 0
                || region.offset() % properties.baseAlignment != 0
                || region.stride() % properties.handleAlignment != 0
                || region.stride() > properties.maxStride
                || region.size() > region.stride()
                || region.offset() > backingSize - region.size()) {
            throw RayTracingManager.failure(RayTracingFailure.PIPELINE_CREATION_FAILED,
                    "Shader binding table region is outside its backing buffer");
        }
    }

    private static void verifyHandle(long destination, ByteBuffer handles, int sourceOffset, int size) {
        for (int i = 0; i < size; i++) {
            if (MemoryUtil.memGetByte(destination + i) != handles.get(sourceOffset + i)) {
                throw RayTracingManager.failure(RayTracingFailure.PIPELINE_CREATION_FAILED,
                        "Shader binding table handle bytes do not match the pipeline handles");
            }
        }
    }

    private static void copyHandle(ByteBuffer handles, int sourceOffset, long destination, int size) {
        MemoryUtil.memCopy(MemoryUtil.memAddress(handles) + sourceOffset, destination, size);
    }

    long pipeline() { return pipeline; }
    long pipelineLayout() { return pipelineLayout; }
    long descriptorSetLayout() { return descriptorSetLayout; }
    long sbtBaseAddress() { return sbtBaseAddress; }
    ShaderBindingTableLayout.Layout sbtLayout() { return sbtLayout; }

    DescriptorSet createDescriptorSet(ManagedAccelerationStructureImpl topLevel,
                                      ManagedGpuImageImpl output) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var poolSizes = VkDescriptorPoolSize.calloc(2, stack);
            poolSizes.get(0).type(VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR).descriptorCount(1);
            poolSizes.get(1).type(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).descriptorCount(1);
            var poolInfo = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(1).pPoolSizes(poolSizes);
            var pool = stack.callocLong(1);
            RayTracingManager.checked(vkCreateDescriptorPool(manager.device(), poolInfo, null, pool),
                    RayTracingFailure.TRACE_FAILED, "Create RT descriptor pool");
            var alloc = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().descriptorPool(pool.get(0))
                    .pSetLayouts(stack.longs(descriptorSetLayout));
            var set = stack.callocLong(1);
            try {
                RayTracingManager.checked(vkAllocateDescriptorSets(manager.device(), alloc, set),
                        RayTracingFailure.TRACE_FAILED, "Allocate RT descriptor set");
                var asInfo = org.lwjgl.vulkan.VkWriteDescriptorSetAccelerationStructureKHR.calloc(stack)
                        .sType$Default().pAccelerationStructures(stack.longs(topLevel.handle()));
                var asWrite = org.lwjgl.vulkan.VkWriteDescriptorSet.calloc(stack).sType$Default()
                        .dstSet(set.get(0)).dstBinding(0).descriptorCount(1)
                        .descriptorType(VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR).pNext(asInfo.address());
                var imageInfo = org.lwjgl.vulkan.VkDescriptorImageInfo.calloc(1, stack);
                imageInfo.get(0).imageView(output.vulkanImage().getImageView()).imageLayout(VK_IMAGE_LAYOUT_GENERAL);
                var imageWrite = org.lwjgl.vulkan.VkWriteDescriptorSet.calloc(stack).sType$Default()
                        .dstSet(set.get(0)).dstBinding(1).descriptorCount(1)
                        .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).pImageInfo(imageInfo);
                vkUpdateDescriptorSets(manager.device(), org.lwjgl.vulkan.VkWriteDescriptorSet.create(asWrite.address(), 1), null);
                vkUpdateDescriptorSets(manager.device(), org.lwjgl.vulkan.VkWriteDescriptorSet.create(imageWrite.address(), 1), null);
                return new DescriptorSet(pool.get(0), set.get(0));
            } catch (RuntimeException failure) {
                vkDestroyDescriptorPool(manager.device(), pool.get(0), null);
                throw failure;
            }
        }
    }

    void destroyDescriptorSet(DescriptorSet set) {
        if (set != null && set.pool != 0) vkDestroyDescriptorPool(manager.device(), set.pool, null);
    }

    record DescriptorSet(long pool, long set) {}

    @Override public RayTracingResourceState state() { return state; }
    @Override public Optional<String> failureDiagnostic() {
        return diagnostic.isEmpty() ? Optional.empty() : Optional.of(diagnostic);
    }

    @Override public void close() {
        RayTracingManager.requireRenderThread();
        if (state == RayTracingResourceState.CLOSED || state == RayTracingResourceState.CLOSING) return;
        state = RayTracingResourceState.CLOSING;
        manager.disableDependents(this);
        if (!retirementScheduled) {
            retirementScheduled = true;
            manager.retire(() -> {
                destroyNative();
                state = RayTracingResourceState.CLOSED;
                manager.pipelines.remove(this);
            });
        }
    }

    private void destroyNative() {
        if (sbt != null) { sbt.destroy(); sbt = null; }
        if (pipeline != 0) { vkDestroyPipeline(manager.device(), pipeline, null); pipeline = 0; }
        if (pipelineLayout != 0) { vkDestroyPipelineLayout(manager.device(), pipelineLayout, null); pipelineLayout = 0; }
        if (descriptorSetLayout != 0) { vkDestroyDescriptorSetLayout(manager.device(), descriptorSetLayout, null); descriptorSetLayout = 0; }
        sbtBaseAddress = 0;
    }
}
