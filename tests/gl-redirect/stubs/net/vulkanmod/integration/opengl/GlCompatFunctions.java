package net.vulkanmod.integration.opengl;
public final class GlCompatFunctions {
    public static int binds, checks, scissors, lastTarget, lastFramebuffer;
    public static int enables, disables, lastCap;
    public static RuntimeException failure;
    public static LinkageError linkageFailure;
    public static void enable(int cap) {
        if (fail) throw new IllegalStateException("fixture failure");
        if (linkageFailure != null) throw linkageFailure;
        if (failure != null) throw failure;
        enables++; lastCap = cap;
    }
    public static void disable(int cap) {
        if (fail) throw new IllegalStateException("fixture failure");
        if (linkageFailure != null) throw linkageFailure;
        if (failure != null) throw failure;
        disables++; lastCap = cap;
    }
    public static int lastX, lastY, lastWidth, lastHeight;
    public static void scissor(int x, int y, int width, int height) {
        if (fail) throw new IllegalStateException("fixture failure");
        scissors++; lastX = x; lastY = y; lastWidth = width; lastHeight = height;
    }
    public static boolean fail;
    public static void bindFramebuffer(int target, int framebuffer) {
        if (fail) throw new IllegalStateException("fixture failure");
        binds++; lastTarget = target; lastFramebuffer = framebuffer;
    }
    public static int checkFramebufferStatus(int target) {
        if (fail) throw new IllegalStateException("fixture failure");
        checks++; lastTarget = target;
        return 0x8CD5;
    }
}
