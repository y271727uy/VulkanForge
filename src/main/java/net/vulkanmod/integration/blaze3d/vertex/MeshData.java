package net.vulkanmod.integration.blaze3d.vertex;

import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

public class MeshData implements AutoCloseable {
    private final DrawState drawState;
    private final ByteBuffer vertexBuffer;
    private final ByteBuffer indexBuffer;
    private final boolean freeOnClose;

    public MeshData(DrawState drawState, ByteBuffer vertexBuffer, ByteBuffer indexBuffer) {
        this(drawState, vertexBuffer, indexBuffer, false);
    }

    public MeshData(DrawState drawState, ByteBuffer vertexBuffer, ByteBuffer indexBuffer, boolean freeOnClose) {
        this.drawState = drawState;
        this.vertexBuffer = vertexBuffer;
        this.indexBuffer = indexBuffer;
        this.freeOnClose = freeOnClose;
    }

    public DrawState drawState() {
        return this.drawState;
    }

    public ByteBuffer vertexBuffer() {
        return this.vertexBuffer;
    }

    public ByteBuffer indexBuffer() {
        return this.indexBuffer;
    }

    @Override
    public void close() {
        if (!this.freeOnClose) {
            return;
        }

        if (this.vertexBuffer != null) {
            MemoryUtil.memFree(this.vertexBuffer);
        }

        if (this.indexBuffer != null) {
            MemoryUtil.memFree(this.indexBuffer);
        }
    }

    public record DrawState(
            VertexFormat format,
            int vertexCount,
            int indexCount,
            VertexFormat.Mode mode,
            VertexFormat.IndexType indexType,
            boolean indexOnly,
            boolean sequentialIndex
    ) {
    }
}


