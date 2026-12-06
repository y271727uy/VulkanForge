package net.vulkanmod.gpu.vulkan;

import net.vulkanmod.gpu.GpuDevice;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.vulkan.texture.VulkanImage;

/** Vulkan-only bridge for renderer code that holds VulkanMod images and draws through the GPU API. */
public final class VulkanTextures {
    private VulkanTextures() {
    }

    /**
     * A view of {@code image} for binding to a sampler. The image stays owned by its caller: it is sampled with its
     * own view and sampler, closing the view does not free it, and it must outlive the draws that use it.
     */
    public static GpuTextureView wrap(VulkanImage image, String label) {
        return GpuDevice.get().createTextureView(texture(image));
    }

    /**
     * The texture wrapping {@code image}, made once and kept with the image. It can be written and read back
     * through a {@link net.vulkanmod.gpu.CommandEncoder} as far as the image's own usage allows; sampling state and
     * lifetime stay with the image's owner. Freeing the image closes the texture, which only drops the render
     * targets the API built on it.
     */
    /** Whether {@link #texture} reports {@code image}'s format faithfully (its own or a byte-compatible one). */
    public static boolean supports(VulkanImage image) {
        return switch (image.format) {
            case org.lwjgl.vulkan.VK10.VK_FORMAT_R8_UNORM, org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_UNORM,
                 org.lwjgl.vulkan.VK10.VK_FORMAT_B8G8R8A8_UNORM, org.lwjgl.vulkan.VK10.VK_FORMAT_R16G16B16A16_SFLOAT,
                 org.lwjgl.vulkan.VK10.VK_FORMAT_D32_SFLOAT -> true;
            default -> false;
        };
    }

    public static GpuTexture texture(VulkanImage image) {
        if (image.gpuTexture() instanceof VkTexture texture && !texture.isClosed()) {
            return texture;
        }
        VkTexture texture = new VkTexture(image, "Wrapped " + image.name);
        image.setGpuTexture(texture);
        return texture;
    }
}
