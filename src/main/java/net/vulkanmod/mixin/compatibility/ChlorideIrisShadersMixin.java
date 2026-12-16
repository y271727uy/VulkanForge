package net.vulkanmod.mixin.compatibility;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.srrapero720.chloride.impl.sodium.IrisShaders", remap = false)
abstract class ChlorideIrisShadersMixin {
    // Chloride detects Oculus by mod presence. Vulkan skips Iris initialization,
    // so even constructing the shader options would read an uninitialized config.
    @Inject(method = "integrate(Lme/srrapero720/chloride/forge/sodium/api/config/structure/ConfigBuilder;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void vulkanmod$skipShaderOptions(CallbackInfo ci) {
        ci.cancel();
    }
}
