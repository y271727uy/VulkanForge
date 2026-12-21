package net.vulkanmod.config.api;

import net.vulkanmod.config.gui.ModSettingsEntry;

/** Builds a mod's entry of VulkanMod's settings screen; register with {@code ModSettingsRegistry.INSTANCE.register}. */
public interface VkModSettingsFactory {
    ModSettingsEntry build(VkModSettingsEntryBuilder builder);
}
