package net.vulkanmod.api.gpu.buffer;

import org.jetbrains.annotations.ApiStatus;

import java.nio.ByteBuffer;

/**
 * A block of GPU-visible memory, created through {@link net.vulkanmod.api.gpu.device.VulkanGpu}. The creator owns
 * it and must close it. Contents are replaced with
 * {@link net.vulkanmod.api.gpu.command.CommandEncoder#writeToBuffer} when created with {@link #USAGE_COPY_DST}.
 */
@ApiStatus.Experimental
public interface GpuBuffer extends AutoCloseable {
    int USAGE_VERTEX = 1;
    int USAGE_INDEX = 1 << 1;
    int USAGE_COPY_DST = 1 << 2;
    int USAGE_MAP_READ = 1 << 3;
    /** Readable by shaders as a storage buffer; requires {@code VulkanGpu.supportsStorageBuffers()}. */
    int USAGE_STORAGE = 1 << 4;
    /**
     * Hint: rewritten often, typically every frame. Kept in memory the CPU writes directly, with one copy per frame
     * in flight, so a rewrite costs a copy instead of a new allocation. Best written once per frame before its draws.
     */
    int USAGE_STREAM = 1 << 5;

    int usage();

    long size();

    /**
     * Copies bytes into {@code out} from its position to its limit without advancing it. Requires
     * {@link #USAGE_MAP_READ}; call on the render thread, after any texture readback into this buffer completes.
     */
    void read(long offset, ByteBuffer out);

    boolean isClosed();

    @Override
    void close();
}
