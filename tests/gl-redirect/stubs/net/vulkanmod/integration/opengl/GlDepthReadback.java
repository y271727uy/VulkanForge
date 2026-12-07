package net.vulkanmod.integration.opengl;
/** Native depth service boundary; no fake production GL implementation. */
public final class GlDepthReadback {
    public static Object[] lastArgs;
    public static RuntimeException failure;
    public static void readPixels(int x, int y, int width, int height, int format, int type, java.nio.FloatBuffer pixels) {
        lastArgs = new Object[]{x, y, width, height, format, type, pixels};
        if (failure != null) throw failure;
    }
}
