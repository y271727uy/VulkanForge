package net.vulkanmod.vulkan;
import net.vulkanmod.integration.opengl.FrameSyncProbe;
import net.vulkanmod.integration.opengl.GlCompatState;
public final class VRenderSystem {
 public static GlCompatState state=new GlCompatState();
 public static GlCompatState getCompatState(){return state;}
 public static void setViewport(int x,int y,int w,int h){state.vx=x;state.vy=y;state.vw=w;state.vh=h;FrameSyncProbe.event("viewport:"+x+","+y+","+w+","+h);}
 public static void setScissorBox(int x,int y,int w,int h){state.sx=x;state.sy=y;state.sw=w;state.sh=h;FrameSyncProbe.event("scissor.box:"+x+","+y+","+w+","+h);}
 public static void enableScissor(){state.scissor=true;FrameSyncProbe.event("scissor.on");}
 public static void disableScissor(){state.scissor=false;FrameSyncProbe.event("scissor.off");}
 public static void enableCull(){state.cull=true;FrameSyncProbe.event("cull.on");}
 public static void disableCull(){state.cull=false;FrameSyncProbe.event("cull.off");}
}
