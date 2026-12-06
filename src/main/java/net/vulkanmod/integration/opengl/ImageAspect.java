package net.vulkanmod.integration.opengl;

import static org.lwjgl.vulkan.VK10.*;

/** Semantic image aspect selection; depth and stencil are never collapsed. */
public enum ImageAspect {
    COLOR(VK_IMAGE_ASPECT_COLOR_BIT),
    DEPTH(VK_IMAGE_ASPECT_DEPTH_BIT),
    STENCIL(VK_IMAGE_ASPECT_STENCIL_BIT),
    DEPTH_STENCIL(VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT);

    private final int vulkanMask;

    ImageAspect(int vulkanMask) {
        this.vulkanMask = vulkanMask;
    }

    public int vulkanMask() {
        return vulkanMask;
    }

    public boolean hasDepth() {
        return this == DEPTH || this == DEPTH_STENCIL;
    }

    public boolean hasStencil() {
        return this == STENCIL || this == DEPTH_STENCIL;
    }

    public static ImageAspect forVulkanFormat(int format) {
        return switch (format) {
            case VK_FORMAT_S8_UINT -> STENCIL;
            case VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_D32_SFLOAT_S8_UINT -> DEPTH_STENCIL;
            case VK_FORMAT_D16_UNORM, VK_FORMAT_X8_D24_UNORM_PACK32, VK_FORMAT_D32_SFLOAT -> DEPTH;
            default -> COLOR;
        };
    }
}
