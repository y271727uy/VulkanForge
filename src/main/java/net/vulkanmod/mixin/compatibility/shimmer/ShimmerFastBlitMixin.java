package net.vulkanmod.mixin.compatibility.shimmer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.lowdragmc.shimmer.client.shader.RenderUtils;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Minecraft;
import net.vulkanmod.render.TargetGpuRouting;
import net.vulkanmod.vulkan.Renderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shimmer's {@code fastBlit} copies a post result (block, particle or entity bloom composite) onto the main target: it
 * applies its blit shader, then draws a quad through {@code BufferUploader.draw}, which relies on the program
 * {@code apply()} left bound. Under VulkanMod that draw does not reach the swapchain image after a post chain ran, so
 * no Shimmer bloom showed. The copy goes through VulkanMod's own render-target blit instead, the path vanilla post
 * effects use. Post passes write GL row order (inverted viewport, see PostPassM), so the image is flipped back.
 * fastBlit always writes the main target, whatever {@code to} is.
 */
@Mixin(value = RenderUtils.class, remap = false)
abstract class ShimmerFastBlitMixin {
    @Inject(method = "fastBlit", at = @At("HEAD"), cancellable = true)
    private static void vulkanmod$screenBlit(RenderTarget from, RenderTarget to, CallbackInfo ci) {
        RenderSystem.assertOnRenderThread();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (!TargetGpuRouting.blitToScreen(from.getColorTextureId(), main.width, main.height, false, true)) return;
        // The state fastBlit leaves behind.
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        GlStateManager._enableBlend();
        RenderSystem.defaultBlendFunc();
        ci.cancel();
    }

    /** Fallback when the screen blit is unavailable: Shimmer's own quad, drawn row-aligned. */
    @WrapOperation(method = "fastBlit",
            at = @At(value = "INVOKE", remap = true,
                    target = "Lcom/mojang/blaze3d/vertex/BufferUploader;draw(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V"))
    private static void vulkanmod$drawRowAligned(BufferBuilder.RenderedBuffer buffer, Operation<Void> original,
                                                 RenderTarget from, RenderTarget to) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        Renderer.setInvertedViewport(0, 0, main.width, main.height);
        try {
            original.call(buffer);
        } finally {
            RenderSystem.viewport(0, 0, main.width, main.height);
        }
    }
}
