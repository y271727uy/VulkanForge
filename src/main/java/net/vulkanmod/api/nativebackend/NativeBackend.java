package net.vulkanmod.api.nativebackend;

/** Public descriptor and lifecycle contract for one optional backend. */
public interface NativeBackend {
    NativeBackendMetadata metadata();

    NativeBackendCapabilities capabilities();

    NativeBackendLifecycle lifecycle();
}
