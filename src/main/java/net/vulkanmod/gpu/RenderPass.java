package net.vulkanmod.gpu;

import net.vulkanmod.gpu.backend.RenderPassBackend;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * A sequence of draws into one framebuffer. Each draw uses the full state of the current {@link RenderPipeline};
 * state set by a pass is left in place when it closes, as later legacy rendering sets its own.
 * <p>
 * Shader values: the projection ({@link #setProjection}) and the {@link DynamicTransforms} belong to the pass and
 * are not shared with legacy rendering. Unset, a draw takes them from RenderSystem as it is at that draw.
 */
public final class RenderPass implements AutoCloseable {
    private final RenderPassBackend backend;
    private final Runnable onClose;
    private RenderPipeline pipeline;
    private GpuBuffer vertexBuffer;
    private GpuBuffer indexBuffer;
    private VertexFormat.IndexType indexType;
    @Nullable private Matrix4fc projection;
    @Nullable private DynamicTransforms transforms;
    private boolean closed;

    RenderPass(RenderPassBackend backend, Runnable onClose) {
        this.backend = backend;
        this.onClose = onClose;
    }

    /**
     * Clips subsequent draws to a rectangle in target pixels, measured from the lower left.
     * A zero width or height clips all draws.
     */
    public void enableScissor(int x, int y, int width, int height) {
        this.checkOpen();
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Scissor dimensions must be nonnegative");
        }
        this.backend.enableScissor(x, y, width, height);
    }

    /** Draws across the full target until another scissor is set. */
    public void disableScissor() {
        this.checkOpen();
        this.backend.disableScissor();
    }

    public void setPipeline(RenderPipeline pipeline) {
        this.checkOpen();
        this.pipeline = pipeline;
        this.backend.setPipeline(pipeline);
    }

    /**
     * Binds a texture to one of the core shader samplers ({@code Sampler0}..{@code Sampler11}), overriding the
     * RenderSystem texture for draws in this pass; {@code null} goes back to the RenderSystem texture.
     */
    public void bindTexture(String samplerName, @Nullable GpuTextureView view) {
        this.checkOpen();
        int index = samplerIndex(samplerName);
        if (view != null) {
            if (view.isClosed()) {
                throw new IllegalArgumentException("Texture is closed: " + view.texture().label());
            }
            if ((view.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0) {
                throw new IllegalArgumentException("Texture was not created with USAGE_TEXTURE_BINDING: " + view.texture().label());
            }
        }
        this.backend.bindTexture(index, view);
    }

    private static int samplerIndex(String samplerName) {
        if (samplerName.startsWith("Sampler")) {
            try {
                int index = Integer.parseInt(samplerName.substring("Sampler".length()));
                if (index >= 0 && index < 12) {
                    return index;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        throw new IllegalArgumentException("Unknown sampler '" + samplerName + "'; expected Sampler0..Sampler11");
    }

    /** Projection for later draws in this pass ({@code ProjMat}); {@code null} goes back to RenderSystem's. */
    public void setProjection(@Nullable Matrix4fc projection) {
        this.checkOpen();
        this.projection = projection == null ? null : new Matrix4f(projection);
    }

    /** Per-draw values for later draws in this pass; {@code null} goes back to RenderSystem's. */
    public void setTransforms(@Nullable DynamicTransforms transforms) {
        this.checkOpen();
        this.transforms = transforms;
    }

    public void setVertexBuffer(GpuBuffer buffer) {
        this.checkOpen();
        if (buffer.isClosed()) {
            throw new IllegalStateException("Vertex buffer is closed");
        }
        if ((buffer.usage() & GpuBuffer.USAGE_VERTEX) == 0) {
            throw new IllegalArgumentException("Buffer was not created with USAGE_VERTEX");
        }
        this.vertexBuffer = buffer;
        this.backend.setVertexBuffer(buffer);
    }

    /** Index buffer for {@link #drawIndexed}. */
    public void setIndexBuffer(GpuBuffer buffer, VertexFormat.IndexType indexType) {
        this.checkOpen();
        if (buffer.isClosed()) {
            throw new IllegalStateException("Index buffer is closed");
        }
        if ((buffer.usage() & GpuBuffer.USAGE_INDEX) == 0) {
            throw new IllegalArgumentException("Buffer was not created with USAGE_INDEX");
        }
        this.indexBuffer = buffer;
        this.indexType = indexType;
        this.backend.setIndexBuffer(buffer, indexType);
    }

    /**
     * Draws {@code indexCount} indices from {@code firstIndex}, each offset by {@code baseVertex}. Indices address
     * the primitives the mode is drawn as ({@code QUADS} draw as triangles, like vanilla's own index buffers).
     */
    public void drawIndexed(int baseVertex, int firstIndex, int indexCount) {
        this.checkDrawable();
        if (this.indexBuffer == null || this.indexBuffer.isClosed()) {
            throw new IllegalStateException("No usable index buffer set");
        }
        long end = (long) (firstIndex + indexCount) * this.indexType.bytes;
        if (baseVertex < 0 || firstIndex < 0 || indexCount <= 0 || end > this.indexBuffer.size()) {
            throw new IllegalArgumentException("Index range " + firstIndex + "+" + indexCount + " is outside the index buffer");
        }
        this.backend.drawIndexed(baseVertex, firstIndex, indexCount, this.projection(), this.transforms());
    }

    private void checkDrawable() {
        this.checkOpen();
        if (this.pipeline == null) {
            throw new IllegalStateException("No pipeline set");
        }
        if (this.vertexBuffer == null || this.vertexBuffer.isClosed()) {
            throw new IllegalStateException("No usable vertex buffer set");
        }
    }

    private Matrix4fc projection() {
        return this.projection != null ? this.projection : new Matrix4f(RenderSystem.getProjectionMatrix());
    }

    private DynamicTransforms transforms() {
        return this.transforms != null ? this.transforms : DynamicTransforms.fromRenderSystem();
    }

    /** Draws vertices in order; modes without a native primitive (quads...) use generated indices. */
    public void draw(int firstVertex, int vertexCount) {
        this.checkDrawable();
        long end = (long) (firstVertex + vertexCount) * this.pipeline.vertexFormat().getVertexSize();
        if (firstVertex < 0 || vertexCount <= 0 || end > this.vertexBuffer.size()) {
            throw new IllegalArgumentException("Draw range " + firstVertex + "+" + vertexCount + " is outside the vertex buffer");
        }
        this.backend.draw(firstVertex, vertexCount, this.projection(), this.transforms());
    }

    private void checkOpen() {
        if (this.closed) {
            throw new IllegalStateException("Render pass is closed");
        }
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.backend.close();
            this.onClose.run();
        }
    }
}
