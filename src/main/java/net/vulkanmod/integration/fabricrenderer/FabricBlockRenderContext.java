package net.vulkanmod.integration.fabricrenderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import net.vulkanmod.Initializer;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.fabricmc.fabric.impl.client.indigo.renderer.helper.ColorHelper;
import net.vulkanmod.render.model.quad.MutableModelQuad;
import net.vulkanmod.render.chunk.build.renderer.AbstractBlockRenderContext;
import net.vulkanmod.render.chunk.build.light.LightMode;
import net.vulkanmod.render.chunk.build.light.data.ArrayLightDataCache;
import net.vulkanmod.render.chunk.build.light.flat.FlatLightPipeline;
import net.vulkanmod.render.chunk.build.light.smooth.NewSmoothLightPipeline;
import net.vulkanmod.render.chunk.build.light.smooth.SmoothLightPipeline;

import java.util.ArrayDeque;
import java.util.function.Function;

/** Only idle contexts are pooled, so recursive model renders always get separate state. */
final class FabricBlockRenderContext extends AbstractBlockRenderContext {
    private static final ThreadLocal<ArrayDeque<FabricBlockRenderContext>> POOL = ThreadLocal.withInitial(ArrayDeque::new);
    private final RandomSource simpleRandom = RandomSource.create(42L);
    private ArrayLightDataCache lightCache;
    private boolean subBlock;

    static FabricBlockRenderContext acquire() {
        FabricBlockRenderContext context = POOL.get().pollFirst();
        return context != null ? context : new FabricBlockRenderContext();
    }

    private Function<RenderType, VertexConsumer> buffers;
    private RenderType forcedRenderType;
    private BakedModel model;
    private boolean simple;
    private boolean nonEmissive;
    private float red;
    private float green;
    private float blue;
    private int light;

    public void renderSimple(BakedModel model, PoseStack.Pose pose, Function<RenderType, VertexConsumer> buffers,
                             BlockAndTintGetter world, BlockState state, BlockPos pos, ModelData modelData,
                             RenderType renderType, float red, float green, float blue, int light, int overlay) {
        try {
            this.simple = true;
            this.model = model;
            this.buffers = buffers;
            this.forcedRenderType = renderType;
            this.matrices = pose;
            this.overlay = overlay;
            this.red = Mth.clamp(red, 0, 1);
            this.green = Mth.clamp(green, 0, 1);
            this.blue = Mth.clamp(blue, 0, 1);
            this.light = light;
            prepareForWorld(world, false);
            prepareForBlock(state, pos);
            FabricModelContext.emitBlock(model, world, state, pos, simpleRandom, 42L,
                    modelData, renderType, this::isFaceCulled, this::bufferQuad);
        } finally {
            release();
        }
    }

    public void renderBlock(BakedModel model, BlockAndTintGetter world, BlockState state, BlockPos pos,
                            PoseStack poses, Function<RenderType, VertexConsumer> buffers, boolean cull,
                            RandomSource random, long seed, int overlay, ModelData modelData, RenderType renderType) {
        poses.pushPose();
        try {
            this.model = model;
            this.buffers = buffers;
            this.forcedRenderType = renderType;
            this.overlay = overlay;
            Vec3 offset = state.getOffset(world, pos);
            poses.translate(offset.x, offset.y, offset.z);
            this.matrices = poses.last();
            boolean useSubBlock = Initializer.CONFIG.ambientOcclusion == LightMode.SUB_BLOCK;
            if (lightCache == null || subBlock != useSubBlock) {
                subBlock = useSubBlock;
                lightCache = new ArrayLightDataCache();
                setupLightPipelines(new FlatLightPipeline(lightCache),
                        subBlock ? new NewSmoothLightPipeline(lightCache) : new SmoothLightPipeline(lightCache));
            }
            smoothLightPipeline.invalidate();
            lightCache.reset(world, pos);
            prepareForWorld(world, cull);
            prepareForBlock(state, pos);
            this.nonEmissive = state.getLightEmission(world, pos) == 0;
            ModelData resolvedData = model.getModelData(world, pos, state, modelData);
            FabricModelContext.emitBlock(model, world, state, pos, random, seed,
                    resolvedData, renderType, this::isFaceCulled, this::bufferQuad);
        } finally {
            poses.popPose();
            release();
        }
    }

    private VertexConsumer getVertexConsumer(ChunkSectionLayer layer) {
        return buffers.apply(forcedRenderType != null ? forcedRenderType : layer.renderType());
    }

    @Override
    protected void endRenderQuad(MutableModelQuad quad) {
        ChunkSectionLayer layer = effectiveRenderLayer(quad.renderLayer());
        if (simple) {
            for (int i = 0; i < 4; i++) {
                if (quad.getColorIndex() != -1) {
                    quad.color(i, net.vulkanmod.integration.minecraft.util.ARGB.scaleRGB(quad.getColor(i), red, green, blue));
                }
                quad.lightmap(i, quad.emissive() ? LightTexture.FULL_BRIGHT
                        : ColorHelper.maxBrightness(quad.lightmap(i), light));
            }
        } else {
            RenderType renderType = forcedRenderType != null ? forcedRenderType : layer.renderType();
            boolean ao = useAmbientOcclusion(quad, model, renderType, nonEmissive);
            tintQuad(quad);
            shadeQuad(quad, ao ? smoothLightPipeline : flatLightPipeline, quad.emissive());
            for (int i = 0; i < 4; i++) {
                quad.lightmap(i, quadLightData.lm[i]);
            }
        }
        bufferQuad(quad, getVertexConsumer(layer));
    }

    private void release() {
        buffers = null;
        forcedRenderType = null;
        model = null;
        matrices = null;
        renderRegion = null;
        blockState = null;
        blockPos = null;
        overlay = 0;
        simple = false;
        nonEmissive = false;
        red = green = blue = 0;
        light = 0;
        useAO = false;
        defaultLayer = null;
        enableCulling = true;
        cullCompletionFlags = 0;
        cullResultFlags = 0;
        if (lightCache != null) lightCache.releaseRegion();
        POOL.get().addFirst(this);
    }
}
