package net.vulkanmod.vulkan.shader.uniform;

/**
 * Optional stock terrain uniform upload scope. It is renderer-owned and has
 * no shader-pack or addon lifecycle semantics.
 */
public final class TerrainUniformScope {
    private static final boolean ENABLED = !Boolean.getBoolean("vulkanmod.performance.disableUniformScope");
    private static long epoch;
    private static int depth;
    private static boolean worldPresent;

    private TerrainUniformScope() {
    }

    public static void begin() {
        epoch++;
        depth++;
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        worldPresent = minecraft != null && minecraft.level != null;
    }

    public static void end() {
        epoch++;
        depth = Math.max(0, depth - 1);
    }

    public static long uploadEpoch() {
        return ENABLED && worldPresent && depth == 1 ? epoch : 0L;
    }
}
