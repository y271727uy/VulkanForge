package net.vulkanmod.mixin.compatibility.shimmer;

import com.lowdragmc.shimmer.client.postprocessing.PostProcessing;
import net.minecraft.client.renderer.PostChain;
import net.vulkanmod.integration.shimmer.ShimmerFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Block bloom reads a second color attachment Shimmer adds to the main target in {@code createBuffers}. VulkanMod's
 * main target is the swapchain and never runs {@code createBuffers}, so that texture does not exist. The bloom
 * geometry is redrawn into Shimmer's post target instead ({@code ShimmerBloom}), then fed to the same PostChain.
 * Entity and particle post effects draw into their own targets and are left alone.
 */
@Mixin(value = PostProcessing.class, remap = false)
abstract class ShimmerPostProcessingMixin {
    @Shadow
    private PostChain getPostChain() {
        throw new AssertionError();
    }

    @Inject(method = "renderBlockPost", at = @At("HEAD"), cancellable = true)
    private void vulkanmod$blockBloom(CallbackInfo ci) {
        ci.cancel();
        ShimmerFrame.renderBlockBloom(this.getPostChain());
    }
}
