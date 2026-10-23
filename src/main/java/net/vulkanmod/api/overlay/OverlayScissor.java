package net.vulkanmod.api.overlay;

/** Rectangular framebuffer-space clip region for one or more batch draws. */
public record OverlayScissor(int x, int y, int width, int height) {
    public OverlayScissor {
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Overlay scissor dimensions cannot be negative");
        }
    }
}
