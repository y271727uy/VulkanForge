package net.vulkanmod.mixin.render.frapi;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.model.data.ModelData;
import net.vulkanmod.integration.fabricrenderer.FabricRendererCompat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockRenderDispatcher.class)
abstract class BlockRenderManagerM {
    @Shadow @Final private BlockColors blockColors;
    @Shadow public abstract BakedModel getBlockModel(BlockState state);

    // Breaking textures already pass through the Forge tesselateBlock hook. Single blocks need
    // access to the whole buffer source before Forge starts iterating over model layers.
    @Inject(method = "renderSingleBlock(Lnet/minecraft/world/level/block/state/BlockState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$renderSingleBlock(BlockState state, PoseStack poses, MultiBufferSource buffers,
            int light, int overlay, ModelData data, RenderType override, CallbackInfo ci) {
        if (state.getRenderShape() != RenderShape.MODEL) return;
        BakedModel model = getBlockModel(state);
        if (!FabricRendererCompat.handles(model)) return;

        int tint = blockColors.getColor(state, null, null, 0);
        BlockAndTintGetter world = Minecraft.getInstance().level;
        // An output override does not constrain the layers of a delegated Forge model.
        if (FabricRendererCompat.renderSimple(model, poses.last(),
                layer -> buffers.getBuffer(override != null ? override : RenderTypeHelper.getEntityRenderType(layer, false)),
                world, state, BlockPos.ZERO, data, null, (tint >> 16 & 255) / 255f,
                (tint >> 8 & 255) / 255f, (tint & 255) / 255f, light, overlay)) {
            ci.cancel();
        }
    }
}
