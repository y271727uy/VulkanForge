package net.vulkanmod.integration.opengl.shader;

import java.nio.FloatBuffer;
import org.lwjgl.system.MemoryUtil;

/** Shared square-matrix ingress. Store validation always precedes memory reads. */
public final class GlUniformMatrixFunctions {
    private GlUniformMatrixFunctions() { }
    private static GlShaderProgramStore.ApiException invalid(){return new GlShaderProgramStore.ApiException(0x501,"null matrix input");}
    public static void write(GlShaderProgramStore store,int location,int dimension,int count,boolean transpose,long pointer) {
        int matrices=store.validateUniformMatrix(location,dimension,count);if(matrices==0)return;
        if(pointer==0)throw invalid();
        long required=(long)matrices*dimension*dimension;
        if(required>Integer.MAX_VALUE)throw new GlShaderProgramStore.ApiException(0x501,"matrix input view too large");
        float[] values=new float[(int)required];
        for(int i=0;i<values.length;i++)values[i]=MemoryUtil.memGetFloat(pointer+4L*i);
        store.uniformMatrix(location,dimension,count,transpose,values);
    }
    public static void write(GlShaderProgramStore store,int location,int dimension,boolean transpose,FloatBuffer input) {
        int count=input==null?0:input.remaining()/(dimension*dimension);
        int matrices=store.validateUniformMatrix(location,dimension,count);
        if(input==null){if(location!=-1)throw invalid();return;}
        if(matrices==0)return;
        float[] values=new float[matrices*dimension*dimension];
        if(input.isDirect()) {
            long pointer=MemoryUtil.memAddress(input);for(int i=0;i<values.length;i++)values[i]=MemoryUtil.memGetFloat(pointer+4L*i);
        } else for(int i=0;i<values.length;i++)values[i]=input.get(input.position()+i);
        store.uniformMatrix(location,dimension,count,transpose,values);
    }
    public static void write(GlShaderProgramStore store,int location,int dimension,boolean transpose,float[] input) {
        int count=input==null?0:input.length/(dimension*dimension);
        int matrices=store.validateUniformMatrix(location,dimension,count);
        if(input==null){if(location!=-1)throw invalid();return;}
        if(matrices==0)return;
        store.uniformMatrix(location,dimension,count,transpose,input);
    }
}
