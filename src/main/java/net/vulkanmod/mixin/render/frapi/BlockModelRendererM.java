package net.vulkanmod.mixin.render.frapi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.vulkanmod.integration.fabricrenderer.FabricRendererCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

@Mixin(ModelBlockRenderer.class)
abstract class BlockModelRendererM {
    // On Forge the short overload forwards to this one with empty data and a null layer.
    @Inject(method = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/resources/model/BakedModel;FFFIILnet/minecraftforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$renderFabricModel(PoseStack.Pose pose, VertexConsumer consumer,
                                               @Nullable BlockState state,
                                               BakedModel model, float red, float green, float blue, int light, int overlay,
                                               ModelData modelData,
                                               RenderType renderType,
                                               CallbackInfo ci) {
        if (FabricRendererCompat.handles(model)
                && FabricRendererCompat.renderSimple(model, pose,
                layer -> consumer, null,
                state != null ? state : Blocks.AIR.defaultBlockState(), BlockPos.ZERO, modelData, renderType,
                red, green, blue, light, overlay)) {
            ci.cancel();
        }
    }
}
