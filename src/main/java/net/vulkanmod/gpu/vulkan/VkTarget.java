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
    final RenderPass clearPass;
    final RenderPass loadPass;

    VkTarget(VkTexture color, @Nullable VkTexture depth) {
        this.color = color;
        this.depth = depth;
        this.framebuffer = Framebuffer.builder(color.image, depth == null ? null : depth.image).build();
        this.clearPass = createPass(this.framebuffer, true);
        this.loadPass = createPass(this.framebuffer, false);
    }

    private static RenderPass createPass(Framebuffer framebuffer, boolean clear) {
        int loadOp = clear ? VK_ATTACHMENT_LOAD_OP_CLEAR : VK_ATTACHMENT_LOAD_OP_LOAD;
        RenderPass.Builder builder = RenderPass.builder(framebuffer);
        if (builder.getColorAttachmentInfo() != null) {
            builder.getColorAttachmentInfo().setLoadOp(loadOp).setFinalLayout(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        }
        if (builder.getDepthAttachmentInfo() != null) {
            builder.getDepthAttachmentInfo().setOps(loadOp, VK_ATTACHMENT_STORE_OP_STORE);
        }
        return builder.build();
    }

    boolean uses(VkTexture texture) {
        return this.color == texture || this.depth == texture;
    }

    void close() {
        this.framebuffer.cleanUp(false);
        this.clearPass.cleanUp();
        this.loadPass.cleanUp();
    }
}
