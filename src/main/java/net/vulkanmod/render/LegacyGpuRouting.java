package net.vulkanmod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.gpu.CommandEncoder;
import net.vulkanmod.gpu.DynamicTransforms;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuDevice;
import net.vulkanmod.gpu.LegacyPipelines;
import net.vulkanmod.gpu.RenderPass;
import net.vulkanmod.gpu.RenderPipeline;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;

/**
 * Sends vanilla's immediate draws ({@code BufferUploader}) and vertex buffers ({@code VertexBuffer}) through the
 * GPU API with {@link RenderPipeline.Legacy} pipelines, instead of straight to VulkanMod's renderer. The recorded
 * commands are the same; only the route differs. Off unless {@code -Dvulkanmod.legacyGpuApi=true}, and Vulkan
 * only: the OpenGL backend keeps vanilla's own draw entry points.
 */
public final class LegacyGpuRouting {
    public static final boolean ENABLED = Boolean.getBoolean("vulkanmod.legacyGpuApi") && BackendSelection.isVulkan();

    private static CommandEncoder encoder;

    static {
        if (ENABLED) {
            net.vulkanmod.Initializer.LOGGER.info("Vanilla immediate draws and vertex buffers go through the GPU API");
        }
    }

    private LegacyGpuRouting() {
    }

    private static CommandEncoder encoder() {
        if (encoder == null) {
            encoder = GpuDevice.get().createCommandEncoder();
        }
        return encoder;
    }

    /**
     * {@code BufferUploader.drawWithShader} ({@code withShader}) or {@code BufferUploader.draw}. The caller releases
     * the buffer.
     */
    public static void drawImmediate(BufferBuilder.RenderedBuffer renderedBuffer, boolean withShader) {
        if (!withShader && net.vulkanmod.integration.opengl.GlProgramRuntime.drawIfSelected(renderedBuffer)) return;
        BufferBuilder.DrawState drawState = renderedBuffer.drawState();
        if (drawState.vertexCount() <= 0) {
            return;
        }
        RenderPipeline pipeline;
        if (withShader) {
            ShaderInstance shader = RenderSystem.getShader();
            if (shader == null) {
                return;
            }
            pipeline = LegacyPipelines.of(shader, drawState.format(), drawState.mode());
        } else {
            pipeline = LegacyPipelines.bound(drawState.format(), drawState.mode());
        }
        ByteBuffer indices = null;
        if (!drawState.sequentialIndex() && !drawState.indexOnly()) {
            ByteBuffer explicit = renderedBuffer.indexBuffer();
            indices = explicit != null && explicit.hasRemaining() ? explicit : null;
        }
        try (RenderPass pass = encoder().createRenderPass()) {
            pass.setPipeline(pipeline);
            pass.drawStreamed(renderedBuffer.vertexBuffer(), drawState.vertexCount(), indices, drawState.indexType(),
                    drawState.indexCount());
        }
        net.vulkanmod.dev.CreateFallbackPerfProbe.immediateDraw(
                (long) drawState.vertexCount() * drawState.format().getVertexSize());
    }

    /** The contents of one vanilla {@code VertexBuffer}. */
    public static final class Mesh {
        private final boolean dynamic;
        @Nullable private GpuBuffer vertices;
        @Nullable private GpuBuffer indices;
        private VertexFormat format;
        private VertexFormat.Mode mode;
        private VertexFormat.IndexType indexType;
        private int vertexCount;
        private int indexCount;

        public Mesh(boolean dynamic) {
            this.dynamic = dynamic;
        }

        /** {@code VertexBuffer.upload}; the caller releases the buffer. */
        public void upload(BufferBuilder.RenderedBuffer renderedBuffer) {
            BufferBuilder.DrawState drawState = renderedBuffer.drawState();
            GpuDevice device = GpuDevice.get();
            if (!drawState.indexOnly()) {
                // An index-only upload (a re-sort) keeps the vertices.
                this.releaseVertices();
                this.format = drawState.format();
                this.mode = drawState.mode();
                this.vertexCount = drawState.vertexCount();
                if (this.vertexCount > 0) {
                    int usage = GpuBuffer.USAGE_VERTEX | (this.dynamic ? GpuBuffer.USAGE_STREAM : 0);
                    this.vertices = device.createBuffer(() -> "VertexBuffer", usage, renderedBuffer.vertexBuffer());
                }
            }
            this.releaseIndices();
            this.indexCount = drawState.indexCount();
            this.indexType = drawState.indexType();
            if (this.vertices == null) {
                this.vertexCount = 0;
                return;
            }
            if (!drawState.sequentialIndex()) {
                ByteBuffer explicit = renderedBuffer.indexBuffer();
                if (explicit != null && explicit.hasRemaining()) {
                    this.indices = device.createBuffer(() -> "VertexBuffer indices", GpuBuffer.USAGE_INDEX, explicit);
                }
            }
        }

        /** {@code VertexBuffer.drawWithShader}: draws with {@code shader} and the given matrices. */
        public void drawWithShader(Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
            if (this.vertexCount == 0) {
                return;
            }
            RenderSystem.setShader(() -> shader);
            this.draw(LegacyPipelines.of(shader, this.format, this.mode), modelView, projection);
        }

        /** {@code VertexBuffer.draw}: draws with the program legacy code bound. */
        public void draw() {
            if (this.vertexCount == 0) {
                return;
            }
            this.draw(LegacyPipelines.bound(this.format, this.mode), null, null);
        }

        private void draw(RenderPipeline pipeline, @Nullable Matrix4f modelView, @Nullable Matrix4f projection) {
            try (RenderPass pass = encoder().createRenderPass()) {
                pass.setPipeline(pipeline);
                if (projection != null) {
                    pass.setProjection(projection);
                }
                if (modelView != null) {
                    pass.setTransforms(DynamicTransforms.of(modelView));
                }
                pass.setVertexBuffer(this.vertices);
                if (this.indices != null) {
                    pass.setIndexBuffer(this.indices, this.indexType);
                    pass.drawIndexed(0, 0, this.indexCount, 1);
                } else {
                    pass.draw(0, this.vertexCount, 1);
                }
            }
        }

        private void releaseBuffers() {
            this.releaseVertices();
            this.releaseIndices();
        }

        private void releaseVertices() {
            if (this.vertices != null) {
                this.vertices.close();
                this.vertices = null;
            }
        }

        private void releaseIndices() {
            if (this.indices != null) {
                this.indices.close();
                this.indices = null;
            }
        }

        /** {@code VertexBuffer.close}. */
        public void close() {
            this.releaseBuffers();
            this.vertexCount = 0;
        }
    }
}
