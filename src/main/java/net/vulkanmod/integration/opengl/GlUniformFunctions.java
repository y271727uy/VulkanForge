package net.vulkanmod.integration.opengl;

import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;

/** Uniform ABI ingress/egress. Metadata validation always precedes client-memory access.
 * This parallel implementation has not been compiled or tested in this round.
 */
public final class GlUniformFunctions {
    private GlUniformFunctions() { }
    private static GlShaderProgramStore.ApiException invalid(String message){return new GlShaderProgramStore.ApiException(0x501,message);}
    private static int length(int count,int components){long n=(long)count*components;if(n<0||n>Integer.MAX_VALUE)throw invalid("uniform transfer too large");return (int)n;}
    public static void floats(GlShaderProgramStore store,int location,int components,int count,long input){
        int actual=store.validateUniformVector(location,components,count,0);if(actual==0)return;
        if(input==0)throw invalid("null uniform input");float[] values=new float[length(actual,components)];
        for(int i=0;i<values.length;i++)values[i]=MemoryUtil.memGetFloat(input+4L*i);
        store.uniformFloatVector(location,components,count,values);
    }
    public static void floats(GlShaderProgramStore store,int location,int components,FloatBuffer input){
        int count=input==null?0:input.remaining()/components,actual=store.validateUniformVector(location,components,count,0);
        if(input==null){if(location!=-1)throw invalid("null uniform input");return;}if(actual==0)return;
        float[] values=new float[length(actual,components)];
        for(int i=0;i<values.length;i++)values[i]=input.isDirect()?MemoryUtil.memGetFloat(MemoryUtil.memAddress(input)+4L*i):input.get(input.position()+i);
        store.uniformFloatVector(location,components,count,values);
    }
    public static void floats(GlShaderProgramStore store,int location,int components,float[] input){
        int count=input==null?0:input.length/components,actual=store.validateUniformVector(location,components,count,0);
        if(input==null){if(location!=-1)throw invalid("null uniform input");return;}if(actual!=0)store.uniformFloatVector(location,components,count,input);
    }
    public static void scalarFloat(GlShaderProgramStore store,int location,int components,float[] values){
        int actual=store.validateUniformVector(location,components,1,0);if(actual==0)return;
        if(values==null||values.length<components)throw invalid("insufficient scalar uniform input");store.uniformFloatVector(location,components,1,values);
    }
    private static void ints(GlShaderProgramStore store,int location,int components,int count,int[] values,boolean unsigned){
        if(unsigned)store.uniformUIntVector(location,components,count,values);else store.uniformIntVector(location,components,count,values);
    }
    public static void integers(GlShaderProgramStore store,int location,int components,int count,long input,boolean unsigned){
        int actual=store.validateUniformVector(location,components,count,unsigned?2:1);if(actual==0)return;
        if(input==0)throw invalid("null uniform input");int[] values=new int[length(actual,components)];
        for(int i=0;i<values.length;i++)values[i]=MemoryUtil.memGetInt(input+4L*i);ints(store,location,components,count,values,unsigned);
    }
    public static void integers(GlShaderProgramStore store,int location,int components,IntBuffer input,boolean unsigned){
        int count=input==null?0:input.remaining()/components,actual=store.validateUniformVector(location,components,count,unsigned?2:1);
        if(input==null){if(location!=-1)throw invalid("null uniform input");return;}if(actual==0)return;
        int[] values=new int[length(actual,components)];for(int i=0;i<values.length;i++)values[i]=input.isDirect()?MemoryUtil.memGetInt(MemoryUtil.memAddress(input)+4L*i):input.get(input.position()+i);
        ints(store,location,components,count,values,unsigned);
    }
    public static void integers(GlShaderProgramStore store,int location,int components,int[] input,boolean unsigned){
        int count=input==null?0:input.length/components,actual=store.validateUniformVector(location,components,count,unsigned?2:1);
        if(input==null){if(location!=-1)throw invalid("null uniform input");return;}if(actual!=0)ints(store,location,components,count,input,unsigned);
    }
    public static void scalarInteger(GlShaderProgramStore store,int location,int components,int[] input,boolean unsigned){
        int actual=store.validateUniformVector(location,components,1,unsigned?2:1);if(actual==0)return;
        if(input==null||input.length<components)throw invalid("insufficient scalar uniform input");ints(store,location,components,1,input,unsigned);
    }
    public static void matrix(GlShaderProgramStore store,int location,int columns,int rows,int count,boolean transpose,long input){
        int actual=store.validateUniformMatrix(location,columns,rows,count);if(actual==0)return;
        if(input==0)throw invalid("null matrix input");float[] values=new float[length(actual,columns*rows)];
        for(int i=0;i<values.length;i++)values[i]=MemoryUtil.memGetFloat(input+4L*i);store.uniformMatrix(location,columns,rows,count,transpose,values);
    }
    public static void matrix(GlShaderProgramStore store,int location,int columns,int rows,boolean transpose,FloatBuffer input){
        int count=input==null?0:input.remaining()/(columns*rows),actual=store.validateUniformMatrix(location,columns,rows,count);
        if(input==null){if(location!=-1)throw invalid("null matrix input");return;}if(actual==0)return;
        float[] values=new float[length(actual,columns*rows)];for(int i=0;i<values.length;i++)values[i]=input.isDirect()?MemoryUtil.memGetFloat(MemoryUtil.memAddress(input)+4L*i):input.get(input.position()+i);
        store.uniformMatrix(location,columns,rows,count,transpose,values);
    }
    public static void matrix(GlShaderProgramStore store,int location,int columns,int rows,boolean transpose,float[] input){
        int count=input==null?0:input.length/(columns*rows),actual=store.validateUniformMatrix(location,columns,rows,count);
        if(input==null){if(location!=-1)throw invalid("null matrix input");return;}if(actual!=0)store.uniformMatrix(location,columns,rows,count,transpose,input);
    }
    public static void getFloats(GlShaderProgramStore store,int program,int location,long output){float[] v=store.getUniformFloats(program,location);if(output==0&&v.length!=0)throw invalid("null uniform output");for(int i=0;i<v.length;i++)MemoryUtil.memPutFloat(output+4L*i,v[i]);}
    public static void getFloats(GlShaderProgramStore store,int program,int location,FloatBuffer output){float[] v=store.getUniformFloats(program,location);if(output==null||output.isReadOnly()||output.remaining()<v.length)throw invalid("insufficient uniform output");for(int i=0;i<v.length;i++)if(output.isDirect())MemoryUtil.memPutFloat(MemoryUtil.memAddress(output)+4L*i,v[i]);else output.put(output.position()+i,v[i]);}
    public static void getFloats(GlShaderProgramStore store,int program,int location,float[] output){float[] v=store.getUniformFloats(program,location);if(output==null||output.length<v.length)throw invalid("insufficient uniform output");System.arraycopy(v,0,output,0,v.length);}
    private static int[] getInts(GlShaderProgramStore store,int program,int location,boolean unsigned){return unsigned?store.getUniformUInts(program,location):store.getUniformInts(program,location);}
    public static void getIntegers(GlShaderProgramStore store,int program,int location,long output,boolean unsigned){int[] v=getInts(store,program,location,unsigned);if(output==0&&v.length!=0)throw invalid("null uniform output");for(int i=0;i<v.length;i++)MemoryUtil.memPutInt(output+4L*i,v[i]);}
    public static void getIntegers(GlShaderProgramStore store,int program,int location,IntBuffer output,boolean unsigned){int[] v=getInts(store,program,location,unsigned);if(output==null||output.isReadOnly()||output.remaining()<v.length)throw invalid("insufficient uniform output");for(int i=0;i<v.length;i++)if(output.isDirect())MemoryUtil.memPutInt(MemoryUtil.memAddress(output)+4L*i,v[i]);else output.put(output.position()+i,v[i]);}
    public static void getIntegers(GlShaderProgramStore store,int program,int location,int[] output,boolean unsigned){int[] v=getInts(store,program,location,unsigned);if(output==null||output.length<v.length)throw invalid("insufficient uniform output");System.arraycopy(v,0,output,0,v.length);}
}
