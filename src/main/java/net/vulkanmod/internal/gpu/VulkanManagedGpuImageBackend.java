package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.render.texture.SpriteUpdateUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** Production adapter for fixed-size managed RGBA8 images. */
final class VulkanManagedGpuImageBackend implements ManagedGpuImageBackend {
    @Override
    public Object allocate(GpuImageDescriptor descriptor, int usageFlags) {
        VulkanImage.Builder builder = VulkanImage.builder(descriptor.width(), descriptor.height())
                .setFormat(VK10.VK_FORMAT_R8G8B8A8_UNORM)
                .setUsage(usageFlags)
                .setLinearFiltering(true)
                .setClamp(true)
                .setName(descriptor.debugLabel().isBlank() ? "managed-image" : descriptor.debugLabel());
        return builder.createVulkanImage();
    }

    @Override
    public void upload(Object rawImage, ByteBuffer source, Runnable completion) {
        VulkanImage image = (VulkanImage) rawImage;
        ByteBuffer directCopy = source.isDirect() ? source.duplicate() : MemoryUtil.memAlloc(source.remaining());
        try {
            if (!source.isDirect()) {
                directCopy.put(source.duplicate()).flip();
            }
            image.uploadTextureAsync(directCopy);
            SpriteUpdateUtil.addTransitionedLayout(image);
            ImageUploadHelper.INSTANCE.addCompletionCallback(completion);
        } finally {
            if (!source.isDirect()) {
                MemoryUtil.memFree(directCopy);
            }
        }
    }

    @Override
    public void uploadRegion(Object rawImage, int mipLevel, int x, int y, int width, int height,
                             ByteBuffer source, Runnable completion) {
        VulkanImage image = (VulkanImage) rawImage;
        ByteBuffer directCopy = source.isDirect() ? source.duplicate() : MemoryUtil.memAlloc(source.remaining());
        try {
            if (!source.isDirect()) {
                directCopy.put(source.duplicate()).flip();
            }
            image.uploadSubTextureAsync(mipLevel, width, height, x, y,
                    0, 0, 0, directCopy);
            net.vulkanmod.internal.overlay.OverlayManager.recordPartialImageUpload(
                    (long) width * height * 4L);
            // ImageUploadHelper batches this transition with the copy and binds
            // the completion to the same fence; no device-wide idle is needed.
            SpriteUpdateUtil.addTransitionedLayout(image);
            ImageUploadHelper.INSTANCE.addCompletionCallback(completion);
        } finally {
            if (!source.isDirect()) {
                MemoryUtil.memFree(directCopy);
            }
        }
    }

    @Override
    public void retire(Object rawImage) {
        ((VulkanImage) rawImage).free();
    }

    static int usageFlags(GpuImageDescriptor descriptor) {
        int flags = VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK10.VK_IMAGE_USAGE_SAMPLED_BIT;
        if (descriptor.usage().contains(GpuImageUsage.STORAGE)) {
            flags |= VK10.VK_IMAGE_USAGE_STORAGE_BIT;
        }
        // COMPOSITOR_SOURCE intentionally implies sampled access; the public
        // descriptor remains semantic and does not expose Vulkan flags.
        return flags;
    }
}
