package net.vulkanmod.api.vulkan;

import java.util.Optional;

/** Read-only description of the selected device; native handles remain private. */
public interface VulkanDeviceAccess {
    Optional<String> name();
}
