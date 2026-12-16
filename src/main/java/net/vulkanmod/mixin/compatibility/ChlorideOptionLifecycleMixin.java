package net.vulkanmod.mixin.compatibility;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.srrapero720.chloride.forge.sodium.client.config.ConfigManager;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve Chloride's Embeddium option pages without applying its screen-style redirects. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI", remap = false)
abstract class ChlorideOptionLifecycleMixin {
    @Shadow @Final private List<OptionPage> pages;

    @WrapOperation(
            method = "<init>(Lnet/minecraft/client/gui/screens/Screen;)V",
            at = @At(value = "INVOKE", target = "Lme/jellysquid/mods/sodium/client/gui/SodiumGameOptionPages;general()Lme/jellysquid/mods/sodium/client/gui/options/OptionPage;"),
            require = 1
    )
    private OptionPage vulkanmod$beginChloridePages(Operation<OptionPage> original) {
        ConfigManager.begin();
        return original.call();
    }

    @Inject(method = "<init>(Lnet/minecraft/client/gui/screens/Screen;)V", at = @At("RETURN"), require = 1)
    private void vulkanmod$finishChloridePages(Screen previousScreen, CallbackInfo ci) {
        ConfigManager.finish(this.pages);
    }
}
