package net.vulkanmod.api.nativebackend;

/**
 * Backend-owned lifecycle operations invoked by NativeBackendAccess.
 * Implementations must report failures through NativeBackendStatus rather than
 * exposing JNI, C++, or native-loader exception types.
 */
public interface NativeBackendLifecycle {
    NativeBackendStatus status();

    NativeBackendStatus initialize(NativeBackendContext context);

    NativeBackendStatus shutdown();
}
