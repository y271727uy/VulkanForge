package net.vulkanmod.mixin.compatibility.shimmer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.lowdragmc.shimmer.client.shader.RenderUtils;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Minecraft;
import net.vulkanmod.vulkan.Renderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shimmer's {@code fastBlit} copies a render target onto the main target with a clip-space quad whose texture
 * coordinates follow GL's bottom-up rows. VulkanMod stores render targets top-down, so with the ordinary viewport the
 * copy comes out upside down; its post passes avoid this by drawing with an inverted viewport (see PostPassM). The
 * bloom composite this copies includes the whole scene, so every frame with bloom particles (a torch's flame) showed
 * the world flipped. Draw the quad with the inverted viewport too, then restore the ordinary one.
 */
@Mixin(value = RenderUtils.class, remap = false)
abstract class ShimmerFastBlitMixin {
    @WrapOperation(method = "fastBlit",
            at = @At(value = "INVOKE", remap = true,
                    target = "Lcom/mojang/blaze3d/vertex/BufferUploader;draw(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V"))
    private static void vulkanmod$drawRowAligned(BufferBuilder.RenderedBuffer buffer, Operation<Void> original,
                                                 RenderTarget from, RenderTarget to) {
        // fastBlit binds the main target for writing whatever "to" is.
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        Renderer.setInvertedViewport(0, 0, main.width, main.height);
        try {
            original.call(buffer);
        } finally {
            RenderSystem.viewport(0, 0, main.width, main.height);
        }
    }
}
