package dev.engine_room.flywheel.backend.gl;

/** Deliberately violates every old isolation assertion. Test-only. */
public final class GlCompat {
    static { net.vulkanmod.Initializer.optionalLoads++; }
    public static final Object CAPABILITIES = new Object();
    public static final boolean SUPPORTS_INSTANCING = true;
    public static final boolean SUPPORTS_INDIRECT = true;
    public static final boolean SUPPORTS_DSA = true;
    public static final String MAX_GLSL_VERSION = "V460";
    public static final String DRIVER = "fixture";
}
