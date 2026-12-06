package net.vulkanmod.integration.blaze3d.systems;

import net.vulkanmod.integration.blaze3d.buffers.GpuBuffer;
import net.vulkanmod.integration.blaze3d.buffers.GpuBufferSlice;
import net.vulkanmod.integration.blaze3d.buffers.GpuFence;
import com.mojang.blaze3d.platform.NativeImage;
import net.vulkanmod.integration.blaze3d.textures.GpuTexture;
import net.vulkanmod.integration.blaze3d.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

public interface CommandEncoder {
    RenderPass createRenderPass(Supplier<String> supplier, GpuTextureView colorTexture, OptionalInt clearColor);

    RenderPass createRenderPass(Supplier<String> supplier, GpuTextureView colorTexture, OptionalInt clearColor, @Nullable GpuTextureView depthTexture, OptionalDouble clearDepth);

    void clearColorTexture(GpuTexture colorAttachment, int clearColor);

    void clearColorAndDepthTextures(GpuTexture colorAttachment, int clearColor, GpuTexture depthAttachment, double clearDepth);

    void clearColorAndDepthTextures(GpuTexture colorAttachment, int clearColor, GpuTexture depthAttachment, double clearDepth, int x0, int y0, int width, int height);

    void clearDepthTexture(GpuTexture depthAttachment, double clearDepth);

    void writeToBuffer(GpuBufferSlice gpuBufferSlice, ByteBuffer byteBuffer);

    GpuBuffer.MappedView mapBuffer(GpuBuffer gpuBuffer, boolean readable, boolean writable);

    GpuBuffer.MappedView mapBuffer(GpuBufferSlice gpuBufferSlice, boolean readable, boolean writable);

    void copyToBuffer(GpuBufferSlice source, GpuBufferSlice target);

    void writeToTexture(GpuTexture gpuTexture, NativeImage nativeImage);

    void writeToTexture(GpuTexture gpuTexture, NativeImage nativeImage, int level, int arrayLayer, int xOffset, int yOffset, int width, int height, int unpackSkipPixels, int unpackSkipRows);

    void writeToTexture(GpuTexture gpuTexture, ByteBuffer byteBuffer, NativeImage.Format format, int level, int arrayLayer, int xOffset, int yOffset, int width, int height);

    void copyTextureToBuffer(GpuTexture gpuTexture, GpuBuffer gpuBuffer, int offset, Runnable runnable, int mipLevel);

    void copyTextureToBuffer(GpuTexture gpuTexture, GpuBuffer gpuBuffer, int dstOffset, Runnable runnable, int mipLevel, int xOffset, int yOffset, int width, int height);

    void copyTextureToTexture(GpuTexture source, GpuTexture target, int mipLevel, int dstX, int dstY, int srcX, int srcY, int width, int height);

    GpuFence createFence();

    void presentTexture(GpuTextureView gpuTexture);
}



