package net.vulkanmod.render.vertex;

import com.mojang.blaze3d.vertex.VertexFormat;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** CPU mesh bytes passed to the renderer, with explicit ownership of native allocations. */
public final class MeshUploadData implements AutoCloseable {
    private final DrawState drawState;
    private final ByteBuffer vertices;
    private final ByteBuffer indices;
    private final boolean ownsBuffers;

    private MeshUploadData(DrawState drawState, ByteBuffer vertices, ByteBuffer indices, boolean ownsBuffers) {
        this.drawState = drawState;
        this.vertices = vertices;
        this.indices = indices;
        this.ownsBuffers = ownsBuffers;
    }

    /** The caller keeps the bytes alive through upload and releases the underlying RenderedBuffer afterwards. */
    public static MeshUploadData borrowed(DrawState state, ByteBuffer vertices, ByteBuffer indices) {
        return new MeshUploadData(state, vertices, indices, false);
    }

    /** Takes ownership of buffers allocated with MemoryUtil.memAlloc; the upload consumer closes this payload. */
    public static MeshUploadData owned(DrawState state, ByteBuffer vertices, ByteBuffer indices) {
        return new MeshUploadData(state, vertices, indices, true);
    }

    public DrawState drawState() {
        return this.drawState;
    }

    public ByteBuffer vertexBuffer() {
        return this.vertices;
    }

    public ByteBuffer indexBuffer() {
        return this.indices;
    }

    @Override
    public void close() {
        if (this.ownsBuffers) {
            if (this.vertices != null) MemoryUtil.memFree(this.vertices);
            if (this.indices != null) MemoryUtil.memFree(this.indices);
        }
    }

    public record DrawState(VertexFormat format, int vertexCount, int indexCount, VertexFormat.Mode mode,
                            VertexFormat.IndexType indexType, boolean indexOnly, boolean sequentialIndex) {
    }
}
