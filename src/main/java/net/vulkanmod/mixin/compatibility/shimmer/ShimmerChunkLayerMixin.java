package net.vulkanmod.mixin.compatibility.shimmer;

import com.bawnorton.mixinsquared.TargetHandler;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shimmer brackets {@code renderChunkLayer} with {@code glDrawBuffers} calls that route bloom to a second color
 * attachment of the main target. That attachment does not exist here ({@link ShimmerPostProcessingMixin}); selecting
 * it would leave an offscreen main target incomplete while the terrain is drawn.
 */
@Mixin(value = LevelRenderer.class, priority = 1500)
abstract class ShimmerChunkLayerMixin {
    @TargetHandler(mixin = "com.lowdragmc.shimmer.core.mixins.LevelRendererMixin", name = "preRenderChunkLayer")
    @Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$skipBloomAttachment(CallbackInfo ci) {
        ci.cancel();
    }

    @TargetHandler(mixin = "com.lowdragmc.shimmer.core.mixins.LevelRendererMixin", name = "postRenderChunkLayer")
    @Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true, remap = false)
    private void vulkanmod$skipBloomAttachmentReset(CallbackInfo ci) {
        ci.cancel();
    }
}
