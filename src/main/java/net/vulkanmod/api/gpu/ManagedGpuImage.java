package net.vulkanmod.api.gpu;

import java.nio.ByteBuffer;
import java.util.Set;

/** Public logical view of one VulkanMod-owned fixed-size 2D image. */
public interface ManagedGpuImage extends AutoCloseable {
    int width();

    int height();

    GpuImageFormat format();

    Set<GpuImageUsage> usage();

    String debugLabel();

    GpuResourceState state();

    /** Returns the terminal diagnostic, if this resource entered FAILED state. */
    java.util.Optional<String> failureDiagnostic();

    /** Copies one complete image payload and reports its asynchronous completion. */
    GpuCompletion upload(ByteBuffer source);

    /**
     * Uploads one tightly packed RGBA8 rectangle without reallocating the image.
     * Current managed images expose one mip level, so {@code mipLevel} must be
     * zero; the parameter is retained so future images can add mip support
     * without changing the operation shape.
     *
     * <p>The source buffer is read from its current position through its limit
     * and must contain exactly {@code width * height * 4} bytes. The operation
     * is asynchronous and may be issued only from the Minecraft render thread
     * by the production implementation.</p>
     */
    default GpuCompletion uploadRegion(int mipLevel, int x, int y, int width, int height,
                                       ByteBuffer pixels) {
        throw new GpuResourceException(GpuResourceFailure.SERVICE_UNAVAILABLE,
                "Managed GPU image region uploads are unavailable from this image implementation");
    }

    /** Idempotent logical close; native destruction remains core-managed and deferred. */
    @Override
    void close();
}
