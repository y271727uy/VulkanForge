package net.vulkanmod.api.nativebackend;

import net.vulkanmod.api.advanced.AdvancedVulkanAccess;

import java.util.Objects;

/**
 * Read-only context passed during backend initialization.
 *
 * <p>It contains no native loader, pointer, Vulkan handle, command buffer, or
 * persistent memory ownership mechanism.</p>
 */
public record NativeBackendContext(
        NativeBackendApiVersion apiVersion,
        AdvancedVulkanAccess advancedVulkan,
        String platform,
        String architecture) {
    public NativeBackendContext {
        apiVersion = Objects.requireNonNull(apiVersion, "apiVersion cannot be null");
        advancedVulkan = Objects.requireNonNull(
                advancedVulkan, "advancedVulkan cannot be null");
        platform = requireText(platform, "platform");
        architecture = requireText(architecture, "architecture");
    }

    private static String requireText(String value, String field) {
        value = Objects.requireNonNull(value, field + " cannot be null").trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException(field + " cannot be blank");
        }
        return value;
    }
}
