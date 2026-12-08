package net.vulkanmod.vulkan;
import net.vulkanmod.integration.opengl.GlCompatState;
import net.vulkanmod.vulkan.util.MappedBuffer;
import static org.lwjgl.opengl.GL11.*;
/** External renderer boundary only: every indexed/global color semantic delegates to real GlCompatState. */
public final class VRenderSystem {
 private static final GlCompatState STATE=new GlCompatState();
 public static final MappedBuffer lightDirection0=new MappedBuffer(),lightDirection1=new MappedBuffer(),shaderColor=new MappedBuffer();
 public static int topology,legacyMask; public static boolean legacyBlend; private static boolean gui;private static float slope,units;
 public static GlCompatState getCompatState(){return STATE;}
 public static net.vulkanmod.integration.opengl.GlSmallState.Snapshot captureSmallState(){return STATE.smallState().capture();}
 public static void restoreSmallState(net.vulkanmod.integration.opengl.GlSmallState.Snapshot saved){STATE.smallState().restore(saved);}
 public static void restoreIndexedColorState(GlCompatState.IndexedColorState saved){STATE.restoreIndexedColorState(saved);legacyBlend=STATE.blendEnabled();legacyMask=STATE.indexedColorMask(0);}
 public static void enableBlend(){STATE.enable(GL_BLEND);} public static void disableBlend(){STATE.disable(GL_BLEND);}
 public static void blendFuncSeparate(int s,int d,int sa,int da){STATE.setBlendFuncSeparate(s,d,sa,da);}
 public static void blendOpSeparate(int r,int a){STATE.setBlendEquation(r,a);}
 public static void enableDepthTest(){STATE.enable(GL_DEPTH_TEST);}public static void disableDepthTest(){STATE.disable(GL_DEPTH_TEST);}
 public static void depthMask(boolean b){STATE.setDepthMask(b);}public static void depthFunc(int f){STATE.setDepthFunc(f);}
 public static void colorMask(boolean r,boolean g,boolean b,boolean a){STATE.setColorMask(r,g,b,a);}
 public static void enableCull(){STATE.enable(GL_CULL_FACE);}public static void disableCull(){STATE.disable(GL_CULL_FACE);}
 public static void restorePrimitiveTopology(int t){topology=t;}
 public static void setGuiRenderPass(boolean b){gui=b;}public static boolean isGuiRenderPass(){return gui;}
 public static void setShaderColor(float r,float g,float b,float a){shaderColor.set(r,g,b,a);}
 public static void stencilFuncSeparate(int f,int fun,int ref,int m){STATE.setStencilFuncSeparate(f,fun,ref,m);}
 public static void stencilMaskSeparate(int f,int m){STATE.setStencilMaskSeparate(f,m);}
 public static void stencilOpSeparate(int f,int a,int b,int c){STATE.setStencilOpSeparate(f,a,b,c);}
 public static void enableCapability(int c){STATE.enable(c);}public static void disableCapability(int c){STATE.disable(c);}
 public static void setCullFace(int f){STATE.setCullFace(f);}public static void setFrontFace(int f){STATE.setFrontFace(f);}
 public static void setPolygonModeGL(int m){STATE.setPolygonMode(m);}public static void polygonOffset(float a,float b){slope=a;units=b;}
 public static float polygonOffsetSlope(){return slope;}public static float polygonOffsetConstant(){return units;}
 public static void enablePolygonOffset(){STATE.enable(GL_POLYGON_OFFSET_FILL);}public static void disablePolygonOffset(){STATE.disable(GL_POLYGON_OFFSET_FILL);}
 public static void logicOp(int o){STATE.setLogicOp(o);}public static void enableColorLogicOp(){STATE.enable(GL_COLOR_LOGIC_OP);}public static void disableColorLogicOp(){STATE.disable(GL_COLOR_LOGIC_OP);}
 public static void setViewport(int x,int y,int w,int h){STATE.setViewport(x,y,w,h);}public static void setScissorBox(int x,int y,int w,int h){STATE.setScissorBox(x,y,w,h);}
 public static void enableScissor(){STATE.enable(GL_SCISSOR_TEST);}public static void disableScissor(){STATE.disable(GL_SCISSOR_TEST);}
}
