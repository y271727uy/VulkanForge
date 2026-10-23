package net.vulkanmod.api.overlay;

import net.vulkanmod.api.gpu.ManagedGpuImage;

import java.nio.ByteBuffer;

/** Owner-bound standard textured 2D batch with instanced transforms and UVs. */
public interface OverlayBatch extends AutoCloseable {
    /** The fixed native instance stride expected by the built-in pipeline. */
    int instanceStride();

    int maxInstances();

    ManagedGpuImage texture();

    /**
     * Replaces the latest CPU-side instance payload. This method may be called
     * by a worker thread; GPU upload is deferred to the next render dispatch.
     * The source is read from its current position and must contain exactly
     * {@code instanceCount * instanceStride()} bytes.
     */
    void updateInstances(ByteBuffer source, int instanceCount);

    /** Drops the latest payload without allocating a GPU resource. */
    void clearInstances();

    @Override
    void close();
}
