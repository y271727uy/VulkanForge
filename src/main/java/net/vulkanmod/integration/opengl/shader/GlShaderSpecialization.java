package net.vulkanmod.integration.opengl.shader;

/**
 * Contract between translated GL programs and pipeline creation: specialization constant ids (uint) the translator
 * declares, and the device limits it compiles against. Context-free so the translator stays testable offline.
 */
public final class GlShaderSpecialization {
    // glslang accepts constant_id up to 2047; these sit at the top of that range, away from author-chosen ids.
    /** Enabled GL_CLIP_DISTANCEi planes, bit i. */
    public static final int CLIP_MASK = 2040;
    /** Color outputs (by location) to store unencoded into an sRGB attachment. */
    public static final int SRGB_RAW = 2041;
    /** glPointSize (float), clamped to the device's point size range. */
    public static final int POINT_SIZE = 2042;
    /** 1 while GL_PROGRAM_POINT_SIZE is enabled: the program's own gl_PointSize is kept. */
    public static final int PROGRAM_POINT_SIZE = 2043;

    private static volatile int maxClipDistances = 8;
    private static volatile boolean geometryPointSize = true;

    private GlShaderSpecialization() { }

    /** GL_MAX_CLIP_DISTANCES of the logical device; 0 refuses gl_ClipDistance. */
    public static int maxClipDistances() { return maxClipDistances; }

    public static void setMaxClipDistances(int value) { maxClipDistances = Math.max(0, value); }

    /** Whether geometry shaders may write gl_PointSize (shaderTessellationAndGeometryPointSize). */
    public static boolean geometryPointSize() { return geometryPointSize; }

    public static void setGeometryPointSize(boolean value) { geometryPointSize = value; }
}
