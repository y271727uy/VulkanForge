package net.vulkanmod.integration.blaze3d.systems;

import net.vulkanmod.integration.blaze3d.buffers.GpuBuffer;
import net.vulkanmod.integration.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.vulkanmod.integration.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

public interface RenderPass extends AutoCloseable {
    void pushDebugGroup(Supplier<String> supplier);

    void popDebugGroup();

    void setPipeline(RenderPipeline renderPipeline);

    void bindSampler(String name, @Nullable GpuTextureView textureView);

    void setUniform(String name, GpuBuffer gpuBuffer);

    void setUniform(String name, GpuBufferSlice gpuBufferSlice);

    void enableScissor(int x, int y, int width, int height);

    void disableScissor();

    void setVertexBuffer(int slot, GpuBuffer gpuBuffer);

    void setIndexBuffer(@Nullable GpuBuffer gpuBuffer, VertexFormat.IndexType indexType);

    void drawIndexed(int indexCount, int firstIndex, int vertexOffset, int instanceCount);

    <T> void drawMultipleIndexed(Collection<Draw<T>> draws, @Nullable GpuBuffer gpuBuffer, @Nullable VertexFormat.IndexType indexType, Collection<String> uniforms, T object);

    void draw(int firstVertex, int vertexCount);

    @Override
    void close();

    record Draw<T>(int firstIndex, int indexCount, @Nullable BiConsumer<T, UniformUploader> uniformUploaderConsumer) {
    }

    interface UniformUploader {
        void upload(String uniformName, GpuBufferSlice gpuBufferSlice);
    }
}



