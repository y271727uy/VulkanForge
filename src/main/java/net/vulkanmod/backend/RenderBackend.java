package net.vulkanmod.backend;

import java.util.Locale;

/**
 * Rendering backend chosen at startup. Switching takes effect on the next launch only (cold switch).
 */
public enum RenderBackend {
    VULKAN("vulkan"),
    OPENGL("opengl");

    private final String id;

    RenderBackend(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    public String translationKey() {
        return "vulkanmod.backend." + this.id;
    }

    /** Parses a config value; returns {@code null} for blank or unknown values. */
    public static RenderBackend parse(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "vulkan", "vk" -> VULKAN;
            case "opengl", "gl" -> OPENGL;
            default -> null;
        };
    }
}
