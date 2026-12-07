package net.vulkanmod.gl;

/** Audited compatibility limits, not a declaration of OpenGL/extension completeness. */
public final class GlBufferLimits {
    public static final int UNIFORM_BUFFER_BINDINGS = 32;
    public static final int UNIFORM_BUFFER_OFFSET_ALIGNMENT = 16;
    public static final int MAX_UNIFORM_BLOCK_SIZE = 65_536;
    public static final int MAX_EXTERNAL_UNIFORM_BLOCKS = 7;

    private GlBufferLimits() { }
}
