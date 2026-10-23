package net.vulkanmod.api.extension;

import java.util.Collection;

/** Read-only view of extensions known to VulkanMod. */
public interface ExtensionManager {
    boolean isInitialized();

    /** Returns registration-order metadata without exposing implementation objects. */
    Collection<ExtensionMetadata> registeredExtensions();
}
