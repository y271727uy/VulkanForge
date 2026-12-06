package net.vulkanmod.mixin.compatibility.oculus;

import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class OculusMixin {
    @Inject(method = {"onEarlyInitialize", "onRenderSystemInit", "duringRenderSystemInit", "onLoadingComplete",
            "loadShaderpackWhenPossible", "loadShaderpack", "reload"},
            at = @At("HEAD"), cancellable = true)
    private static void vulkanmod$disableShaderLoading(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = {"handleKeybinds", "toggleShaders"}, at = @At("HEAD"), cancellable = true)
    private static void vulkanmod$disableShaderShortcuts(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "onKeyRegister", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$hideShaderShortcuts(RegisterKeyMappingsEvent event, CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "isPackInUseQuick", at = @At("HEAD"), cancellable = true)
    private static void vulkanmod$reportShadersDisabled(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
