package net.vulkanmod.mixin.compatibility.constancy;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.vulkanmod.integration.constancy.ConstancyCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge dynamic block entry, gated with the optional Constancy compatibility family. */
@Mixin(ModelBlockRenderer.class)
abstract class ConstancyModelBlockRendererMixin {
    @Inject(method = "tesselateBlock(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZLnet/minecraft/util/RandomSource;JILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$renderConstancyBlock(BlockAndTintGetter world, BakedModel model, BlockState state,
                                               BlockPos pos, PoseStack poses, VertexConsumer consumer, boolean cull,
                                               RandomSource random, long seed, int overlay,
                                               ModelData modelData, RenderType renderType, CallbackInfo ci) {
        if (ConstancyCompat.handles(model) && ConstancyCompat.renderBlock(model, world, state, pos, poses,
                layer -> consumer, cull, random, seed, overlay, modelData, renderType)) {
            ci.cancel();
        }
    }
}
