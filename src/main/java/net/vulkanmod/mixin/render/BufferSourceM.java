package net.vulkanmod.mixin.render;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.vulkanmod.integration.render.GuiEntityRenderState;
import net.vulkanmod.integration.render.GuiItemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps deferred GUI item state active only across the actual BufferSource draw interval. */
@Mixin(MultiBufferSource.BufferSource.class)
public class BufferSourceM {
    @Unique
    private boolean vulkanmod$ownedFullFlush;
    @Unique
    private boolean vulkanmod$ownedTypedFlush;
    @Unique
    private boolean vulkanmod$ownedEntityFullFlush;
    @Unique
    private boolean vulkanmod$ownedEntityTypedFlush;

    @Inject(method = "endBatch()V", at = @At("HEAD"))
    private void vulkanmod$prepareGuiFullBatch(CallbackInfo ci) {
        this.vulkanmod$ownedEntityFullFlush = GuiEntityRenderState.beginFullFlush();
        this.vulkanmod$ownedFullFlush = GuiItemRenderState.beginFullFlush();
    }

    @Inject(method = "endBatch()V", at = @At("RETURN"))
    private void vulkanmod$restoreGuiFullBatch(CallbackInfo ci) {
        GuiItemRenderState.endFullFlush(this.vulkanmod$ownedFullFlush);
        GuiEntityRenderState.endFullFlush(this.vulkanmod$ownedEntityFullFlush);
        this.vulkanmod$ownedFullFlush = false;
        this.vulkanmod$ownedEntityFullFlush = false;
    }

    @Inject(method = "endBatch(Lnet/minecraft/client/renderer/RenderType;)V", at = @At("HEAD"))
    private void vulkanmod$prepareGuiTypedBatch(RenderType renderType, CallbackInfo ci) {
        this.vulkanmod$ownedEntityTypedFlush = GuiEntityRenderState.beginTypedFlush();
        this.vulkanmod$ownedTypedFlush = GuiItemRenderState.beginTypedFlush();
    }

    @Inject(method = "endBatch(Lnet/minecraft/client/renderer/RenderType;)V", at = @At("RETURN"))
    private void vulkanmod$restoreGuiTypedBatch(RenderType renderType, CallbackInfo ci) {
        GuiItemRenderState.endTypedFlush(this.vulkanmod$ownedTypedFlush);
        GuiEntityRenderState.endTypedFlush(this.vulkanmod$ownedEntityTypedFlush);
        this.vulkanmod$ownedTypedFlush = false;
        this.vulkanmod$ownedEntityTypedFlush = false;
    }
}
