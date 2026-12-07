package org.lwjgl.opengl;
/** Any accidental original call fails instead of silently passing. */
public final class GL30 {
    public static void glBindFramebuffer(int target, int framebuffer) { throw new AssertionError("unredirected GL30 bind"); }
    public static int glCheckFramebufferStatus(int target) { throw new AssertionError("unredirected GL30 status"); }
}
