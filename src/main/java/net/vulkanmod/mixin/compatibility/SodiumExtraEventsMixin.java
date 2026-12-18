package net.vulkanmod.mixin.compatibility;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
        "me.flashyreese.mods.sodiumextra.client.ClientTickHandler",
        "me.flashyreese.mods.sodiumextra.client.SodiumExtraHud",
        "me.flashyreese.mods.sodiumextra.client.gui.SodiumExtraHud"
}, remap = false)
abstract class SodiumExtraEventsMixin {
    @Inject(method = {
            "onTick", "onStartTick", "onHudRender"
    }, at = @At("HEAD"), cancellable = true, require = 0)
    private static void vulkanmod$disableOpenGlFeatures(CallbackInfo ci) {
        ci.cancel();
    }
}
