package net.vulkanmod.mixin.compatibility.superresolution;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Super Resolution's config screen (from the mod list, its key binding and its Embeddium option page) is drawn
 * with its NanoVG UI, which is never initialised on the Vulkan backend (see SuperResolutionStartupMixin).
 * Stay on the current screen instead of opening it.
 */
@Pseudo
@Mixin(targets = "io.homo.superresolution.common.gui.ConfigScreenBuilder", remap = false)
abstract class SuperResolutionConfigScreenMixin {
    @Inject(method = "buildConfigScreen", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$noConfigScreenOnVulkan(Screen parent, CallbackInfoReturnable<Screen> cir) {
        net.vulkanmod.Initializer.LOGGER.info(
                "Super Resolution's config screen is unavailable on the Vulkan backend; staying on the current screen");
        cir.setReturnValue(parent);
    }
}
