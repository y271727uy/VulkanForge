package net.vulkanmod.mixin.wayland;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.platform.InputConstants;
import net.vulkanmod.config.Platform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(InputConstants.class)
public class InputConstantsM {
    /**
     * Setting the cursor position is not supported on Wayland.
     */
    @WrapWithCondition(method = "grabOrReleaseMouse", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSetCursorPos(JDD)V", remap = false))
    private static boolean grabOrReleaseMouse(long window, double xpos, double ypos) {
        return !Platform.isWayLand();
    }
}
