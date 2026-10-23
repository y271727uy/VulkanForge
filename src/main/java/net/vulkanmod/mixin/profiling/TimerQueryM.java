package net.vulkanmod.mixin.profiling;

import com.mojang.blaze3d.systems.TimerQuery;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(TimerQuery.class)
public class TimerQueryM {

    /**
     * @author
     * @reason Disable timer-query profiling on the Vulkan path where the vanilla OpenGL query flow is not used.
     */
    @Overwrite
    public void beginProfile() {
    }

    /**
     * @author
     * @reason Disable timer-query profiling on the Vulkan path where the vanilla OpenGL query flow is not used.
     */
    @Overwrite
    public TimerQuery.FrameProfile endProfile() {
        return null;
    }
}
