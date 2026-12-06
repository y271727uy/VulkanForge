package net.vulkanmod.mixin.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.vulkanmod.integration.render.GuiItemRenderState;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(GuiGraphics.class)
public class GuiGraphicsM {
    @Unique
    private boolean vulkanmod$previousGuiRenderPass;
    @Unique
    private int vulkanmod$guiFlushDepth;

    @Inject(method = "flush", at = @At("HEAD"))
    private void vulkanmod$markGuiFlush(CallbackInfo ci) {
        if (this.vulkanmod$guiFlushDepth++ == 0) {
            this.vulkanmod$previousGuiRenderPass = VRenderSystem.isGuiRenderPass();
            VRenderSystem.setGuiRenderPass(true);
        }
    }

    @Inject(method = "flush", at = @At("RETURN"))
    private void vulkanmod$restoreGuiFlush(CallbackInfo ci) {
        if (--this.vulkanmod$guiFlushDepth == 0) {
            VRenderSystem.setGuiRenderPass(this.vulkanmod$previousGuiRenderPass);
        }
        GuiItemRenderState.finishBatch();
    }

    @Inject(method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
            at = @At("HEAD"))
    private void vulkanmod$beginTooltipOverlay(Font font, List<Component> lines, int x, int y,
                                                ClientTooltipPositioner positioner, CallbackInfo ci) {
        GuiItemRenderState.beginTooltipOverlay();
    }

    @Inject(method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
            at = @At("RETURN"))
    private void vulkanmod$endTooltipOverlay(Font font, List<Component> lines, int x, int y,
                                              ClientTooltipPositioner positioner, CallbackInfo ci) {
        GuiItemRenderState.endTooltipOverlay();
    }
}
