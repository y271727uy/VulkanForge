package net.vulkanmod.render.chunk.build.renderer;

import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import it.unimi.dsi.fastutil.objects.Object2ByteLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColor;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.vulkanmod.interfaces.color.BlockColorsExtended;
import net.vulkanmod.render.chunk.build.color.BlockColorRegistry;
import net.vulkanmod.render.chunk.build.light.LightPipeline;
import net.vulkanmod.render.chunk.build.light.data.QuadLightData;
import org.jetbrains.annotations.Nullable;
import net.fabricmc.fabric.impl.client.indigo.renderer.helper.ColorHelper;
import net.vulkanmod.render.model.quad.MutableModelQuad;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;


@SuppressWarnings("deprecation")
public abstract class AbstractBlockRenderContext extends AbstractRenderContext {
	protected final BlockColorRegistry blockColorRegistry;

	protected BlockState blockState;
	protected BlockPos blockPos;
	protected BlockPos.MutableBlockPos tempPos = new BlockPos.MutableBlockPos();
	protected ChunkSectionLayer defaultLayer;

	protected BlockAndTintGetter renderRegion;

	private Object2ByteLinkedOpenHashMap<ShapePairKey> occlusionCache;

	protected final QuadLightData quadLightData = new QuadLightData();
	protected LightPipeline smoothLightPipeline;
	protected LightPipeline flatLightPipeline;

	protected boolean useAO;

	protected boolean enableCulling = true;
	protected int cullCompletionFlags;
	protected int cullResultFlags;

	protected AbstractBlockRenderContext() {
		BlockColors blockColors = Minecraft.getInstance().getBlockColors();
		this.blockColorRegistry = BlockColorsExtended.from(blockColors).getColorResolverMap();
	}

	protected void setupLightPipelines(LightPipeline flatLightPipeline, LightPipeline smoothLightPipeline) {
		this.flatLightPipeline = flatLightPipeline;
		this.smoothLightPipeline = smoothLightPipeline;
	}

	public void prepareForWorld(BlockAndTintGetter blockView, boolean enableCulling) {
		this.renderRegion = blockView;
		this.enableCulling = enableCulling;
	}

	public void prepareForBlock(BlockState blockState, BlockPos blockPos) {
		this.blockPos = blockPos;
		this.blockState = blockState;
		this.defaultLayer = ChunkSectionLayer.fromRenderType(ItemBlockRenderTypes.getChunkRenderType(blockState));

		this.useAO = Minecraft.useAmbientOcclusion();

		this.cullCompletionFlags = 0;
		this.cullResultFlags = 0;
	}

	public boolean isFaceCulled(@Nullable Direction face) {
		return !this.shouldRenderFace(face);
	}

	public boolean shouldRenderFace(Direction face) {
		if (face == null || !enableCulling) {
			return true;
		}

		final int mask = 1 << face.get3DDataValue();

		if ((cullCompletionFlags & mask) == 0) {
			cullCompletionFlags |= mask;

			if (this.faceNotOccluded(blockState, face)) {
				cullResultFlags |= mask;
				return true;
			} else {
				return false;
			}
		} else {
			return (cullResultFlags & mask) != 0;
		}
	}

	public boolean faceNotOccluded(BlockState blockState, Direction face) {
		BlockGetter blockGetter = this.renderRegion;

		BlockPos adjPos = tempPos.setWithOffset(blockPos, face);
		BlockState adjBlockState = blockGetter.getBlockState(adjPos);

		if (blockState.skipRendering(adjBlockState, face)) {
			return false;
		}

		if (adjBlockState.canOcclude()) {
			VoxelShape shape = blockState.getFaceOcclusionShape(blockGetter, blockPos, face);

			if (shape.isEmpty())
				return true;

			VoxelShape adjShape = adjBlockState.getFaceOcclusionShape(blockGetter, adjPos, face.getOpposite());

			if (adjShape.isEmpty())
				return true;

			if (shape == Shapes.block() && adjShape == Shapes.block()) {
				return false;
			}

			if (occlusionCache == null) {
				occlusionCache = new Object2ByteLinkedOpenHashMap<>(2048, 0.25F);
				occlusionCache.defaultReturnValue((byte) 127);
			}
			ShapePairKey blockStatePairKey = new ShapePairKey(shape, adjShape);

			byte b = occlusionCache.getAndMoveToFirst(blockStatePairKey);
			if (b != 127) {
				return b != 0;
			} else {
				boolean bl = Shapes.joinIsNotEmpty(shape, adjShape, BooleanOp.ONLY_FIRST);

				if (occlusionCache.size() == 2048) {
					occlusionCache.removeLastByte();
				}

				occlusionCache.putAndMoveToFirst(blockStatePairKey, (byte) (bl ? 1 : 0));
				return bl;
			}
		}

		return true;
	}

	@Override
	protected void bufferQuad(MutableModelQuad quad) {
		if (isFaceCulled(quad.cullFace())) {
			return;
		}

		endRenderQuad(quad);
	}

	protected final boolean useAmbientOcclusion(MutableModelQuad quad, BakedModel model, RenderType layer, boolean nonEmissive) {
		TriState mode = quad.ambientOcclusion();
		return useAO && (mode == TriState.TRUE || (mode == TriState.DEFAULT && nonEmissive
				&& model.useAmbientOcclusion(blockState, layer)));
	}

	protected abstract void endRenderQuad(MutableModelQuad quad);

	/** handles block color, common to all renders. */
	protected void tintQuad(MutableModelQuad quad) {
		int tintIndex = quad.getColorIndex();

		if (tintIndex != -1) {
			final int blockColor = getBlockColor(this.renderRegion, tintIndex);

			for (int i = 0; i < 4; i++) {
				quad.color(i, ColorHelper.multiplyColor(blockColor, quad.getColor(i)));
			}
		}
	}

	protected final int getBlockColor(BlockAndTintGetter region, int colorIndex) {
		BlockColor blockColor = this.blockColorRegistry.getBlockColor(this.blockState.getBlock());

		int color = blockColor != null ? blockColor.getColor(blockState, region, blockPos, colorIndex) : -1;
		return 0xFF000000 | color;
	}

	protected void shadeQuad(MutableModelQuad quad, LightPipeline lightPipeline, boolean emissive) {
		QuadLightData data = this.quadLightData;

		lightPipeline.calculate(quad, this.blockPos, data, quad.cullFace(), quad.lightFace(), quad.diffuseShade());
		for (int i = 0; i < 4; i++) {
			quad.color(i, ColorHelper.multiplyRGB(quad.getColor(i), data.br[i]));
			data.lm[i] = emissive ? LightTexture.FULL_BRIGHT : ColorHelper.maxBrightness(quad.lightmap(i), data.lm[i]);
		}
	}

	public ChunkSectionLayer effectiveRenderLayer(@Nullable ChunkSectionLayer quadRenderLayer) {
		return quadRenderLayer == null ? defaultLayer : quadRenderLayer;
	}

	// NOTE: candidate for extraction into an auxiliary class
	record ShapePairKey(VoxelShape first, VoxelShape second) {
		public boolean equals(Object object) {
			if (object instanceof ShapePairKey shapePairKey && this.first == shapePairKey.first && this.second == shapePairKey.second) {
				return true;
			}

			return false;
		}

		public int hashCode() {
			return System.identityHashCode(this.first) * 31 + System.identityHashCode(this.second);
		}
	}

}
