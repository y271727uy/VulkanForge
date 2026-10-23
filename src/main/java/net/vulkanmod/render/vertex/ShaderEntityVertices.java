package net.vulkanmod.render.vertex;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.vulkanmod.render.vertex.format.I32_SNorm;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Optional extended entity/block attributes appended at GPU upload. */
public final class ShaderEntityVertices {
    public static final int STRIDE = 48;
    public static final VertexFormat FORMAT = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
            .put("Position", DefaultVertexFormat.ELEMENT_POSITION)
            .put("Color", DefaultVertexFormat.ELEMENT_COLOR)
            .put("UV0", DefaultVertexFormat.ELEMENT_UV0)
            .put("UV1", DefaultVertexFormat.ELEMENT_UV1)
            .put("UV2", DefaultVertexFormat.ELEMENT_UV2)
            .put("Normal", DefaultVertexFormat.ELEMENT_NORMAL)
            .put("Padding", DefaultVertexFormat.ELEMENT_PADDING)
            .put("mc_midTexCoord", new VertexFormatElement(3, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.UV, 2))
            .put("at_tangent", CustomVertexFormat.ELEMENT_TANGENT).build());
    public static final VertexFormat BLOCK_FORMAT = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
            .put("Position", DefaultVertexFormat.ELEMENT_POSITION).put("Color", DefaultVertexFormat.ELEMENT_COLOR)
            .put("UV0", DefaultVertexFormat.ELEMENT_UV0).put("UV2", DefaultVertexFormat.ELEMENT_UV2)
            .put("Normal", DefaultVertexFormat.ELEMENT_NORMAL).put("Padding", DefaultVertexFormat.ELEMENT_PADDING)
            .put("mc_midTexCoord", new VertexFormatElement(3, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.UV, 2))
            .put("at_tangent", CustomVertexFormat.ELEMENT_TANGENT).build());

    public static boolean extended(VertexFormat format) { return format == FORMAT || format == BLOCK_FORMAT; }

    private ShaderEntityVertices() {}

    /** Caller owns the returned native allocation. Original bytes and index order are preserved. */
    public static ByteBuffer expand(ByteBuffer source, VertexFormat.Mode mode, int count) {
        return expand(source, mode, count, DefaultVertexFormat.NEW_ENTITY);
    }
    public static ByteBuffer expand(ByteBuffer source, VertexFormat.Mode mode, int count, VertexFormat format) {
        if (format != DefaultVertexFormat.NEW_ENTITY && format != DefaultVertexFormat.BLOCK) throw new IllegalArgumentException("Unsupported tangent source format");
        int stride = format.getVertexSize(), targetStride = stride + 12;
        int vertices = switch (mode) { case QUADS -> 4; case TRIANGLES -> 3;
            default -> throw new IllegalArgumentException("Tangent attributes require independent triangles/quads: " + mode); };
        if (count % vertices != 0 || source.remaining() < count * stride) throw new IllegalArgumentException("Incomplete entity primitives");
        ByteBuffer input = source.duplicate().order(ByteOrder.nativeOrder());
        int start = input.position();
        ByteBuffer out = MemoryUtil.memAlloc(Math.multiplyExact(count, targetStride));
        try {
            for (int i = 0; i < count; i++) {
                for (int offset = 0; offset < stride; offset += 4) out.putInt(i * targetStride + offset, input.getInt(start + i * stride + offset));
            }
            for (int i = 0; i < count; i += vertices) {
                int p = start + i * stride;
                float ux = input.getFloat(p + stride + 16) - input.getFloat(p + 16);
                float uy = input.getFloat(p + stride + 20) - input.getFloat(p + 20);
                float vx = input.getFloat(p + stride * 2 + 16) - input.getFloat(p + 16);
                float vy = input.getFloat(p + stride * 2 + 20) - input.getFloat(p + 20);
                float determinant = ux * vy - vx * uy;
                float inverse = determinant == 0 ? 1 : 1 / determinant;
                float ex = input.getFloat(p + stride) - input.getFloat(p);
                float ey = input.getFloat(p + stride + 4) - input.getFloat(p + 4);
                float ez = input.getFloat(p + stride + 8) - input.getFloat(p + 8);
                float fx = input.getFloat(p + stride * 2) - input.getFloat(p);
                float fy = input.getFloat(p + stride * 2 + 4) - input.getFloat(p + 4);
                float fz = input.getFloat(p + stride * 2 + 8) - input.getFloat(p + 8);
                float tx = inverse * (vy * ex - uy * fx), ty = inverse * (vy * ey - uy * fy), tz = inverse * (vy * ez - uy * fz);
                float length = (float)Math.sqrt(tx * tx + ty * ty + tz * tz);
                if (length != 0) { tx /= length; ty /= length; tz /= length; }
                float bx = inverse * (-vx * ex + ux * fx), by = inverse * (-vx * ey + ux * fy), bz = inverse * (-vx * ez + ux * fz);
                float midU = 0, midV = 0;
                for (int j = 0; j < vertices; j++) { midU += input.getFloat(p + j * stride + 16); midV += input.getFloat(p + j * stride + 20); }
                for (int j = 0; j < vertices; j++) {
                    int normal = input.getInt(p + j * stride + stride - 4);
                    float nx = (byte)normal / 127f, ny = (byte)(normal >>> 8) / 127f, nz = (byte)(normal >>> 16) / 127f;
                    // Tangent handedness follows the standard bitangent
                    // convention: bitangent = cross(tangent, normal) * w.
                    int sign = bx * (ty * nz - tz * ny) + by * (tz * nx - tx * nz) + bz * (tx * ny - ty * nx) < 0 ? -127 : 127;
                    int target = (i + j) * targetStride;
                    out.putFloat(target + stride, midU / vertices); out.putFloat(target + stride + 4, midV / vertices);
                    out.putInt(target + stride + 8, I32_SNorm.packNormal(tx, ty, tz) | ((sign & 255) << 24));
                }
            }
            return out;
        } catch (Throwable failure) { MemoryUtil.memFree(out); throw failure; }
    }
}
