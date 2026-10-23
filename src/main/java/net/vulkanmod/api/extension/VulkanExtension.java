package net.vulkanmod.api.extension;

import net.vulkanmod.api.device.DeviceRequirementAccess;

/** Root lifecycle contract implemented by a VulkanMod addon. */
public interface VulkanExtension {
    /**
     * Legacy compatibility callback. Forge addons must declare device
     * requirements through static mod metadata instead. This callback is not
     * guaranteed to run before Vulkan device creation; if it runs after the
     * registry seals, declarations are rejected.
     *
     * <p>This callback is intentionally narrower than {@link
     * #onInitialize(ExtensionContext)}. It may only declare immutable,
     * optional device requirements; VulkanMod may not have initialized Vulkan
     * yet. Existing extensions inherit a no-op implementation.</p>
     */
    @Deprecated(since = "1.1.0", forRemoval = false)
    default void onRegisterDeviceRequirements(DeviceRequirementAccess requirements) {
    }

    /** Called once after VulkanMod has prepared the addon context. */
    void onInitialize(ExtensionContext context);

    /** Called when VulkanMod is shutting down its extension runtime. */
    default void onShutdown() {
    }
}
