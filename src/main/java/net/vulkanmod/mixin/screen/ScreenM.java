package net.vulkanmod.mixin.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.vulkanmod.integration.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

@Mixin(Screen.class)
public class ScreenM {
    @Unique
    private final Deque<RenderStateSnapshot> vulkanmod$screenStateStack = new ArrayDeque<>();

    @Inject(method="renderWithTooltip",at=@At("HEAD"))
    private void vulkanmod$auditScreenBegin(GuiGraphics graphics,int x,int y,float tick,CallbackInfo ci){net.vulkanmod.dev.GuiFinalAudit.trace("screen_begin");}
    @Inject(method="renderWithTooltip",at=@At("RETURN"))
    private void vulkanmod$auditScreenEnd(GuiGraphics graphics,int x,int y,float tick,CallbackInfo ci){net.vulkanmod.dev.GuiFinalAudit.trace("screen_text_tooltips_end");}

    @ModifyVariable(method = "renderWithTooltip", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int vulkanmod$devTooltipX(int original) {
        return vulkanmod$devTooltipCaptureEnabled() ? (this.minecraft.screen.width - 176) / 2 + 8 + 18 * 4 + 8 : original;
    }

    @ModifyVariable(method = "renderWithTooltip", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int vulkanmod$devTooltipY(int original) {
        return vulkanmod$devTooltipCaptureEnabled() ? (this.minecraft.screen.height - 166) / 2 + 84 + 8 : original;
    }

    @Unique
    private boolean vulkanmod$devTooltipCaptureEnabled() {
        return Boolean.getBoolean("vulkanmod.devScreenCaptureTooltip")
                && this.minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen;
    }
    @Shadow protected Minecraft minecraft;

    /**
     * Screen subclasses (notably TitleScreen and the world-selection screens) override
     * {@code render}.  A boundary on Screen.render therefore does not cover those virtual
     * implementations.  The vanilla renderWithTooltip entry point is the actual common root
     * for every screen render and is the narrow equivalent of the old GUI-root ownership.
     */
    @Inject(method = "renderWithTooltip(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"))
    private void vulkanmod$markGuiRenderPass(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        this.vulkanmod$screenStateStack.push(RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT));
        VRenderSystem.setGuiRenderPass(true);
        // Vanilla GUI quads are two-dimensional and are not a culling surface. Keep this
        // preparation scoped to the screen root; the snapshot restores the caller's exact
        // cull face/front-face state after all deferred GUI work has flushed.
        VRenderSystem.disableCull();
    }

    @Inject(method = "renderWithTooltip(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("RETURN"))
    private void vulkanmod$clearGuiRenderPass(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        guiGraphics.flush();
        net.vulkanmod.internal.extension.ExtensionBootstrap.fireOverlay(
                net.vulkanmod.api.overlay.OverlayStage.SCREEN, partialTick, mouseX, mouseY);
        if (!this.vulkanmod$screenStateStack.isEmpty()) {
            this.vulkanmod$screenStateStack.pop().restore();
        }
        net.vulkanmod.dev.RenderStateValidation.checkStacks("SCREEN_ROOT");
    }

    @Inject(method = "renderDirtBackground", at = @At("HEAD"))
    private void vulkanmod$prepareBackgroundTexture(GuiGraphics graphics, CallbackInfo ci) {
        this.minecraft.getTextureManager().getTexture(Screen.BACKGROUND_LOCATION);
        // This texture is loaded lazily; submit its upload before the first tiled background draw.
        net.vulkanmod.render.texture.ImageUploadHelper.INSTANCE.submitCommands();
    }

    @Inject(method = "renderBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("HEAD"))
    private void vulkanmod$clearDepthBeforeBackground(GuiGraphics guiGraphics, CallbackInfo ci) {
        net.vulkanmod.dev.GuiFinalAudit.trace("screen_background_begin");
        if (this.minecraft != null && this.minecraft.level != null) {
            Renderer.clearAttachments(256);
        }
    }

    @Inject(method = "renderBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("RETURN"))
    private void vulkanmod$clearDepthAfterBackground(GuiGraphics guiGraphics, CallbackInfo ci) {
        net.vulkanmod.dev.GuiFinalAudit.trace("screen_background_end");
        if (this.minecraft != null && this.minecraft.level != null) {
            Renderer.clearAttachments(256);
        }
    }
}
