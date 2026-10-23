package net.vulkanmod.internal.extension;

import net.vulkanmod.api.advanced.AdvancedVulkanAccess;
import net.vulkanmod.vulkan.device.Device;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.MemoryManager;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkFormatProperties;

import java.util.Locale;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_B10G11R11_UFLOAT_PACK32;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_D24_UNORM_S8_UINT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_D32_SFLOAT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_UNORM;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_R8_UNORM;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_R16G16B16A16_SFLOAT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT;
import static org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT;
import static org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT;
import static org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceFormatProperties;

final class AdvancedVulkanAccessImpl implements AdvancedVulkanAccess {
    private static final Map<String, Integer> FORMATS = Map.of(
            "r8_unorm", VK_FORMAT_R8_UNORM,
            "r8g8b8a8_unorm", VK_FORMAT_R8G8B8A8_UNORM,
            "r16g16b16a16_sfloat", VK_FORMAT_R16G16B16A16_SFLOAT,
            "b10g11r11_ufloat_pack32", VK_FORMAT_B10G11R11_UFLOAT_PACK32,
            "d24_unorm_s8_uint", VK_FORMAT_D24_UNORM_S8_UINT,
            "d32_sfloat", VK_FORMAT_D32_SFLOAT);

    @Override
    public boolean isAvailable() {
        return DeviceManager.physicalDevice != null && DeviceManager.deviceProperties != null;
    }

    @Override
    public Optional<DeviceInfo> device() {
        Device device = DeviceManager.device;
        if (!isAvailable() || device == null) {
            return Optional.empty();
        }
        return Optional.of(new DeviceInfo(
                device.deviceName, device.vendorIdString, device.driverVersion, device.vkVersion));
    }

    @Override
    public Optional<QueueInfo> queues() {
        if (!isAvailable()) {
            return Optional.empty();
        }
        return Optional.of(new QueueInfo(
                DeviceManager.getGraphicsQueue() != null,
                DeviceManager.getPresentQueue() != null,
                DeviceManager.getTransferQueue() != null,
                DeviceManager.getComputeQueue() != null));
    }

    @Override
    public boolean supportsFormat(String format) {
        Integer vkFormat = format == null ? null : FORMATS.get(format.trim().toLowerCase(Locale.ROOT));
        if (!isAvailable() || vkFormat == null) {
            return false;
        }
        try (MemoryStack stack = stackPush()) {
            VkFormatProperties properties = VkFormatProperties.calloc(stack);
            vkGetPhysicalDeviceFormatProperties(DeviceManager.physicalDevice, vkFormat, properties);
            int relevantFeatures = VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT
                    | VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT
                    | VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT
                    | VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT;
            return (properties.linearTilingFeatures() & relevantFeatures) != 0
                    || (properties.optimalTilingFeatures() & relevantFeatures) != 0;
        }
    }

    @Override
    public boolean supportsFeature(String feature) {
        if (!isAvailable() || DeviceManager.device == null || feature == null) {
            return false;
        }
        Device device = DeviceManager.device;
        return switch (feature.trim()) {
            case "samplerAnisotropy" -> device.availableFeatures.features().samplerAnisotropy();
            case "logicOp" -> device.availableFeatures.features().logicOp();
            case "geometryShader" -> device.availableFeatures.features().geometryShader();
            case "tessellationShader" -> device.availableFeatures.features().tessellationShader();
            case "multiDrawIndirect" -> device.availableFeatures.features().multiDrawIndirect();
            case "wideLines" -> device.availableFeatures.features().wideLines();
            case "shaderDrawParameters" -> device.availableFeatures11.shaderDrawParameters();
            default -> false;
        };
    }

    @Override
    public Optional<MemoryInfo> memory() {
        if (!isAvailable() || DeviceManager.memoryProperties == null) {
            return Optional.empty();
        }

        long deviceLocalBytes = 0L;
        long hostVisibleBytes = 0L;
        Set<Integer> deviceLocalHeaps = new HashSet<>();
        Set<Integer> hostVisibleHeaps = new HashSet<>();
        var properties = DeviceManager.memoryProperties;
        for (int index = 0; index < properties.memoryTypeCount(); index++) {
            var memoryType = properties.memoryTypes().get(index);
            int heapIndex = memoryType.heapIndex();
            long heapSize = properties.memoryHeaps().get(heapIndex).size();
            if ((memoryType.propertyFlags() & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT) != 0) {
                if (deviceLocalHeaps.add(heapIndex)) {
                    deviceLocalBytes += heapSize;
                }
            }
            if ((memoryType.propertyFlags() & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) != 0) {
                if (hostVisibleHeaps.add(heapIndex)) {
                    hostVisibleBytes += heapSize;
                }
            }
        }

        long allocatedDeviceBytes = 0L;
        long allocatedHostBytes = 0L;
        MemoryManager manager = MemoryManager.getInstance();
        if (manager != null) {
            allocatedDeviceBytes = manager.getAllocatedDeviceMemoryMB() * MemoryManager.BYTES_IN_MB;
            allocatedHostBytes = manager.getNativeMemoryMB() * MemoryManager.BYTES_IN_MB;
        }
        return Optional.of(new MemoryInfo(
                deviceLocalBytes, hostVisibleBytes, allocatedDeviceBytes, allocatedHostBytes));
    }
}
