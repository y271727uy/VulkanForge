package com.mojang.blaze3d.vertex;
import java.nio.ByteBuffer;
public final class BufferBuilder {
    public record DrawState(int vertexCount,int indexCount,VertexFormat.Mode mode,VertexFormat format,
                            VertexFormat.IndexType indexType,boolean sequentialIndex,boolean indexOnly) { }
    public record RenderedBuffer(DrawState drawState,ByteBuffer vertexBuffer,ByteBuffer indexBuffer) { }
}
