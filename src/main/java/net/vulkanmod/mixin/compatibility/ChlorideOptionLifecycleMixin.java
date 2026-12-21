package net.vulkanmod.mixin.compatibility;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.srrapero720.chloride.forge.sodium.client.config.ConfigManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.vulkanmod.integration.chloride.ChlorideCompat;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chloride's Embeddium option pages and its settings designs under the Vulkan backend. Chloride's own mixin for
 * this is cancelled there (it also redirects from the end of init); this opens the selected design in place of
 * Embeddium's screen, including VulkanMod's.
 */
// Not @Pseudo, so init and setScreen get refmap entries; MixinPlugin applies it only with Chloride, which needs Embeddium.
@Mixin(value = SodiumOptionsGUI.class, remap = false)
abstract class ChlorideOptionLifecycleMixin {
    @Shadow @Final private List<OptionPage> pages;
    @Shadow @Final private Screen prevScreen;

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

    // Where Embeddium opens its screen; Shift+S (Embeddium's old screen) still skips this.
    @WrapOperation(
            method = "init",
            remap = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"),
            require = 1
    )
    private void vulkanmod$openVulkanDesign(Minecraft minecraft, Screen screen, Operation<Void> original) {
        original.call(minecraft, ChlorideCompat.designScreen(this.prevScreen, screen));
    }
}
