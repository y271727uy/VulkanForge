package net.vulkanmod.vulkan.texture;

import java.nio.ByteBuffer;
import java.util.Objects;

/** Validates the readable byte range before a texture upload reaches native memory. */
public final class UploadSourceRange {
    private UploadSourceRange() {
    }

    public static long requiredBytes(int width, int height, int skipRows, int skipPixels,
                                     int rowLength, int bytesPerPixel) {
        if (width < 0 || height < 0 || skipRows < 0 || skipPixels < 0 || bytesPerPixel <= 0) {
            throw new IllegalArgumentException("Invalid texture upload extent or pixel size");
        }

        int effectiveRowLength = rowLength == 0 ? width : rowLength;
        if (effectiveRowLength < width) {
            throw new IllegalArgumentException("Upload row length is smaller than upload width");
        }
        if (width == 0 || height == 0) {
            return 0;
        }

        long skippedPixels = Math.addExact(Math.multiplyExact((long) effectiveRowLength, skipRows), skipPixels);
        long finalRowExtent = Math.addExact(Math.multiplyExact((long) effectiveRowLength, height - 1L), width);
        return Math.multiplyExact(Math.addExact(skippedPixels, finalRowExtent), bytesPerPixel);
    }

    public static void requireAvailable(ByteBuffer source, int width, int height,
                                        int skipRows, int skipPixels, int rowLength,
                                        int bytesPerPixel) {
        Objects.requireNonNull(source, "source");
        long required = requiredBytes(width, height, skipRows, skipPixels, rowLength, bytesPerPixel);
        int available = source.remaining();
        if (required > available) {
            throw new IllegalArgumentException("Insufficient upload source bytes: required "
                    + required + ", remaining " + available);
        }
    }
}
