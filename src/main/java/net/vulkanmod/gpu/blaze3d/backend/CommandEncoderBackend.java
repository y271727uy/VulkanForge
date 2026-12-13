package net.vulkanmod.gpu.blaze3d.backend;

import net.vulkanmod.gpu.blaze3d.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalDouble;
import java.util.OptionalInt;

public interface CommandEncoderBackend {
    /** {@code colorTexture == null} means the currently bound framebuffer. */
    RenderPassBackend createRenderPass(@Nullable GpuTextureView colorTexture, OptionalInt clearColor,
                                       @Nullable GpuTextureView depthTexture, OptionalDouble clearDepth);
}
