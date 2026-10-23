package net.vulkanmod.api.raytracing;

import net.vulkanmod.api.gpu.ManagedGpuBuffer;

/**
 * Indexed triangles with packed float3 XYZ vertices and uint32 indices.
 * Offsets are bytes; indices are relative to the supplied vertex range.
 * Buffer ownership, readiness and index contents are checked by the service.
 */
public record RayTracingTriangleGeometry(
        ManagedGpuBuffer vertexBuffer, long vertexOffset, int vertexCount, int vertexStride,
        ManagedGpuBuffer indexBuffer, long indexOffset, int indexCount) {

    public RayTracingTriangleGeometry {
        if (vertexBuffer == null || indexBuffer == null) {
            throw invalid("Vertex and index buffers are required");
        }
        if (vertexStride != 12) {
            throw invalid("Vertex stride must be exactly 12 bytes for float3 XYZ");
        }
        if (vertexOffset < 0 || indexOffset < 0 || vertexCount < 0 || indexCount < 0) {
            throw invalid("Geometry offsets and counts must be nonnegative");
        }
        if (vertexOffset % 4 != 0 || indexOffset % 4 != 0) {
            throw invalid("Geometry offsets must be aligned to 4 bytes");
        }
        if (vertexCount == 0 || indexCount == 0 || indexCount % 3 != 0) {
            throw invalid("A triangle geometry needs nonempty vertices and complete triangles");
        }
        requireRange(vertexBuffer.size(), vertexOffset, vertexCount, vertexStride);
        requireRange(indexBuffer.size(), indexOffset, indexCount, 4);
    }

    private static void requireRange(long size, long offset, int count, int stride) {
        if (size < 0 || offset > size || count > (size - offset) / stride) {
            throw invalid("Geometry range exceeds its buffer size");
        }
    }

    private static RayTracingException invalid(String diagnostic) {
        return new RayTracingException(RayTracingFailure.INVALID_GEOMETRY, diagnostic);
    }
}
