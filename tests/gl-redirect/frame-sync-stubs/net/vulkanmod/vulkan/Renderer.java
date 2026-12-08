package net.vulkanmod.vulkan;
import net.vulkanmod.integration.opengl.FrameSyncProbe;
import net.vulkanmod.vulkan.shader.Pipeline;
public final class Renderer {
 public static Renderer instance;
 public static boolean recording;
 public static Scissor physicalScissor;
 public Pipeline pipeline=new Pipeline();
 public Pipeline restoredPipeline;
 public static Renderer getInstance(){return instance;}
 public static boolean isRecording(){return recording;}
 public static Scissor getScissor(){return physicalScissor;}
 public Pipeline getBoundPipeline(){return pipeline;}
 public void submitUploads(){FrameSyncProbe.event("renderer.uploads");}
 public void flushForReadback(){FrameSyncProbe.event("renderer.flush");}
 public void restoreGraphicsPipeline(Pipeline saved){restoredPipeline=saved;FrameSyncProbe.event("pipeline.restore");}
 public MainPass getMainPass(){return new MainPass();}
 public static final class MainPass{public void rebindMainTarget(){VRenderSystem.state.draw=0;FrameSyncProbe.event("main.rebind");}}
 public record Scissor(int x,int y,int width,int height){}
 public static void restoreScissor(Scissor saved){physicalScissor=saved;FrameSyncProbe.event("physical.scissor");}
 public static boolean invertedViewport;
 public static boolean hasInvertedViewport(){return invertedViewport;}
 public static void setInvertedViewport(int x,int y,int w,int h){FrameSyncProbe.event("viewport.inverted");}
}
