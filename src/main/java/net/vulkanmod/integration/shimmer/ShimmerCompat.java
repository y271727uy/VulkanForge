package net.vulkanmod.integration.shimmer;

import net.minecraftforge.fml.ModList;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.build.SectionBloom;
import net.vulkanmod.render.chunk.build.SectionPointLights;

/**
 * Shimmer colored lights under the Vulkan backend. Shimmer feeds its lights to the vanilla terrain shaders through
 * GLSL it splices into them and a block-light list vanilla's chunk rebuild collects; VulkanMod draws terrain with its
 * own shaders and chunk builder, so neither reaches the screen. This integration:
 * <ol>
 *     <li>collects Shimmer's block lights in VulkanMod's chunk builder ({@link ShimmerLights#collect});</li>
 *     <li>hands the visible sections' lights to Shimmer's per-frame upload, in place of vanilla's frustum list
 *     ({@code ShimmerLightManagerMixin});</li>
 *     <li>draws terrain with {@code terrain_shimmer}, which applies Shimmer's lighting from a copy of its "Env" and
 *     "Lights" blocks ({@link ShimmerTerrain});</li>
 *     <li>marks Shimmer's bloom blocks and fluids in the chunk mesh and runs its block bloom on a redraw of them
 *     ({@link ShimmerBloom}).</li>
 * </ol>
 * This class references no Shimmer type, so it is safe to load without the mod.
 */
public final class ShimmerCompat {
    public static final String MOD_ID = "shimmer";

    private static volatile boolean active;

    private ShimmerCompat() {
    }

    /** Client setup, Vulkan backend only. */
    public static void init() {
        if (!ModList.get().isLoaded(MOD_ID)) return;
        active = true;
        SectionPointLights.install(ShimmerLights::collect);
        SectionBloom.install(ShimmerBloom.MARKER);
        Initializer.LOGGER.info("VULKANMOD_SHIMMER colored terrain lights and block bloom enabled");
    }

    public static boolean active() {
        return active;
    }
}
