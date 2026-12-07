package net.vulkanmod.mixin.debug;

import net.minecraft.client.renderer.GameRenderer;
import net.vulkanmod.dev.GuiBatchRuntimeProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Backend-neutral, opt-in probe; production GUI mixins remain Vulkan-only. */
@Mixin(GameRenderer.class)
public class GuiBatchProbeM {
    @Inject(method = "render(FJZ)V", at = @At("RETURN"))
    private void vulkanmod$probeGuiBatches(float tick, long nanos, boolean renderLevel, CallbackInfo ci) {
        if (Boolean.getBoolean("vulkanmod.devGuiBatchProbe")) GuiBatchRuntimeProbe.tick();
    }
}
