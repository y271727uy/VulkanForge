package net.vulkanmod.vulkan.device;

import net.vulkanmod.internal.device.DeviceCapabilityFacts;
import net.vulkanmod.vulkan.Vulkan;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceAccelerationStructureFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2;
import org.lwjgl.vulkan.VkPhysicalDeviceRayQueryFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceRayTracingPipelineFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan11Features;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features;

import java.nio.IntBuffer;
import java.util.HashSet;
import java.util.Set;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.VK_VERSION_MAJOR;
import static org.lwjgl.vulkan.VK10.VK_VERSION_MINOR;
import static org.lwjgl.vulkan.VK10.vkEnumerateDeviceExtensionProperties;
import static org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceFeatures2;
import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRRayQuery.VK_KHR_RAY_QUERY_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME;

/** Queries only the optional typed capabilities requested by Phase 3A. */
final class DeviceCapabilityDiscovery {
    private DeviceCapabilityDiscovery() {
    }

    static DeviceCapabilityFacts query(Device device) {
        if (Vulkan.isCompatibilityInstanceMode()) {
            return DeviceCapabilityFacts.unknown();
        }

        try (MemoryStack stack = stackPush()) {
            Set<String> extensions = enumerateExtensions(device, stack);
            boolean api12 = VK_VERSION_MAJOR(device.properties.apiVersion()) > 1
                    || (VK_VERSION_MAJOR(device.properties.apiVersion()) == 1
                    && VK_VERSION_MINOR(device.properties.apiVersion()) >= 2);
            if (!api12) {
                return new DeviceCapabilityFacts(extensions, false, false, false, false);
            }

            VkPhysicalDeviceFeatures2 features = VkPhysicalDeviceFeatures2.calloc(stack);
            features.sType$Default();
            VkPhysicalDeviceVulkan11Features features11 = VkPhysicalDeviceVulkan11Features.calloc(stack);
            features11.sType$Default();
            features.pNext(features11.address());
            long tail = features11.address();

            VkPhysicalDeviceVulkan12Features features12 = VkPhysicalDeviceVulkan12Features.calloc(stack);
            features12.sType$Default();
            features12.pNext(0L);
            features11.pNext(features12.address());
            tail = features12.address();

            VkPhysicalDeviceAccelerationStructureFeaturesKHR accelerationStructure = null;
            if (extensions.contains(VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME)) {
                accelerationStructure = VkPhysicalDeviceAccelerationStructureFeaturesKHR.calloc(stack);
                accelerationStructure.sType$Default();
                accelerationStructure.pNext(0L);
                features12.pNext(accelerationStructure.address());
                tail = accelerationStructure.address();
            }

            VkPhysicalDeviceRayQueryFeaturesKHR rayQuery = null;
            if (extensions.contains(VK_KHR_RAY_QUERY_EXTENSION_NAME)) {
                rayQuery = VkPhysicalDeviceRayQueryFeaturesKHR.calloc(stack);
                rayQuery.sType$Default();
                rayQuery.pNext(0L);
                setNext(tail, rayQuery.address());
                tail = rayQuery.address();
            }

            VkPhysicalDeviceRayTracingPipelineFeaturesKHR rayTracingPipeline = null;
            if (extensions.contains(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME)) {
                rayTracingPipeline = VkPhysicalDeviceRayTracingPipelineFeaturesKHR.calloc(stack);
                rayTracingPipeline.sType$Default();
                rayTracingPipeline.pNext(0L);
                setNext(tail, rayTracingPipeline.address());
            }

            vkGetPhysicalDeviceFeatures2(device.physicalDevice, features);
            return new DeviceCapabilityFacts(
                    extensions,
                    features12.bufferDeviceAddress(),
                    accelerationStructure != null && accelerationStructure.accelerationStructure(),
                    rayQuery != null && rayQuery.rayQuery(),
                    rayTracingPipeline != null && rayTracingPipeline.rayTracingPipeline());
        }
    }

    private static Set<String> enumerateExtensions(Device device, MemoryStack stack) {
        IntBuffer extensionCount = stack.ints(0);
        vkEnumerateDeviceExtensionProperties(device.physicalDevice, (String) null, extensionCount, null);
        VkExtensionProperties.Buffer available = VkExtensionProperties.malloc(extensionCount.get(0));
        try {
            vkEnumerateDeviceExtensionProperties(device.physicalDevice, (String) null, extensionCount, available);
            Set<String> extensions = new HashSet<>();
            available.forEach(extension -> extensions.add(extension.extensionNameString()));
            return extensions;
        } finally {
            available.free();
        }
    }

    static void setNext(long tail, long next) {
        org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features.npNext(tail, next);
    }
}
