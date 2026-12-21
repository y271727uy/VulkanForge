package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;

/**
 * GL 1.2/1.4/3.2 draw entry points that are defined in terms of the plain draws: range draws are
 * {@code glDrawElements} with an index-range hint, multi-draws are a sequence of single draws. Every
 * argument is validated before the first draw, so an error leaves no partial work, as in GL.
 */
public final class GlMultiDraw {
    private GlMultiDraw() {
    }

    // --- range draws ----------------------------------------------------------------------------------------------

    /** start/end only promise the referenced index range; they never change which vertices are drawn. */
    public static void drawRangeElements(int mode, int start, int end, int count, int type, long indices, int baseVertex) {
        if (end < start) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        GlProgramRuntime.drawNative(mode, 0, count, true, type, indices, 1, baseVertex);
    }

    // --- glMultiDrawArrays ------------------------------------------------------------------------------------------

    public static void arrays(int mode, long first, long count, int drawCount) {
        if (drawCount < 0 || drawCount > 0 && (first == 0L || count == 0L)) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        for (int i = 0; i < drawCount; i++) {
            if (MemoryUtil.memGetInt(count + 4L * i) < 0) {
                error(GlCompatErrors.GL_INVALID_VALUE);
                return;
            }
        }
        for (int i = 0; i < drawCount; i++) {
            GlProgramRuntime.drawNative(mode, MemoryUtil.memGetInt(first + 4L * i), MemoryUtil.memGetInt(count + 4L * i),
                    false, 0, 0L, 1, 0);
        }
    }

    public static void arrays(int mode, IntBuffer first, IntBuffer count) {
        if (first == null || count == null || count.remaining() < first.remaining()) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        int drawCount = first.remaining();
        int[] firsts = new int[drawCount];
        int[] counts = new int[drawCount];
        first.get(first.position(), firsts);
        count.get(count.position(), counts);
        arrays(mode, firsts, counts);
    }

    public static void arrays(int mode, int[] first, int[] count) {
        if (first == null || count == null || count.length < first.length) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        for (int i = 0; i < first.length; i++) {
            if (count[i] < 0) {
                error(GlCompatErrors.GL_INVALID_VALUE);
                return;
            }
        }
        for (int i = 0; i < first.length; i++) {
            GlProgramRuntime.drawNative(mode, first[i], count[i], false, 0, 0L, 1, 0);
        }
    }

    // --- glMultiDrawElements(BaseVertex) ------------------------------------------------------------------------------

    /** {@code baseVertex == 0L} means every draw uses base vertex 0 (glMultiDrawElements). */
    public static void elements(int mode, long count, int type, long indices, int drawCount, long baseVertex) {
        if (drawCount < 0 || drawCount > 0 && (count == 0L || indices == 0L)) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        int[] counts = new int[drawCount];
        long[] offsets = new long[drawCount];
        int[] bases = new int[drawCount];
        for (int i = 0; i < drawCount; i++) {
            counts[i] = MemoryUtil.memGetInt(count + 4L * i);
            offsets[i] = MemoryUtil.memGetAddress(indices + (long) i * org.lwjgl.system.Pointer.POINTER_SIZE);
            bases[i] = baseVertex == 0L ? 0 : MemoryUtil.memGetInt(baseVertex + 4L * i);
        }
        elements(mode, counts, type, offsets, bases);
    }

    public static void elements(int mode, IntBuffer count, int type, PointerBuffer indices, IntBuffer baseVertex) {
        if (count == null || indices == null || indices.remaining() < count.remaining()
                || baseVertex != null && baseVertex.remaining() < count.remaining()) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        int[] counts = new int[count.remaining()];
        count.get(count.position(), counts);
        elements(mode, counts, type, indices, baseVertex == null ? null : toArray(baseVertex, counts.length));
    }

    public static void elements(int mode, int[] count, int type, PointerBuffer indices, int[] baseVertex) {
        if (count == null || indices == null || indices.remaining() < count.length
                || baseVertex != null && baseVertex.length < count.length) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return;
        }
        long[] offsets = new long[count.length];
        for (int i = 0; i < offsets.length; i++) offsets[i] = indices.get(indices.position() + i);
        elements(mode, count, type, offsets, baseVertex == null ? new int[count.length] : baseVertex);
    }

    private static void elements(int mode, int[] counts, int type, long[] offsets, int[] bases) {
        for (int i = 0; i < offsets.length; i++) {
            if (counts[i] < 0) {
                error(GlCompatErrors.GL_INVALID_VALUE);
                return;
            }
        }
        for (int i = 0; i < offsets.length; i++) {
            GlProgramRuntime.drawNative(mode, 0, counts[i], true, type, offsets[i], 1, bases[i]);
        }
    }

    // --- GL 4.0 / 4.3 indirect draws ------------------------------------------------------------------------------

    /**
     * Commands come from DRAW_INDIRECT_BUFFER, which is CPU-authoritative here (no supported operation writes a buffer
     * on the GPU), so each command is read at call time and issued as the equivalent direct draw. Client-memory
     * {@code indirect} pointers are an error in the core profile, as is a missing buffer.
     */
    public static void arraysIndirect(int mode, long indirect, int drawCount, int stride) {
        int[][] commands = commands(indirect, drawCount, stride, 4);
        if (commands == null) return;
        for (int[] c : commands) {
            GlProgramRuntime.drawNative(mode, c[2], c[0], false, 0, 0L, c[1], 0, c[3]);
        }
    }

    public static void elementsIndirectCount(int mode,int type,long indirect,long offset,int max,int stride) {
        var counter = net.vulkanmod.gl.VkGlBuffer.getParameterBuffer();
        if (max < 0 || offset < 0 || (offset & 3) != 0) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        if (counter == null || offset > counter.byteSize() - 4L) { error(GlCompatErrors.GL_INVALID_OPERATION); return; }
        var view = counter.vertexView(offset,4);
        if (view == null) return;
        int count = view.order(java.nio.ByteOrder.nativeOrder()).getInt(0);
        if (count < 0) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        elementsIndirect(mode,type,indirect,Math.min(max,count),stride);
    }

    public static void elementsIndirect(int mode, int type, long indirect, int drawCount, int stride) {
        int indexBytes = switch (type) { case 0x1401 -> 1; case 0x1403 -> 2; case 0x1405 -> 4; default -> 0; };
        if (indexBytes == 0) { error(GlCompatErrors.GL_INVALID_ENUM); return; }
        int[][] commands = commands(indirect, drawCount, stride, 5);
        if (commands == null) return;
        for (int[] c : commands) {
            GlProgramRuntime.drawNative(mode, 0, c[0], true, type, Integer.toUnsignedLong(c[2]) * indexBytes,
                    c[1], c[3], c[4]);
        }
    }

    public static void rejectClientIndirect() { error(GlCompatErrors.GL_INVALID_OPERATION); }

    /** Reads every command before the first draw, so an invalid range leaves no partial work. */
    private static int[][] commands(long indirect, int drawCount, int stride, int words) {
        if (drawCount < 0 || stride < 0 || stride % 4 != 0) { error(GlCompatErrors.GL_INVALID_VALUE); return null; }
        if (indirect < 0 || indirect % 4 != 0) { error(GlCompatErrors.GL_INVALID_VALUE); return null; }
        var buffer = net.vulkanmod.gl.VkGlBuffer.getDrawIndirectBufferBound();
        if (buffer == null) { error(GlCompatErrors.GL_INVALID_OPERATION); return null; }
        long step = stride == 0 ? 4L * words : stride;
        long total = drawCount == 0 ? 0 : step * (drawCount - 1L) + 4L * words;
        if (indirect > buffer.byteSize() || total > buffer.byteSize() - indirect) {
            error(GlCompatErrors.GL_INVALID_OPERATION); return null;
        }
        java.nio.ByteBuffer data = buffer.vertexView(indirect, total);
        if (data == null) return null;
        int[][] commands = new int[drawCount][words];
        for (int i = 0; i < drawCount; i++) {
            for (int w = 0; w < words; w++) commands[i][w] = data.getInt((int) (i * step) + 4 * w);
        }
        return commands;
    }

    private static int[] toArray(IntBuffer buffer, int length) {
        int[] out = new int[length];
        buffer.get(buffer.position(), out);
        return out;
    }

    private static void error(int code) {
        VRenderSystem.getCompatState().errors().record(code);
    }
}
