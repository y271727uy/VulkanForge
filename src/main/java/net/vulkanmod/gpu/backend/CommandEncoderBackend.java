package net.vulkanmod.gpu.backend;

import net.vulkanmod.gpu.GpuTextureView;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalDouble;
import java.util.OptionalInt;

public interface CommandEncoderBackend {
    /** {@code colorTexture == null} means the currently bound framebuffer. */
    RenderPassBackend createRenderPass(@Nullable GpuTextureView colorTexture, OptionalInt clearColor,
                                       @Nullable GpuTextureView depthTexture, OptionalDouble clearDepth);
}
