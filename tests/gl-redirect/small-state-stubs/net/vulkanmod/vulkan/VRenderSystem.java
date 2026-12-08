package net.vulkanmod.vulkan;
/** Environment only. Real canonical state and real PipelineState are compiled by this suite. */
public final class VRenderSystem {
    private static final net.vulkanmod.integration.opengl.GlCompatState STATE=new net.vulkanmod.integration.opengl.GlCompatState();
    public static int topology=3;
    public static net.vulkanmod.integration.opengl.GlCompatState getCompatState(){return STATE;}
    public static int getColorMask(){return 15;}
}
