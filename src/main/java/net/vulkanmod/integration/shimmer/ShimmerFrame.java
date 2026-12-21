package net.vulkanmod.integration.shimmer;

/** Per-frame entry points for the Shimmer mixins (render thread, Shimmer present). */
public final class ShimmerFrame {
    private ShimmerFrame() {
    }

    /** Appends visible sections' lights after the {@code collected} already in Shimmer's buffer; returns how many. */
    public static int appendVisible(int collected) {
        return ShimmerLights.appendVisible(ShimmerLights.budget(collected));
    }

    /** In place of Shimmer's {@code renderBlockPost}: bloom of the marked terrain through {@code postChain}. */
    public static void renderBlockBloom(net.minecraft.client.renderer.PostChain postChain) {
        ShimmerBloom.render(postChain);
    }

    /** After Shimmer uploaded its GL buffers for this frame: copy them for {@code terrain_shimmer}. */
    public static void upload(int lightBuffer, int envBuffer) {
        ShimmerTerrain.upload(lightBuffer, envBuffer, ShimmerLights.useLightMap());
    }
}
