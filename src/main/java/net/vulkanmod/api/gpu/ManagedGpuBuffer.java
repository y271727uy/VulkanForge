package net.vulkanmod.api.gpu;

import java.nio.ByteBuffer;
import java.util.Set;

/** Public, fixed-size logical view of a VulkanMod-owned GPU buffer. */
public interface ManagedGpuBuffer extends AutoCloseable {
    long size();

    Set<GpuBufferUsage> usage();

    String debugLabel();

    GpuResourceState state();

    /** Returns the terminal diagnostic, if this resource entered FAILED state. */
    java.util.Optional<String> failureDiagnostic();

    /** Records a bounded upload; the source bytes are copied before this call returns. */
    GpuCompletion upload(ByteBuffer source, long destinationOffset);

    /** Idempotent logical close; native destruction remains core-managed and deferred. */
    @Override
    void close();
}
