package net.vulkanmod.api.vulkan;

import java.util.Optional;

/** Safe, read-only Vulkan status access for addons. */
public interface VulkanAccess {
    boolean isInitialized();

    boolean isCompatibilityMode();

    Optional<VulkanDeviceAccess> device();
}
