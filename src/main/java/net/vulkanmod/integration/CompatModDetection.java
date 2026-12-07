package net.vulkanmod.integration;

import net.vulkanmod.Initializer;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;

import java.util.Locale;

/** Shared early-safe Forge mod metadata detection for compatibility policy. */
public final class CompatModDetection {
    public static final String CREATE_MOD_ID = "create";
    public static final String FLYWHEEL_MOD_ID = "flywheel";
    public static final String CONNECTOR_MOD_ID = "connector";
    public static final String INDIGO_MOD_ID = "fabric_renderer_indigo";

    private CompatModDetection() {
    }

    public static CompatEnvironment snapshot() {
        try {
            LoadingModList loadingModList = FMLLoader.getLoadingModList();
            if (loadingModList == null) {
                loadingModList = LoadingModList.get();
            }
            if (loadingModList == null) {
                return new CompatEnvironment(false, null, false, null, false, null,
                        false, null, true);
            }

            ModMetadata create = find(loadingModList, CREATE_MOD_ID);
            ModMetadata flywheel = find(loadingModList, FLYWHEEL_MOD_ID);
            ModMetadata connector = find(loadingModList, CONNECTOR_MOD_ID);
            ModMetadata indigo = find(loadingModList, INDIGO_MOD_ID);
            return new CompatEnvironment(
                    create != null, create == null ? null : create.version,
                    flywheel != null, flywheel == null ? null : flywheel.version,
                    connector != null, connector == null ? null : connector.version,
                    indigo != null, indigo == null ? null : indigo.version,
                    false);
        } catch (Throwable failure) {
            Initializer.LOGGER.warn("VulkanMod compatibility-mod detection failed; optional integrations may be unavailable (GL provider installation is independent)", failure);
            return new CompatEnvironment(false, null, false, null, false, null,
                    false, null, true);
        }
    }

    public static boolean isModLoaded(String modId) {
        return metadata(modId) != null;
    }

    public static String version(String modId) {
        ModMetadata metadata = metadata(modId);
        return metadata == null ? null : metadata.version;
    }

    private static ModMetadata metadata(String modId) {
        try {
            LoadingModList loadingModList = FMLLoader.getLoadingModList();
            if (loadingModList == null) {
                loadingModList = LoadingModList.get();
            }
            return loadingModList == null ? null : find(loadingModList, modId);
        } catch (Throwable failure) {
            Initializer.LOGGER.warn("VulkanMod could not inspect optional mod metadata for '{}'; treating it as unknown", modId, failure);
            return null;
        }
    }

    private static ModMetadata find(LoadingModList loadingModList, String modId) {
        return loadingModList.getMods().stream()
                .filter(modInfo -> modId.equals(modInfo.getModId()))
                .findFirst()
                .map(modInfo -> new ModMetadata(modInfo.getVersion().toString()))
                .orElse(null);
    }

    private record ModMetadata(String version) {
        private ModMetadata {
            version = version == null ? null : version.trim().toLowerCase(Locale.ROOT);
        }
    }
}
