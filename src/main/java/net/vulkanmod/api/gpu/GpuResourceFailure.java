package net.vulkanmod.api.gpu;

/** Stable semantic failure categories returned by managed GPU operations. */
public enum GpuResourceFailure {
    SERVICE_UNAVAILABLE,
    INVALID_DESCRIPTOR,
    INVALID_SOURCE,
    CAPABILITY_NOT_ENABLED,
    OWNER_REQUIREMENT_MISSING,
    OWNER_MISMATCH,
    ALLOCATION_FAILED,
    OUT_OF_BOUNDS,
    UNSUPPORTED_FORMAT,
    INVALID_IMAGE,
    IMAGE_NOT_READY,
    COMPOSITOR_ALREADY_OWNED,
    RESOURCE_CLOSED,
    WRONG_THREAD,
    UPLOAD_FAILED,
    SHUTDOWN
}
