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
    public static final String API_VERSION = "1.9.0";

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

    /** Returns the read-only extension manager view. */
    public static ExtensionManager extensions() {
        return ExtensionManagerImpl.INSTANCE;
    }

    /** Returns whether VulkanMod has completed extension initialization. */
    public static boolean isInitialized() {
        return ExtensionManagerImpl.INSTANCE.isInitialized();
    }
}
