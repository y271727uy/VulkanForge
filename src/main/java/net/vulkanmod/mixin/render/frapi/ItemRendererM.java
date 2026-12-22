package net.vulkanmod.mixin.render.frapi;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.MatrixUtil;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.vulkanmod.integration.fabricrenderer.FabricItemRenderContext;
import net.vulkanmod.integration.fabricrenderer.FabricRendererCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(ItemRenderer.class)
abstract class ItemRendererM {
    @Shadow
    private static boolean hasAnimatedTexture(ItemStack stack) {
        throw new AssertionError();
    }

    // Forge owns camera transforms, custom renderers and pass iteration. Keep its renderModelLists
    // call intact for native passes and other injectors, including ModernFix.
    @WrapOperation(method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/model/BakedModel;getRenderTypes(Lnet/minecraft/world/item/ItemStack;Z)Ljava/util/List;", remap = false))
    private List<RenderType> vulkanmod$renderPass(BakedModel pass, ItemStack stack, boolean direct,
            Operation<List<RenderType>> original, ItemStack outerStack, ItemDisplayContext display,
            boolean leftHand, PoseStack poses, MultiBufferSource buffers, int light, int overlay, BakedModel model) {
        List<RenderType> layers = original.call(pass, stack, direct);
        if (!FabricRendererCompat.handles(pass)) return layers;

        RenderType fallback = layers.isEmpty() ? Sheets.translucentItemSheet() : layers.get(0);
        boolean animated = hasAnimatedTexture(stack);
        FabricItemRenderContext.render(pass, stack, poses.last(), light, overlay, fallback,
                (layer, foil) -> vulkanmod$itemBuffer(buffers, poses, display, layer, direct, animated, foil));
        // FRAPI has already emitted this pass once, with a material per quad.
        return List.of();
    }

    @Unique
    private static VertexConsumer vulkanmod$itemBuffer(MultiBufferSource buffers, PoseStack poses,
            ItemDisplayContext display, RenderType layer, boolean direct, boolean animated, boolean foil) {
        if (!animated || !foil) {
            return direct ? ItemRenderer.getFoilBufferDirect(buffers, layer, true, foil)
                    : ItemRenderer.getFoilBuffer(buffers, layer, true, foil);
        }
        poses.pushPose();
        try {
            PoseStack.Pose pose = poses.last();
            if (display == ItemDisplayContext.GUI) MatrixUtil.mulComponentWise(pose.pose(), 0.5F);
            else if (display.firstPerson()) MatrixUtil.mulComponentWise(pose.pose(), 0.75F);
            return direct ? ItemRenderer.getCompassFoilBufferDirect(buffers, layer, pose)
                    : ItemRenderer.getCompassFoilBuffer(buffers, layer, pose);
        } finally {
            poses.popPose();
        }
    }
}
