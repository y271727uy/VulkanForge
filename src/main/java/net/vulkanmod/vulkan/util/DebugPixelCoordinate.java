package net.vulkanmod.vulkan.util;

import java.util.Locale;

public final class DebugPixelCoordinate {
    public enum Orientation {
        TOP_LEFT,
        BOTTOM_LEFT
    }

    private DebugPixelCoordinate() {
    }

    public static Orientation orientationFor(String stage, String targetName, String side) {
        if ("display".equals(targetName) || "swapchain".equals(side)) {
            return Orientation.TOP_LEFT;
        }
        return Orientation.BOTTOM_LEFT;
    }

    public static TargetPoint toTarget(int displayX, int displayY, int targetWidth, int targetHeight,
                                       Orientation orientation) {
        int x = clamp(displayX, 0, Math.max(0, targetWidth - 1));
        int y = clamp(displayY, 0, Math.max(0, targetHeight - 1));
        if (orientation == Orientation.BOTTOM_LEFT) {
            y = Math.max(0, targetHeight - 1) - y;
        }
        return new TargetPoint(displayX, displayY, x, y, orientation);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public record TargetPoint(int displayX, int displayY, int targetX, int targetY, Orientation orientation) {
        public String logString() {
            return String.format(Locale.ROOT, "display=(%d,%d) target=(%d,%d) orientation=%s",
                    displayX, displayY, targetX, targetY, orientation);
        }
    }
}
