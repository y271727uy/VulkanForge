package net.vulkanmod.integration.opengl.shader;

import java.util.List;

/**
 * Linked transform feedback outputs of a program. The vertex stage always captures into one interleaved Vulkan buffer
 * of {@code stride} bytes per vertex; {@code targets} says which bytes of a captured vertex belong to which GL buffer
 * binding point (one target for INTERLEAVED_ATTRIBS, one per varying for SEPARATE_ATTRIBS).
 */
public record GlFeedbackLayout(int mode,List<Varying> varyings,List<Target> targets,int stride) {
    public static final int INTERLEAVED_ATTRIBS=0x8C8C, SEPARATE_ATTRIBS=0x8C8D;
    /** GL_MAX_TRANSFORM_FEEDBACK_*. 64 components are 256 bytes; Vulkan guarantees 512 per captured vertex. */
    public static final int MAX_INTERLEAVED_COMPONENTS=64, MAX_SEPARATE_ATTRIBS=4, MAX_SEPARATE_COMPONENTS=16;
    public static final GlFeedbackLayout NONE=new GlFeedbackLayout(INTERLEAVED_ATTRIBS,List.of(),List.of(),0);
    /** As GetTransformFeedbackVarying reports it: name as specified, array size, GL type. */
    public record Varying(String name,int size,int type) { }
    public record Target(int offset,int stride) { }
    public GlFeedbackLayout {
        varyings=List.copyOf(varyings);targets=List.copyOf(targets);
    }
    public boolean empty(){return varyings.isEmpty();}
}
