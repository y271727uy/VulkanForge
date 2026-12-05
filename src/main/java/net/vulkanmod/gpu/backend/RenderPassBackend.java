package net.vulkanmod.gpu.backend;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.gpu.DynamicTransforms;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTextureView;
import net.vulkanmod.gpu.RenderPipeline;
import org.joml.Matrix4fc;

public interface RenderPassBackend {
    void enableScissor(int x, int y, int width, int height);

    void disableScissor();

    void setPipeline(RenderPipeline pipeline);

    void setVertexBuffer(GpuBuffer buffer);

    /** {@code view == null} clears the override for that sampler. */
    void bindTexture(int samplerIndex, GpuTextureView view);

    /** The shader values are resolved by the facade; a backend must not leave them in shared state. */
    void draw(int firstVertex, int vertexCount, Matrix4fc projection, DynamicTransforms transforms);

    void setIndexBuffer(GpuBuffer buffer, VertexFormat.IndexType indexType);

    void drawIndexed(int baseVertex, int firstIndex, int indexCount, Matrix4fc projection, DynamicTransforms transforms);

    void close();
}
