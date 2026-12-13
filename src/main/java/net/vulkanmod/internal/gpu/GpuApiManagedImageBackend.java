package net.vulkanmod.internal.gpu;

import net.vulkanmod.api.gpu.GpuImageDescriptor;
import net.vulkanmod.api.gpu.GpuImageUsage;
import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import net.vulkanmod.gpu.blaze3d.textures.AddressMode;
import net.vulkanmod.gpu.blaze3d.textures.FilterMode;
import net.vulkanmod.gpu.blaze3d.textures.GpuTexture;
import net.vulkanmod.gpu.blaze3d.textures.TextureFormat;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** Production backend for managed RGBA8 images: each image is a {@link GpuTexture} of the GPU API. */
final class GpuApiManagedImageBackend implements ManagedGpuImageBackend {
    @Override
    public Object allocate(GpuImageDescriptor descriptor, int usageFlags) {
        GpuTexture texture = GpuDevice.get().createTexture(
                descriptor.debugLabel().isBlank() ? "managed-image" : descriptor.debugLabel(),
                usageFlags, TextureFormat.RGBA8, descriptor.width(), descriptor.height());
        texture.setTextureFilter(FilterMode.LINEAR, FilterMode.LINEAR);
        texture.setAddressMode(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE);
        return texture;
    }

    @Override
    public void upload(Object rawImage, ByteBuffer source, Runnable completion) {
        GpuTexture texture = (GpuTexture) rawImage;
        write(texture, 0, 0, 0, texture.width(), texture.height(), source, completion);
    }

    @Override
    public void uploadRegion(Object rawImage, int mipLevel, int x, int y, int width, int height,
                             ByteBuffer source, Runnable completion) {
        write((GpuTexture) rawImage, mipLevel, x, y, width, height, source, completion);
        net.vulkanmod.internal.overlay.OverlayManager.recordPartialImageUpload((long) width * height * 4L);
    }

    private static void write(GpuTexture texture, int mipLevel, int x, int y, int width, int height,
                              ByteBuffer source, Runnable completion) {
        ByteBuffer direct = source.isDirect() ? source.duplicate() : MemoryUtil.memAlloc(source.remaining());
        try {
            if (!source.isDirect()) {
                direct.put(source.duplicate()).flip();
            }
            var encoder = GpuDevice.get().createCommandEncoder();
            encoder.writeToTexture(texture, direct, mipLevel, x, y, width, height);
            // Registered after the write: an upload-batch rollover may submit an older batch.
            encoder.onTextureWritesComplete(completion);
        } finally {
            if (!source.isDirect()) {
                MemoryUtil.memFree(direct);
            }
        }
    }

    @Override
    public void retire(Object rawImage) {
        ((GpuTexture) rawImage).close();
    }

    static int usageFlags(GpuImageDescriptor descriptor) {
        // COMPOSITOR_SOURCE implies sampled access; the public descriptor stays semantic.
        int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
        if (descriptor.usage().contains(GpuImageUsage.STORAGE)) {
            usage |= GpuTexture.USAGE_STORAGE;
        }
        return usage;
    }
}
