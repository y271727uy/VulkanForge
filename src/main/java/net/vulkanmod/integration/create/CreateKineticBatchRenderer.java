package net.vulkanmod.integration.create;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.vulkanmod.Initializer;
import net.vulkanmod.dev.CreateOptimizationPerfProbe;
import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.StorageBuffer;
import net.vulkanmod.vulkan.memory.mesh.PersistentExternalMesh;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Narrow internal Create water-wheel batcher. It owns no BlockEntity,
 * ClientLevel, PoseStack, or world position after enqueue; only immutable
 * mesh identity and per-instance values survive until the world-stage flush.
 */
public final class CreateKineticBatchRenderer {
    public static final int INSTANCE_STRIDE = CreateInstanceData.STRIDE;
    public static final int INSTANCE_BINDING = 4;
    private static final int INITIAL_CAPACITY = 1024;
    private static final String INITIAL_CAPACITY_PROPERTY = "vulkanmod.devCreateBatchInitialCapacity";

    private static StorageBuffer instanceBuffer;
    private static int capacity;
    private static int frames;
    private static int activeWorldIdentity;
    private static long worldEpoch;
    private static int queuedInstances;
    private static final IdentityHashMap<PersistentExternalMesh, List<CreateInstanceData>> GROUPS =
            new IdentityHashMap<>();

    private static long instancesQueued;
    private static long instancesFlushed;
    private static long batchGroups;
    private static long instancedDraws;
    private static long singleFallbackDraws;
    private static long instanceBufferBytes;
    private static long instanceBufferPeakInstances;
    private static long instanceBufferOverflows;
    private static boolean failureReported;
    private static boolean[] partitionDiagnostics = new boolean[0];

    private CreateKineticBatchRenderer() {
    }

    public static boolean shouldCreatePipeline() {
        return !CreateGpuRenderer.requested() && CreateDynamicObjectContract.pathEnabled()
                && CreateDynamicObjectContract.persistentMeshEnabled()
                && (Boolean.getBoolean("vulkanmod.devCreateBatching")
                || CreateDynamicObjectContract.productionOptimizationEnabled());
    }

    public static boolean initializeResources() {
        if (instanceBuffer != null) {
            return true;
        }
        if (MemoryTypes.HOST_MEM == null || MemoryManager.getInstance() == null) {
            return false;
        }
        frames = Math.max(1, Renderer.getFramesNum());
        capacity = configuredInitialCapacity();
        instanceBuffer = new StorageBuffer(Math.toIntExact(totalBytes(frames, capacity)), MemoryTypes.HOST_MEM);
        partitionDiagnostics = new boolean[frames];
        Initializer.LOGGER.info("CREATE_INSTANCE_BUFFER_READY frames={} capacity={} stride={} bytes={} memoryType=HOST_MEM binding={}",
                frames, capacity, INSTANCE_STRIDE, totalBytes(frames, capacity), INSTANCE_BINDING);
        return true;
    }

    public static StorageBuffer instanceBuffer() {
        return instanceBuffer;
    }

    public static int instanceStride() {
        return INSTANCE_STRIDE;
    }

    public static long partitionBaseBytes(int frame, int frameCount, int perFrameCapacity, int stride) {
        if (frame < 0 || frame >= frameCount || frameCount <= 0 || perFrameCapacity <= 0 || stride <= 0) {
            throw new IllegalArgumentException("invalid instance-buffer partition");
        }
        return (long) frame * perFrameCapacity * stride;
    }

    public static int nextCapacity(int requested, int current) {
        int result = Math.max(1, current);
        while (result < requested) {
            int next = result << 1;
            if (next <= result) return requested;
            result = next;
        }
        return result;
    }

    public static void beginFrame(int worldIdentity) {
        if (CreateGpuRenderer.requested()) {
            CreateGpuRenderer.beginFrame(worldIdentity);
            return;
        }
        if (!enabled()) {
            return;
        }
        if (activeWorldIdentity != worldIdentity) {
            activeWorldIdentity = worldIdentity;
            worldEpoch++;
        }
        GROUPS.clear();
        queuedInstances = 0;
    }

    public static long currentWorldEpoch() {
        return worldEpoch;
    }

    public static boolean enqueue(PersistentExternalMesh mesh, CreateInstanceData instance) {
        long start = System.nanoTime();
        if (!enabled() || mesh == null || !mesh.ready() || instance == null) {
            singleFallbackDraws++;
            CreateOptimizationPerfProbe.enqueue(System.nanoTime() - start);
            return false;
        }
        if (!ensureCapacity(queuedInstances + 1)) {
            instanceBufferOverflows++;
            singleFallbackDraws++;
            CreateOptimizationPerfProbe.enqueue(System.nanoTime() - start);
            return false;
        }
        GROUPS.computeIfAbsent(mesh, ignored -> new ArrayList<>()).add(instance);
        queuedInstances++;
        instancesQueued++;
        if (queuedInstances > instanceBufferPeakInstances) {
            instanceBufferPeakInstances = queuedInstances;
        }
        CreateOptimizationPerfProbe.enqueue(System.nanoTime() - start);
        return true;
    }

    public static void flush() {
        if (CreateGpuRenderer.requested()) {
            CreateGpuRenderer.flush();
            return;
        }
        long flushStart = System.nanoTime();
        if (!enabled() || queuedInstances == 0) {
            GROUPS.clear();
            queuedInstances = 0;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || System.identityHashCode(minecraft.level) != activeWorldIdentity) {
            GROUPS.clear();
            queuedInstances = 0;
            return;
        }
        Renderer renderer = Renderer.getInstance();
        if (renderer == null || instanceBuffer == null) {
            GROUPS.clear();
            queuedInstances = 0;
            return;
        }

        int writeIndex = 0;
        CreateDrawState previousState = null;
        try {
            int frame = Renderer.getCurrentFrame();
            long baseBytes = partitionBaseBytes(frame, frames, capacity, INSTANCE_STRIDE);
            ByteBuffer mapped = MemoryUtil.memByteBuffer(instanceBuffer.getDataPtr() + baseBytes,
                    Math.max(1, queuedInstances * INSTANCE_STRIDE)).order(ByteOrder.nativeOrder());
            int firstInstance = frame * capacity;
            if (frame >= 0 && frame < partitionDiagnostics.length && !partitionDiagnostics[frame]) {
                partitionDiagnostics[frame] = true;
                Initializer.LOGGER.info("CREATE_INSTANCE_PARTITION frame={} frames={} capacity={} baseBytes={} firstInstance={} instanceCount={} stride={}",
                        frame, frames, capacity, baseBytes, firstInstance, queuedInstances, INSTANCE_STRIDE);
            }
            var pipeline = PipelineManager.getCreateKineticBatchedPipeline();
            if (pipeline == null) {
                return;
            }
            previousState = CreateDrawState.capture(renderer, pipeline);
            VRenderSystem.setGuiRenderPass(false);
            RenderType.solid().setupRenderState();
            VRenderSystem.applyModelViewMatrix(RenderSystem.getModelViewMatrix());
            VRenderSystem.applyProjectionMatrix(RenderSystem.getProjectionMatrix());
            VRenderSystem.calculateMVP();
            VRenderSystem.setPrimitiveTopologyGL(org.lwjgl.opengl.GL11.GL_TRIANGLES);

            renderer.bindGraphicsPipeline(pipeline);
            VTextureSelector.bindCurrentWorldLightTexture();
            VTextureSelector.bindShaderTextures(pipeline);
            renderer.uploadAndBindUBOs(pipeline);

            for (Map.Entry<PersistentExternalMesh, List<CreateInstanceData>> entry : GROUPS.entrySet()) {
                PersistentExternalMesh mesh = entry.getKey();
                List<CreateInstanceData> instances = entry.getValue();
                if (!mesh.ready() || instances.isEmpty()) {
                    continue;
                }
                int groupFirstInstance = firstInstance + writeIndex;
                long groupStart = System.nanoTime();
                for (CreateInstanceData instance : instances) {
                    long writeStart = System.nanoTime();
                    instance.writeTo(mapped);
                    CreateOptimizationPerfProbe.instanceWrite(System.nanoTime() - writeStart);
                    writeIndex++;
                }
                CreateOptimizationPerfProbe.batchGroup(System.nanoTime() - groupStart);
                var quads = renderer.getDrawer().getQuadsIndexBuffer();
                quads.checkCapacity(mesh.vertexCount());
                long drawStart = System.nanoTime();
                renderer.getDrawer().drawIndexedInstanced(mesh.vertexBuffer(), quads.getIndexBuffer(),
                        quads.getIndexCount(mesh.vertexCount()), quads.getIndexBuffer().indexType.value,
                        instances.size(), groupFirstInstance);
                CreateOptimizationPerfProbe.drawSubmit(System.nanoTime() - drawStart);
                mesh.markUsed(renderer.getFrameSerial());
                batchGroups++;
                instancedDraws++;
                instancesFlushed += instances.size();
            }
            instanceBufferBytes += (long) writeIndex * INSTANCE_STRIDE;
        } catch (Throwable failure) {
            reportFailureOnce("Create kinetic batch flush failed; current frame remains on fallback where possible", failure);
            if (CreateDynamicObjectContract.productionOptimizationEnabled()) {
                CreateKineticOptimizationPolicy.tripCircuitBreaker("optimized water-wheel batch flush failure", failure);
            }
        } finally {
            try {
                if (previousState != null) {
                    try {
                        RenderType.solid().clearRenderState();
                    } finally {
                        previousState.restore();
                    }
                }
            } catch (Throwable failure) {
                reportFailureOnce("Create kinetic batch state restoration failed", failure);
                if (CreateDynamicObjectContract.productionOptimizationEnabled()) {
                    CreateKineticOptimizationPolicy.tripCircuitBreaker(
                            "optimized water-wheel batch state restoration failure", failure);
                }
            } finally {
                GROUPS.clear();
                queuedInstances = 0;
                CreateOptimizationPerfProbe.batchFlush(System.nanoTime() - flushStart);
            }
        }
    }

    /** Clears a partially collected stage without replaying it on a later frame/world. */
    public static void abortFrame() {
        GROUPS.clear();
        queuedInstances = 0;
        if (CreateGpuRenderer.requested()) CreateGpuRenderer.abortFrame();
    }

    public static void onResourceReload() {
        GROUPS.clear();
        queuedInstances = 0;
    }

    public static void onDeviceResourcesRecreated() {
        GROUPS.clear();
        queuedInstances = 0;
        if (instanceBuffer != null) {
            if (instanceBuffer.getId() != 0L) {
                MemoryManager.freeBuffer(instanceBuffer.getId(), instanceBuffer.getAllocation());
            }
            instanceBuffer.invalidateAfterDeviceReset();
        }
    }

    /** Rebuilds the same Java buffer object after the frame-queue allocator reset. */
    public static void recreateAfterDeviceResources() {
        if (instanceBuffer == null || instanceBuffer.getId() != 0L
                || MemoryManager.getInstance() == null || MemoryTypes.HOST_MEM == null) {
            return;
        }
        frames = Math.max(1, Renderer.getFramesNum());
        capacity = configuredInitialCapacity();
        instanceBuffer.createBuffer(Math.toIntExact(totalBytes(frames, capacity)));
        partitionDiagnostics = new boolean[frames];
    }

    public static void shutdown() {
        GROUPS.clear();
        queuedInstances = 0;
        if (instanceBuffer != null) {
            instanceBuffer.scheduleFree();
            instanceBuffer = null;
        }
    }

    public static long instancesQueued() { return instancesQueued; }
    public static long instancesFlushed() { return instancesFlushed; }
    public static long batchGroups() { return batchGroups; }
    public static long instancedDraws() { return instancedDraws; }
    public static long singleFallbackDraws() { return singleFallbackDraws; }
    public static long instanceBufferBytes() { return instanceBufferBytes; }
    public static long instanceBufferPeakInstances() { return instanceBufferPeakInstances; }
    public static long instanceBufferOverflows() { return instanceBufferOverflows; }

    private static boolean enabled() {
        return instanceBuffer != null && PipelineManager.getCreateKineticBatchedPipeline() != null;
    }

    private static boolean ensureCapacity(int requested) {
        if (requested <= capacity) return true;
        if (instanceBuffer == null) return false;
        int next = nextCapacity(requested, capacity);
        long bytes = totalBytes(frames, next);
        int oldCapacity = capacity;
        long oldBufferId = instanceBuffer.getId();
        try {
            instanceBuffer.growSafely((int) bytes);
            capacity = next;
            Initializer.LOGGER.info("CREATE_INSTANCE_BUFFER_GROW oldCapacity={} newCapacity={} oldBuffer={} newBuffer={} bytes={} binding={} descriptorRefreshExpected=true",
                    oldCapacity, capacity, oldBufferId, instanceBuffer.getId(), bytes, INSTANCE_BINDING);
            return true;
        } catch (Throwable failure) {
            reportFailureOnce("Create kinetic instance buffer resize failed; overflow uses fallback", failure);
            return false;
        }
    }

    private static long totalBytes(int frameCount, int perFrameCapacity) {
        return (long) frameCount * perFrameCapacity * INSTANCE_STRIDE;
    }

    static int configuredInitialCapacity() {
        return Math.max(1, Integer.getInteger(INITIAL_CAPACITY_PROPERTY, INITIAL_CAPACITY));
    }

    private static void reportFailureOnce(String message, Throwable failure) {
        if (!failureReported) {
            failureReported = true;
            Initializer.LOGGER.warn(message, failure);
        }
    }
}
