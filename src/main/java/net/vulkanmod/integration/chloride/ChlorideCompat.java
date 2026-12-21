package net.vulkanmod.integration.chloride;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.loading.FMLLoader;
import net.vulkanmod.config.gui.VOptionScreen;

/**
 * VulkanMod's settings screen as one of Chloride's settings designs ({@code SettingsScreens.Style}): a
 * {@value #STYLE} design is appended to Chloride's list, so its design button and design option offer it like the
 * others. Chloride's default design is left alone (modpacks may pin it). Nothing here touches Chloride classes;
 * {@link ChlorideDesigns} does, and is only reached when Chloride is installed.
 */
public final class ChlorideCompat {
    public static final String MOD_ID = "chloride";
    /** Name of the design added to Chloride's {@code SettingsScreens.Style}. */
    public static final String STYLE = "VULKAN";

    private static Boolean loaded;

    private ChlorideCompat() {
    }

    public static boolean isLoaded() {
        if (loaded == null) {
            var mods = FMLLoader.getLoadingModList();
            loaded = mods != null && mods.getModFileById(MOD_ID) != null;
        }
        return loaded;
    }

    public static Screen vulkanScreen(Screen prev) {
        return new VOptionScreen(Component.translatable("options.video"), prev);
    }

    /** Whether Chloride's current design is VulkanMod's screen. */
    public static boolean vulkanDesignSelected() {
        return designs() && ChlorideDesigns.vulkanSelected();
    }

    /** The screen of Chloride's selected design, or {@code embeddium} (Embeddium's own design, or no designs). */
    public static Screen designScreen(Screen prev, Screen embeddium) {
        return designs() ? ChlorideDesigns.selectedScreen(prev, embeddium) : embeddium;
    }

    /** Label of the design button on VulkanMod's screen, or null without Chloride's designs. */
    public static Component designButtonLabel() {
        return designs() ? ChlorideDesigns.buttonLabel() : null;
    }

    /** Switches from VulkanMod's design to Chloride's next one, as Chloride's own design button does. */
    public static void nextDesign(Screen prev) {
        if (designs()) {
            ChlorideDesigns.next(prev);
        }
    }

    private static Boolean designs;

    /** Chloride is installed and has the design list (2.x), with VulkanMod's design added to it. */
    private static boolean designs() {
        if (designs == null) {
            boolean available = false;
            if (isLoaded()) {
                try {
                    available = ChlorideDesigns.vulkan() != null;
                } catch (LinkageError e) {
                    // An older Chloride without SettingsScreens.
                }
            }
            designs = available;
        }
        return designs;
    }
}
