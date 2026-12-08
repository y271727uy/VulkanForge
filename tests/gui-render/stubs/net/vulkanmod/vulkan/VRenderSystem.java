package net.vulkanmod.vulkan;
import java.util.function.UnaryOperator;
import net.vulkanmod.integration.opengl.GlCompatState;
import net.vulkanmod.integration.render.RenderStateSnapshot.State;
import net.vulkanmod.integration.render.RenderStateSnapshot.StencilFaceState;
import net.vulkanmod.vulkan.util.MappedBuffer;
import org.lwjgl.opengl.GL11;
/** Semantic setters backed by plain state, with no Vulkan or GUI lifecycle implementation. */
public final class VRenderSystem {
    private static final GlCompatState COMPAT=new GlCompatState();
    public static final MappedBuffer lightDirection0=new MappedBuffer(),lightDirection1=new MappedBuffer(),shaderColor=new MappedBuffer();
    public static int topology;
    private static boolean gui;
    public static GlCompatState getCompatState(){return COMPAT;}
    public static net.vulkanmod.integration.opengl.GlSmallState.Snapshot captureSmallState(){return COMPAT.value.smallState();}
    public static void restoreSmallState(net.vulkanmod.integration.opengl.GlSmallState.Snapshot saved){update(b->b.smallState(saved));}
    private static void update(UnaryOperator<State.Builder> change){COMPAT.value=change.apply(COMPAT.value.toBuilder()).build();}
    public static boolean isGuiRenderPass(){return gui;} public static void setGuiRenderPass(boolean b){gui=b;}
    public static void setShaderColor(float r,float g,float b,float a){shaderColor.set(r,g,b,a);}
    public static void enableBlend(){update(b->b.blendEnabled(true));} public static void disableBlend(){update(b->b.blendEnabled(false));}
    public static void blendFuncSeparate(int s,int d,int sa,int da){update(b->b.blendFuncSeparate(s,d,sa,da));}
    public static void blendOpSeparate(int r,int a){update(b->b.blendEquation(r,a));}
    public static void enableDepthTest(){update(b->b.depthTestEnabled(true));} public static void disableDepthTest(){update(b->b.depthTestEnabled(false));}
    public static void depthMask(boolean v){update(b->b.depthWriteMask(v));} public static void depthFunc(int v){update(b->b.depthCompareFunction(v));}
    public static void enableCapability(int cap){if(cap!=GL11.GL_STENCIL_TEST)throw new AssertionError("unexpected capability");update(b->b.stencilTestEnabled(true));}
    public static void disableCapability(int cap){if(cap!=GL11.GL_STENCIL_TEST)throw new AssertionError("unexpected capability");update(b->b.stencilTestEnabled(false));}
    private static StencilFaceState face(int f){return f==GL11.GL_FRONT?COMPAT.value.frontStencil():COMPAT.value.backStencil();}
    private static void face(int f,StencilFaceState s){update(b->f==GL11.GL_FRONT?b.frontStencil(s):b.backStencil(s));}
    public static void stencilFuncSeparate(int f,int fun,int ref,int mask){var s=face(f);face(f,new StencilFaceState(fun,ref,mask,s.writeMask(),s.failOperation(),s.depthFailOperation(),s.passOperation()));}
    public static void stencilMaskSeparate(int f,int mask){var s=face(f);face(f,new StencilFaceState(s.compareFunction(),s.reference(),s.compareMask(),mask,s.failOperation(),s.depthFailOperation(),s.passOperation()));}
    public static void stencilOpSeparate(int f,int fail,int depthFail,int pass){var s=face(f);face(f,new StencilFaceState(s.compareFunction(),s.reference(),s.compareMask(),s.writeMask(),fail,depthFail,pass));}
    public static void setCullFace(int v){update(b->b.cullFace(v));} public static void setFrontFace(int v){update(b->b.frontFace(v));}
    public static void enableCull(){update(b->b.cullEnabled(true));} public static void disableCull(){update(b->b.cullEnabled(false));}
    public static void setPolygonModeGL(int v){update(b->b.polygonMode(v));}
    public static float polygonOffsetSlope(){return COMPAT.value.polygonOffsetFactor();} public static float polygonOffsetConstant(){return COMPAT.value.polygonOffsetUnits();}
    public static void polygonOffset(float f,float u){update(b->b.polygonOffset(f,u));}
    public static void enablePolygonOffset(){update(b->b.polygonOffsetEnabled(true));} public static void disablePolygonOffset(){update(b->b.polygonOffsetEnabled(false));}
    public static void colorMask(boolean r,boolean g,boolean blue,boolean a){update(b->b.colorMask(r,g,blue,a));}
    public static void restoreIndexedColorState(GlCompatState.IndexedColorState saved){update(b->b.indexedColorState(saved));}
    public static void logicOp(int v){update(b->b.logicOpFunction(v));} public static void enableColorLogicOp(){update(b->b.logicOpEnabled(true));} public static void disableColorLogicOp(){update(b->b.logicOpEnabled(false));}
    public static void restorePrimitiveTopology(int v){topology=v;}
    public static void setViewport(int x,int y,int w,int h){update(b->b.viewport(x,y,w,h));}
    public static void setScissorBox(int x,int y,int w,int h){update(b->b.scissor(COMPAT.value.scissorEnabled(),x,y,w,h));}
    public static void enableScissor(){update(b->b.scissor(true,COMPAT.value.scissorX(),COMPAT.value.scissorY(),COMPAT.value.scissorWidth(),COMPAT.value.scissorHeight()));}
    public static void disableScissor(){update(b->b.scissor(false,COMPAT.value.scissorX(),COMPAT.value.scissorY(),COMPAT.value.scissorWidth(),COMPAT.value.scissorHeight()));}
}
