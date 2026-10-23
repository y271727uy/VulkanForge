package net.vulkanmod.compat.blaze3d.buffers;

public interface GpuFence extends AutoCloseable {
    void awaitCompletion(long timeoutNanos);

    boolean isCompleted();

    @Override
    default void close() {
    }
}


