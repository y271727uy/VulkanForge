package net.vulkanmod.integration.opengl;
public final class GlFrameSync {
 public static final java.util.List<String> EVENTS=new java.util.ArrayList<>();
 public static boolean inCallback,failWait,resetDrawForWait;
 public static <T>T submitAndWait(java.util.function.Supplier<T> op){
  EVENTS.add("submit-uploads");EVENTS.add("wait");
  if(failWait)throw new IllegalStateException("test wait failed");
  if(resetDrawForWait)net.vulkanmod.vulkan.VRenderSystem.getCompatState().bindDrawFramebuffer(0);
  inCallback=true;EVENTS.add("begin-completed-operation");
  try{return op.get();}finally{inCallback=false;EVENTS.add("restore");}
 }
 public static void check(String operation){if(!inCallback)throw new AssertionError("GPU operation outside completion: "+operation);EVENTS.add(operation);}
}
