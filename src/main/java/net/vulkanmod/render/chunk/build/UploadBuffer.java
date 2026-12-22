package net.vulkanmod.render.chunk.build;

import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.chunk.util.BufferUtil;
import net.vulkanmod.render.vertex.TerrainBuilder;
import net.vulkanmod.render.vertex.TerrainGeometryEncoding;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

public class UploadBuffer {
    public final int indexCount;
    public final boolean autoIndices;
    public final boolean indexOnly;
    private final int vertexSize;
    private final TerrainGeometryEncoding geometryEncoding;
    private final ByteBuffer[] vertexBuffers;
    private final ByteBuffer indexBuffer;
    private final short[] bounds;

    public UploadBuffer(TerrainBuilder terrainBuilder, TerrainBuilder.DrawState drawState) {
        this.indexCount = drawState.indexCount();
        this.autoIndices = drawState.sequentialIndex();
        this.indexOnly = drawState.indexOnly();
        this.vertexSize = drawState.vertexSize();
        this.geometryEncoding = drawState.geometryEncoding();
        if (this.vertexSize != this.geometryEncoding.vertexStride()) {
            throw new IllegalArgumentException("Upload vertex stride does not match geometry encoding");
        }

        if (!this.indexOnly) {
            this.vertexBuffers = new ByteBuffer[QuadFacing.COUNT];

            for (int i = 0; i < QuadFacing.COUNT; i++) {
                var bufferBuilder = terrainBuilder.getBufferBuilder(i);

                if (bufferBuilder.getVertices() > 0) {
                    this.vertexBuffers[i] = BufferUtil.clone(bufferBuilder.getBuffer());
                }
            }
        }
        else {
            this.vertexBuffers = null;
        }

        this.bounds = this.vertexBuffers == null ? null : computeBounds(this.vertexBuffers, this.vertexSize, this.geometryEncoding);

        if (!drawState.sequentialIndex()) {
            this.indexBuffer = BufferUtil.clone(terrainBuilder.getIndexBuffer());
        }
        else {
            this.indexBuffer = null;
        }
    }

    private static short[] computeBounds(ByteBuffer[] vertexBuffers, int vertexSize, TerrainGeometryEncoding encoding) {
        if (encoding != TerrainGeometryEncoding.COMPRESSED_SHORT_XYZ) return null;

        int minX = Short.MAX_VALUE, minY = minX, minZ = minX;
        int maxX = Short.MIN_VALUE, maxY = maxX, maxZ = maxX;
        boolean empty = true;
        for (ByteBuffer vertices : vertexBuffers) {
            if (vertices == null) continue;
            empty = false;
            long ptr = MemoryUtil.memAddress(vertices);
            for (long end = ptr + vertices.remaining(); ptr < end; ptr += vertexSize) {
                int x = MemoryUtil.memGetShort(ptr), y = MemoryUtil.memGetShort(ptr + 2), z = MemoryUtil.memGetShort(ptr + 4);
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
                maxZ = Math.max(maxZ, z);
            }
        }
        return empty ? null : new short[]{(short) minX, (short) minY, (short) minZ, (short) maxX, (short) maxY, (short) maxZ};
    }

    /** Encoded min and max corner of all vertices, or null when there are none or the encoding has no short positions. */
    public short[] bounds() {
        return this.bounds;
    }

    public int indexCount() {
        return indexCount;
    }

    public int vertexSize() {
        return vertexSize;
    }

    public TerrainGeometryEncoding geometryEncoding() {
        return geometryEncoding;
    }

    public boolean hasGeometry() {
        if (this.indexOnly) {
            return this.indexCount > 0;
        }

        if (this.vertexBuffers == null) {
            return false;
        }

        for (ByteBuffer vertexBuffer : this.vertexBuffers) {
            if (vertexBuffer != null && vertexBuffer.remaining() > 0) {
                return true;
            }
        }

        return false;
    }

    public ByteBuffer[] getVertexBuffers() {
        return vertexBuffers;
    }

    public ByteBuffer getIndexBuffer() {
        return indexBuffer;
    }

    public void release() {
        if (vertexBuffers != null)
            for (var vertexBuffer : vertexBuffers) {
                if (vertexBuffer != null)
                    MemoryUtil.memFree(vertexBuffer);
            }

        if (indexBuffer != null)
            MemoryUtil.memFree(indexBuffer);
    }
}
