package example.addon;

import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.api.VulkanModAPI;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.api.nativebackend.NativeBackend;
import net.vulkanmod.api.nativebackend.NativeBackendCapabilities;
import net.vulkanmod.api.nativebackend.NativeBackendContext;
import net.vulkanmod.api.nativebackend.NativeBackendApiVersion;
import net.vulkanmod.api.nativebackend.NativeBackendImplementationType;
import net.vulkanmod.api.nativebackend.NativeBackendLifecycle;
import net.vulkanmod.api.nativebackend.NativeBackendMetadata;
import net.vulkanmod.api.nativebackend.NativeBackendStatus;

/** Demonstrates metadata, capabilities, lifecycle, and status without native code. */
@Mod("native_backend_example")
public final class NativeBackendAddon implements VulkanExtension {
    public NativeBackendAddon() {
        VulkanModAPI.register(
                ExtensionMetadata.of(
                        "native_backend_example",
                        "Native Backend API Example",
                        "1.0.0",
                        "1.1.0"),
                this);
    }

    @Override
    public void onInitialize(ExtensionContext context) {
        NativeBackend backend = new ManagedExampleBackend();
        context.nativeBackend().register(backend);
        NativeBackendStatus status = context.nativeBackend().initialize(backend.metadata().id());
        context.logger().info("Native backend example status: {}", status.state());
    }

    private static final class ManagedExampleBackend implements NativeBackend {
        private final NativeBackendMetadata metadata = new NativeBackendMetadata(
                "native_backend_example_backend",
                "Managed Native Backend Example",
                "0.1.0",
                NativeBackendApiVersion.CURRENT,
                "VulkanMod",
                NativeBackendImplementationType.MANAGED,
                "portable",
                "portable",
                "none");
        private NativeBackendStatus status = NativeBackendStatus.discovered();

        @Override
        public NativeBackendMetadata metadata() {
            return metadata;
        }

        @Override
        public NativeBackendCapabilities capabilities() {
            return NativeBackendCapabilities.of("example.status_reporting");
        }

        @Override
        public NativeBackendLifecycle lifecycle() {
            return new NativeBackendLifecycle() {
                @Override public NativeBackendStatus status() { return status; }

                @Override
                public NativeBackendStatus initialize(NativeBackendContext context) {
                    status = NativeBackendStatus.active("Managed example backend active");
                    return status;
                }

                @Override
                public NativeBackendStatus shutdown() {
                    status = NativeBackendStatus.shutdown();
                    return status;
                }
            };
        }
    }

}
