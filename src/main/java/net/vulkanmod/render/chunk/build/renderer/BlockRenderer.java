package net.vulkanmod.render.chunk.build.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.vulkanmod.integration.fabricrenderer.FabricRendererCompat;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.impl.client.indigo.renderer.helper.ColorHelper;
import net.vulkanmod.render.model.quad.MutableModelQuad;
import net.vulkanmod.render.chunk.build.light.LightPipeline;
import net.vulkanmod.render.chunk.build.thread.BuilderResources;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.model.quad.QuadUtils;
import net.vulkanmod.render.model.quad.ModelQuadView;
import net.vulkanmod.render.vertex.TerrainBufferBuilder;
import net.vulkanmod.render.vertex.TerrainBuilder;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.util.ColorUtil;
import net.vulkanmod.dev.IceWaterProbe;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Vector3f;

@SuppressWarnings("deprecation")
public class BlockRenderer extends AbstractBlockRenderContext {
    private final SingleThreadedRandomSource random = new SingleThreadedRandomSource(42L);
    private Vector3f pos;

    private BuilderResources resources;
    private final ForgeQuadView forgeQuad = new ForgeQuadView();
    private final java.util.function.Predicate<Direction> faceCull = this::isFaceCulled;
    private final java.util.function.Consumer<MutableModelQuad> emittedQuad = this::endRenderQuad;
    private static final Direction[] DIRECTIONS = Direction.values();
    private BakedModel blockModel;
    private boolean nonEmissive;
    final boolean backFaceCulling = net.vulkanmod.config.SharedRenderSettings.backFaceCulling();

    public void setResources(BuilderResources resources) {
        this.resources = resources;
    }

    public BlockRenderer(LightPipeline flatLightPipeline, LightPipeline smoothLightPipeline) {
        super();
        this.setupLightPipelines(flatLightPipeline, smoothLightPipeline);
    }

    /** {@link net.vulkanmod.render.chunk.build.SectionBloom#LIGHT_FLAG} for the current block's vertices, or 0. */
    private int bloomLight;

    public void setBloom(boolean bloom) {
        this.bloomLight = bloom ? net.vulkanmod.render.chunk.build.SectionBloom.LIGHT_FLAG : 0;
    }

    public void renderBlock(BlockState blockState, BlockPos blockPos, Vector3f pos) {
        this.pos = pos;
        this.blockPos = blockPos;
        this.blockState = blockState;
        long seed = blockState.getSeed(blockPos);
        this.random.setSeed(seed);

        BlockAndTintGetter renderRegion = this.renderRegion;
        Vec3 offset = blockState.getOffset(renderRegion, blockPos);
        pos.add((float) offset.x, (float) offset.y, (float) offset.z);

        BakedModel bakedModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(blockState);
        ModelData initial = resources.getRegion().getModelData(blockPos);
        ModelData resolved = bakedModel.getModelData(renderRegion, blockPos, blockState, initial);
        this.nonEmissive = blockState.getLightEmission(renderRegion, blockPos) == 0;
        // Each path queries AO on the actual Forge layer before terrain remapping.
        this.prepareForBlock(blockState, blockPos);
        this.blockModel = bakedModel;
        try {
            if (!FabricRendererCompat.emitBlock(bakedModel, renderRegion, blockState, blockPos, this.random,
                    seed, resolved, faceCull, emittedQuad)) {
                renderForgeModel(bakedModel, blockState, resolved, seed);
            }
        } finally {
            this.blockModel = null;
            forgeQuad.release();
        }
    }

    @Override
    protected void endRenderQuad(MutableModelQuad quad) {
        final ChunkSectionLayer renderLayer = effectiveRenderLayer(quad.renderLayer());
        final boolean ao = useAmbientOcclusion(quad, blockModel, renderLayer.renderType(), nonEmissive);
        final boolean emissive = quad.emissive();

        TerrainRenderType quadRenderType = TerrainRenderType.getRemapped(TerrainRenderType.get(renderLayer));
        TerrainBuilder terrainBuilder = this.resources.builderPack.builder(quadRenderType);
        terrainBuilder.setBlockAttributes(this.blockState, this.blockPos);

        LightPipeline lightPipeline = ao ? this.smoothLightPipeline : this.flatLightPipeline;

        tintQuad(quad);
        shadeQuad(quad, lightPipeline, emissive);
        bufferQuad(terrainBuilder, quadRenderType, quad, -1);
    }

    private void bufferQuad(TerrainBuilder terrainBuilder, TerrainRenderType renderType, ModelQuadView quad, int tint) {
        terrainBuilder.verifyBlockAttributes(this.blockState, this.blockPos);
        // Preserve Forge winding and vertex order. Only FRAPI quads use directional buckets.
        boolean forge = quad == forgeQuad;
        QuadFacing quadFacing = forge || renderType == TerrainRenderType.TRANSLUCENT || !this.backFaceCulling
                ? QuadFacing.UNDEFINED : quad.getQuadFacing();

        TerrainBufferBuilder bufferBuilder = terrainBuilder.getBufferBuilder(quadFacing.ordinal());

        int packedNormal = quad.getNormal();

        float[] brightnessArr = quadLightData.br;
        int[] lights = quadLightData.lm;

        int idx = forge ? 0 : QuadUtils.getIterationStartIdx(brightnessArr, lights);

        bufferBuilder.ensureCapacity();

        for (byte i = 0; i < 4; ++i) {
            final float x = pos.x() + quad.getX(idx);
            final float y = pos.y() + quad.getY(idx);
            final float z = pos.z() + quad.getZ(idx);

            int quadColor = quad.getColor(idx);
            int light = lights[idx];
            if (forge) {
                // BakedQuad is shared: combine tint, brightness and baked light only on output.
                quadColor = ColorHelper.multiplyRGB(ColorHelper.multiplyColor(tint, quadColor), brightnessArr[idx]);
                light = ColorHelper.maxBrightness(forgeQuad.lightmap(idx), light);
            }
            light |= this.bloomLight;
            int color = IceWaterProbe.debugChunkParity(this.blockPos)
                    && this.blockState.is(Blocks.ICE)
                    ? ColorUtil.ARGB.toRGBA(IceWaterProbe.diagnosticChunkColor(this.blockPos))
                    : ColorUtil.ARGB.toRGBA(quadColor);
            bufferBuilder.vertex(x, y, z, color, quad.getU(idx), quad.getV(idx), light, packedNormal);

            idx = (idx + 1) & 0b11;
        }

    }

    private void renderForgeModel(BakedModel model, BlockState state, ModelData data, long seed) {
        random.setSeed(seed);
        for (RenderType layer : model.getRenderTypes(state, random, data)) {
            TerrainRenderType type = TerrainRenderType.get(layer);
            if (type == null) continue;
            boolean ao = useAO && nonEmissive && model.useAmbientOcclusion(state, layer);
            type = TerrainRenderType.getRemapped(type);
            TerrainBuilder builder = resources.builderPack.builder(type);
            builder.setBlockAttributes(state, blockPos);
            for (int side = 0; side <= DIRECTIONS.length; side++) {
                Direction face = side == DIRECTIONS.length ? null : DIRECTIONS[side];
                if (face != null && isFaceCulled(face)) continue;
                random.setSeed(seed);
                var quads = model.getQuads(state, face, random, data, layer);
                for (int i = 0; i < quads.size(); i++) {
                    BakedQuad baked = quads.get(i);
                    forgeQuad.bind(baked);
                    LightPipeline pipeline = ao && baked.hasAmbientOcclusion() ? smoothLightPipeline : flatLightPipeline;
                    // The query face is a culling hint, not necessarily the geometry's light face.
                    pipeline.calculate(forgeQuad, blockPos, quadLightData, null, forgeQuad.lightFace(), baked.isShade());
                    int tint = forgeQuad.isTinted() ? getBlockColor(renderRegion, forgeQuad.getColorIndex()) : -1;
                    bufferQuad(builder, type, forgeQuad, tint);
                }
            }
        }
    }
}
