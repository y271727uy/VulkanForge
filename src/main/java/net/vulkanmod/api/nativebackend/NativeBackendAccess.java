package net.vulkanmod.api.nativebackend;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Discovery and lifecycle access for optional native backends.
 *
 * <p>Registration is descriptive only and never loads a library. Initialization
 * is explicit, so a normal VulkanMod installation has no native work.</p>
 */
public interface NativeBackendAccess {
    NativeBackendApiVersion apiVersion();

    NativeBackendRegistration register(NativeBackend backend);

    Optional<NativeBackend> backend(String id);

    Collection<NativeBackendMetadata> registeredBackends();

    Optional<NativeBackendStatus> status(String id);

    NativeBackendStatus initialize(String id);

    NativeBackendStatus shutdown(String id);

    static NativeBackendAccess unavailable() {
        return new NativeBackendAccess() {
            private final NativeBackendRegistration registration = new NativeBackendRegistration() {
                @Override public String backendId() { return ""; }
                @Override public boolean isRegistered() { return false; }
                @Override public void close() { }
            };

            @Override
            public NativeBackendApiVersion apiVersion() {
                return NativeBackendApiVersion.CURRENT;
            }

            @Override
            public NativeBackendRegistration register(NativeBackend backend) {
                if (backend == null) {
                    throw new NullPointerException("backend cannot be null");
                }
                return registration;
            }

            @Override
            public Optional<NativeBackend> backend(String id) {
                return Optional.empty();
            }

            @Override
            public Collection<NativeBackendMetadata> registeredBackends() {
                return List.of();
            }

            @Override
            public Optional<NativeBackendStatus> status(String id) {
                return Optional.of(NativeBackendStatus.unavailable("Native backend access is unavailable"));
            }

            @Override
            public NativeBackendStatus initialize(String id) {
                return NativeBackendStatus.unavailable("Native backend access is unavailable");
            }

            @Override
            public NativeBackendStatus shutdown(String id) {
                return NativeBackendStatus.shutdown();
            }
        };
    }
}
