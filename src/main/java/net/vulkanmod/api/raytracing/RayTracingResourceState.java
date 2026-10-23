package net.vulkanmod.api.raytracing;

/** Logical lifecycle; only READY resources may participate in tracing. */
public enum RayTracingResourceState {
    PENDING,
    READY,
    CLOSING,
    CLOSED,
    FAILED
}
