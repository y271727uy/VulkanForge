package net.vulkanmod.gpu.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.gpu.BlendFunction;
import net.vulkanmod.gpu.DepthTestFunction;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.VanillaShaders;
import net.vulkanmod.gpu.backend.DrawUniforms;
import net.vulkanmod.gpu.backend.RenderPassBackend;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.util.OptionalDouble;
import java.util.OptionalInt;

final class GlRenderPass implements RenderPassBackend {
    private final GlDeviceBackend device;
    private final boolean targeted;
    private final int previousFramebuffer;
    private final int[] previousViewport = new int[4];
    private int[] previousScissor;
    private boolean previousScissorEnabled;
    private final GpuTextureView[] textures = new GpuTextureView[12];
    private final GlTexture colorTexture;
    private final GlTexture depthTexture;
    private RenderPipeline pipeline;
    private GlBuffer vertexBuffer;
    private GlBuffer indexBuffer;
    private VertexFormat.IndexType indexType;

    GlRenderPass(GlDeviceBackend device, @Nullable GpuTextureView color, OptionalInt clearColor,
                 @Nullable GpuTextureView depth, OptionalDouble clearDepth) {
        this.device = device;
        this.colorTexture = color == null ? null : (GlTexture) color.texture();
        this.depthTexture = depth == null ? null : (GlTexture) depth.texture();
        this.targeted = color != null;
        if (!this.targeted) {
            this.previousFramebuffer = 0;
            return;
        }

        this.previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.previousViewport);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, device.framebuffer(color, depth));
        this.disableScissor();
        GlStateManager._viewport(0, 0, color.width(), color.height());

        int mask = 0;
        if (clearColor.isPresent()) {
            int argb = clearColor.getAsInt();
            RenderSystem.clearColor((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, (argb >>> 24) / 255.0F);
            GlStateManager._colorMask(true, true, true, true);
            mask |= GL11.GL_COLOR_BUFFER_BIT;
        }
        if (clearDepth.isPresent()) {
            RenderSystem.clearDepth(clearDepth.getAsDouble());
            GlStateManager._depthMask(true);
            mask |= GL11.GL_DEPTH_BUFFER_BIT;
        }
        if (mask != 0) {
            RenderSystem.clear(mask, Minecraft.ON_OSX);
        }
    }

    private void saveScissor() {
        if (this.previousScissor == null) {
            this.previousScissorEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            this.previousScissor = new int[4];
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, this.previousScissor);
        }
    }

    @Override
    public void enableScissor(int x, int y, int width, int height) {
        this.saveScissor();
        RenderSystem.enableScissor(x, y, width, height);
    }

    @Override
    public void disableScissor() {
        this.saveScissor();
        RenderSystem.disableScissor();
    }

    @Override
    public void setPipeline(RenderPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @Override
    public void bindTexture(int samplerIndex, GpuTextureView view) {
        this.textures[samplerIndex] = view;
    }

    @Override
    public void setVertexBuffer(GpuBuffer buffer) {
        this.vertexBuffer = (GlBuffer) buffer;
    }

    @Override
    public void setIndexBuffer(GpuBuffer buffer, VertexFormat.IndexType indexType) {
        this.indexBuffer = (GlBuffer) buffer;
        this.indexType = indexType;
    }

    @Override
    public void draw(int firstVertex, int vertexCount, DrawUniforms uniforms) {
        VertexFormat.Mode mode = this.pipeline.vertexFormatMode();
        int indexCount = mode.indexCount(vertexCount);
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(mode);
        this.draw(uniforms, () -> {
            indices.bind(indexCount);
            GL32.glDrawElementsBaseVertex(mode.asGLMode, indexCount, indices.type().asGLType, 0L, firstVertex);
        });
    }

    @Override
    public void drawIndexed(int baseVertex, int firstIndex, int indexCount, DrawUniforms uniforms) {
        this.draw(uniforms, () -> {
            GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, this.indexBuffer.id);
            GL32.glDrawElementsBaseVertex(this.pipeline.vertexFormatMode().asGLMode, indexCount, this.indexType.asGLType,
                    (long) firstIndex * this.indexType.bytes, baseVertex);
        });
    }

    private void draw(DrawUniforms uniforms, Runnable commands) {
        RenderPipeline pipeline = this.pipeline;
        GlProgram program = pipeline.isCustom() ? this.device.program(pipeline) : null;
        if (pipeline.isCustom() && program == null) {
            return; // failed to compile, already reported
        }
        int[] textureIds = new int[this.textures.length];
        for (int i = 0; i < this.textures.length; i++) {
            GpuTextureView view = this.textures[i];
            if (view != null) {
                textureIds[i] = ((GlTexture) view.texture()).samplingId(view);
            }
        }
        applyState(pipeline);
        try {
            if (pipeline.isCustom()) {
                program.draw(uniforms.custom(), textureIds, () -> this.drawVertices(commands));
            } else {
                ShaderInstance shader = VanillaShaders.resolve(pipeline);
                VanillaShaders.applyStandardUniforms(shader, pipeline.vertexFormatMode(), uniforms.projection(), uniforms.transforms());
                VanillaShaders.applyRenderSystemSamplers(shader);
                for (int i = 0; i < textureIds.length; i++) {
                    if (textureIds[i] != 0) {
                        shader.setSampler("Sampler" + i, textureIds[i]);
                    }
                }
                try {
                    shader.apply();
                    this.drawVertices(commands);
                } finally {
                    shader.clear();
                    VanillaShaders.resetChunkOffset(shader);
                    VanillaShaders.applyRenderSystemSamplers(shader);
                }
            }
        } finally {
            // Vanilla tracks the bound vertex array; make it rebind on its next draw.
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(0);
        }
    }

    private void drawVertices(Runnable commands) {
        VertexFormat format = this.pipeline.vertexFormat();
        GlStateManager._glBindVertexArray(this.device.vertexArray(format));
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vertexBuffer.id);
        format.setupBufferState();
        commands.run();
    }

    private static void applyState(RenderPipeline pipeline) {
        if (pipeline.blendFunction().isPresent()) {
            BlendFunction blend = pipeline.blendFunction().get();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(blend.sourceColor(), blend.destColor(), blend.sourceAlpha(), blend.destAlpha());
        } else {
            RenderSystem.disableBlend();
        }

        if (pipeline.depthTestFunction() == DepthTestFunction.NO_DEPTH_TEST) {
            RenderSystem.disableDepthTest();
        } else {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(pipeline.depthTestFunction().glFunction());
        }
        RenderSystem.depthMask(pipeline.writeDepth());
        RenderSystem.colorMask(pipeline.writeColor(), pipeline.writeColor(), pipeline.writeColor(), pipeline.writeAlpha());

        if (pipeline.cull()) {
            RenderSystem.enableCull();
        } else {
            RenderSystem.disableCull();
        }
    }

    @Override
    public void close() {
        if (this.colorTexture != null) {
            this.colorTexture.markWritten();
        }
        if (this.depthTexture != null) {
            this.depthTexture.markWritten();
        }
        if (this.previousScissor != null) {
            int[] box = this.previousScissor;
            GlStateManager._scissorBox(box[0], box[1], box[2], box[3]);
            if (this.previousScissorEnabled) {
                GlStateManager._enableScissorTest();
            } else {
                RenderSystem.disableScissor();
            }
        }
        if (this.targeted) {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.previousFramebuffer);
            GlStateManager._viewport(this.previousViewport[0], this.previousViewport[1], this.previousViewport[2], this.previousViewport[3]);
        }
    }
}
