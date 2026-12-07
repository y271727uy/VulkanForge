package net.vulkanmod.mixin.render.vertex;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.gl.VkGlProgram;
import net.vulkanmod.interfaces.ShaderMixed;
import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.nio.ByteBuffer;

@Mixin(BufferUploader.class)
public class BufferUploaderM {
    /**
     * @author
     * @reason Emulate upstream transient immediate uploads on 1.20.1 without allocating a new VertexBuffer-backed Vulkan buffer for every draw.
     */
    @Overwrite
    public static void drawWithShader(BufferBuilder.RenderedBuffer renderedBuffer) {
        RenderSystem.assertOnRenderThread();

        if (net.vulkanmod.render.LegacyGpuRouting.ENABLED) {
            try {
                net.vulkanmod.render.LegacyGpuRouting.drawImmediate(renderedBuffer, true);
            } finally {
                renderedBuffer.release();
            }
            return;
        }

        try {
            BufferBuilder.DrawState drawState = renderedBuffer.drawState();
            if (drawState.vertexCount() <= 0) {
                return;
            }

            ShaderInstance shader = RenderSystem.getShader();
            if (shader == null) {
                return;
            }

            net.vulkanmod.gpu.VanillaShaders.applyRenderSystemSamplers(shader);
            net.vulkanmod.gpu.VanillaShaders.applyRenderSystemUniforms(shader);
            shader.apply();

            GraphicsPipeline pipeline = ShaderMixed.of(shader).getPipeline();
            VkGlProgram program = VkGlProgram.getBoundProgram();
            if (pipeline == null && program != null && program.getPipeline() instanceof GraphicsPipeline graphicsPipeline) {
                pipeline = graphicsPipeline;
            }

            if (pipeline == null) {
                pipeline = PipelineManager.getImmediatePipeline(drawState.format());
            }

            if (pipeline == null) {
                shader.clear();
                return;
            }

            VRenderSystem.applyModelViewMatrix(RenderSystem.getModelViewMatrix());
            VRenderSystem.applyProjectionMatrix(RenderSystem.getProjectionMatrix());
            VRenderSystem.calculateMVP();
            net.vulkanmod.dev.GuiFinalAudit.draw(shader.getName(), pipeline);
            VRenderSystem.setPrimitiveTopologyGL(drawState.mode().asGLMode);

            Renderer renderer = Renderer.getInstance();
            renderer.bindGraphicsPipeline(pipeline);
            if (pipeline != ShaderMixed.of(shader).getPipeline()) {
                VTextureSelector.bindShaderTextures(pipeline);
            }
            renderer.uploadAndBindUBOs(pipeline);

                ByteBuffer explicitIndexBuffer = vulkanmod$getExplicitIndexBuffer(renderedBuffer, drawState);
            Renderer.getDrawer().draw(
                    renderedBuffer.vertexBuffer(),
                    explicitIndexBuffer,
                    drawState.mode(),
                    drawState.format(),
                    drawState.vertexCount(),
                    drawState.indexCount(),
                    drawState.indexType()
            );
            net.vulkanmod.dev.CreateFallbackPerfProbe.immediateDraw(
                    (long) drawState.vertexCount() * drawState.format().getVertexSize());

            shader.clear();
        }
        finally {
            renderedBuffer.release();
        }
    }

    /**
     * @author
     * @reason Keep immediate non-shader draws transient on 1.20.1 instead of allocating throwaway VertexBuffer-backed Vulkan buffers.
     */
    @Overwrite
    public static void draw(BufferBuilder.RenderedBuffer renderedBuffer) {
        RenderSystem.assertOnRenderThread();

        try {
            if (net.vulkanmod.integration.opengl.GlProgramRuntime.drawIfSelected(renderedBuffer)) {
                renderedBuffer.release();
                return;
            }
        } catch (RuntimeException | Error failure) {
            renderedBuffer.release();
            throw failure;
        }

        if (net.vulkanmod.render.LegacyGpuRouting.ENABLED) {
            try {
                net.vulkanmod.render.LegacyGpuRouting.drawImmediate(renderedBuffer, false);
            } finally {
                renderedBuffer.release();
            }
            return;
        }

        try {
            BufferBuilder.DrawState drawState = renderedBuffer.drawState();
            if (drawState.vertexCount() <= 0) {
                return;
            }

            Renderer renderer = Renderer.getInstance();
            if (!(renderer.getBoundPipeline() instanceof GraphicsPipeline pipeline)) {
                return;
            }

            // Explicit ShaderInstance.apply() (or a direct pipeline bind) selects
            // the program. Do not guess from RenderSystem.getShader() or apply it
            // again: framebuffer callers own their matrices, color and alpha.
            VRenderSystem.setPrimitiveTopologyGL(drawState.mode().asGLMode);
            renderer.bindGraphicsPipeline(pipeline);
            // apply() prepared shader images; direct pipeline callers (post
            // effects) prepare selectors themselves, not RenderSystem's array.
            renderer.uploadAndBindUBOs(pipeline);

                ByteBuffer explicitIndexBuffer = vulkanmod$getExplicitIndexBuffer(renderedBuffer, drawState);
            Renderer.getDrawer().draw(
                    renderedBuffer.vertexBuffer(),
                    explicitIndexBuffer,
                    drawState.mode(),
                    drawState.format(),
                    drawState.vertexCount(),
                    drawState.indexCount(),
                    drawState.indexType()
            );
            net.vulkanmod.dev.CreateFallbackPerfProbe.immediateDraw(
                    (long) drawState.vertexCount() * drawState.format().getVertexSize());
        } finally {
            renderedBuffer.release();
        }
    }

    private static ByteBuffer vulkanmod$getExplicitIndexBuffer(BufferBuilder.RenderedBuffer renderedBuffer, BufferBuilder.DrawState drawState) {
        if (drawState.sequentialIndex() || drawState.indexOnly()) {
            return null;
        }

        ByteBuffer explicitIndexBuffer = renderedBuffer.indexBuffer();
        return explicitIndexBuffer != null && explicitIndexBuffer.hasRemaining() ? explicitIndexBuffer : null;
    }

}
