package net.vulkanmod.backend;

import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Cold backend switch.
 * <p>
 * The backend is resolved once per launch, before any mixin is applied, from (highest priority first):
 * the {@code -Dvulkanmod.backend=vulkan|opengl} JVM property, {@code config/vulkanmod_backend.properties},
 * then the default {@link RenderBackend#VULKAN}. Changing the selection only writes the file; the running
 * session keeps its backend until the game is restarted.
 * <p>
 * This class must stay free of Minecraft client and Vulkan dependencies: the mixin plugin loads it
 * before the game classes are transformed.
 */
public final class BackendSelection {
    public static final String FILE_NAME = "vulkanmod_backend.properties";
    public static final String SYSTEM_PROPERTY = "vulkanmod.backend";
    private static final String KEY = "backend";
    private static final RenderBackend DEFAULT = RenderBackend.VULKAN;
    private static final Logger LOGGER = LogManager.getLogger("VulkanMod");

    private static RenderBackend active;
    private static RenderBackend next;

    private BackendSelection() {
    }

    /** Backend used by this session. Fixed after the first call. */
    public static synchronized RenderBackend active() {
        if (active == null) {
            resolve();
        }
        return active;
    }

    public static boolean isVulkan() {
        return active() == RenderBackend.VULKAN;
    }

    public static boolean isOpenGl() {
        return active() == RenderBackend.OPENGL;
    }

    /** Backend the next launch will use. */
    public static synchronized RenderBackend next() {
        if (active == null) {
            resolve();
        }
        return next;
    }

    public static synchronized boolean restartRequired() {
        return next() != active();
    }

    /** Persists the backend for the next launch. Does not affect the running session. */
    public static synchronized void setNext(RenderBackend backend) {
        if (backend == null || backend == next()) {
            return;
        }
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                writer.write("# VulkanMod rendering backend: vulkan or opengl. Takes effect after a restart.\n");
                writer.write("# opengl disables every VulkanMod renderer hook and runs the vanilla OpenGL renderer.\n");
                writer.write(KEY + "=" + backend.id() + "\n");
            }
            next = backend;
            LOGGER.info("Rendering backend for next launch set to {} (current session: {})", backend.id(), active.id());
        } catch (IOException e) {
            LOGGER.error("Failed to write {}", file, e);
        }
    }

    private static void resolve() {
        RenderBackend fromFile = readFile();
        next = fromFile != null ? fromFile : DEFAULT;

        String property = System.getProperty(SYSTEM_PROPERTY);
        RenderBackend fromProperty = RenderBackend.parse(property);
        if (property != null && fromProperty == null) {
            LOGGER.warn("Ignoring invalid -D{}={}; expected vulkan or opengl", SYSTEM_PROPERTY, property);
        }

        if (fromProperty != null) {
            active = fromProperty;
            LOGGER.info("Rendering backend: {} (from -D{})", active.id(), SYSTEM_PROPERTY);
        } else {
            active = next;
            LOGGER.info("Rendering backend: {} (from {})", active.id(), fromFile != null ? FILE_NAME : "default");
        }
    }

    private static RenderBackend readFile() {
        Path file = file();
        if (!Files.isRegularFile(file)) {
            return null;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Failed to read {}; using default backend", file, e);
            return null;
        }
        String value = properties.getProperty(KEY);
        RenderBackend backend = RenderBackend.parse(value);
        if (backend == null && value != null) {
            LOGGER.warn("Ignoring invalid {}={} in {}; expected vulkan or opengl", KEY, value, file);
        }
        return backend;
    }

    private static Path file() {
        Path configDir;
        try {
            configDir = FMLPaths.CONFIGDIR.get();
        } catch (Throwable t) {
            configDir = Path.of("config");
        }
        return configDir.resolve(FILE_NAME);
    }
}
