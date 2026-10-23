package net.vulkanmod.internal.extension;

import net.vulkanmod.api.vulkan.VulkanAccess;
import net.vulkanmod.api.vulkan.VulkanDeviceAccess;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;

import java.util.Optional;

final class VulkanAccessImpl implements VulkanAccess {
    @Override
    public boolean isInitialized() {
        return Renderer.getInstance() != null;
    }

    @Override
    public boolean isCompatibilityMode() {
        return isInitialized() && Vulkan.isCompatibilityInstanceMode();
    }

    @Override
    public Optional<VulkanDeviceAccess> device() {
        if (!isInitialized() || DeviceManager.deviceProperties == null) {
            return Optional.empty();
        }
        return Optional.of(() -> Optional.ofNullable(DeviceManager.deviceProperties.deviceNameString()));
    }
}
