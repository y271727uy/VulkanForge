package net.vulkanmod.integration.shimmer;

import com.lowdragmc.shimmer.client.postprocessing.PostProcessing;
import com.lowdragmc.shimmer.client.rendertarget.CopyDepthColorTarget;
import com.lowdragmc.shimmer.platform.Services;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.WorldRenderer;
import net.vulkanmod.render.chunk.build.SectionBloom;
import net.vulkanmod.render.chunk.util.ResettableQueue;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;

import java.util.function.Function;

/**
 * Shimmer's block bloom on Vulkan. Under GL, Shimmer marks bloom vertices in UV2, splices a second color output into
 * the opaque terrain shaders and runs its bloom PostChain on that attachment. Here the chunk builder marks the same
 * blocks and fluids ({@link SectionBloom}), and in place of {@code PostProcessing.renderBlockPost} the opaque layers are
 * drawn again into Shimmer's post target over a copy of the main depth, with a pipeline that keeps only the marked
 * geometry; Shimmer's own {@code renderPost} then blurs it onto the main target, as it does for particle bloom (its
 * final {@code fastBlit} reaches the swapchain through {@code ShimmerFastBlitMixin}).
 */
final class ShimmerBloom {
    private static final TerrainRenderType[] LAYERS = {
            TerrainRenderType.SOLID, TerrainRenderType.CUTOUT_MIPPED, TerrainRenderType.CUTOUT
    };

    private static boolean failed;

    private ShimmerBloom() {
    }

    /** {@link SectionBloom.Marker} from Shimmer's bloom config: the checks of {@code PostProcessing.setupBloom}. */
    static final SectionBloom.Marker MARKER = new SectionBloom.Marker() {
        @Override
        public boolean block(BlockState state) {
            return PostProcessing.BLOOM_BLOCK.contains(state);
        }

        @Override
        public boolean fluid(FluidState state) {
            Fluid fluid = state.getType();
            return PostProcessing.BLOOM_FLUID.contains(fluid)
                    || fluid instanceof FlowingFluid flowing && PostProcessing.BLOOM_FLUID.contains(flowing.getSource());
        }
    };

    /** At Shimmer's {@code renderBlockPost} call: after the opaque terrain, in {@code LevelRenderer.renderLevel}. */
    static void render(PostChain postChain) {
        if (failed || postChain == null) return;
        PostProcessing post = PostProcessing.getBlockBloom();
        if (!Services.PLATFORM.useBlockBloom() || !post.allowPost()) return;

        WorldRenderer worldRenderer = WorldRenderer.getInstance();
        WorldRenderer.TerrainPass pass = worldRenderer == null ? null : worldRenderer.getLastSolidPass();
        if (pass == null || !anyVisibleBloom(worldRenderer)) return;
        GraphicsPipeline pipeline = ShimmerTerrain.bloomPipeline();
        if (pipeline == null) return;

        try {
            RenderTarget mainTarget = Minecraft.getInstance().getMainRenderTarget();
            CopyDepthColorTarget target = post.getPostTarget(false);
            target.copyDepthFrom(mainTarget);
            target.bindWrite(true);
            Function<TerrainRenderType, GraphicsPipeline> shader = renderType -> pipeline;
            for (TerrainRenderType layer : LAYERS) {
                worldRenderer.renderSectionLayer(layer, pass.camX(), pass.camY(), pass.camZ(),
                        pass.modelView(), pass.projection(), shader, false);
            }

            // Shimmer's filter pass stays off here (PostProcessing.enableBloomFilter is false outside its own
            // renderBlockPost): it is an occlusion test for the MRT output, and the redraw above is already
            // depth-tested against the main depth.
            post.renderPost(postChain, target, mainTarget);
            target.clear(Minecraft.ON_OSX);
            mainTarget.bindWrite(false);
        } catch (RuntimeException e) {
            failed = true;
            Initializer.LOGGER.error("VULKANMOD_SHIMMER block bloom failed; it stays off for this session", e);
        }
    }

    private static boolean anyVisibleBloom(WorldRenderer worldRenderer) {
        ResettableQueue<RenderSection> sections = worldRenderer.getVisibleSections();
        if (sections == null) return false;
        for (int i = 0, n = sections.size(); i < n; i++) {
            if (sections.get(i).getCompiledSection().hasBloom()) return true;
        }
        return false;
    }
}
