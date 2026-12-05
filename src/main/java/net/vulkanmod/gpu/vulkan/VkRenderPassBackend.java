package net.vulkanmod.gpu.vulkan;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gpu.BlendFunction;
import net.vulkanmod.gpu.DepthTestFunction;
import net.vulkanmod.gpu.DynamicTransforms;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.VanillaShaders;
import net.vulkanmod.gpu.backend.RenderPassBackend;
import net.vulkanmod.interfaces.ShaderMixed;
import net.vulkanmod.render.PipelineManager;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import net.vulkanmod.render.vertex.ShaderEntityVertices;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.memory.buffer.IndexBuffer;
import net.vulkanmod.vulkan.memory.buffer.index.AutoIndexBuffer;
import java.util.function.Consumer;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;

import java.util.OptionalDouble;
import java.util.OptionalInt;

import static org.lwjgl.vulkan.VK10.*;

final class VkRenderPassBackend implements RenderPassBackend {
    @Nullable private final VkTarget target;
    @Nullable private final VkGlFramebuffer previousFramebuffer;
    /** False when no frame is being recorded (e.g. minimised): draws are dropped, as VulkanMod does. */
    private final boolean active;
    private final VkTexture[] textures = new VkTexture[12];
    @Nullable private Renderer.Scissor previousScissor;
    private RenderPipeline pipeline;
    private VkGpuBuffer vertexBuffer;
    private VkGpuBuffer indexBuffer;
    private VertexFormat.IndexType indexType;

    /** A pass into the framebuffer VulkanMod currently renders to. */
    VkRenderPassBackend(@Nullable VkTarget target) {
        this.target = null;
        this.previousFramebuffer = null;
        this.active = Renderer.isRecording();
    }

    /** A pass into our own textures; the previous target is resumed when it closes. */
    VkRenderPassBackend(VkTarget target, OptionalInt clearColor, OptionalDouble clearDepth) {
        this.target = target;
        this.previousFramebuffer = VkGlFramebuffer.getBoundFramebuffer();

        this.previousScissor = Renderer.getScissor();
        Renderer renderer = Renderer.getInstance();
        this.active = renderer.beginRenderPass(target.pass(), target.framebuffer);
        if (!this.active) {
            return;
        }
        int width = target.framebuffer.getWidth();
        int height = target.framebuffer.getHeight();
        // Same orientation as VulkanMod's GL framebuffers, so sampled results match the OpenGL backend.
        Renderer.setInvertedViewport(0, 0, width, height);
        Renderer.setScissor(0, 0, width, height);

        if (clearColor.isPresent()) {
            float[] previous = new float[4];
            VRenderSystem.clearColor.get(0, previous);
            int argb = clearColor.getAsInt();
            VRenderSystem.setClearColor((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, (argb >>> 24) / 255.0F);
            Renderer.clearAttachments(GL11.GL_COLOR_BUFFER_BIT, width, height);
            VRenderSystem.setClearColor(previous[0], previous[1], previous[2], previous[3]);
        }
        if (clearDepth.isPresent()) {
            double previous = VRenderSystem.getCompatState().clearDepth();
            VRenderSystem.clearDepth(clearDepth.getAsDouble());
            Renderer.clearAttachments(GL11.GL_DEPTH_BUFFER_BIT, width, height);
            VRenderSystem.clearDepth(previous);
        }
    }

    private void saveScissor() {
        if (this.target == null && this.previousScissor == null) {
            this.previousScissor = Renderer.getScissor();
        }
    }

    @Override
    public void enableScissor(int x, int y, int width, int height) {
        Framebuffer framebuffer = Renderer.getInstance().getBoundFramebuffer();
        if (!this.active || framebuffer == null) {
            return;
        }
        this.saveScissor();
        int left = (int) Math.max(0L, Math.min((long) x, framebuffer.getWidth()));
        int bottom = (int) Math.max(0L, Math.min((long) y, framebuffer.getHeight()));
        int right = (int) Math.max(0L, Math.min((long) x + width, framebuffer.getWidth()));
        int top = (int) Math.max(0L, Math.min((long) y + height, framebuffer.getHeight()));
        int rendererY = Renderer.hasInvertedViewport() ? framebuffer.getHeight() - top : bottom;
        Renderer.setScissor(left, rendererY, right - left, top - bottom);
    }

    @Override
    public void disableScissor() {
        if (this.active) {
            this.saveScissor();
            Renderer.resetScissor();
        }
    }

    @Override
    public void setPipeline(RenderPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @Override
    public void bindTexture(int samplerIndex, GpuTextureView view) {
        this.textures[samplerIndex] = view == null ? null : (VkTexture) view.texture();
    }

    @Override
    public void setVertexBuffer(GpuBuffer buffer) {
        this.vertexBuffer = (VkGpuBuffer) buffer;
    }

    @Override
    public void setIndexBuffer(GpuBuffer buffer, VertexFormat.IndexType indexType) {
        this.indexBuffer = (VkGpuBuffer) buffer;
        this.indexType = indexType;
    }

    @Override
    public void draw(int firstVertex, int vertexCount, Matrix4fc projection, DynamicTransforms transforms) {
        this.record(projection, transforms, graphicsPipeline -> {
            VertexFormat format = this.pipeline.vertexFormat();
            VertexFormat.Mode mode = this.pipeline.vertexFormatMode();
            if (ShaderEntityVertices.extended(graphicsPipeline.getVertexFormat())) {
                // Pipelines with generated tangents need VulkanMod's vertex expansion, done on its streamed path.
                int stride = format.getVertexSize();
                Renderer.getDrawer().draw(this.vertexBuffer.slice(firstVertex * stride, vertexCount * stride), mode, format, vertexCount);
                return;
            }
            VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
            bindVertexBuffer(commandBuffer, this.vertexBuffer.deviceBuffer());
            AutoIndexBuffer autoIndices = Renderer.getDrawer().getAutoIndexBuffer(mode, vertexCount);
            if (autoIndices != null) {
                autoIndices.checkCapacity(vertexCount);
                IndexBuffer indices = autoIndices.getIndexBuffer();
                vkCmdBindIndexBuffer(commandBuffer, indices.getId(), indices.getOffset(), indices.indexType.value);
                vkCmdDrawIndexed(commandBuffer, autoIndices.getIndexCount(vertexCount), 1, 0, firstVertex, 0);
            } else {
                vkCmdDraw(commandBuffer, vertexCount, 1, firstVertex, 0);
            }
        });
    }

    @Override
    public void drawIndexed(int baseVertex, int firstIndex, int indexCount, Matrix4fc projection, DynamicTransforms transforms) {
        this.record(projection, transforms, graphicsPipeline -> {
            if (ShaderEntityVertices.extended(graphicsPipeline.getVertexFormat())) {
                throw new UnsupportedOperationException("Indexed draws with pipeline " + graphicsPipeline.name
                        + " (generated entity tangents) are not supported yet");
            }
            VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
            bindVertexBuffer(commandBuffer, this.vertexBuffer.deviceBuffer());
            vkCmdBindIndexBuffer(commandBuffer, this.indexBuffer.deviceBuffer().getId(), 0,
                    this.indexType == VertexFormat.IndexType.SHORT ? VK_INDEX_TYPE_UINT16 : VK_INDEX_TYPE_UINT32);
            vkCmdDrawIndexed(commandBuffer, indexCount, 1, firstIndex, baseVertex, 0);
        });
    }

    private static void bindVertexBuffer(VkCommandBuffer commandBuffer, Buffer buffer) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            vkCmdBindVertexBuffers(commandBuffer, 0, stack.longs(buffer.getId()), stack.longs(0L));
        }
    }

    /** Binds pipeline, textures and uniforms for one draw, records it, then restores what legacy code had bound. */
    private void record(Matrix4fc projection, DynamicTransforms transforms, Consumer<GraphicsPipeline> drawCommands) {
        if (!this.active) {
            return;
        }
        RenderPipeline pipeline = this.pipeline;
        VertexFormat format = pipeline.vertexFormat();
        VertexFormat.Mode mode = pipeline.vertexFormatMode();
        ShaderInstance shader = VanillaShaders.resolve(pipeline);

        // VulkanMod picks the pipeline variant from the fixed-function state current at bind time.
        applyState(pipeline);
        shader.apply();
        // VulkanMod's apply() refills the shader's matrices and colour from RenderSystem, and pipelines converted
        // from the core shaders read their UBO straight from those shader uniforms: write ours after it.
        VanillaShaders.applyStandardUniforms(shader, mode, projection, transforms);

        GraphicsPipeline graphicsPipeline = ShaderMixed.of(shader).getPipeline();
        if (graphicsPipeline == null) {
            graphicsPipeline = PipelineManager.getImmediatePipeline(format);
        }
        if (graphicsPipeline == null) {
            shader.clear();
            throw new IllegalStateException("No Vulkan pipeline for shader '" + pipeline.shader() + "'");
        }

        VRenderSystem.setPrimitiveTopologyGL(mode.asGLMode);
        // VulkanMod reads uniform values from VRenderSystem (and line width from RenderSystem) when it uploads
        // the UBOs; ours replace them for this draw only.
        VkDrawUniforms saved = VkDrawUniforms.apply(projection, transforms);

        Renderer renderer = Renderer.getInstance();
        renderer.bindGraphicsPipeline(graphicsPipeline);
        VTextureSelector.bindShaderTextures(graphicsPipeline);
        // Override slots for this draw only: VulkanMod's GL texture emulation (binds, uploads) works on these
        // slots too, so they go back to what it had bound afterwards.
        VulkanImage[] overridden = new VulkanImage[this.textures.length];
        for (int i = 0; i < this.textures.length; i++) {
            if (this.textures[i] != null) {
                overridden[i] = VTextureSelector.getBoundTexture(i);
                VTextureSelector.bindTexture(i, this.textures[i].image);
            }
        }
        try {
            renderer.uploadAndBindUBOs(graphicsPipeline);
            drawCommands.accept(graphicsPipeline);
        } finally {
            saved.restore();
            // The shader instance is shared with vanilla: leave it as RenderSystem has it.
            VanillaShaders.applyStandardUniforms(shader, mode, new Matrix4f(RenderSystem.getProjectionMatrix()),
                    DynamicTransforms.fromRenderSystem());
            VanillaShaders.resetChunkOffset(shader);
            for (int i = 0; i < this.textures.length; i++) {
                if (this.textures[i] != null) {
                    VTextureSelector.bindTexture(i, overridden[i]);
                }
            }
            shader.clear();
        }
    }

    private static void applyState(RenderPipeline pipeline) {
        if (pipeline.blendFunction().isPresent()) {
            BlendFunction blend = pipeline.blendFunction().get();
            VRenderSystem.enableBlend();
            VRenderSystem.blendFuncSeparate(blend.sourceColor().value, blend.destColor().value,
                    blend.sourceAlpha().value, blend.destAlpha().value);
        } else {
            VRenderSystem.disableBlend();
        }

        if (pipeline.depthTestFunction() == DepthTestFunction.NO_DEPTH_TEST) {
            VRenderSystem.disableDepthTest();
        } else {
            VRenderSystem.enableDepthTest();
            VRenderSystem.depthFunc(pipeline.depthTestFunction().glFunction());
        }
        VRenderSystem.depthMask(pipeline.writeDepth());
        VRenderSystem.colorMask(pipeline.writeColor(), pipeline.writeColor(), pipeline.writeColor(), pipeline.writeAlpha());

        if (pipeline.cull()) {
            VRenderSystem.enableCull();
        } else {
            VRenderSystem.disableCull();
        }
    }

    @Override
    public void close() {
        if (!this.active) {
            return;
        }
        if (this.target == null) {
            Renderer.restoreScissor(this.previousScissor);
            return;
        }
        this.target.color.initialized = true;
        if (this.target.depth != null) {
            this.target.depth.initialized = true;
        }
        Renderer.getInstance().endRenderPass();
        resume(this.previousFramebuffer);
        Renderer.restoreScissor(this.previousScissor);
    }

    /** Goes back to the GL framebuffer VulkanMod was rendering to, or to its main target. */
    static void resume(@Nullable VkGlFramebuffer previous) {
        if (previous != null) {
            boolean cull = VRenderSystem.getCompatState().cullEnabled();
            try {
                VkGlFramebuffer.beginRendering(previous);
            } finally {
                if (cull) {
                    VRenderSystem.enableCull();
                }
            }
        } else if (Renderer.isRecording()) {
            Renderer.getInstance().getMainPass().rebindMainTarget();
        }
    }
}
