package net.vulkanmod.gpu.blaze3d.vulkan;

import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.framebuffer.RenderPass;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Shared framebuffer for color, depth, or both. API passes can clear uninitialized attachments, while
 * compatibility binds reuse the load pass. Color attachments finish ready for sampling.
 */
public final class VkTarget {
    @Nullable final VkTexture color;
    @Nullable final VkTexture depth;
    final Framebuffer framebuffer;
    final int mipLevel;
    private final RenderPass[] passes = new RenderPass[4];

    VkTarget(@Nullable VkTexture color, @Nullable VkTexture depth, int mipLevel) {
        this.color = color;
        this.depth = depth;
        this.mipLevel = mipLevel;
        VulkanImage[] colors = color == null ? new VulkanImage[0] : new VulkanImage[]{color.image};
        this.framebuffer = Framebuffer.builder(colors, depth == null ? null : depth.image).setAttachmentMipLevel(mipLevel).build();
    }

    public Framebuffer framebuffer() {
        return this.framebuffer;
    }

    /** Preserves attachment contents across compatibility binds. */
    public RenderPass loadPass() {
        return this.pass(0);
    }

    RenderPass pass() {
        int key = (this.color != null && !this.color.initialized(this.mipLevel) ? 1 : 0)
                | (this.depth != null && !this.depth.initialized(this.mipLevel) ? 2 : 0);
        return this.pass(key);
    }

    private RenderPass pass(int key) {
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
