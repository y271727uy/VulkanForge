package net.vulkanmod.mixin.profiling;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.systems.TimerQuery;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(TimerQuery.class)
public class TimerQueryM {

    /**
     * Disable timer-query profiling on the Vulkan path where the vanilla OpenGL query flow is not used.
     */
    @WrapMethod(method = "beginProfile")
    private void vulkanmod$beginProfile(Operation<Void> original) {
    }

    /**
     * Disable timer-query profiling on the Vulkan path where the vanilla OpenGL query flow is not used.
     */
    @WrapMethod(method = "endProfile")
    private TimerQuery.FrameProfile vulkanmod$endProfile(Operation<TimerQuery.FrameProfile> original) {
        return null;
    }
}
