package net.vulkanmod.api.render;

/** Read-only framebuffer dimensions for the current frame. */
public record WindowSize(int width, int height) {
    public WindowSize {
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Window dimensions cannot be negative");
        }
    }
}
