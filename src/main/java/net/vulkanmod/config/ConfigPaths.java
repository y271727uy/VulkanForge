package net.vulkanmod.config;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * VulkanMod keeps all of its configuration in {@code config/vulkanmod/}. Older versions wrote loose files into
 * {@code config/} itself; each is moved into the folder the first time it is looked up.
 * <p>
 * Free of Minecraft and Vulkan dependencies: {@code BackendSelection} uses it before any game class is transformed.
 * The GL redirect service keeps its own copy of the early-loading path ({@code EarlyLoadingAnimation}), since it runs
 * in a layer that cannot see this class.
 */
public final class ConfigPaths {
    public static final String DIRECTORY = "vulkanmod";

    public static final String SETTINGS = "settings.json";
    public static final String BACKEND = "backend.properties";
    public static final String VULKAN_INIT_MARKER = "vulkan_init.marker";
    public static final String ADDONS = "addons";

    private static final Logger LOGGER = LogManager.getLogger("VulkanMod");

    private ConfigPaths() {
    }

    /** {@code config/vulkanmod/}. */
    public static Path directory(Path configRoot) {
        return configRoot.resolve(DIRECTORY);
    }

    /** {@code config/vulkanmod/settings.json}, formerly {@code config/vulkanmod_settings.json}. */
    public static Path settings(Path configRoot) {
        return migrated(configRoot, SETTINGS, "vulkanmod_settings.json");
    }

    /** {@code config/vulkanmod/backend.properties}, formerly {@code config/vulkanmod_backend.properties}. */
    public static Path backend(Path configRoot) {
        return migrated(configRoot, BACKEND, "vulkanmod_backend.properties");
    }

    /** {@code config/vulkanmod/vulkan_init.marker}, formerly {@code config/vulkanmod_vulkan_init.marker}. */
    public static Path vulkanInitMarker(Path configRoot) {
        return migrated(configRoot, VULKAN_INIT_MARKER, "vulkanmod_vulkan_init.marker");
    }

    /** {@code config/vulkanmod/addons/}, formerly {@code config/vulkanmod-addons/}. */
    public static Path addons(Path configRoot) {
        return migrated(configRoot, ADDONS, "vulkanmod-addons");
    }

    /**
     * The path inside {@code config/vulkanmod/}. When only the old loose file (or folder) exists, it is moved there
     * first; if that move fails the old path is returned, so its contents are still used.
     */
    private static Path migrated(Path configRoot, String name, String legacyName) {
        Path target = directory(configRoot).resolve(name);
        Path legacy = configRoot.resolve(legacyName);
        if (Files.exists(target) || !Files.exists(legacy)) {
            return target;
        }
        try {
            Files.createDirectories(target.getParent());
            Files.move(legacy, target);
            LOGGER.info("Moved VulkanMod config {} to {}", legacy, target);
            return target;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Unable to move VulkanMod config {} to {}; still using the old location", legacy, target, e);
            return legacy;
        }
    }
}
