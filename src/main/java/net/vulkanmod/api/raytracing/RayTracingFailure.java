package net.vulkanmod.api.raytracing;

/** Stable semantic failure categories, independent of the renderer backend. */
public enum RayTracingFailure {
    SERVICE_UNAVAILABLE,
    CAPABILITY_NOT_ENABLED,
    OWNER_REQUIREMENT_MISSING,
    OWNER_MISMATCH,
    INVALID_GEOMETRY,
    INVALID_SHADER,
    INVALID_RESOURCE,
    RESOURCE_NOT_READY,
    PIPELINE_CREATION_FAILED,
    AS_BUILD_FAILED,
    TRACE_FAILED,
    WRONG_THREAD,
    SHUTDOWN,
    RESOURCE_CLOSED
}
