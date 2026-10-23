package net.vulkanmod.mixin.screen;

import net.minecraftforge.client.gui.overlay.ForgeGui;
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

/**
 * Forge's client HUD is rendered by ForgeGui, which overrides Gui.render.  This
 * core hook owns the real HUD boundary for the public overlay API on Forge.
 */
@Mixin(ForgeGui.class)
public abstract class ForgeGuiOverlayM {
    @Unique
    private final Deque<RenderStateSnapshot> vulkanmod$overlayHudStateStack = new ArrayDeque<>();

    @Inject(method = "render", at = @At("HEAD"))
    private void vulkanmod$beginOverlayHud(GuiGraphics graphics, float partialTick, CallbackInfo ci) {
        this.vulkanmod$overlayHudStateStack.push(RenderStateSnapshot.capture(RenderStateSnapshot.Profile.GUI_ROOT));
        VRenderSystem.setGuiRenderPass(true);
        Renderer.clearAttachments(256);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void vulkanmod$endOverlayHud(GuiGraphics graphics, float partialTick, CallbackInfo ci) {
        graphics.flush();
        net.vulkanmod.internal.extension.ExtensionBootstrap.fireOverlay(
                net.vulkanmod.api.overlay.OverlayStage.HUD, partialTick, -1, -1);
        net.vulkanmod.internal.overlay.OverlaySmokeHarness.capturePending(
                net.minecraft.client.Minecraft.getInstance());
        if (!this.vulkanmod$overlayHudStateStack.isEmpty()) {
            this.vulkanmod$overlayHudStateStack.pop().restore();
        }
        net.vulkanmod.dev.RenderStateValidation.checkStacks("HUD_ROOT");
    }
}
