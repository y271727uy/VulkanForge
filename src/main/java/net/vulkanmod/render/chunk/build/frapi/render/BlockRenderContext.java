package net.vulkanmod.render.chunk.build.frapi.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.integration.frapi.api.renderer.v1.mesh.ShadeMode;
import net.vulkanmod.integration.frapi.api.renderer.v1.render.BlockVertexConsumerProvider;
import net.vulkanmod.integration.frapi.api.util.TriState;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.vulkanmod.integration.minecraft.client.renderer.block.model.BlockStateModel;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl;
import net.vulkanmod.render.chunk.build.light.LightMode;
import net.vulkanmod.render.chunk.build.light.LightPipeline;
import net.vulkanmod.render.chunk.build.light.data.ArrayLightDataCache;
import net.vulkanmod.render.chunk.build.light.flat.FlatLightPipeline;
import net.vulkanmod.render.chunk.build.light.smooth.NewSmoothLightPipeline;
import net.vulkanmod.render.chunk.build.light.smooth.SmoothLightPipeline;

/**
 * Context for non-terrain block rendering.
 */
public class BlockRenderContext extends AbstractBlockRenderContext {
	public static final ThreadLocal<BlockRenderContext> POOL = ThreadLocal.withInitial(BlockRenderContext::new);

	private BlockVertexConsumerProvider vertexConsumers;
    private ChunkSectionLayer defaultRenderLayer;
    private BlockStateModel blockModel;
    private boolean nonEmissive;

	private final ArrayLightDataCache lightDataCache = new ArrayLightDataCache();

	public BlockRenderContext() {
		LightPipeline flatLightPipeline = new FlatLightPipeline(this.lightDataCache);

		LightPipeline smoothLightPipeline;
		if (Initializer.CONFIG.ambientOcclusion == LightMode.SUB_BLOCK) {
			smoothLightPipeline = new NewSmoothLightPipeline(lightDataCache);
		}
		else {
			smoothLightPipeline = new SmoothLightPipeline(lightDataCache);
		}

		this.setupLightPipelines(flatLightPipeline, smoothLightPipeline);

		random = RandomSource.create();
    }

    @SuppressWarnings("deprecation")
	public void render(BlockAndTintGetter blockView, BlockStateModel model, BlockState state, BlockPos pos, PoseStack matrixStack, BlockVertexConsumerProvider buffers, boolean cull, long seed, int overlay) {
		Vec3 offset = state.getOffset(blockView, pos);
		matrixStack.translate(offset.x, offset.y, offset.z);

		this.blockPos = pos;
		this.vertexConsumers = buffers;
        this.defaultRenderLayer = ChunkSectionLayer.fromRenderType(ItemBlockRenderTypes.getChunkRenderType(state));
		this.matrices = matrixStack.last();
		this.overlay = overlay;
		this.random.setSeed(seed);

		this.lightDataCache.reset(blockView, pos);

		this.prepareForWorld(blockView, cull);
        this.blockModel = model;
        this.nonEmissive = state.getLightEmission(blockView, pos) == 0;
        boolean modelAo = model.useAmbientOcclusion(state, this.defaultRenderLayer.renderType());
        this.prepareForBlock(state, pos, modelAo);
        this.defaultAO = this.useAO && this.nonEmissive && modelAo;

		model.emitQuads(getEmitter(), blockView, pos, state, random, this::isFaceCulled);

		this.vertexConsumers = null;
	}

	@Override
	protected VertexConsumer getVertexConsumer(ChunkSectionLayer layer) {
		return vertexConsumers.getBuffer(layer);
	}

	protected void endRenderQuad(MutableQuadViewImpl quad) {
        final TriState aoMode = quad.ambientOcclusion();
        final ChunkSectionLayer quadRenderLayer = quad.renderLayer();
        final ChunkSectionLayer renderLayer = quadRenderLayer == null ? defaultRenderLayer : quadRenderLayer;
        final boolean modelAo = aoMode == TriState.DEFAULT && this.nonEmissive
                && this.blockModel.useAmbientOcclusion(this.blockState, renderLayer.renderType());
        final boolean ao = this.useAO && (aoMode == TriState.TRUE || modelAo);
        final boolean emissive = quad.emissive();
        final boolean vanillaShade = quad.shadeMode() == ShadeMode.VANILLA;
		final VertexConsumer vertexConsumer = getVertexConsumer(renderLayer);

		LightPipeline lightPipeline = ao ? this.smoothLightPipeline : this.flatLightPipeline;

		tintQuad(quad);
		shadeQuad(quad, lightPipeline, emissive, vanillaShade);
		copyLightData(quad);
        bufferQuad(quad, vertexConsumer);
	}

	private void copyLightData(MutableQuadViewImpl quad) {
        for (int i = 0; i < 4; i++) {
			quad.lightmap(i, this.quadLightData.lm[i]);
		}
	}

}
