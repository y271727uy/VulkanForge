package net.vulkanmod.integration.constancy;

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
import net.vulkanmod.render.chunk.build.frapi.helper.ColorHelper;
import net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl;
import net.vulkanmod.render.chunk.build.frapi.render.AbstractRenderContext;

import java.util.function.BiFunction;

/** Immediate item sink; each render has its own state so nested item renders cannot overwrite it. */
public final class ConstancyItemRenderContext extends AbstractRenderContext {
    private final ItemStack stack;
    private final int light;
    private final RenderType defaultLayer;
    private final BiFunction<RenderType, Boolean, VertexConsumer> buffers;

    private ConstancyItemRenderContext(ItemStack stack, PoseStack.Pose pose, int light, int overlay,
                                       RenderType defaultLayer, BiFunction<RenderType, Boolean, VertexConsumer> buffers) {
        this.stack = stack;
        this.matrices = pose;
        this.light = light;
        this.overlay = overlay;
        this.defaultLayer = defaultLayer;
        this.buffers = buffers;
    }

    public static void render(BakedModel model, ItemStack stack, PoseStack.Pose pose, int light, int overlay,
                              RenderType defaultLayer, BiFunction<RenderType, Boolean, VertexConsumer> buffers) {
        ConstancyItemRenderContext context = new ConstancyItemRenderContext(stack, pose, light, overlay, defaultLayer, buffers);
        ConstancyCompat.emitItem(model, stack, RandomSource.create(42L), context::bufferQuad);
    }

    @Override
    protected void bufferQuad(MutableQuadViewImpl quad) {
        int tint = quad.tintIndex() < 0 ? -1 : 0xFF000000 | Minecraft.getInstance().getItemColors().getColor(stack, quad.tintIndex());
        for (int vertex = 0; vertex < 4; vertex++) {
            quad.color(vertex, ColorHelper.multiplyColor(quad.color(vertex), tint));
            quad.lightmap(vertex, quad.emissive() ? LightTexture.FULL_BRIGHT : ColorHelper.maxLight(quad.lightmap(vertex), light));
        }
        ChunkSectionLayer layer = quad.renderLayer();
        RenderType renderType = layer == null ? defaultLayer
                : net.minecraftforge.client.RenderTypeHelper.getEntityRenderType(layer.renderType(), false);
        ItemStackRenderState.FoilType glint = quad.glint();
        boolean foil = glint == null ? stack.hasFoil() : glint != ItemStackRenderState.FoilType.NONE;
        bufferQuad(quad, buffers.apply(renderType, foil));
    }
}
