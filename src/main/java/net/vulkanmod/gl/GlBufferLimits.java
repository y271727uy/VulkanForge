package net.vulkanmod.gl;

/** Audited compatibility limits, not a declaration of OpenGL/extension completeness. */
public final class GlBufferLimits {
    public static final int UNIFORM_BUFFER_BINDINGS = 36;
    public static final int UNIFORM_BUFFER_OFFSET_ALIGNMENT = 16;
    public static final int MAX_UNIFORM_BLOCK_SIZE = 65_536;
    /** External blocks active in one shader stage; the internal generic-uniform UBO is additional. */
    public static final int MAX_STAGE_UNIFORM_BLOCKS = 12;
    /** GL combined-stage block capacity, including future deferred shader stages. */
    public static final int MAX_COMBINED_UNIFORM_BLOCKS = 36;
    /** Aggregate external-block storage capacity of a linked program, not a per-stage limit. */
    public static final int MAX_EXTERNAL_UNIFORM_BLOCKS = MAX_COMBINED_UNIFORM_BLOCKS;

    private GlBufferLimits() { }
}
