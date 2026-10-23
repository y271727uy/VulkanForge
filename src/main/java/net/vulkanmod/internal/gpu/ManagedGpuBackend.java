package net.vulkanmod.internal.gpu;

import java.nio.ByteBuffer;

/** Internal backend boundary used to keep the resource state machine GPU-independent in tests. */
interface ManagedGpuBackend {
    Object allocate(long size, int usageFlags);

    void upload(Object buffer, long destinationOffset, ByteBuffer source, Runnable completion);

    void retire(Object buffer);
}
