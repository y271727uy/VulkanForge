package net.vulkanmod.vulkan.util;

import net.vulkanmod.compat.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.vulkanmod.compat.blaze3d.systems.CommandEncoder;
import net.vulkanmod.compat.blaze3d.textures.GpuTexture;
import net.vulkanmod.compat.blaze3d.textures.TextureFormat;
import net.vulkanmod.compat.minecraft.util.ARGB;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.render.engine.VkGpuDevice;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.vulkan.VK10;

public abstract class ScreenshotUtil {

    public static NativeImage takeScreenshot(RenderTarget renderTarget) {
        return takeScreenshot(renderTarget, 1);
    }

    public static NativeImage takeScreenshot(Framebuffer framebuffer) {
        if (framebuffer == null || framebuffer.getColorAttachment() == null) {
            throw new IllegalStateException("Tried to capture screenshot of an incomplete framebuffer");
        }

        return takeScreenshot(framebuffer.getColorAttachment(), framebuffer.getWidth(), framebuffer.getHeight(), 1);
    }

    @SuppressWarnings("resource")
    public static NativeImage takeScreenshot(RenderTarget renderTarget, int mipLevel) {
        int width = renderTarget.width;
        int height = renderTarget.height;
        if (width <= 0 || height <= 0) {
            throw new IllegalStateException("Tried to capture screenshot of an empty framebuffer");
        }

        VkGlTexture colorTexture = VkGlTexture.getTexture(renderTarget.getColorTextureId());
        var vulkanImage = colorTexture != null ? colorTexture.getVulkanImage() : null;
        return takeScreenshot(vulkanImage, width, height, mipLevel);
    }

    @SuppressWarnings("resource")
    public static NativeImage takeScreenshot(VulkanImage vulkanImage, int width, int height, int mipLevel) {
        return takeScreenshot(vulkanImage, width, height, mipLevel, true);
    }

    @SuppressWarnings("resource")
    public static NativeImage takeScreenshot(VulkanImage vulkanImage, int width, int height, int mipLevel, boolean flushRenderer) {
        GpuTexture gpuTexture = vulkanImage != null
                ? getRenderDevice().gpuTextureFromVulkanImage(vulkanImage)
                : null;
        if (gpuTexture == null) {
            throw new IllegalStateException("Tried to capture screenshot of an incomplete framebuffer");
        } else {
            // Need to submit and wait cmds if screenshot was requested
            // before the end of the frame
            Renderer renderer = Renderer.getInstance();
            if (flushRenderer && renderer != null) {
                renderer.flushCmds();
            }

            int pixelSize = TextureFormat.RGBA8.pixelSize();
            VkGpuDevice device = getRenderDevice();
            GpuBuffer gpuBuffer = device
                                              .createBuffer(() -> "Screenshot buffer", 9, width * height * pixelSize);
            CommandEncoder commandEncoder = device.createCommandEncoder();
            NativeImage[] captured = new NativeImage[1];
            commandEncoder.copyTextureToBuffer(gpuTexture, gpuBuffer, 0, () -> {
                try (GpuBuffer.MappedView readView = commandEncoder.mapBuffer(gpuBuffer, true, false)) {
                    NativeImage nativeImage = new NativeImage(width, height, false);
                    boolean isBgraFormat = vulkanImage.format == VK10.VK_FORMAT_B8G8R8A8_UNORM;

                    int size = mipLevel * mipLevel;

                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {

                            if (mipLevel == 1) {
                                int color = readView.data().getInt((x + y * width) * pixelSize);

                                if (isBgraFormat) {
                                    color = ColorUtil.BGRAtoRGBA(color);
                                }

                                nativeImage.setPixelRGBA(x, y, color | 0xFF000000);
                            } else {
                                int red = 0;
                                int green = 0;
                                int blue = 0;

                                for (int x1 = 0; x1 < mipLevel; x1++) {
                                    for (int y1 = 0; y1 < mipLevel; y1++) {
                                        int color = readView.data().getInt(((x + x1) + (y + y1) * width) * pixelSize);

                                        if (isBgraFormat) {
                                            color = ColorUtil.BGRAtoRGBA(color);
                                        }

                                        red += ARGB.red(color);
                                        green += ARGB.green(color);
                                        blue += ARGB.blue(color);
                                    }
                                }

                                nativeImage.setPixelRGBA(x, y, ARGB.color(255, red / size, green / size, blue / size));
                            }
                        }
                    }

                    captured[0] = nativeImage;
                }

                try {
                    gpuBuffer.close();
                } catch (Exception e) {
                    throw new RuntimeException("Failed to close screenshot buffer", e);
                }
            }, 0);

            if (captured[0] == null) {
                throw new IllegalStateException("Screenshot capture did not produce an image");
            }

            return captured[0];
        }
    }

    private static VkGpuDevice getRenderDevice() {
        VkGpuDevice device = VkGpuDevice.getActive();
        if (device == null) {
            throw new IllegalStateException("Unable to resolve Vulkan render device");
        }

        return device;
    }
}
