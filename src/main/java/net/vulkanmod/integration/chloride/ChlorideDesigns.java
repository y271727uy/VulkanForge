package net.vulkanmod.integration.chloride;

import me.srrapero720.chloride.ChlorideConfig;
import me.srrapero720.chloride.impl.SettingsScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.vulkanmod.Initializer;
import org.jetbrains.annotations.Nullable;

/** Touches Chloride classes; only reached through {@link ChlorideCompat} when Chloride is installed. */
final class ChlorideDesigns {
    private static boolean lookedUp;
    @Nullable
    private static SettingsScreens.Style vulkan;

    private ChlorideDesigns() {
    }

    /** The added design, or null when this Chloride version has no design list or the mixin did not apply. */
    @Nullable
    static SettingsScreens.Style vulkan() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                vulkan = SettingsScreens.Style.valueOf(ChlorideCompat.STYLE);
            } catch (IllegalArgumentException e) {
                Initializer.LOGGER.warn("VulkanMod's settings design is missing from Chloride's design list", e);
            }
        }
        return vulkan;
    }

    /** Callers check {@code vulkan() != null} first, through ChlorideCompat. */
    static boolean vulkanSelected() {
        return ChlorideConfig.ui.settingsScreen == vulkan();
    }

    static Screen selectedScreen(Screen prev, Screen embeddium) {
        SettingsScreens.Style style = ChlorideConfig.ui.settingsScreen;
        return style == null || style == SettingsScreens.Style.SODIUM ? embeddium : style.screen(prev);
    }

    static Component buttonLabel() {
        return Component.translatable("chloride.settings.design", vulkan().title());
    }

    static void next(Screen prev) {
        SettingsScreens.next(vulkan(), prev);
    }
}
