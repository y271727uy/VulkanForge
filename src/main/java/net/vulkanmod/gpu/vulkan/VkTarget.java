package net.vulkanmod.gpu.vulkan;

import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Framebuffer for a colour (+ optional depth) attachment pair, with two Vulkan render passes: one that clears on
 * load (first use, when the images have no defined contents) and one that keeps them. Both leave the colour image
 * ready for sampling.
 */
final class VkTarget {
    final VkTexture color;
    @Nullable final VkTexture depth;
    final Framebuffer framebuffer;
    private final RenderPass[] passes = new RenderPass[4];

    VkTarget(VkTexture color, @Nullable VkTexture depth) {
        this.color = color;
        this.depth = depth;
        this.framebuffer = Framebuffer.builder(color.image, depth == null ? null : depth.image).build();
    }

    RenderPass pass() {
        int key = (this.color.initialized ? 0 : 1) | (this.depth != null && !this.depth.initialized ? 2 : 0);
        if (this.passes[key] == null) {
            this.passes[key] = this.createPass((key & 1) != 0, (key & 2) != 0);
        }
        return this.passes[key];
    }

    private RenderPass createPass(boolean clearColor, boolean clearDepth) {
        RenderPass.Builder builder = RenderPass.builder(this.framebuffer);
        if (builder.getColorAttachmentInfo() != null) {
            builder.getColorAttachmentInfo().setLoadOp(clearColor ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD).setFinalLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        }
        if (builder.getDepthAttachmentInfo() != null) {
            builder.getDepthAttachmentInfo().setOps(clearDepth ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE);
        }
        return builder.build();
    }

    boolean uses(VkTexture texture) {
        return this.color == texture || this.depth == texture;
    }

    void close() {
        this.framebuffer.cleanUp(false);
        for (RenderPass pass : this.passes) {
            if (pass != null) {
                pass.cleanUp();
            }
        }
    }
}
