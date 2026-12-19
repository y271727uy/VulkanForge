package net.vulkanmod.mixin.render.frame;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.Renderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V"))
    private void vulkanmod$beginFrameAtVanillaClear(int mask, boolean getError, Operation<Void> original) {
        original.call(mask, getError);
        Renderer.getInstance().beginFrame();
        ImageUploadHelper.INSTANCE.submitCommands();
    }

    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen(II)V"))
    private void removeMainTargetBlit(RenderTarget instance, int width, int height, Operation<Void> original) {
    }

    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/TimerQuery;getInstance()Ljava/util/Optional;"))
    private Optional<?> vulkanmod$disableVanillaTimerQuery(Operation<Optional<?>> original) {
        return Optional.empty();
    }

    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V"))
    private void removeThreadYield(Operation<Void> original) {
    }
}
