package net.vulkanmod.mixin.compatibility.shimmer;

import com.lowdragmc.shimmer.client.postprocessing.PostProcessing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Block bloom reads a second color attachment Shimmer adds to the main target in {@code createBuffers}. VulkanMod's
 * main target is the swapchain and never runs {@code createBuffers}, so that texture does not exist and the bloom
 * PostChain would sample texture -1. Skipped until the main pass can carry an extra attachment. Entity and particle
 * post effects draw into their own targets and are left alone.
 */
@Mixin(value = PostProcessing.class, remap = false)
abstract class ShimmerPostProcessingMixin {
    @Inject(method = "renderBlockPost", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$skipBlockBloom(CallbackInfo ci) {
        ci.cancel();
    }
}
