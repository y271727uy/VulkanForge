package net.vulkanmod.api.render;

import java.util.Objects;

/**
 * Describes a renderer-owned target without exposing native resources.
 * Unknown format values are informational and do not imply a bindable image.
 */
public record RenderTargetInfo(int width, int height, String format, int sampleCount) {
    public RenderTargetInfo {
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Render-target dimensions cannot be negative");
        }
        if (sampleCount < 1) {
            throw new IllegalArgumentException("Render-target sample count must be positive");
        }
        format = Objects.requireNonNull(format, "format cannot be null").trim();
        if (format.isEmpty()) {
            throw new IllegalArgumentException("format cannot be blank");
        }
    }
}
