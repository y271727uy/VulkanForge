package net.vulkanmod.render.vertex.format;

public abstract class I32_SNorm {
    private static final float NORM_INV = 1.0f / 127.0f;

    public static int packNormal(float x, float y, float z) {
        // Clamped like BufferVertexConsumer.normalIntValue: scaled normals must not wrap around.
        x = Math.max(-1.0f, Math.min(1.0f, x)) * 127.0f;
        y = Math.max(-1.0f, Math.min(1.0f, y)) * 127.0f;
        z = Math.max(-1.0f, Math.min(1.0f, z)) * 127.0f;

        return ((int)x & 0xFF) | ((int)y & 0xFF) << 8|  ((int)z & 0xFF) << 16;
    }

    public static int packNormal(int x, int y, int z) {
        return (x & 0xFF) | (y & 0xFF) << 8|  (z & 0xFF) << 16;
    }

    public static float unpackX(int i) {
        return (byte)(i & 0xFF) * NORM_INV;
    }

    public static float unpackY(int i) {
        return (byte)((i >> 8) & 0xFF) * NORM_INV;
    }

    public static float unpackZ(int i) {
        return (byte)((i >> 16) & 0xFF) * NORM_INV;
    }
}
