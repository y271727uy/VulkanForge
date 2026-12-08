package net.vulkanmod.vulkan;
/** External renderer state boundary with the real compatibility context. */
public final class VRenderSystem {
 private static final net.vulkanmod.integration.opengl.GlCompatState STATE=new net.vulkanmod.integration.opengl.GlCompatState();
 public static net.vulkanmod.integration.opengl.GlCompatState getCompatState(){return STATE;}
 public static int topology;
 public static void restorePrimitiveTopology(int value){topology=value;}
 public static void setPrimitiveTopologyGL(int value){topology=value;}
}
