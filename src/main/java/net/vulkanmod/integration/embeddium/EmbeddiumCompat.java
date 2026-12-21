package net.vulkanmod.integration.embeddium;

import net.minecraftforge.fml.loading.FMLLoader;

/**
 * Embeddium is optional. When it is installed, its video settings screen is the one players get with either backend,
 * and VulkanMod's settings become pages of it. Nothing here touches Embeddium classes; {@link EmbeddiumOptionPages}
 * does, and is only loaded when this says Embeddium is present.
 */
public final class EmbeddiumCompat {
    public static final String MOD_ID = "embeddium";

    private static Boolean loaded;

    private EmbeddiumCompat() {
    }

    /** Usable from mixin plugins: reads Forge's loading mod list, not the later ModList. */
    public static boolean isLoaded() {
        if (loaded == null) {
            var mods = FMLLoader.getLoadingModList();
            loaded = mods != null && mods.getModFileById(MOD_ID) != null;
        }
        return loaded;
    }

    // Shared settings (see SharedRenderSettings): callers check isLoaded() first.
    public static int sharedBuilderThreads(int fallback) {
        return EmbeddiumSharedSettings.builderThreads(fallback);
    }

    public static boolean sharedBackFaceCulling(boolean fallback) {
        return EmbeddiumSharedSettings.backFaceCulling(fallback);
    }

    public static boolean sharedEntityCulling(boolean fallback) {
        return EmbeddiumSharedSettings.entityCulling(fallback);
    }

    public static int sharedFrameQueue(int fallback) {
        return EmbeddiumSharedSettings.frameQueue(fallback);
    }

    public static void setSharedBuilderThreads(int value) {
        EmbeddiumSharedSettings.write(options -> options.performance.chunkBuilderThreads = value);
    }

    public static void setSharedBackFaceCulling(boolean value) {
        EmbeddiumSharedSettings.write(options -> options.performance.useBlockFaceCulling = value);
    }

    public static void setSharedEntityCulling(boolean value) {
        EmbeddiumSharedSettings.write(options -> options.performance.useEntityCulling = value);
    }

    public static void setSharedFrameQueue(int value) {
        EmbeddiumSharedSettings.write(options -> options.advanced.cpuRenderAheadLimit = value);
    }

    /** After mods are constructed (Embeddium has loaded its settings): one-time import of VulkanMod's values. */
    public static void onClientSetup() {
        if (isLoaded()) {
            EmbeddiumSharedSettings.importOnce();
        }
    }

    /** Called after a page has collected addon groups, including pages registered after ours. */
    public static void disableAddonOptions(me.jellysquid.mods.sodium.client.gui.options.OptionPage page) {
        EmbeddiumOptionPages.disableAddonOptions(page);
    }

    /** Registers VulkanMod's pages with Embeddium's settings screen. Client only, once. */
    public static void registerOptionPages() {
        if (isLoaded()) {
            EmbeddiumOptionPages.register();
            // The other way round: other mods' Embeddium pages as entries of VulkanMod's own screen.
            net.vulkanmod.config.gui.ModSettingsRegistry.INSTANCE.addEntryProvider(EmbeddiumAddonPages::entries);
        }
    }
}
