package net.vulkanmod.api.overlay;

/** Synchronous layer callback executed on the Minecraft render thread. */
@FunctionalInterface
public interface OverlayLayer {
    void render(OverlayRenderContext context, OverlayDrawList drawList);
}
