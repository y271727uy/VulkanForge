package net.vulkanmod.api.capabilities;

/** Read-only Vulkan capability result. */
public interface VulkanCapabilities {
    boolean isSupported();

    boolean isCompatibilityMode();
}
