package org.lwjgl.opengl;
/** Any accidental original call fails instead of touching a native GL context. */
public final class GL11 {
    public static void glScissor(int x, int y, int width, int height) {
        throw new AssertionError("unredirected GL11 scissor");
    }
}
