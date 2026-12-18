package net.vulkanmod.integration.opengl;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * General render-thread capture sink for Blaze3D {@code Uniform} subclasses that do not expose
 * backing {@code IntBuffer}/{@code FloatBuffer} storage and instead upload their state through
 * OpenGL {@code glUniform*} or {@code GlStateManager._glUniform*} calls.
 */
public final class GlUniformUploadCapture {
    private static final ThreadLocal<ByteBuffer> ACTIVE_TARGET = new ThreadLocal<>();

    private GlUniformUploadCapture() {
    }

    public static boolean isActive() {
        return ACTIVE_TARGET.get() != null;
    }

    public static void capture(ByteBuffer target, Runnable uploadAction) {
        ByteBuffer previous = ACTIVE_TARGET.get();
        ACTIVE_TARGET.set(target);
        try {
            uploadAction.run();
        } finally {
            if (previous == null) {
                ACTIVE_TARGET.remove();
            } else {
                ACTIVE_TARGET.set(previous);
            }
        }
    }

    public static void writeFloats(float[] values) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null) return;
        int limit = Math.min(values.length, target.capacity() / Float.BYTES);
        for (int i = 0; i < limit; i++) {
            target.putFloat(i * Float.BYTES, values[i]);
        }
    }

    public static void writeFloats(FloatBuffer values) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null) return;
        int limit = Math.min(values.remaining(), target.capacity() / Float.BYTES);
        int base = values.position();
        for (int i = 0; i < limit; i++) {
            target.putFloat(i * Float.BYTES, values.get(base + i));
        }
    }

    public static void writeFloats(int components, int count, long ptr) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || ptr == 0L || components <= 0 || count <= 0) return;
        long total = (long) components * count;
        int limit = (int) Math.min(total, target.capacity() / Float.BYTES);
        for (int i = 0; i < limit; i++) {
            target.putFloat(i * Float.BYTES, MemoryUtil.memGetFloat(ptr + (long) i * Float.BYTES));
        }
    }

    public static void writeInts(int[] values) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null) return;
        int limit = Math.min(values.length, target.capacity() / Integer.BYTES);
        for (int i = 0; i < limit; i++) {
            target.putInt(i * Integer.BYTES, values[i]);
        }
    }

    public static void writeInts(IntBuffer values) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null) return;
        int limit = Math.min(values.remaining(), target.capacity() / Integer.BYTES);
        int base = values.position();
        for (int i = 0; i < limit; i++) {
            target.putInt(i * Integer.BYTES, values.get(base + i));
        }
    }

    public static void writeInts(int components, int count, long ptr) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || ptr == 0L || components <= 0 || count <= 0) return;
        long total = (long) components * count;
        int limit = (int) Math.min(total, target.capacity() / Integer.BYTES);
        for (int i = 0; i < limit; i++) {
            target.putInt(i * Integer.BYTES, MemoryUtil.memGetInt(ptr + (long) i * Integer.BYTES));
        }
    }

    public static void writeDoubles(double[] values) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null) return;
        int limit = Math.min(values.length, target.capacity() / Float.BYTES);
        for (int i = 0; i < limit; i++) {
            target.putFloat(i * Float.BYTES, (float) values[i]);
        }
    }

    public static void writeDoubles(DoubleBuffer values) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null) return;
        int limit = Math.min(values.remaining(), target.capacity() / Float.BYTES);
        int base = values.position();
        for (int i = 0; i < limit; i++) {
            target.putFloat(i * Float.BYTES, (float) values.get(base + i));
        }
    }

    public static void writeDoubles(int components, int count, long ptr) {
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || ptr == 0L || components <= 0 || count <= 0) return;
        long total = (long) components * count;
        int limit = (int) Math.min(total, target.capacity() / Float.BYTES);
        for (int i = 0; i < limit; i++) {
            target.putFloat(i * Float.BYTES, (float) MemoryUtil.memGetDouble(ptr + (long) i * Double.BYTES));
        }
    }

    public static void writeMatrix(int cols, int rows, boolean transpose, float[] values) {
        if (!transpose) {
            writeFloats(values);
            return;
        }
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null || cols <= 0 || rows <= 0) return;
        int stride = cols * rows;
        int matrices = values.length / stride;
        int maxFloats = target.capacity() / Float.BYTES;
        for (int m = 0; m < matrices; m++) {
            int base = m * stride;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    int dst = base + c * rows + r;
                    if (dst >= maxFloats) return;
                    target.putFloat(dst * Float.BYTES, values[base + r * cols + c]);
                }
            }
        }
    }

    public static void writeMatrix(int cols, int rows, boolean transpose, FloatBuffer values) {
        if (!transpose) {
            writeFloats(values);
            return;
        }
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null || cols <= 0 || rows <= 0) return;
        int stride = cols * rows;
        int matrices = values.remaining() / stride;
        int pos = values.position();
        int maxFloats = target.capacity() / Float.BYTES;
        for (int m = 0; m < matrices; m++) {
            int base = m * stride;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    int dst = base + c * rows + r;
                    if (dst >= maxFloats) return;
                    target.putFloat(dst * Float.BYTES, values.get(pos + base + r * cols + c));
                }
            }
        }
    }

    public static void writeMatrix(int cols, int rows, int count, boolean transpose, long ptr) {
        if (!transpose) {
            writeFloats(cols * rows, count, ptr);
            return;
        }
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || ptr == 0L || cols <= 0 || rows <= 0 || count <= 0) return;
        int stride = cols * rows;
        int maxFloats = target.capacity() / Float.BYTES;
        for (int m = 0; m < count; m++) {
            int base = m * stride;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    int dst = base + c * rows + r;
                    if (dst >= maxFloats) return;
                    float value = MemoryUtil.memGetFloat(ptr + (long) (base + r * cols + c) * Float.BYTES);
                    target.putFloat(dst * Float.BYTES, value);
                }
            }
        }
    }

    public static void writeDoubleMatrix(int cols, int rows, boolean transpose, double[] values) {
        if (!transpose) {
            writeDoubles(values);
            return;
        }
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null || cols <= 0 || rows <= 0) return;
        int stride = cols * rows;
        int matrices = values.length / stride;
        int maxFloats = target.capacity() / Float.BYTES;
        for (int m = 0; m < matrices; m++) {
            int base = m * stride;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    int dst = base + c * rows + r;
                    if (dst >= maxFloats) return;
                    target.putFloat(dst * Float.BYTES, (float) values[base + r * cols + c]);
                }
            }
        }
    }

    public static void writeDoubleMatrix(int cols, int rows, boolean transpose, DoubleBuffer values) {
        if (!transpose) {
            writeDoubles(values);
            return;
        }
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || values == null || cols <= 0 || rows <= 0) return;
        int stride = cols * rows;
        int matrices = values.remaining() / stride;
        int pos = values.position();
        int maxFloats = target.capacity() / Float.BYTES;
        for (int m = 0; m < matrices; m++) {
            int base = m * stride;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    int dst = base + c * rows + r;
                    if (dst >= maxFloats) return;
                    target.putFloat(dst * Float.BYTES, (float) values.get(pos + base + r * cols + c));
                }
            }
        }
    }

    public static void writeDoubleMatrix(int cols, int rows, int count, boolean transpose, long ptr) {
        if (!transpose) {
            writeDoubles(cols * rows, count, ptr);
            return;
        }
        ByteBuffer target = ACTIVE_TARGET.get();
        if (target == null || ptr == 0L || cols <= 0 || rows <= 0 || count <= 0) return;
        int stride = cols * rows;
        int maxFloats = target.capacity() / Float.BYTES;
        for (int m = 0; m < count; m++) {
            int base = m * stride;
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    int dst = base + c * rows + r;
                    if (dst >= maxFloats) return;
                    float value = (float) MemoryUtil.memGetDouble(ptr + (long) (base + r * cols + c) * Double.BYTES);
                    target.putFloat(dst * Float.BYTES, value);
                }
            }
        }
    }
}
