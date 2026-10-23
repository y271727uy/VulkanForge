package net.vulkanmod.api.gpu;

/** Logical lifecycle state of a managed GPU resource. */
public enum GpuResourceState {
    ACTIVE,
    CLOSING,
    CLOSED,
    FAILED
}
