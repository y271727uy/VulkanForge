package net.vulkanmod.integration.opengl;
/** Isolated boundary stub; production custom-program behavior has its own native/runtime tests. */
public final class GlProgramRuntime {
    public static boolean selected;
    public static boolean failDraw;
    public static int customDraws;
    public static void minecraftShaderSelected() { selected = false; }
    public static boolean drawIfSelected(com.mojang.blaze3d.vertex.BufferBuilder.RenderedBuffer buffer) {
        if (!selected) return false;
        if (failDraw) throw new IllegalStateException("fixture custom draw failure");
        customDraws++;
        return true;
    }
}
