package net.vulkanmod.gl;

/** Object-presence and call-recording boundary, no completion/restoration policy. */
public final class VkGlFramebuffer {
 private static final java.util.Map<Integer,VkGlFramebuffer> objects=new java.util.HashMap<>();
 public static void resetObjects(){objects.clear();objects.put(12,new VkGlFramebuffer());objects.put(34,new VkGlFramebuffer());}
 public static VkGlFramebuffer getFramebuffer(int id){return objects.get(id);}
 public static void deleteFramebuffer(int id){objects.remove(id);net.vulkanmod.integration.opengl.FrameSyncProbe.event("fbo.delete:"+id);}
 public static int preserveDepth;
 public static void preserveBindingBegin(){preserveDepth++;}
 public static void preserveBindingEnd(){preserveDepth--;}
 public static void bindFramebuffer(int target,int id){
  if(id!=0&&!objects.containsKey(id))throw new AssertionError("attempted to rebind deleted FBO "+id);
  if(target==0x8CA9)net.vulkanmod.vulkan.VRenderSystem.state.draw=id;
  else if(target==0x8CA8)net.vulkanmod.vulkan.VRenderSystem.state.read=id;
  else throw new AssertionError("unexpected target");
  net.vulkanmod.integration.opengl.FrameSyncProbe.event((target==0x8CA9?"draw.fbo:":"read.fbo:")+id);
 }
}
