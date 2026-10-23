package net.vulkanmod.examples;

import net.vulkanmod.api.device.DeviceCapability;
import net.vulkanmod.api.extension.ExtensionContext;
import net.vulkanmod.api.extension.VulkanExtension;

/** Minimal metadata-backed Phase 3A example; it does not execute ray-tracing work. */
public final class DeviceRequirementsAddon implements VulkanExtension {
    @Override
    public void onInitialize(ExtensionContext context) {
        context.deviceRequirements().find(DeviceCapability.RAY_TRACING_PIPELINE).ifPresentOrElse(
                registration -> context.logger().info(
                        "Metadata-declared RT pipeline capability: {} ({})",
                        registration.status(), registration.diagnostic()),
                () -> context.logger().info(
                        "No metadata-declared RT pipeline requirement was discovered"));
    }
}
