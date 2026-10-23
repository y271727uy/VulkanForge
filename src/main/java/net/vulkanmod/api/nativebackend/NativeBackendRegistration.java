package net.vulkanmod.api.nativebackend;

/** Idempotent registration handle for an optional backend. */
public interface NativeBackendRegistration extends AutoCloseable {
    String backendId();

    boolean isRegistered();

    @Override
    void close();
}
