package net.vulkanmod.mixin.compatibility;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
        "me.srrapero720.chloride.forge.ChlorideForge$Client",
        "me.srrapero720.chloride.forge.ChlorideForge$Game"
}, remap = false)
abstract class ChlorideForgeEventsMixin {
    // Only intercept Forge callbacks. Zoom.scroll(double) is a boolean helper.
    @Inject(method = {
            "keys(Lnet/minecraftforge/client/event/RegisterKeyMappingsEvent;)V",
            "packs(Lnet/minecraftforge/event/AddPackFindersEvent;)V",
            "overlay(Lnet/minecraftforge/client/event/RenderGuiEvent$Pre;)V",
            "nametag(Lnet/minecraftforge/client/event/RenderNameTagEvent;)V",
            "scroll(Lnet/minecraftforge/client/event/InputEvent$MouseScrollingEvent;)V",
            "fov(Lnet/minecraftforge/client/event/ViewportEvent$ComputeFov;)V"
    }, at = @At("HEAD"), cancellable = true, require = 0)
    private static void vulkanmod$disableForgeCallbacks(CallbackInfo ci) {
        ci.cancel();
    }
}
