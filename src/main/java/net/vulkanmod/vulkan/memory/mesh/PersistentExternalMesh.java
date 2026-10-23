package net.vulkanmod.vulkan.memory.mesh;

import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.buffer.UploadManager;
import net.vulkanmod.dev.CreateOptimizationPerfProbe;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.VertexBuffer;

import java.nio.ByteBuffer;

/**
 * Internal immutable geometry allocation owned independently of the per-frame
 * immediate drawer buffers.  The source bytes are consumed by UploadManager;
 * this class never retains a Create model, world, or block entity.
 */
public final class PersistentExternalMesh {
    public enum State {
        MISSING,
        UPLOADING,
        READY,
        RETIRING,
        RETIRED
    }

    private final Object geometryIdentity;
    private final int vertexCount;
    private final int rawByteCount;
    private final long resourceGeneration;
    private final long deviceGeneration;
    private final VertexBuffer vertexBuffer;
    private final long uploadFence;
    private volatile State state;
    private long lastUsedSubmission;
    private boolean retirementScheduled;

    private PersistentExternalMesh(Object geometryIdentity, int vertexCount, int rawByteCount,
                                   long resourceGeneration, long deviceGeneration,
                                   VertexBuffer vertexBuffer, long uploadFence) {
        this.geometryIdentity = geometryIdentity;
        this.vertexCount = vertexCount;
        this.rawByteCount = rawByteCount;
        this.resourceGeneration = resourceGeneration;
        this.deviceGeneration = deviceGeneration;
        this.vertexBuffer = vertexBuffer;
        this.uploadFence = uploadFence;
        this.state = State.UPLOADING;
    }

    public static PersistentExternalMesh upload(Object geometryIdentity, ByteBuffer packedBytes,
                                                int vertexCount, long resourceGeneration,
                                                long deviceGeneration) {
        return upload(geometryIdentity, packedBytes, vertexCount, resourceGeneration, deviceGeneration, null);
    }

    public static PersistentExternalMesh upload(Object geometryIdentity, ByteBuffer packedBytes,
                                                int vertexCount, long resourceGeneration,
                                                long deviceGeneration, Runnable readyCallback) {
        if (geometryIdentity == null || packedBytes == null || vertexCount <= 0 || !packedBytes.hasRemaining()) {
            throw new IllegalArgumentException("persistent mesh upload requires non-empty geometry");
        }
        if (MemoryTypes.GPU_MEM == null || UploadManager.INSTANCE == null) {
            return null;
        }

        ByteBuffer source = packedBytes.duplicate();
        int rawByteCount = source.remaining();
        VertexBuffer vertexBuffer = new VertexBuffer(rawByteCount, MemoryTypes.GPU_MEM);
        UploadManager uploadManager = UploadManager.INSTANCE;
        long uploadStart = System.nanoTime();
        uploadManager.recordUpload(vertexBuffer, 0, rawByteCount, source);
        CreateOptimizationPerfProbe.meshUpload(System.nanoTime() - uploadStart);
        long uploadFence = uploadManager.pendingFence();
        Initializer.LOGGER.info("CREATE_PERSISTENT_MESH_UPLOAD_START identity={} vertices={} bytes={} bufferId={} allocation={} memoryType={} uploadFence={} resourceGeneration={} deviceGeneration={}",
                System.identityHashCode(geometryIdentity), vertexCount, rawByteCount, vertexBuffer.getId(),
                vertexBuffer.getAllocation(), vertexBuffer.type.getType(), uploadFence, resourceGeneration, deviceGeneration);
        PersistentExternalMesh mesh = new PersistentExternalMesh(geometryIdentity, vertexCount, rawByteCount,
                resourceGeneration, deviceGeneration, vertexBuffer, uploadFence);
        uploadManager.addCompletionCallback(() -> {
            mesh.markReady();
            Initializer.LOGGER.info("CREATE_PERSISTENT_MESH_READY identity={} vertices={} bytes={} bufferId={} allocation={} memoryType={} uploadFence={} state={}",
                    System.identityHashCode(geometryIdentity), vertexCount, rawByteCount, vertexBuffer.getId(),
                    vertexBuffer.getAllocation(), vertexBuffer.type.getType(), uploadFence, mesh.state());
            if (readyCallback != null) {
                readyCallback.run();
            }
        });
        return mesh;
    }

    private void markReady() {
        if (state == State.UPLOADING) {
            state = State.READY;
        }
    }

    public Object geometryIdentity() {
        return geometryIdentity;
    }

    public int vertexCount() {
        return vertexCount;
    }

    public int rawByteCount() {
        return rawByteCount;
    }

    public long resourceGeneration() {
        return resourceGeneration;
    }

    public long deviceGeneration() {
        return deviceGeneration;
    }

    public VertexBuffer vertexBuffer() {
        return vertexBuffer;
    }

    public long uploadFence() {
        return uploadFence;
    }

    public State state() {
        return state;
    }

    public boolean ready() {
        return state == State.READY;
    }

    public long memoryBytes() {
        return rawByteCount;
    }

    public void markUsed(long submissionSerial) {
        if (submissionSerial > lastUsedSubmission) {
            lastUsedSubmission = submissionSerial;
        }
    }

    public long lastUsedSubmission() {
        return lastUsedSubmission;
    }

    public void scheduleRetirement() {
        if (retirementScheduled || state == State.RETIRED) {
            return;
        }
        retirementScheduled = true;
        state = State.RETIRING;
        Runnable free = () -> {
            MemoryManager.freeBuffer(vertexBuffer.getId(), vertexBuffer.getAllocation());
            state = State.RETIRED;
        };
        MemoryManager memoryManager = MemoryManager.getInstance();
        if (memoryManager == null) {
            free.run();
        } else if (lastUsedSubmission > 0L) {
            memoryManager.addSubmissionOp(lastUsedSubmission, free);
        } else {
            memoryManager.addGpuRetirementOp(free);
        }
    }
}
