package net.vulkanmod.integration.opengl;
public final class GlFrameSync {public static boolean fail,inCallback,clearBindingsBeforeCallback;public static final java.util.List<String> events=new java.util.ArrayList<>();
public static <T>T submitAndWait(java.util.function.Supplier<T> op){events.add("submit");events.add("wait");if(fail)throw new IllegalStateException("test wait failure");if(clearBindingsBeforeCallback){net.vulkanmod.vulkan.VRenderSystem.getCompatState().bindDrawFramebuffer(0);net.vulkanmod.vulkan.VRenderSystem.getCompatState().bindReadFramebuffer(0);}inCallback=true;try{return op.get();}finally{inCallback=false;events.add("restore");}}
public static void event(String name){if(!inCallback)throw new AssertionError("GPU mutation outside completion: "+name);events.add(name);}}

