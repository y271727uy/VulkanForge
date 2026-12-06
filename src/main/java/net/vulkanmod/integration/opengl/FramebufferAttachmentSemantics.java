package net.vulkanmod.integration.opengl;

import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_COLOR_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_DEPTH_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_STENCIL_BIT;

/** Pure framebuffer-slot validation shared by compatibility bookkeeping and contract tests. */
public final class FramebufferAttachmentSemantics {
    public enum Status { COMPLETE, MISSING_ATTACHMENT, INCOMPLETE_ATTACHMENT, INCOMPLETE_DIMENSIONS, UNSUPPORTED }

    public record Attachment(int aspectMask, int width, int height, Object identity) {
    }

    private FramebufferAttachmentSemantics() {
    }

    public static Status check(Attachment color, Attachment depth, Attachment stencil, boolean legacyRenderPass) {
        if (color == null && depth == null && stencil == null) return Status.MISSING_ATTACHMENT;
        if (color != null && color.aspectMask() != VK_IMAGE_ASPECT_COLOR_BIT) return Status.INCOMPLETE_ATTACHMENT;
        if (depth != null && (depth.aspectMask() & VK_IMAGE_ASPECT_DEPTH_BIT) == 0) return Status.INCOMPLETE_ATTACHMENT;
        if (stencil != null && (stencil.aspectMask() & VK_IMAGE_ASPECT_STENCIL_BIT) == 0) return Status.INCOMPLETE_ATTACHMENT;
        if (depth != null && stencil != null) {
            if (depth.identity() == stencil.identity()
                    && (depth.aspectMask() & (VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT))
                    != (VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT)) {
                return Status.INCOMPLETE_ATTACHMENT;
            }
            if (legacyRenderPass && depth.identity() != stencil.identity()) return Status.UNSUPPORTED;
        }
        int width = color != null ? color.width() : depth != null ? depth.width() : stencil.width();
        int height = color != null ? color.height() : depth != null ? depth.height() : stencil.height();
        if ((color != null && (color.width() != width || color.height() != height))
                || (depth != null && (depth.width() != width || depth.height() != height))
                || (stencil != null && (stencil.width() != width || stencil.height() != height))) {
            return Status.INCOMPLETE_DIMENSIONS;
        }
        return Status.COMPLETE;
    }
}
