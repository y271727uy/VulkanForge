package net.vulkanmod.api.overlay;

/** Native-layout constants for the standard 2D instanced vertex payload. */
public final class OverlayInstanceLayout {
    /** Version 2 layout: rectangle, UV rectangle, color, and transform. */
    public static final int STRIDE_BYTES = 64;
    public static final int RECT_OFFSET_BYTES = 0;
    public static final int UV_RECT_OFFSET_BYTES = 16;
    public static final int COLOR_OFFSET_BYTES = 32;
    public static final int TRANSFORM_OFFSET_BYTES = 48;
    public static final int TRANSFORM_ROTATION_OFFSET_BYTES = 48;
    public static final int TRANSFORM_PIVOT_X_OFFSET_BYTES = 52;
    public static final int TRANSFORM_PIVOT_Y_OFFSET_BYTES = 56;
    public static final int TRANSFORM_FLAGS_OFFSET_BYTES = 60;

    private OverlayInstanceLayout() {
    }

    public static int byteSize(int instanceCount) {
        if (instanceCount < 0) {
            throw new IllegalArgumentException("instanceCount cannot be negative");
        }
        return Math.multiplyExact(instanceCount, STRIDE_BYTES);
    }
}
