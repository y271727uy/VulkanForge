package net.vulkanmod.api.gpu.command;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.api.gpu.buffer.GpuBuffer;
import net.vulkanmod.api.gpu.pipeline.RenderPipeline;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Supplier;

/** Draws into the pass's attachments; opened by {@link CommandEncoder#createRenderPass} and closed by the caller. */
@ApiStatus.Experimental
public interface RenderPass extends AutoCloseable {
    void enableScissor(int x, int y, int width, int height);

    void disableScissor();

    void pushDebugGroup(Supplier<String> label);

    void popDebugGroup();

    void setPipeline(RenderPipeline pipeline);

    void bindTexture(String samplerName, @Nullable GpuTextureView view);

    void bindStorageBuffer(String name, @Nullable GpuBuffer buffer);

    void setUniform(String name, float... values);

    void setUniform(String name, int value);

    void setUniform(String name, Matrix4fc value);

    void setProjection(@Nullable Matrix4fc projection);

    void setTransforms(@Nullable DynamicTransforms transforms);

    void setVertexBuffer(GpuBuffer buffer);

    void setIndexBuffer(GpuBuffer buffer, VertexFormat.IndexType indexType);

    void drawIndexed(int baseVertex, int firstIndex, int indexCount);

    void drawIndexed(int baseVertex, int firstIndex, int indexCount, int instanceCount);

    void drawMultipleIndexed(List<IndexedDraw> draws);

    void draw(int firstVertex, int vertexCount);

    void draw(int firstVertex, int vertexCount, int instanceCount);

    void drawStreamed(ByteBuffer vertices, int vertexCount, @Nullable ByteBuffer indices,
                      VertexFormat.IndexType indexType, int indexCount);

    @Override
    void close();
}
