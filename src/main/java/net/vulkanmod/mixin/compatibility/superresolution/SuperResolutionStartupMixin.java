package net.vulkanmod.mixin.compatibility.superresolution;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Super Resolution's whole client startup runs from {@code onClientStarted}: its GL version check (which calls
 * System.exit when unmet), native/upscaler setup, NanoVG UI framebuffers and frame generation. All of it needs a
 * GL 4.1+ context with compute shaders, which the Vulkan backend's GL 3.3 compat layer does not provide.
 * Skipping it keeps the mod loaded but inert, like Accelerated Rendering; its own mixins are cancelled in
 * OpenGlOnlyMixinGate.
 */
@Pseudo
@Mixin(targets = "io.homo.superresolution.common.SuperResolution", remap = false)
abstract class SuperResolutionStartupMixin {
    @Unique
    private static boolean vulkanmod$logged;

    @Inject(method = "onClientStarted", at = @At("HEAD"), cancellable = true)
    private static void vulkanmod$skipStartupOnVulkan(CallbackInfo ci) {
        if (!vulkanmod$logged) {
            vulkanmod$logged = true;
            net.vulkanmod.Initializer.LOGGER.info(
                    "Super Resolution remains loaded; its OpenGL upscaling pipeline is disabled for the Vulkan backend "
                            + "(it needs GL 4.1+ with compute shaders)");
        }
        ci.cancel();
    }
}
