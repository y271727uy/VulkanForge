package net.vulkanmod.render.chunk.build;

import java.nio.ByteBuffer;
import net.vulkanmod.render.chunk.cull.QuadFacing;

public final class UploadBuffer {
    public final boolean indexOnly;
    public final boolean autoIndices = false;
    private final ByteBuffer[] vertices = new ByteBuffer[QuadFacing.COUNT];
    public boolean released;

    public UploadBuffer(boolean sort) {
        indexOnly = sort;
        if (!sort) vertices[QuadFacing.UNDEFINED.ordinal()] = ByteBuffer.allocate(4 * vertexSize());
    }
    public boolean hasGeometry() { return true; }
    public ByteBuffer[] getVertexBuffers() { return vertices; }
    public int vertexSize() { return 16; }
    public short[] bounds() { return null; }
    public ByteBuffer getIndexBuffer() { return ByteBuffer.allocate(12); }
    public void release() {
        if (released) throw new AssertionError("double release");
        released = true;
    }
}
