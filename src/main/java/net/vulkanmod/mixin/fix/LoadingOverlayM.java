package net.vulkanmod.mixin.fix;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.vulkanmod.integration.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets vanilla draw its own loading overlay (in-game resource reloads), so it looks the same as with OpenGL.
 * Only the GUI render state is set up around it; its GL calls already go through the GlStateManager hooks.
 */
@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayM {
    @Unique private RenderStateSnapshot vulkanmod$previousGuiState;

    @Inject(method = "render", at = @At("HEAD"))
    private void vulkanmod$beginGuiPass(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        this.vulkanmod$previousGuiState = RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT);
        VRenderSystem.setGuiRenderPass(true);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void vulkanmod$endGuiPass(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        guiGraphics.flush();
        if (this.vulkanmod$previousGuiState != null) {
            this.vulkanmod$previousGuiState.restore();
            this.vulkanmod$previousGuiState = null;
        }
    }
}
