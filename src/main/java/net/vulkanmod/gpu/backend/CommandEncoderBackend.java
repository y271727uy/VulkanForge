package net.vulkanmod.gpu.backend;

import net.vulkanmod.gpu.GpuTextureView;
import org.jetbrains.annotations.Nullable;

import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

public interface CommandEncoderBackend {
    /** {@code colorTexture == null} means the currently bound framebuffer. */
    RenderPassBackend createRenderPass(Supplier<String> label, @Nullable GpuTextureView colorTexture, OptionalInt clearColor,
                                       @Nullable GpuTextureView depthTexture, OptionalDouble clearDepth);
}
