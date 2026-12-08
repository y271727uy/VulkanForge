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
import net.vulkanmod.integration.frapi.api.renderer.v1.mesh.ShadeMode;
import net.vulkanmod.integration.frapi.api.util.TriState;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.vulkanmod.render.chunk.build.frapi.helper.ColorHelper;
import net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl;
import net.vulkanmod.render.chunk.build.frapi.render.AbstractBlockRenderContext;
import net.vulkanmod.render.chunk.build.light.LightMode;
import net.vulkanmod.render.chunk.build.light.data.ArrayLightDataCache;
import net.vulkanmod.render.chunk.build.light.flat.FlatLightPipeline;
import net.vulkanmod.render.chunk.build.light.smooth.NewSmoothLightPipeline;
import net.vulkanmod.render.chunk.build.light.smooth.SmoothLightPipeline;

import java.util.function.Function;

/** Per-call dynamic block context. Only internal quads cross the optional API boundary. */
public final class FabricBlockRenderContext extends AbstractBlockRenderContext {
    private final ArrayLightDataCache lightCache = new ArrayLightDataCache();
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
            prepareForBlock(state, pos, false);
            FabricRendererCompat.emitBlock(model, world, state, pos, RandomSource.create(42L), 42L,
                    modelData, this::isFaceCulled, this::bufferQuad);
        } finally {
            clearState();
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
            setupLightPipelines(new FlatLightPipeline(lightCache),
                    Initializer.CONFIG.ambientOcclusion == LightMode.SUB_BLOCK
                            ? new NewSmoothLightPipeline(lightCache) : new SmoothLightPipeline(lightCache));
            lightCache.reset(world, pos);
            prepareForWorld(world, cull);
            prepareForBlock(state, pos, model.useAmbientOcclusion(state, renderType));
            this.nonEmissive = state.getLightEmission(world, pos) == 0;
            ModelData resolvedData = model.getModelData(world, pos, state, modelData);
            FabricRendererCompat.emitBlock(model, world, state, pos, random, seed,
                    resolvedData, this::isFaceCulled, this::bufferQuad);
        } finally {
            clearState();
            poses.popPose();
        }
    }

    @Override
    protected VertexConsumer getVertexConsumer(ChunkSectionLayer layer) {
        return buffers.apply(forcedRenderType != null ? forcedRenderType : layer.renderType());
    }

    @Override
    protected void endRenderQuad(MutableQuadViewImpl quad) {
        ChunkSectionLayer layer = effectiveRenderLayer(quad.renderLayer());
        if (simple) {
            for (int i = 0; i < 4; i++) {
                if (quad.tintIndex() != -1) {
                    quad.color(i, net.vulkanmod.integration.minecraft.util.ARGB.scaleRGB(quad.color(i), red, green, blue));
                }
                quad.lightmap(i, quad.emissive() ? LightTexture.FULL_BRIGHT
                        : ColorHelper.maxLight(quad.lightmap(i), light));
            }
        } else {
            TriState aoMode = quad.ambientOcclusion();
            RenderType renderType = forcedRenderType != null ? forcedRenderType : layer.renderType();
            boolean modelAo = aoMode == TriState.DEFAULT && nonEmissive
                    && model.useAmbientOcclusion(blockState, renderType);
            boolean ao = useAO && (aoMode == TriState.TRUE || modelAo);
            tintQuad(quad);
            shadeQuad(quad, ao ? smoothLightPipeline : flatLightPipeline,
                    quad.emissive(), quad.shadeMode() == ShadeMode.VANILLA);
            for (int i = 0; i < 4; i++) {
                quad.lightmap(i, quadLightData.lm[i]);
            }
        }
        bufferQuad(quad, getVertexConsumer(layer));
    }

    private void clearState() {
        buffers = null;
        forcedRenderType = null;
        model = null;
        matrices = null;
        renderRegion = null;
        blockState = null;
        blockPos = null;
        random = null;
        flatLightPipeline = null;
        smoothLightPipeline = null;
        overlay = 0;
        simple = false;
        nonEmissive = false;
        red = green = blue = 0;
        light = 0;
        useAO = defaultAO = false;
        defaultLayer = null;
        enableCulling = true;
        cullCompletionFlags = 0;
        cullResultFlags = 0;
        lightCache.reset((BlockAndTintGetter) null, BlockPos.ZERO);
    }
}
