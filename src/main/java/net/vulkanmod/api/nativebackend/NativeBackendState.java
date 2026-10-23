package net.vulkanmod.api.nativebackend;

/** Observable lifecycle states of an optional backend. */
public enum NativeBackendState {
    UNAVAILABLE,
    DISCOVERED,
    LOADING,
    INITIALIZED,
    ACTIVE,
    DEGRADED,
    SHUTTING_DOWN,
    SHUTDOWN,
    FAILED
}
