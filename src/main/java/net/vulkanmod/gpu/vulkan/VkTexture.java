package net.vulkanmod.gpu.vulkan;

import net.vulkanmod.gpu.AddressMode;
import net.vulkanmod.gpu.FilterMode;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.vulkan.texture.SamplerManager;
import net.vulkanmod.gpu.TextureFormat;
import net.vulkanmod.vulkan.texture.VulkanImage;

import static org.lwjgl.vulkan.VK10.*;

final class VkTexture extends GpuTexture {
    final VulkanImage image;
    private final VkDeviceBackend device;
    /** Whether the image has defined contents (it starts in an undefined layout). */
    boolean initialized;
    private boolean closed;

    VkTexture(VkDeviceBackend device, String label, int usage, TextureFormat format, int width, int height) {
        super(label, usage, format, width, height);
        this.device = device;
        if (format == TextureFormat.DEPTH32F) {
            this.image = VulkanImage.createDepthImage(VK_FORMAT_D32_SFLOAT, width, height,
                    VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT
                            | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT, false, true);
        } else {
            this.image = VulkanImage.builder(width, height)
                    .setName(label)
                    .setFormat(VK_FORMAT_R8G8B8A8_UNORM)
                    .setUsage(VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT
                            | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT)
                    .setLinearFiltering(false)
                    .setClamp(true)
                    .createVulkanImage();
        }
    }

    @Override
    protected void applySampler() {
        int minFilter = this.minFilter() == FilterMode.LINEAR ? VK_FILTER_LINEAR : VK_FILTER_NEAREST;
        int magFilter = this.magFilter() == FilterMode.LINEAR ? VK_FILTER_LINEAR : VK_FILTER_NEAREST;
        this.image.setSampler(SamplerManager.getSampler(address(this.addressModeU()), address(this.addressModeV()),
                minFilter, magFilter, VK_SAMPLER_MIPMAP_MODE_NEAREST, 0.0F, false, 0.0F, -1));
    }

    private static int address(AddressMode mode) {
        return mode == AddressMode.REPEAT ? VK_SAMPLER_ADDRESS_MODE_REPEAT : VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.device.onTextureClosed(this);
            this.image.free();
        }
    }
}
