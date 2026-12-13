package net.vulkanmod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.gpu.blaze3d.systems.CommandEncoder;
import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import net.vulkanmod.gpu.blaze3d.textures.GpuTexture;
import net.vulkanmod.gpu.blaze3d.vulkan.VulkanTextures;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * Sends vanilla's texture uploads ({@code NativeImage._upload}), texture downloads and screenshot readbacks through
 * the GPU API instead of straight to VulkanMod's images. Texture creation, sampling state and lifetime stay with the
 * GL texture registry. On by default on Vulkan; {@code -Dvulkanmod.textureGpuApi=false} restores the direct path.
 */
public final class TextureGpuRouting {
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("vulkanmod.textureGpuApi", "true"))
            && BackendSelection.isVulkan();

    private static CommandEncoder encoder;

    static {
        if (ENABLED) {
            net.vulkanmod.Initializer.LOGGER.info("Vanilla texture uploads and readbacks go through the GPU API");
        }
    }

    private TextureGpuRouting() {
    }

    /** True when this call can go through the API: switched on and on the render thread (not the init phase). */
    public static boolean active() {
        return ENABLED && RenderSystem.isOnRenderThread();
    }

    /**
     * {@link #active()}, for an image that can be written ({@code write}) or read back. Images whose format the
     * GPU API cannot describe (its pixel size would be wrong) and depth images being written stay on the direct path.
     */
    public static boolean active(VulkanImage image, boolean write) {
        return active() && image != null && VulkanTextures.supports(image)
                && !(write && image.format == org.lwjgl.vulkan.VK10.VK_FORMAT_D32_SFLOAT)
                && (image.usage & (write
                ? org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT
                : org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_TRANSFER_SRC_BIT)) != 0;
    }

    private static CommandEncoder encoder() {
        if (encoder == null) {
            encoder = GpuDevice.get().createCommandEncoder();
        }
        return encoder;
    }

    /**
     * Writes a {@code width}x{@code height} region whose first pixel is at the position of {@code pixels} and whose
     * rows are {@code rowLength} pixels apart.
     */
    public static void upload(VulkanImage image, int mipLevel, int x, int y, int width, int height, ByteBuffer pixels,
                              int rowLength) {
        encoder().writeToTexture(VulkanTextures.texture(image), pixels, mipLevel, x, y, width, height, rowLength);
    }

    /** Reads a region of {@code image} to {@code address} as tightly packed rows, waiting for the result. */
    public static void read(VulkanImage image, int mipLevel, int x, int y, int width, int height, long address) {
        GpuTexture texture = VulkanTextures.texture(image);
        long size = (long) width * height * texture.format().bytesPerPixel();
        encoder().readTexture(texture, mipLevel, x, y, width, height, MemoryUtil.memByteBuffer(address, (int) size));
    }
}
