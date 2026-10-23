package net.vulkanmod.api.nativebackend;

/** Stable failure categories; implementation exception types stay private. */
public enum NativeBackendFailure {
    NONE,
    REGISTRATION_REJECTED,
    DUPLICATE_ID,
    API_INCOMPATIBLE,
    BACKEND_UNAVAILABLE,
    NATIVE_LIBRARY_LOAD_FAILED,
    ABI_MISMATCH,
    INITIALIZATION_FAILED,
    CAPABILITY_UNAVAILABLE,
    RUNTIME_FAILURE,
    SHUTDOWN_FAILURE
}
