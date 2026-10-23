package net.vulkanmod.api.capabilities;

/** Capability queries supported by the current renderer integration. */
public interface CapabilityAccess {
    VulkanCapabilities vulkan();
}
