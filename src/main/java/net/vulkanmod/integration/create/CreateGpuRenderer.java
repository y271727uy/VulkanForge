package net.vulkanmod.integration.create;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.vulkanmod.Initializer;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.dev.CreateOptimizationPerfProbe;
import net.vulkanmod.gpu.CommandEncoder;
import net.vulkanmod.gpu.DynamicTransforms;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuDevice;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.gpu.RenderPass;
import net.vulkanmod.gpu.vulkan.VulkanTextures;
import net.vulkanmod.gpu.vulkan.VulkanWorldUniforms;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Opt-in GPU API implementation. Admission collects immutable draw data; only the existing
 * world BER flush records draws. The original implementation remains available with the flag off.
 */
public final class CreateGpuRenderer {
    public static final String PROPERTY = "vulkanmod.createGpuApi";
    private static final boolean REQUESTED = Boolean.getBoolean(PROPERTY);
    private static final CreateGpuMeshCache MESHES = new CreateGpuMeshCache();
    private static final List<Group> GROUPS = new ArrayList<>();
    private static final IdentityHashMap<CreateGpuMeshCache.Mesh, Group> BATCHES = new IdentityHashMap<>();
    private static final List<CreateGpuMeshCache.Mesh> TRANSIENT_MESHES = new ArrayList<>();
    private static GpuBuffer instances;
    private static ByteBuffer staging;
    private static int capacity;
    private static int queued;
    private static int activeWorldIdentity;
    private static long resourceGeneration;
    private static long deviceGeneration = 1;
    private static GpuTextureView atlas;
    private static GpuTextureView lightmap;
    private static boolean collecting;
    private static boolean failed;
    private static boolean routeReported;
    private static boolean failureReported;
    private static long epochs;
    private static long accepted;
    private static long submitted;
    private static long draws;
    private static long singleDraws;
    private static long instanceUploadBytes;
    private static long growths;
    private static long rejected;

    private CreateGpuRenderer() { }

    /** Selection alone grants no admission: Create's existing policy and live-world guards still apply. */
    public static boolean requested() {
        return REQUESTED && BackendSelection.isVulkan();
    }

    public static boolean selected() {
        return requested() && CreateDynamicObjectContract.pathEnabled();
    }

    /** Configuration/admission selection, not proof of submission; use census submittedInstances as evidence. */
    public static String selectedImplementation() {
        if (!CreateDynamicObjectContract.pathEnabled()) return "ORIGINAL_CREATE";
        if (!requested()) return "DIRECT_VULKAN";
        return failed ? "ORIGINAL_CREATE" : "GPU_API";
    }

    public static void beginFrame(int worldIdentity) {
        abortFrame();
        if (!selected() || failed) return;
        RenderSystem.assertOnRenderThread();
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || System.identityHashCode(minecraft.level) != worldIdentity) return;
            if (activeWorldIdentity != 0 && activeWorldIdentity != worldIdentity) {
                releaseResources(false);
            }
            activeWorldIdentity = worldIdentity;
            GpuDevice device = GpuDevice.get();
            if (!device.supportsStorageBuffers()
                    || !device.preparePipeline(CreateGpuPipelines.SINGLE)
                    || !device.preparePipeline(CreateGpuPipelines.BATCHED)) {
                failSession("GPU pipeline or storage-buffer capability unavailable", null);
                return;
            }
            // Resolve the owners on every epoch; never inherit a GUI white lightmap or an old atlas.
            atlas = VulkanTextures.worldBlockAtlas();
            lightmap = VulkanTextures.worldLightmap();
            if (atlas == null || lightmap == null || atlas.isClosed() || lightmap.isClosed()) {
                atlas = null;
                lightmap = null;
                rejected++;
                return;
            }
            ensureCapacity(device, 1);
            MESHES.beginEpoch();
            collecting = true;
            epochs++;
            if (!routeReported) {
                routeReported = true;
                Initializer.LOGGER.info("CREATE_GPU_API_ROUTE implementation=GPU_API backend={} instanceStride={} "
                                + "create={} flywheel={} versionGate=EXACT_INTERNAL_CATNIP_LAYOUT",
                        device.getBackendName(), CreateInstanceData.STRIDE,
                        CreateDynamicObjectContract.TARGET_CREATE, CreateDynamicObjectContract.TARGET_FLYWHEEL);
            }
        } catch (RuntimeException failure) {
            failSession("GPU epoch preparation failed", failure);
        }
    }

    static boolean accepting(int worldIdentity) {
        return collecting && !failed && activeWorldIdentity == worldIdentity;
    }

    /** The supplier is invoked only on a cache miss (or for explicit non-persistent development draws). */
    static boolean enqueue(int worldIdentity, Object geometryIdentity, CreateInstanceData instance,
                           Supplier<CreateGpuMeshCache.UploadData> geometry,
                           boolean persistent, boolean batched) {
        long start = System.nanoTime();
        if (!accepting(worldIdentity) || geometryIdentity == null || instance == null) {
            rejected++;
            return false;
        }
        CreateGpuMeshCache.Mesh transientMesh = null;
        boolean retained = false;
        try {
            GpuDevice device = GpuDevice.get();
            int requested = Math.addExact(queued, 1);
            ensureCapacity(device, requested);
            long lookup = System.nanoTime();
            CreateGpuMeshCache.Mesh mesh;
            if (persistent) {
                mesh = MESHES.getOrCreate(device, geometryIdentity, resourceGeneration, deviceGeneration, geometry);
            } else {
                var packed = geometry.get();
                mesh = packed == null ? null : CreateGpuMeshCache.uploadUncached(device, geometryIdentity, packed);
                transientMesh = mesh;
            }
            CreateOptimizationPerfProbe.persistentMeshLookup(System.nanoTime() - lookup);
            if (mesh == null || !mesh.usable()) {
                rejected++;
                return false;
            }
            Group group = batched ? BATCHES.get(mesh) : null;
            if (group == null) {
                group = new Group(mesh, batched);
                GROUPS.add(group);
                if (batched) BATCHES.put(mesh, group);
            }
            group.instances.add(instance);
            if (transientMesh != null) TRANSIENT_MESHES.add(transientMesh);
            queued = requested;
            accepted++;
            retained = true;
            return true;
        } catch (RuntimeException failure) {
            rejected++;
            failSession("GPU mesh/instance admission failed", failure);
            return false;
        } finally {
            if (!retained && transientMesh != null) transientMesh.close();
            CreateOptimizationPerfProbe.enqueue(System.nanoTime() - start);
        }
    }

    public static void flush() {
        long start = System.nanoTime();
        try {
            if (!collecting || queued == 0) return;
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || System.identityHashCode(minecraft.level) != activeWorldIdentity) return;
            if (instances == null || instances.isClosed() || atlas == null || lightmap == null
                    || atlas.isClosed() || lightmap.isClosed()) {
                throw new IllegalStateException("Accepted Create GPU draws lost their epoch resources");
            }
            // One upload before the pass, no explicit Vulkan frame slots and no writes inside a pass.
            staging.clear();
            staging.limit(Math.multiplyExact(queued, CreateInstanceData.STRIDE));
            int first = 0;
            for (Group group : GROUPS) {
                if (!group.mesh.usable()) throw new IllegalStateException("A queued Create GPU mesh was closed");
                group.firstInstance = first;
                long groupStart = System.nanoTime();
                for (CreateInstanceData instance : group.instances) {
                    long writeStart = System.nanoTime();
                    instance.writeTo(staging);
                    CreateOptimizationPerfProbe.instanceWrite(System.nanoTime() - writeStart);
                    first++;
                }
                CreateOptimizationPerfProbe.batchGroup(System.nanoTime() - groupStart);
            }
            staging.flip();
            var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
            var transforms = DynamicTransforms.fromRenderSystem();
            var worldUniforms = VulkanWorldUniforms.capture();
            try (CommandEncoder encoder = GpuDevice.get().createCommandEncoder()) {
                encoder.writeToBuffer(instances, 0, staging);
                instanceUploadBytes += staging.remaining();
                try (RenderPass pass = encoder.createRenderPass(() -> "Create kinetic GPU API")) {
                    pass.setProjection(projection);
                    pass.setTransforms(transforms);
                    for (Group group : GROUPS) {
                        pass.setPipeline(group.batched ? CreateGpuPipelines.BATCHED : CreateGpuPipelines.SINGLE);
                        pass.bindStorageBuffer("CreateInstances", instances);
                        pass.bindTexture("BlockAtlas", atlas);
                        pass.bindTexture("Lightmap", lightmap);
                        worldUniforms.apply(pass);
                        pass.setUniform("InstanceBase", group.firstInstance);
                        pass.setVertexBuffer(group.mesh.vertices());
                        pass.setIndexBuffer(group.mesh.indices(), VertexFormat.IndexType.INT);
                        long drawStart = System.nanoTime();
                        pass.drawIndexed(0, 0, group.mesh.indexCount(), group.instances.size());
                        CreateOptimizationPerfProbe.drawSubmit(System.nanoTime() - drawStart);
                        draws++;
                        if (!group.batched) singleDraws++;
                        submitted += group.instances.size();
                    }
                }
            }
        } catch (RuntimeException failure) {
            // Some commands may already have been recorded: never replay the entire batch and double-draw it.
            // Admission of later wheels fails safe; the current frame cannot promise a BER replay.
            failSession("GPU flush failed; accepted draws in this frame cannot be replayed safely", failure);
        } finally {
            abortFrame();
            CreateOptimizationPerfProbe.batchFlush(System.nanoTime() - start);
        }
    }

    /** Idempotent even when a BER, original buffer flush, or GPU pass exits exceptionally. */
    public static void abortFrame() {
        collecting = false;
        GROUPS.clear();
        BATCHES.clear();
        queued = 0;
        Throwable failure = null;
        try {
            for (var mesh : TRANSIENT_MESHES) {
                try {
                    mesh.close();
                } catch (RuntimeException | Error cleanup) {
                    if (failure == null) failure = cleanup; else failure.addSuppressed(cleanup);
                }
            }
        } finally {
            TRANSIENT_MESHES.clear();
            MESHES.endEpoch();
            atlas = null;
            lightmap = null;
        }
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
    }

    private static void ensureCapacity(GpuDevice device, int required) {
        if (instances != null && !instances.isClosed() && required <= capacity) return;
        int next = Math.max(CreateKineticBatchRenderer.configuredInitialCapacity(), Math.max(1, capacity));
        while (next < required) next = Math.multiplyExact(next, 2);
        int bytes = Math.multiplyExact(next, CreateInstanceData.STRIDE);
        ByteBuffer replacementStaging = MemoryUtil.memAlloc(bytes).order(ByteOrder.nativeOrder());
        GpuBuffer replacement;
        try {
            replacement = device.createBuffer(() -> "Create GPU instances",
                    GpuBuffer.USAGE_STORAGE | GpuBuffer.USAGE_STREAM | GpuBuffer.USAGE_COPY_DST, bytes);
        } catch (RuntimeException | Error failure) {
            MemoryUtil.memFree(replacementStaging);
            throw failure;
        }
        GpuBuffer previous = instances;
        ByteBuffer previousStaging = staging;
        instances = replacement;
        staging = replacementStaging;
        if (capacity > 0) growths++;
        capacity = next;
        try {
            if (previous != null) previous.close();
        } finally {
            if (previousStaging != null) MemoryUtil.memFree(previousStaging);
        }
    }

    public static void onResourceReload(long generation) {
        resourceGeneration = generation;
        releaseResources(false); // API shader reload keeps the last working shader on a bad resource pack.
    }

    /** Called after device idle, before the old MemoryManager drains and is replaced. */
    public static void onDeviceResourcesRecreated() {
        deviceGeneration++;
        releaseResources(true);
    }

    public static void onWorldChanged() {
        activeWorldIdentity = 0;
        releaseResources(true);
    }

    public static void shutdown() {
        onWorldChanged();
    }

    private static void releaseResources(boolean discardPipelines) {
        try {
            abortFrame();
        } finally {
            try {
                MESHES.clear();
            } finally {
                try {
                    if (instances != null) instances.close();
                } finally {
                    instances = null;
                    capacity = 0;
                    if (staging != null) MemoryUtil.memFree(staging);
                    staging = null;
                    if (discardPipelines && requested()) {
                        try {
                            GpuDevice.discardPipeline(CreateGpuPipelines.SINGLE);
                        } finally {
                            GpuDevice.discardPipeline(CreateGpuPipelines.BATCHED);
                        }
                    }
                }
            }
        }
    }

    private static void failSession(String reason, Throwable failure) {
        failed = true;
        if (!failureReported) {
            failureReported = true;
            Initializer.LOGGER.warn("CREATE_GPU_API_DISABLED_FOR_SESSION reason={} fallback=ORIGINAL_CREATE", reason, failure);
        }
        if (CreateDynamicObjectContract.productionOptimizationEnabled()) {
            CreateKineticOptimizationPolicy.tripCircuitBreaker(reason, failure);
        }
    }

    public static Map<String, Long> census() {
        Map<String, Long> values = new LinkedHashMap<>();
        values.put("epochs", epochs);
        values.put("sessionFailed", failed ? 1L : 0L);
        values.put("acceptedInstances", accepted);
        values.put("submittedInstances", submitted);
        values.put("draws", draws);
        values.put("singleDraws", singleDraws);
        values.put("instanceUploadBytes", instanceUploadBytes);
        values.put("instanceCapacity", (long) capacity);
        values.put("instanceBufferBytes", instances == null ? 0L : instances.size());
        values.put("bufferGrowths", growths);
        values.put("rejected", rejected);
        values.put("meshEntries", (long) MESHES.entries());
        values.put("meshGpuBytes", MESHES.gpuBytes());
        values.put("meshHits", MESHES.hits());
        values.put("meshMisses", MESHES.misses());
        values.put("meshUploads", MESHES.uploads());
        values.put("meshEvictions", MESHES.evictions());
        return Map.copyOf(values);
    }

    private static final class Group {
        final CreateGpuMeshCache.Mesh mesh;
        final boolean batched;
        final List<CreateInstanceData> instances = new ArrayList<>();
        int firstInstance;

        Group(CreateGpuMeshCache.Mesh mesh, boolean batched) {
            this.mesh = mesh;
            this.batched = batched;
        }
    }
}
