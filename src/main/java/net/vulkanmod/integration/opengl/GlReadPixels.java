package net.vulkanmod.integration.opengl;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/**
 * Every LWJGL {@code glReadPixels} shape funnelled into the two implemented contracts: colour
 * ({@link GlColorReadback}, RGBA/BGRA + UNSIGNED_BYTE) and depth ({@link GlDepthReadback}, 1x1
 * DEPTH_COMPONENT + FLOAT). Typed destinations are staged through a byte buffer pre-filled from the
 * destination, so pixels the read does not cover keep their contents, as GL requires.
 */
public final class GlReadPixels {
    private static final int DEPTH_COMPONENT = 0x1902;

    private GlReadPixels() {
    }

    /** Raw client pointer (nglReadPixels / the long overload). A pixel-pack offset is rejected by the contracts. */
    public static void read(int x, int y, int width, int height, int format, int type, long pixels) {
        if (format == DEPTH_COMPONENT) {
            GlDepthReadback.readPixels(x, y, width, height, format, type,
                    pixels == 0L ? null : MemoryUtil.memFloatBuffer(pixels, 1));
            return;
        }
        long bytes = GlColorReadback.packedByteCount(width, height);
        GlColorReadback.readPixels(x, y, width, height, format, type,
                pixels == 0L ? null : MemoryUtil.memByteBuffer(pixels, Math.toIntExact(bytes)));
    }

    public static void read(int x, int y, int width, int height, int format, int type, IntBuffer pixels) {
        ByteBuffer staging = staging(pixels == null ? 0 : pixels.remaining(), 4);
        try {
            if (pixels != null) staging.asIntBuffer().put(pixels.duplicate());
            colour(x, y, width, height, format, type, pixels == null ? null : staging);
            if (pixels != null) pixels.duplicate().put(staging.asIntBuffer());
        } finally {
            MemoryUtil.memFree(staging);
        }
    }

    public static void read(int x, int y, int width, int height, int format, int type, ShortBuffer pixels) {
        ByteBuffer staging = staging(pixels == null ? 0 : pixels.remaining(), 2);
        try {
            if (pixels != null) staging.asShortBuffer().put(pixels.duplicate());
            colour(x, y, width, height, format, type, pixels == null ? null : staging);
            if (pixels != null) pixels.duplicate().put(staging.asShortBuffer());
        } finally {
            MemoryUtil.memFree(staging);
        }
    }

    public static void read(int x, int y, int width, int height, int format, int type, int[] pixels) {
        read(x, y, width, height, format, type, pixels == null ? null : IntBuffer.wrap(pixels));
    }

    public static void read(int x, int y, int width, int height, int format, int type, short[] pixels) {
        read(x, y, width, height, format, type, pixels == null ? null : ShortBuffer.wrap(pixels));
    }

    public static void read(int x, int y, int width, int height, int format, int type, float[] pixels) {
        if (format == DEPTH_COMPONENT) {
            GlDepthReadback.readPixels(x, y, width, height, format, type, pixels == null ? null : FloatBuffer.wrap(pixels));
            return;
        }
        ByteBuffer staging = staging(pixels == null ? 0 : pixels.length, 4);
        try {
            if (pixels != null) staging.asFloatBuffer().put(pixels);
            colour(x, y, width, height, format, type, pixels == null ? null : staging);
            if (pixels != null) staging.asFloatBuffer().get(pixels);
        } finally {
            MemoryUtil.memFree(staging);
        }
    }

    private static void colour(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        GlColorReadback.readPixels(x, y, width, height, format, type, pixels);
    }

    private static ByteBuffer staging(int elements, int elementBytes) {
        int bytes = Math.multiplyExact(elements, elementBytes);
        // memAlloc(0) may hand back no allocation; keep a real one and expose exactly `bytes`.
        ByteBuffer buffer = MemoryUtil.memAlloc(Math.max(1, bytes)).order(ByteOrder.nativeOrder());
        buffer.limit(bytes);
        return buffer;
    }
}
