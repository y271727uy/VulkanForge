package net.vulkanmod.api;

import net.vulkanmod.api.extension.ExtensionManager;
import net.vulkanmod.api.extension.ExtensionMetadata;
import net.vulkanmod.api.extension.VulkanExtension;
import net.vulkanmod.internal.extension.ExtensionManagerImpl;

/**
 * Stable entry point for VulkanMod addon authors.
 *
 * <p>Addons register during their normal Forge {@code @Mod} construction. The
 * implementation is initialized by VulkanMod during client setup; addon code
 * never needs to access the renderer or its lifecycle classes.</p>
 */
public final class VulkanModAPI {
    /** Current public extension API version. */
    public static final String API_VERSION = "1.10.0";

    /** Optional services this installation provides; experimental ones may still change. */
    public static final java.util.Set<String> CAPABILITIES = java.util.Set.of(
            "gpu.device",
            "gpu.buffers",
            "gpu.textures",
            "gpu.render_pass",
            "gpu.pipelines.custom",
            "gpu.render_events"
    );

    private VulkanModAPI() {
    }

    /**
     * Registers an addon extension.
     *
     * @return {@code true} when the extension was accepted, or {@code false}
     * when its required API version is not compatible with this installation
     * @throws IllegalArgumentException when the id is already registered or
     *                                  metadata is invalid
     */
    public static boolean register(ExtensionMetadata metadata, VulkanExtension extension) {
        return ExtensionManagerImpl.INSTANCE.register(metadata, extension);
    }

    /** Convenience overload matching the most common addon declaration style. */
    public static boolean register(VulkanExtension extension, ExtensionMetadata metadata) {
        return register(metadata, extension);
    }

    public static String version() {
        return API_VERSION;
    }

    public static boolean supports(String capability) {
        return capability != null && CAPABILITIES.contains(capability);
    }

    /** Returns the read-only extension manager view. */
    public static ExtensionManager extensions() {
        return ExtensionManagerImpl.INSTANCE;
    }

    /** Returns whether VulkanMod has completed extension initialization. */
    public static boolean isInitialized() {
        return ExtensionManagerImpl.INSTANCE.isInitialized();
    }
}
