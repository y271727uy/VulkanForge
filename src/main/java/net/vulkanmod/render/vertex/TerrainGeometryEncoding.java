package net.vulkanmod.render.vertex;

import java.nio.ByteBuffer;
import java.util.Objects;

/** Immutable position encoding for one terrain vertex builder. */
public enum TerrainGeometryEncoding {
    COMPRESSED_SHORT_XYZ(24, true, Short.BYTES, 1.0f / 2048.0f, 4.0f),
    DEFAULT_FLOAT_XYZ(32, false, Float.BYTES, 1.0f, 0.0f);

    private final int vertexStride;
    private final boolean compressed;
    private final int positionComponentBytes;
    private final float positionScale;
    private final float positionOffset;

    TerrainGeometryEncoding(int vertexStride, boolean compressed,
                             int positionComponentBytes, float positionScale, float positionOffset) {
        this.vertexStride = vertexStride;
        this.compressed = compressed;
        this.positionComponentBytes = positionComponentBytes;
        this.positionScale = positionScale;
        this.positionOffset = positionOffset;
    }

    public static TerrainGeometryEncoding forBuilder(VertexBuilder vertexBuilder) {
        Objects.requireNonNull(vertexBuilder, "vertexBuilder cannot be null");
        if (vertexBuilder instanceof VertexBuilder.CompressedVertexBuilder) {
            return COMPRESSED_SHORT_XYZ;
        }
        if (vertexBuilder instanceof VertexBuilder.DefaultVertexBuilder) {
            return DEFAULT_FLOAT_XYZ;
        }
        throw new IllegalArgumentException("Unsupported terrain vertex builder: "
                + vertexBuilder.getClass().getName());
    }

    public int vertexStride() {
        return vertexStride;
    }

    public int positionComponentBytes() {
        return positionComponentBytes;
    }

    public float decodePosition(ByteBuffer input, int offset) {
        float value = compressed ? input.getShort(offset) : input.getFloat(offset);
        return value * positionScale + positionOffset;
    }

    /** Internal decoder used by the canonical geometry contract tests. */
    public float decodeCompressedPosition(short packed) {
        if (!compressed) {
            throw new IllegalStateException("Terrain encoding does not use compressed positions: " + this);
        }
        return packed * positionScale + positionOffset;
    }
}
