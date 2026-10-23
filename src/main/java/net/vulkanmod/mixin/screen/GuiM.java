package net.vulkanmod.mixin.screen;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.vulkanmod.compat.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

@Mixin(Gui.class)
public class GuiM {
    @Unique
    private final Deque<RenderStateSnapshot> vulkanmod$hudStateStack = new ArrayDeque<>();
    @Unique
    private int vulkanmod$hudTraceCount;

    @Inject(method = "render", at = @At("HEAD"))
    private void vulkanmod$clearDepthBeforeHud(GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
        if (Boolean.getBoolean("vulkanmod.devOverlaySmoke") && this.vulkanmod$hudTraceCount++ < 3) {
            net.vulkanmod.Initializer.LOGGER.info("OVERLAY_SMOKE_HUD_ROOT_ENTER partialTick={}", partialTick);
        }
        net.vulkanmod.dev.GuiFinalAudit.trace("hud_begin");
        // Keep in-world HUD quads from inheriting world depth when the camera is close to geometry.
        this.vulkanmod$hudStateStack.push(RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT));
        VRenderSystem.setGuiRenderPass(true);
        Renderer.clearAttachments(256);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void vulkanmod$restoreHudRenderState(GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
        net.vulkanmod.dev.GuiFinalAudit.trace("hud_end");
        guiGraphics.flush();
        if (Boolean.getBoolean("vulkanmod.devOverlaySmoke") && this.vulkanmod$hudTraceCount <= 3) {
            net.vulkanmod.Initializer.LOGGER.info("OVERLAY_SMOKE_HUD_ROOT_FIRE partialTick={}", partialTick);
        }
        net.vulkanmod.internal.extension.ExtensionBootstrap.fireOverlay(
                net.vulkanmod.api.overlay.OverlayStage.HUD, partialTick, -1, -1);
        if (!this.vulkanmod$hudStateStack.isEmpty()) {
            this.vulkanmod$hudStateStack.pop().restore();
        }
        net.vulkanmod.dev.RenderStateValidation.checkStacks("HUD_ROOT");
    }
}
