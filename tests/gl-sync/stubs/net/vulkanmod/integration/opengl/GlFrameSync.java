package net.vulkanmod.integration.opengl;

/** Offline completion boundary: observes publication ordering and simulates a failed submit. */
public final class GlFrameSync {
    public static int finishes;
    public static boolean fail;
    public static void finish() {
        finishes++;
        if (fail) throw new IllegalStateException("injected submit failure");
    }
}
