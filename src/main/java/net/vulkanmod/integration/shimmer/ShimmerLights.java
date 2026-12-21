package net.vulkanmod.integration.shimmer;

import com.lowdragmc.shimmer.client.light.ColorPointLight;
import com.lowdragmc.shimmer.client.light.LightManager;
import com.lowdragmc.shimmer.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.build.SectionPointLights;
import net.vulkanmod.render.chunk.util.ResettableQueue;

import java.nio.FloatBuffer;

/** The calls into Shimmer; loaded only when it is present. */
final class ShimmerLights {
    private static volatile boolean collectFailed;
    // TEMP diagnostics
    static final java.util.concurrent.atomic.AtomicInteger CANDIDATES = new java.util.concurrent.atomic.AtomicInteger();
    static final java.util.concurrent.atomic.AtomicInteger COLLECTED = new java.util.concurrent.atomic.AtomicInteger();
    static int lastVisible, lastWithLights, lastBudget = Integer.MIN_VALUE;

    private ShimmerLights() {
    }

    /** {@link SectionPointLights.Collector}: what Shimmer's RebuildTaskMixin does per block in vanilla's rebuild. */
    static void collect(BlockAndTintGetter region, BlockPos pos, BlockState state, FluidState fluid,
                        SectionPointLights.Sink sink) {
        LightManager manager = LightManager.INSTANCE;
        if (!manager.isBlockHasLight(state.getBlock(), fluid)) return;
        CANDIDATES.incrementAndGet();
        ColorPointLight light;
        try {
            light = manager.getBlockStateLight(region, pos, state, fluid);
        } catch (RuntimeException e) {
            if (!collectFailed) {
                collectFailed = true;
                Initializer.LOGGER.warn("VULKANMOD_SHIMMER block light lookup failed at {} for {}", pos, state, e);
            }
            return;
        }
        if (light != null) COLLECTED.incrementAndGet();
        if (light != null) sink.add(light.r, light.g, light.b, light.a, light.x, light.y, light.z, light.radius);
    }

    /**
     * Appends the lights of this frame's visible sections, nearest first, to Shimmer's light buffer, as its
     * LevelRendererMixin does from vanilla's (here empty) frustum list. Returns the number appended.
     */
    static int appendVisible(int budget) {
        WorldRenderer renderer = WorldRenderer.getInstance();
        ResettableQueue<RenderSection> sections = renderer == null ? null : renderer.getVisibleSections();
        lastBudget = sections == null ? -99999 : budget;
        if (sections == null || budget <= 0) return 0;
        FloatBuffer buffer = LightManager.INSTANCE.getBuffer();
        int added = 0;
        lastVisible = sections.size();
        lastWithLights = 0;
        for (int i = 0, n = sections.size(); i < n; i++) {
            if (sections.get(i).getCompiledSection().getPointLights().length > 0) lastWithLights++;
        }
        for (int i = 0, n = sections.size(); i < n && added < budget; i++) {
            float[] lights = sections.get(i).getCompiledSection().getPointLights();
            int count = Math.min(lights.length / SectionPointLights.FLOATS_PER_LIGHT, budget - added);
            if (count == 0) continue;
            buffer.put(lights, 0, count * SectionPointLights.FLOATS_PER_LIGHT);
            added += count;
        }
        return added;
    }

    static int budget(int alreadyCollected) {
        return LightManager.INSTANCE.leftBlockLightCount() - alreadyCollected;
    }

    static boolean useLightMap() {
        return Services.PLATFORM.useLightMap();
    }
}
