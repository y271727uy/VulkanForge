package net.vulkanmod.api.gpu.device;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.api.gpu.buffer.GpuBuffer;
import net.vulkanmod.api.gpu.command.CommandEncoder;
import net.vulkanmod.api.gpu.pipeline.RenderPipeline;
import net.vulkanmod.api.gpu.texture.GpuTexture;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import net.vulkanmod.api.gpu.texture.TextureFormat;
import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.function.Supplier;

/**
 * Public GPU API: one set of calls for the OpenGL and the Vulkan backend.
 *
 * <p><b>Experimental:</b> may still change between minor API versions. Call on the render thread, when
 * {@link #isAvailable()}. Buffers, textures and custom pipelines belong to the caller, who must close them; they are
 * not tracked per addon.</p>
 */
@ApiStatus.Experimental
public final class VulkanGpu {
    private VulkanGpu() {
    }

    /** On the render thread, with the renderer running (not before it starts or after shutdown). */
    public static boolean isAvailable() {
        return RenderSystem.isOnRenderThread() && GpuDevice.isRunning();
    }

    public static GpuDeviceInfo deviceInfo() {
        return GpuDevice.getDeviceInfo();
    }

    public static String backendName() {
        return device().getBackendName();
    }

    public static boolean supportsStorageBuffers() {
        return device().supportsStorageBuffers();
    }

    public static boolean supportsDebugGroups() {
        return device().supportsDebugGroups();
    }

    public static CommandEncoder createCommandEncoder() {
        return device().createCommandEncoder();
    }

    public static GpuTexture createTexture(@Nullable String label, int usage, TextureFormat format, int width, int height) {
        return device().createTexture(label, usage, format, width, height);
    }

    public static GpuTexture createTexture(@Nullable String label, int usage, TextureFormat format, int width, int height,
                                           int mipLevels) {
        return device().createTexture(label, usage, format, width, height, mipLevels);
    }

    public static GpuTextureView createTextureView(GpuTexture texture) {
        return device().createTextureView(net.vulkanmod.gpu.blaze3d.textures.GpuTexture.of(texture));
    }

    public static GpuTextureView createTextureView(GpuTexture texture, int baseMipLevel, int mipLevelCount) {
        return device().createTextureView(net.vulkanmod.gpu.blaze3d.textures.GpuTexture.of(texture),
                baseMipLevel, mipLevelCount);
    }

    public static GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, ByteBuffer data) {
        return device().createBuffer(label, usage, data);
    }

    public static GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, int size) {
        return device().createBuffer(label, usage, size);
    }

    /** Compiles a custom pipeline ahead of its first draw; {@code false} if it failed to compile. */
    public static boolean preparePipeline(RenderPipeline pipeline) {
        return device().preparePipeline(pipeline);
    }

    /** Releases a custom pipeline compiled by the device. */
    public static void discardPipeline(RenderPipeline pipeline) {
        GpuDevice.discardPipeline(pipeline);
    }

    private static GpuDevice device() {
        if (!isAvailable()) {
            throw new IllegalStateException(RenderSystem.isOnRenderThread()
                    ? "The VulkanMod GPU API is unavailable before the renderer starts or after shutdown"
                    : "The VulkanMod GPU API can only be used on the render thread");
        }
        return GpuDevice.get();
    }
}
