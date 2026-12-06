package net.vulkanmod.integration.minecraft.util;

public final class ARGB {
    private ARGB() {
    }

    public static int alpha(int color) { return color >>> 24 & 0xFF; }
    public static int red(int color) { return color >>> 16 & 0xFF; }
    public static int green(int color) { return color >>> 8 & 0xFF; }
    public static int blue(int color) { return color & 0xFF; }

    public static float alphaFloat(int color) { return alpha(color) / 255.0f; }
    public static float redFloat(int color) { return red(color) / 255.0f; }
    public static float greenFloat(int color) { return green(color) / 255.0f; }
    public static float blueFloat(int color) { return blue(color) / 255.0f; }

    public static int color(int alpha, int red, int green, int blue) {
        return (alpha & 0xFF) << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | blue & 0xFF;
    }

    public static int scaleRGB(int color, float red, float green, float blue) {
        return color(alpha(color),
                Math.min(255, Math.round(red(color) * red)),
                Math.min(255, Math.round(green(color) * green)),
                Math.min(255, Math.round(blue(color) * blue)));
    }
}
