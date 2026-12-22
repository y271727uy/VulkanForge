package net.vulkanmod.integration.fabricrenderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.vulkanmod.integration.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.vulkanmod.integration.minecraft.client.renderer.item.ItemStackRenderState;
import net.fabricmc.fabric.impl.client.indigo.renderer.helper.ColorHelper;
import net.vulkanmod.render.model.quad.MutableModelQuad;
import net.vulkanmod.render.chunk.build.renderer.AbstractRenderContext;

import java.util.ArrayDeque;
import java.util.function.BiFunction;

/** Immediate item sink; each render has its own state so nested item renders cannot overwrite it. */
public final class FabricItemRenderContext extends AbstractRenderContext {
    private static final ThreadLocal<ArrayDeque<FabricItemRenderContext>> POOL = ThreadLocal.withInitial(ArrayDeque::new);
    private final RandomSource random = RandomSource.create(42L);
    private ItemStack stack;
    private int light;
    private RenderType defaultLayer;
    private BiFunction<RenderType, Boolean, VertexConsumer> buffers;

    private FabricItemRenderContext() {}

    public static void render(BakedModel model, ItemStack stack, PoseStack.Pose pose, int light, int overlay,
                              RenderType defaultLayer, BiFunction<RenderType, Boolean, VertexConsumer> buffers) {
        var pool = POOL.get();
        FabricItemRenderContext context = pool.pollFirst();
        if (context == null) context = new FabricItemRenderContext();
        context.stack = stack;
        context.matrices = pose;
        context.light = light;
        context.overlay = overlay;
        context.defaultLayer = defaultLayer;
        context.buffers = buffers;
        try {
            FabricRendererCompat.emitItem(model, stack, context.random, context::bufferQuad);
        } finally {
            context.stack = null;
            context.matrices = null;
            context.defaultLayer = null;
            context.buffers = null;
            pool.addFirst(context);
        }
    }

    @Override
    protected void bufferQuad(MutableModelQuad quad) {
        int tint = quad.getColorIndex() < 0 ? -1 : 0xFF000000 | Minecraft.getInstance().getItemColors().getColor(stack, quad.getColorIndex());
        for (int vertex = 0; vertex < 4; vertex++) {
            quad.color(vertex, ColorHelper.multiplyColor(quad.getColor(vertex), tint));
            quad.lightmap(vertex, quad.emissive() ? LightTexture.FULL_BRIGHT : ColorHelper.maxBrightness(quad.lightmap(vertex), light));
        }
        ChunkSectionLayer layer = quad.renderLayer();
        RenderType renderType = layer == null ? defaultLayer
                : net.minecraftforge.client.RenderTypeHelper.getEntityRenderType(layer.renderType(), false);
        ItemStackRenderState.FoilType glint = quad.glint();
        boolean foil = glint == null ? stack.hasFoil() : glint != ItemStackRenderState.FoilType.NONE;
        bufferQuad(quad, buffers.apply(renderType, foil));
    }
}
