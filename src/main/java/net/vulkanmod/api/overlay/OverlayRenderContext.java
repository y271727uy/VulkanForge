package net.vulkanmod.api.overlay;

/** Immutable per-dispatch GUI state; it contains no renderer-owned handles. */
public record OverlayRenderContext(
        int framebufferWidth,
        int framebufferHeight,
        int screenWidth,
        int screenHeight,
        float guiScale,
        float partialTick,
        long frameIndex,
        int mouseX,
        int mouseY) {
    public OverlayRenderContext {
        if (framebufferWidth <= 0 || framebufferHeight <= 0 || screenWidth <= 0 || screenHeight <= 0) {
            throw new IllegalArgumentException("Overlay render dimensions must be positive");
        }
        if (!(guiScale > 0.0f) || !Float.isFinite(guiScale)
                || !Float.isFinite(partialTick)) {
            throw new IllegalArgumentException("Overlay GUI scale and partial tick must be finite");
        }
    }
}
