package net.vulkanmod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.gpu.CommandEncoder;
import net.vulkanmod.gpu.GpuDevice;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.gpu.vulkan.VulkanTextures;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Sends the clears and depth copies of vanilla's offscreen render targets through the GPU API. The targets' images
 * stay owned by the GL texture registry and are wrapped; the main target, and binding a target for legacy draws
 * ({@code bindWrite}), are unchanged. Off unless {@code -Dvulkanmod.targetGpuApi=true}; Vulkan only. Each call
 * returns false when it cannot take the API route, so the caller keeps its own path.
 */
public final class TargetGpuRouting {
    public static final boolean ENABLED = Boolean.getBoolean("vulkanmod.targetGpuApi") && BackendSelection.isVulkan();

    private static CommandEncoder encoder;

    static {
        if (ENABLED) {
            net.vulkanmod.Initializer.LOGGER.info("Offscreen render target clears and depth copies go through the GPU API");
        }
    }

    private TargetGpuRouting() {
    }

    private static boolean active() {
        return ENABLED && onRecordingThread();
    }

    private static boolean onRecordingThread() {
        return RenderSystem.isOnRenderThread() && Renderer.isRecording();
    }

    private static CommandEncoder encoder() {
        if (encoder == null) {
            encoder = GpuDevice.get().createCommandEncoder();
        }
        return encoder;
    }

    @Nullable
    private static GpuTexture texture(int glId, int usage) {
        VkGlTexture glTexture = VkGlTexture.getTexture(glId);
        VulkanImage image = glTexture != null ? glTexture.getVulkanImage() : null;
        if (image == null || !VulkanTextures.supports(image)) {
            return null;
        }
        GpuTexture texture = VulkanTextures.texture(image);
        return (texture.usage() & usage) == usage ? texture : null;
    }

    /** {@code RenderTarget.clear}: the colour (RGBA in 0..1) and, with {@code depthId} != 0, depth to 1. */
    public static boolean clear(int colorId, int depthId, float[] rgba) {
        if (!active()) {
            return false;
        }
        GpuTexture color = texture(colorId, GpuTexture.USAGE_RENDER_ATTACHMENT);
        GpuTexture depth = depthId != 0 ? texture(depthId, GpuTexture.USAGE_RENDER_ATTACHMENT) : null;
        if (color == null || color.format().isDepth() || (depthId != 0 && (depth == null || !depth.format().isDepth()))) {
            return false;
        }
        if (depth != null && (depth.width(0) != color.width(0) || depth.height(0) != color.height(0))) {
            return false;
        }
        GpuDevice device = GpuDevice.get();
        GpuTextureView colorView = device.createTextureView(color);
        GpuTextureView depthView = depth != null ? device.createTextureView(depth) : null;
        encoder().createRenderPass(() -> "Clear render target", colorView, OptionalInt.of(argb(rgba)),
                depthView, depth != null ? OptionalDouble.of(1.0) : OptionalDouble.empty()).close();
        return true;
    }

    /** {@code RenderTarget.copyDepthFrom}: the overlapping top-left region of two depth textures of one format. */
    public static boolean copyDepth(int sourceId, int destinationId, int width, int height, boolean sourceIsMain) {
        if (!(ENABLED || (sourceIsMain && PostGpuRouting.supportsTransparency())) || !onRecordingThread()) {
            return false;
        }
        GpuTexture source = texture(sourceId, GpuTexture.USAGE_COPY_SRC);
        GpuTexture destination = texture(destinationId, GpuTexture.USAGE_COPY_DST);
        if (source == null || destination == null || source == destination || source.format() != destination.format()
                || !source.format().isDepth()) {
            return false;
        }
        int w = Math.min(width, Math.min(source.width(0), destination.width(0)));
        int h = Math.min(height, Math.min(source.height(0), destination.height(0)));
        if (w <= 0 || h <= 0) {
            return true;
        }
        encoder().copyTextureToTexture(source, destination, 0, 0, 0, 0, w, h);
        return true;
    }

    public static int argb(float[] rgba) {
        return channel(rgba[3]) << 24 | channel(rgba[0]) << 16 | channel(rgba[1]) << 8 | channel(rgba[2]);
    }

    private static int channel(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 255.0F);
    }
}
