package net.vulkanmod.gpu.blaze3d.backend;

import net.vulkanmod.api.gpu.texture.GpuTextureView;
import org.jetbrains.annotations.Nullable;

/** The game's main colour image and depth buffer as attachments, borrowed for the current frame. */
public record MainTargets(GpuTextureView color, @Nullable GpuTextureView depth) {
}
