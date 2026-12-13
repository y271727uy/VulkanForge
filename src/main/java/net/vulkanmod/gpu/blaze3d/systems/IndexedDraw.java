package net.vulkanmod.gpu.blaze3d.systems;

import net.vulkanmod.gpu.blaze3d.buffers.GpuBuffer;
import net.vulkanmod.gpu.blaze3d.shaders.UniformValue;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

/** A draw's buffer bindings and optional per-draw transform and shader values. */
public record IndexedDraw(GpuBuffer vertexBuffer, GpuBuffer indexBuffer, VertexFormat.IndexType indexType,
                          int baseVertex, int firstIndex, int indexCount,
                          @Nullable DynamicTransforms transforms, Map<String, UniformValue> uniforms) {
    public IndexedDraw {
        Objects.requireNonNull(vertexBuffer, "vertexBuffer");
        Objects.requireNonNull(indexBuffer, "indexBuffer");
        Objects.requireNonNull(indexType, "indexType");
        uniforms = Map.copyOf(uniforms);
    }

    public IndexedDraw(GpuBuffer vertexBuffer, GpuBuffer indexBuffer, VertexFormat.IndexType indexType,
                       int baseVertex, int firstIndex, int indexCount) {
        this(vertexBuffer, indexBuffer, indexType, baseVertex, firstIndex, indexCount, null, Map.of());
    }
}
