package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuImageDescriptor;

import java.nio.ByteBuffer;

/** Internal backend boundary for GPU-independent managed-image contract tests. */
interface ManagedGpuImageBackend {
    Object allocate(GpuImageDescriptor descriptor, int usageFlags);

    void upload(Object image, ByteBuffer source, Runnable completion);

    default void uploadRegion(Object image, int mipLevel, int x, int y, int width, int height,
                               ByteBuffer source, Runnable completion) {
        throw new UnsupportedOperationException("Image backend does not support region uploads");
    }

    void retire(Object image);
}
