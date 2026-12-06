package net.vulkanmod.config;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.embeddium.EmbeddiumCompat;

/**
 * Renderer settings VulkanMod shares with Embeddium. With Embeddium installed its settings file is the one source
 * of truth, edited on its settings screen under either backend; without it they live in VulkanMod's config. The
 * renderer reads these through here rather than from {@link Config} directly.
 */
public final class SharedRenderSettings {
    /** VulkanMod's render queue range; Embeddium's CPU render-ahead limit (0-9) is clamped into it. */
    public static final int MIN_FRAME_QUEUE = 2;
    public static final int MAX_FRAME_QUEUE = 5;

    private SharedRenderSettings() {
    }

    private static Config config() {
        return Initializer.CONFIG != null ? Initializer.CONFIG : new Config();
    }

    /**
     * Embeddium's file holds the values only once VulkanMod's have been imported into it (at client setup, after
     * the renderer started). Until then VulkanMod's own values apply: they are what the import writes, so nothing
     * changes mid-session, such as the number of frames in flight.
     */
    private static boolean fromEmbeddium() {
        return EmbeddiumCompat.isLoaded() && config().embeddiumSettingsImported;
    }

    /** Chunk builder threads; 0 picks a count automatically. */
    public static int builderThreads() {
        return fromEmbeddium() ? EmbeddiumCompat.sharedBuilderThreads(config().builderThreads)
                : config().builderThreads;
    }

    public static boolean backFaceCulling() {
        return fromEmbeddium() ? EmbeddiumCompat.sharedBackFaceCulling(config().backFaceCulling)
                : config().backFaceCulling;
    }

    public static boolean entityCulling() {
        return fromEmbeddium() ? EmbeddiumCompat.sharedEntityCulling(config().entityCulling)
                : config().entityCulling;
    }

    /** Frames in flight. */
    public static int frameQueueSize() {
        int value = fromEmbeddium() ? EmbeddiumCompat.sharedFrameQueue(config().frameQueueSize)
                : config().frameQueueSize;
        return Math.max(MIN_FRAME_QUEUE, Math.min(MAX_FRAME_QUEUE, value));
    }
}
