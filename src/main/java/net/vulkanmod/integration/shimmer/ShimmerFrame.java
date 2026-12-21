package net.vulkanmod.integration.shimmer;

/** Per-frame entry points for the Shimmer mixins (render thread, Shimmer present). */
public final class ShimmerFrame {
    private ShimmerFrame() {
    }

    /** Appends visible sections' lights after the {@code collected} already in Shimmer's buffer; returns how many. */
    private static long lastLog; // TEMP
    private static int lastAppended; // TEMP

    public static int appendVisible(int collected) {
        lastAppended = ShimmerLights.appendVisible(ShimmerLights.budget(collected));
        return lastAppended;
    }

    /** After Shimmer uploaded its GL buffers for this frame: copy them for {@code terrain_shimmer}. */
    public static void upload(int lightBuffer, int envBuffer) {
        ShimmerTerrain.upload(lightBuffer, envBuffer, ShimmerLights.useLightMap());
        long now = System.currentTimeMillis();
        if (now - lastLog > 3000) { // TEMP
            lastLog = now;
            net.vulkanmod.Initializer.LOGGER.info("VULKANMOD_SHIMMER_DEBUG budget={} visible={} withLights={} appended={} candidates={} collected={} env={}",
                    ShimmerLights.lastBudget, ShimmerLights.lastVisible, ShimmerLights.lastWithLights, lastAppended,
                    ShimmerLights.CANDIDATES.get(), ShimmerLights.COLLECTED.get(), ShimmerTerrain.lastEnv);
        }
    }
}
