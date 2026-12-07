package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlVertexArray;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import static org.lwjgl.vulkan.VK10.*;

/** Runs production runtime, packer, stores and actual shaderc; only GPU/MC boundaries are stubs. */
public final class GlNativeDrawRuntimeTest {
    private static int assertions;
    private static final int ARRAY=0x8892,ELEMENT=0x8893,STATIC=0x88E4;
    private static final Renderer.Drawer DRAWER=Renderer.DRAWER;
    private static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    private static void arrays(int first,int count,int instances){GlProgramRuntime.drawNative(0,first,count,false,0,0,instances,0);}
    private static void elements(int count,long offset,int instances,int base){GlProgramRuntime.drawNative(4,0,count,true,0x1401,offset,instances,base);}
    private static void error(int expected,String message){int actual=VRenderSystem.getCompatState().errors().getAndClear();check(actual==expected,message+" expected="+expected+" actual="+actual);}
    private static void rejected(String label,Runnable action,int expected){
        VRenderSystem.getCompatState().errors().clear();
        int nativeBefore=DRAWER.nativeCalls,mcBefore=DRAWER.mcCalls,prepares=GlProgramPipelines.nativePrepares;
        action.run();
        check(DRAWER.nativeCalls==nativeBefore,label+": no native backend submission");
        check(DRAWER.mcCalls==mcBefore,label+": no MC fallback");
        check(GlProgramPipelines.nativePrepares==prepares,label+": no premature pipeline preparation");
        error(expected,label);
    }
    private static int shader(int type,String source){
        int shader=GlProgramRuntime.glCreateShader(type);
        // Real public runtime pointer ingress, not reflection into or a replacement for the store.
        try(MemoryStack stack=MemoryStack.stackPush()){
            ByteBuffer text=stack.UTF8(source,false);
            var strings=stack.pointers(MemoryUtil.memAddress(text));
            IntBuffer lengths=stack.ints(text.remaining());
            GlProgramRuntime.nglShaderSource(shader,1,MemoryUtil.memAddress(strings),MemoryUtil.memAddress(lengths));
        }
        GlProgramRuntime.glCompileShader(shader);
        check(GlProgramRuntime.glGetShaderi(shader,0x8B81)==1,GlProgramRuntime.glGetShaderInfoLog(shader,65536));
        return shader;
    }
    private static int program(String declarations,String position){
        int vertex=shader(0x8B31,"#version 450\n"+declarations+"\nvoid main(){gl_Position="+position+";}\n");
        int fragment=shader(0x8B30,"#version 450\nout vec4 color;\nvoid main(){color=vec4(1);}\n");
        int program=GlProgramRuntime.glCreateProgram();
        GlProgramRuntime.glAttachShader(program,vertex);GlProgramRuntime.glAttachShader(program,fragment);
        GlProgramRuntime.glLinkProgram(program);
        check(GlProgramRuntime.glGetProgrami(program,0x8B82)==1,GlProgramRuntime.glGetProgramInfoLog(program,65536));
        return program;
    }
    private static int buffer(int target,float[] values){
        int name=VkGlBuffer.glGenBuffers();VkGlBuffer.glBindBuffer(target,name);VkGlBuffer.glBufferData(target,values,STATIC);return name;
    }
    private static int indices(){
        int name=VkGlBuffer.glGenBuffers();VkGlBuffer.glBindBuffer(ELEMENT,name);
        try(MemoryStack stack=MemoryStack.stackPush()){
            ByteBuffer bytes=stack.bytes((byte)2,(byte)0,(byte)1);VkGlBuffer.glBufferData(ELEMENT,bytes,STATIC);
        }
        return name;
    }
    private static void pointer(){VkGlVertexArray.pointer(0,3,0x1406,false,false,0,0);VkGlVertexArray.enable(0,true);}
    private static void backendRejection(){
        int calls=DRAWER.nativeCalls,mc=DRAWER.mcCalls,prepares=GlProgramPipelines.nativePrepares;
        VRenderSystem.topology=999;
        GlProgramPipelines.rejectNative=true;arrays(0,3,1);GlProgramPipelines.rejectNative=false;
        check(GlProgramPipelines.nativePrepares==prepares+1,"pipeline null path reaches native pipeline boundary");
        check(DRAWER.nativeCalls==calls,"pipeline null suppresses submission");
        check(DRAWER.mcCalls==mc&&VRenderSystem.topology==999,"pipeline null never falls back to MC and restores topology");
        error(0x502,"pipeline rejection retains backend-owned error policy");
        GlProgramPipelines.failNative=true;arrays(0,3,1);GlProgramPipelines.failNative=false;
        check(DRAWER.nativeCalls==calls&&DRAWER.mcCalls==mc&&VRenderSystem.topology==999,"pipeline exception has no submission or MC fallback and restores topology");
        error(0x502,"pipeline exception translated to INVALID_OPERATION");
        long successful=GlProgramRuntime.statistics().get("vkDraws");
        DRAWER.fail=true;arrays(0,3,1);DRAWER.fail=false;
        check(DRAWER.nativeCalls==calls+1&&DRAWER.mcCalls==mc,"backend exception attempted native only");
        check(GlProgramRuntime.statistics().get("vkDraws")==successful,"backend failure not counted as successful draw");
        error(0x502,"backend exception translated to INVALID_OPERATION");
    }
    public static void main(String[] args){
        int vao=VkGlVertexArray.gen();VkGlVertexArray.bind(vao);
        rejected("program zero",()->arrays(0,3,1),0x502);
        int p=program("layout(location=0) in vec3 position;","vec4(position,1)");
        GlProgramRuntime.glUseProgram(p);
        VkGlVertexArray.bind(0);rejected("VAO zero",()->arrays(0,3,1),0x502);VkGlVertexArray.bind(vao);
        VkGlVertexArray.enable(0,true);rejected("enabled attribute missing buffer",()->arrays(0,3,1),0x502);
        int vbo=buffer(ARRAY,new float[]{10,11,12});pointer();
        rejected("vertex store too short",()->arrays(0,2,1),0x502);
        VkGlBuffer.glBufferData(ARRAY,new float[]{10,11,12,20,21,22,30,31,32,40,41,42},STATIC);
        VkGlBuffer.glMapBuffer(ARRAY,0x88B8);rejected("mapped vertex buffer",()->arrays(0,3,1),0x502);VkGlBuffer.glUnmapBuffer(ARRAY);
        int ebo=indices();VkGlBuffer.glMapBuffer(ELEMENT,0x88B8);
        rejected("mapped element buffer",()->elements(3,0,1,0),0x502);VkGlBuffer.glUnmapBuffer(ELEMENT);
        rejected("element range too short",()->elements(3,1,1,0),0x502);
        rejected("unsupported primitive",()->GlProgramRuntime.drawNative(2,0,3,false,0,0,1,0),0x500);
        rejected("missing EBO",()->{VkGlBuffer.glBindBuffer(ELEMENT,0);elements(3,0,1,0);},0x502);VkGlBuffer.glBindBuffer(ELEMENT,ebo);
        Renderer.recording=false;rejected("not recording",()->arrays(0,3,1),0x502);Renderer.recording=true;
        Renderer.INSTANCE.pass.active=false;rejected("inactive render pass",()->arrays(0,3,1),0x502);Renderer.INSTANCE.pass.active=true;
        rejected("zero count no-op",()->arrays(0,0,1),0);
        int calls=DRAWER.nativeCalls;arrays(1,3,1);
        check(DRAWER.nativeCalls==calls+1&&DRAWER.mcCalls==0,"valid arrays issue one native draw and no MC fallback");
        check(DRAWER.vertexCount==3&&DRAWER.firstVertex==1&&DRAWER.instanceCount==1,"array first/count/instances preserved");
        check(DRAWER.vertexBinding&&!DRAWER.instanceBinding&&DRAWER.indices==null,"vertex binding only, no synthetic triangle-list indices");
        check(DRAWER.vertices.remaining()==64&&DRAWER.vertices.getFloat(16)==20&&DRAWER.vertices.getFloat(28)==1,"prefix preserved, canonical vec4 slot and default w");
        check(GlProgramPipelines.lastLayout.bindings().get(0).stride()==16,"real packer stride reaches runtime pipeline boundary");
        check(GlProgramPipelines.lastExecutable.vertexSpirv().length>20,"real shaderc produced executable SPIR-V");
        error(0,"valid arrays");
        elements(3,0,2,1);
        check(DRAWER.indexCount==3&&DRAWER.instanceCount==2&&DRAWER.firstVertex==0,"indexed packet preserves instances and folds baseVertex exactly once");
        check(DRAWER.indexType==VK_INDEX_TYPE_UINT16,"unsigned-byte source indices widened to Vulkan UINT16");
        check(DRAWER.indices.getShort(0)==2&&DRAWER.indices.getShort(2)==3&&DRAWER.indices.getShort(4)==1,"element baseVertex and provoking-LAST rotation preserved");
        error(0,"valid indexed");
        backendRejection();
        int instanceProgram=program("layout(location=0) in vec3 position;\nlayout(location=4) in vec2 shift;","vec4(position+vec3(shift,0),1)");
        GlProgramRuntime.glUseProgram(instanceProgram);
        buffer(ARRAY,new float[]{2,3,8,9});VkGlVertexArray.pointer(4,2,0x1406,false,false,0,0);VkGlVertexArray.enable(4,true);VkGlVertexArray.divisor(4,2);
        arrays(0,3,3);
        check(DRAWER.vertexBinding&&DRAWER.instanceBinding&&DRAWER.instanceCount==3&&VRenderSystem.topology==999,"two real streams, native instance count, previous topology restored");
        check(GlProgramPipelines.lastLayout.bindings().size()==2&&GlProgramPipelines.lastLayout.attributes().get(1).binding()==1,"instance location 4 routed to binding1");
        check(DRAWER.instances.remaining()==48&&DRAWER.instances.getFloat(0)==2&&DRAWER.instances.getFloat(16)==2&&DRAWER.instances.getFloat(32)==8,"divisor2 expanded independently of native InstanceID");
        error(0,"valid instanced");
        VkGlVertexArray.enable(0,false);VkGlVertexArray.enable(4,false);
        int builtin=program("","vec4(float(gl_VertexID),float(gl_InstanceID),0,1)");GlProgramRuntime.glUseProgram(builtin);
        arrays(123,3,4);
        check(!DRAWER.vertexBinding&&!DRAWER.instanceBinding,"builtin-only shader has no fabricated vertex binding");
        check(DRAWER.firstVertex==123&&DRAWER.vertexCount==3&&DRAWER.instanceCount==4,"builtin native IDs retain firstVertex and instance count");
        error(0,"builtin-only draw");
        int extra=GlProgramRuntime.glCreateShader(0x8B31);GlProgramRuntime.glAttachShader(builtin,extra);GlProgramRuntime.glLinkProgram(builtin);
        check(GlProgramRuntime.glGetProgrami(builtin,0x8B82)==0,"real failed relink leaves current program unlinked");
        rejected("selected but unlinked after failed relink",()->arrays(0,3,1),0x502);
        GlProgramRuntime.glUseProgram(p);
        ByteBuffer mcVertices=ByteBuffer.allocate(36),mcIndices=ByteBuffer.allocate(6);
        VertexFormat format=new VertexFormat();
        var mcState=new BufferBuilder.DrawState(3,3,VertexFormat.Mode.TRIANGLES,format,VertexFormat.IndexType.SHORT,false,false);
        int nativeBefore=DRAWER.nativeCalls,mcBefore=DRAWER.mcCalls;
        check(GlProgramRuntime.drawIfSelected(new BufferBuilder.RenderedBuffer(mcState,mcVertices,mcIndices)),"legacy custom-owner draw consumed");
        check(DRAWER.mcCalls==mcBefore+1&&DRAWER.nativeCalls==nativeBefore,"MC drawIfSelected still routes old Drawer.draw only");
        check(DRAWER.mcVertices==mcVertices&&DRAWER.mcIndices==mcIndices&&DRAWER.mcFormat==format,"MC buffers and format identity preserved");
        GlProgramRuntime.glUseProgram(0);
        check(!GlProgramRuntime.drawIfSelected(new BufferBuilder.RenderedBuffer(mcState,mcVertices,mcIndices)),"MC ownership remains untouched without custom owner");
        GlProgramRuntime.shutdown();VkGlVertexArray.delete(vao);VkGlBuffer.glDeleteBuffers(vbo);VkGlBuffer.glDeleteBuffers(ebo);
        System.out.println("PASS real native draw runtime: "+assertions+" assertions; real shaderc/store/VAO/Buffer/packer/runtime, GPU+MC boundaries stubbed");
    }
}
