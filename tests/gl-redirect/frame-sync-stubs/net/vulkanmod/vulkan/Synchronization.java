package net.vulkanmod.vulkan;
public final class Synchronization {
 public static final Synchronization INSTANCE=new Synchronization();
 public void waitFences(){net.vulkanmod.integration.opengl.FrameSyncProbe.event("fences.wait");}
}
