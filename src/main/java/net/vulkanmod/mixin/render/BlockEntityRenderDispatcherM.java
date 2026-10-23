package net.vulkanmod.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.vulkanmod.dev.CreateFallbackPerfProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Measures concrete block-entity renderer calls without requiring Create at compile time. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherM {
    @Shadow
    public abstract <E extends BlockEntity> BlockEntityRenderer<E> getRenderer(E blockEntity);

    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("HEAD"))
    private void vulkanmod$beginCreateFallbackProbe(BlockEntity blockEntity, float partialTick,
                                                     PoseStack poseStack, MultiBufferSource bufferSource,
                                                     CallbackInfo ci) {
        CreateFallbackPerfProbe.begin(blockEntity, this.getRenderer(blockEntity));
    }

    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("RETURN"))
    private void vulkanmod$endCreateFallbackProbe(BlockEntity blockEntity, float partialTick,
                                                   PoseStack poseStack, MultiBufferSource bufferSource,
                                                   CallbackInfo ci) {
        CreateFallbackPerfProbe.end();
    }
}
