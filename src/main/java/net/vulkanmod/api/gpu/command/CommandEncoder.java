package net.vulkanmod.api.gpu.command;

import com.mojang.blaze3d.platform.NativeImage;
import net.vulkanmod.api.gpu.buffer.GpuBuffer;
import net.vulkanmod.api.gpu.texture.GpuTexture;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Records transfers and opens render passes, from {@link net.vulkanmod.api.gpu.device.VulkanGpu#createCommandEncoder}.
 * One render pass can be open at a time. Render thread only.
 */
@ApiStatus.Experimental
public interface CommandEncoder extends AutoCloseable {
    void writeToTexture(GpuTexture texture, ByteBuffer pixels, int x, int y, int width, int height);

    void writeToTexture(GpuTexture texture, ByteBuffer pixels, int mipLevel, int x, int y, int width, int height);

    /** Source rows start {@code rowLength} pixels apart (GL's {@code UNPACK_ROW_LENGTH}). */
    void writeToTexture(GpuTexture texture, ByteBuffer pixels, int mipLevel, int x, int y, int width, int height,
                        int rowLength);

    void writeToTexture(GpuTexture texture, NativeImage image, int x, int y);

    void writeToTexture(GpuTexture texture, NativeImage image, int mipLevel, int x, int y);

    /** Runs {@code callback} on the render thread once every texture write recorded so far has reached the GPU. */
    void onTextureWritesComplete(Runnable callback);

    void copyTextureToTexture(GpuTexture source, GpuTexture destination, int srcX, int srcY, int dstX, int dstY,
                              int width, int height);

    void copyTextureToTexture(GpuTexture source, GpuTexture destination, int mipLevel, int srcX, int srcY,
                              int dstX, int dstY, int width, int height);

    void copyTextureToTexture(GpuTexture source, GpuTexture destination, int sourceMipLevel, int destinationMipLevel,
                              int srcX, int srcY, int dstX, int dstY, int width, int height);

    void copyTextureToBuffer(GpuTexture src, GpuBuffer dst, long offset, Runnable onDone,
                             int x, int y, int width, int height);

    void copyTextureToBuffer(GpuTexture src, GpuBuffer dst, long offset, Runnable onDone,
                             int mipLevel, int x, int y, int width, int height);

    void readTexture(GpuTexture source, int mipLevel, int x, int y, int width, int height, ByteBuffer destination);

    void writeToBuffer(GpuBuffer buffer, long offset, ByteBuffer data);

    void pushDebugGroup(Supplier<String> label);

    void popDebugGroup();

    /** A pass into the currently bound framebuffer. */
    RenderPass createRenderPass(Supplier<String> label);

    RenderPass createRenderPass();

    RenderPass createRenderPass(Supplier<String> label, GpuTextureView colorTexture, OptionalInt clearColor);

    RenderPass createRenderPass(Supplier<String> label, GpuTextureView colorTexture, OptionalInt clearColor,
                                @Nullable GpuTextureView depthTexture, OptionalDouble clearDepth);

    @Override
    void close();
}
