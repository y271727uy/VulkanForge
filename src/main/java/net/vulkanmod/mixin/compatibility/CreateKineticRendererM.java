package net.vulkanmod.mixin.compatibility;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.vulkanmod.integration.create.CreateDynamicObjectContract;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Narrow, optional Create 6.0.8 interception.  The original renderer is only
 * cancelled after the Vulkan proof draw has completed successfully.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer", remap = false)
public final class CreateKineticRendererM {
    @Inject(
            method = "renderRotatingBuffer(Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;Lnet/createmod/catnip/render/SuperByteBuffer;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;I)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void vulkanmod$tryCreateDynamicDraw(
            @Coerce Object blockEntity,
            @Coerce Object superBuffer,
            PoseStack pose,
            VertexConsumer consumer,
            int light,
            CallbackInfo callbackInfo) {
        if (CreateDynamicObjectContract.tryDraw(blockEntity, superBuffer, pose, light)) {
            callbackInfo.cancel();
        }
    }
}
