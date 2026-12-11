package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlRenderbuffer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;

/** Shared container/name semantics for framebuffer ABI adapters and the native provider. */
public final class GlFramebufferFunctions {
    private GlFramebufferFunctions() { }
    private static void error(int value){VRenderSystem.getCompatState().errors().record(value);}
    private static int gen(boolean renderbuffer){return renderbuffer?VkGlRenderbuffer.genId():VkGlFramebuffer.genFramebufferId();}
    private static void delete(boolean renderbuffer,int name){if(renderbuffer)VkGlRenderbuffer.deleteRenderbuffer(name);else VkGlFramebuffer.deleteFramebuffer(name);}
    public static void gen(boolean renderbuffer,IntBuffer out){
        if(out==null||out.isReadOnly()){error(0x501);return;}
        for(int i=out.position();i<out.limit();i++)out.put(i,gen(renderbuffer));
    }
    public static void gen(boolean renderbuffer,int[] out){
        if(out==null){error(0x501);return;}
        for(int i=0;i<out.length;i++)out[i]=gen(renderbuffer);
    }
    public static void delete(boolean renderbuffer,IntBuffer names){
        if(names==null){error(0x501);return;}
        for(int i=names.position();i<names.limit();i++)delete(renderbuffer,names.get(i));
    }
    public static void delete(boolean renderbuffer,int[] names){
        if(names==null){error(0x501);return;}
        for(int name:names)delete(renderbuffer,name);
    }
    /** Java byte-buffer names must be NUL terminated inside the supplied position/limit. */
    public static String name(ByteBuffer input){
        if(input==null){error(0x501);return null;}
        int start=input.position(),end=start;
        while(end<input.limit()&&input.get(end)!=0)end++;
        if(end==input.limit()){error(0x501);return null;}
        byte[] bytes=new byte[end-start];
        for(int i=0;i<bytes.length;i++)bytes[i]=input.get(start+i);
        return new String(bytes,StandardCharsets.UTF_8);
    }
    public static String name(long input){
        if(input==0){error(0x501);return null;}
        return MemoryUtil.memUTF8(input);
    }
    public static void bindFragDataLocation(int program,int color,ByteBuffer input){String n=name(input);if(n!=null)GlProgramRuntime.glBindFragDataLocation(program,color,n);}
    public static void bindFragDataLocation(int program,int color,long input){String n=name(input);if(n!=null)GlProgramRuntime.glBindFragDataLocation(program,color,n);}
    public static void bindFragDataLocation(int program,int color,CharSequence name){if(name==null){error(0x501);return;}GlProgramRuntime.glBindFragDataLocation(program,color,name);}
    public static void bindFragDataLocationIndexed(int program,int color,int index,ByteBuffer input){String n=name(input);if(n!=null)GlProgramRuntime.glBindFragDataLocationIndexed(program,color,index,n);}
    public static void bindFragDataLocationIndexed(int program,int color,int index,long input){String n=name(input);if(n!=null)GlProgramRuntime.glBindFragDataLocationIndexed(program,color,index,n);}
    public static void bindFragDataLocationIndexed(int program,int color,int index,CharSequence name){if(name==null){error(0x501);return;}GlProgramRuntime.glBindFragDataLocationIndexed(program,color,index,name);}
    public static int getFragDataIndex(int program,ByteBuffer input){String n=name(input);return n==null?-1:GlProgramRuntime.glGetFragDataIndex(program,n);}
    public static int getFragDataIndex(int program,long input){String n=name(input);return n==null?-1:GlProgramRuntime.glGetFragDataIndex(program,n);}
    public static int getFragDataIndex(int program,CharSequence name){if(name==null){error(0x501);return -1;}return GlProgramRuntime.glGetFragDataIndex(program,name);}
    public static int getFragDataLocation(int program,ByteBuffer input){String n=name(input);return n==null?-1:GlProgramRuntime.glGetFragDataLocation(program,n);}
    public static int getFragDataLocation(int program,long input){String n=name(input);return n==null?-1:GlProgramRuntime.glGetFragDataLocation(program,n);}
    public static int getFragDataLocation(int program,CharSequence name){if(name==null){error(0x501);return -1;}return GlProgramRuntime.glGetFragDataLocation(program,name);}
}
