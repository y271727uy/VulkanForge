package net.vulkanmod.api.gpu;

/** Opaque, non-blocking status token for one VulkanMod-managed operation. */
public interface GpuCompletion {
    enum Status {
        PENDING,
        COMPLETE,
        FAILED
    }

    Status status();

    /** Human-readable diagnostic; empty while pending and on successful completion. */
    String diagnostic();

    default boolean isComplete() {
        return status() != Status.PENDING;
    }
}
