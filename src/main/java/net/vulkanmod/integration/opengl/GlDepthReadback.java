package net.vulkanmod.integration.opengl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static org.lwjgl.vulkan.VK10.*;

/** Depth reads: the entry point of redirected {@code glReadPixels(..., FloatBuffer)} calls, and the texel layouts. */
public final class GlDepthReadback {
    private GlDepthReadback() {}

    /** Writes at dest.position(), without changing position/limit. */
    public static void readPixels(int x, int y, int width, int height, int format, int type, FloatBuffer dest) {
        GlReadPixels.read(x, y, width, height, format, type, dest);
    }

    /** One texel of a depth-aspect copy, whose layout does not depend on a combined stencil plane. */
    public static double depth(ByteBuffer data, int at, int format) {
        return switch (format) {
            case VK_FORMAT_D32_SFLOAT, VK_FORMAT_D32_SFLOAT_S8_UINT -> data.getFloat(at);
            case VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_X8_D24_UNORM_PACK32 -> (data.getInt(at) & 0xFFFFFF) / 16777215.0;
            case VK_FORMAT_D16_UNORM -> (data.getShort(at) & 0xFFFF) / 65535.0;
            default -> throw new IllegalArgumentException("Not a depth format: " + format);
        };
    }
}
