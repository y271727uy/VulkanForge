package net.vulkanmod.mixin.render.vertex;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.vulkanmod.render.LegacyGpuRouting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(BufferUploader.class)
public class BufferUploaderM {
    /**
     * @author
     * @reason Vanilla immediate draws go through the GPU API with transient vertex data, no VertexBuffer per draw.
     */
    @Overwrite
    public static void drawWithShader(BufferBuilder.RenderedBuffer renderedBuffer) {
        RenderSystem.assertOnRenderThread();
        try {
            LegacyGpuRouting.drawImmediate(renderedBuffer, true);
        } finally {
            renderedBuffer.release();
        }
    }

    /**
     * @author
     * @reason Non-shader immediate draws: the GL program runtime may claim them, otherwise they go through the GPU
     * API with the program legacy code bound.
     */
    @Overwrite
    public static void draw(BufferBuilder.RenderedBuffer renderedBuffer) {
        RenderSystem.assertOnRenderThread();
        try {
            if (!net.vulkanmod.integration.opengl.GlProgramRuntime.drawIfSelected(renderedBuffer)) {
                LegacyGpuRouting.drawImmediate(renderedBuffer, false);
            }
        } finally {
            renderedBuffer.release();
        }
    }
}
