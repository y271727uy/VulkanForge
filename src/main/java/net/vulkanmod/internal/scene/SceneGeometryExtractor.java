package net.vulkanmod.internal.scene;

import net.vulkanmod.api.scene.SceneGeometryLayer;
import net.vulkanmod.api.scene.SceneLayer;
import net.vulkanmod.api.scene.SceneSectionKey;
import net.vulkanmod.api.scene.SceneSectionSnapshot;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.vertex.TerrainGeometryEncoding;
import net.vulkanmod.render.vertex.TerrainRenderType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Converts accepted CPU upload payloads into immutable public triangle data. */
public final class SceneGeometryExtractor {
    private SceneGeometryExtractor() {
    }

    public static SceneSectionSnapshot extract(SceneSectionKey key, long generation,
                                               EnumMap<TerrainRenderType, UploadBuffer> renderedLayers) {
        List<SceneGeometryLayer> layers = new ArrayList<>();

        for (TerrainRenderType renderType : TerrainRenderType.VALUES) {
            UploadBuffer uploadBuffer = renderedLayers.get(renderType);
            if (uploadBuffer == null || uploadBuffer.indexOnly || !uploadBuffer.hasGeometry()) {
                continue;
            }

            int stride = uploadBuffer.vertexSize();
            TerrainGeometryEncoding encoding = uploadBuffer.geometryEncoding();
            if (stride != encoding.vertexStride()) {
                throw new IllegalStateException("Terrain upload metadata has inconsistent stride and encoding");
            }

            ByteBuffer[] sourceBuffers = uploadBuffer.getVertexBuffers();
            int vertexCount = 0;
            for (ByteBuffer source : sourceBuffers) {
                if (source != null) {
                    int bytes = source.remaining();
                    if (bytes % stride != 0) {
                        throw new IllegalStateException("Terrain vertex payload is not stride-aligned");
                    }
                    int count = bytes / stride;
                    if ((count & 3) != 0) {
                        throw new IllegalStateException("Terrain vertex payload is not quad-aligned");
                    }
                    vertexCount += count;
                }
            }

            float[] positions = new float[vertexCount * 3];
            int[] indices = new int[(vertexCount / 4) * 6];
            int vertexBase = 0;
            int indexOffset = 0;
            for (ByteBuffer source : sourceBuffers) {
                if (source == null) {
                    continue;
                }
                ByteBuffer input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int count = input.remaining() / stride;
                int start = input.position();
                for (int vertex = 0; vertex < count; vertex++) {
                    int offset = start + vertex * stride;
                    int output = (vertexBase + vertex) * 3;
                    positions[output] = encoding.decodePosition(input, offset);
                    int componentBytes = encoding.positionComponentBytes();
                    positions[output + 1] = encoding.decodePosition(input, offset + componentBytes);
                    positions[output + 2] = encoding.decodePosition(input, offset + componentBytes * 2);
                }
                for (int quad = 0; quad < count / 4; quad++) {
                    indexOffset = appendQuadIndices(indices, indexOffset, vertexBase + quad * 4);
                }
                vertexBase += count;
            }

            layers.add(new SceneGeometryLayer(
                    SceneLayer.valueOf(renderType.name()),
                    FloatBuffer.wrap(positions),
                    IntBuffer.wrap(indices)));
        }

        return new SceneSectionSnapshot(key, generation, layers);
    }

    static float decodeCompressedPosition(short packed) {
        return TerrainGeometryEncoding.COMPRESSED_SHORT_XYZ.decodeCompressedPosition(packed);
    }

    static int appendQuadIndices(int[] indices, int offset, int baseVertex) {
        indices[offset++] = baseVertex;
        indices[offset++] = baseVertex + 1;
        indices[offset++] = baseVertex + 2;
        indices[offset++] = baseVertex + 2;
        indices[offset++] = baseVertex + 3;
        indices[offset++] = baseVertex;
        return offset;
    }
}
