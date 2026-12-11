package net.vulkanmod.integration.opengl.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reflection of real, optimized SPIR-V UniformConstant combined-image variables.
 * No source-text activity/type inference. Bindings map translated GL names to the
 * emitted resource; optimizer-stripped OpName instructions are not required.
 */
public final class GlSamplerReflection {
    private GlSamplerReflection() { }
    public record Image(int dim, boolean arrayed, int depth, int numericType,
                        int width, boolean multisampled, int sampled) { }
    private record Scalar(int numericType,int width) { }
    private record Variable(int type,int id,int storage) { }
    private static IllegalArgumentException invalid(String reason){return new IllegalArgumentException("sampler SPIR-V: "+reason);}
    /** Descriptor binding -> actual image type; only descriptor set zero is supported. */
    public static Map<Integer,Image> reflect(byte[] bytes) {
        if(bytes==null || bytes.length<20 || bytes.length%4!=0)throw invalid("truncated header");
        IntBuffer words=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        if(words.get(0)!=0x07230203)throw invalid("bad magic");
        Map<Integer,Scalar> scalars=new HashMap<>();
        Map<Integer,int[]> images=new HashMap<>();
        Map<Integer,Integer> sampledImages=new HashMap<>(),pointers=new HashMap<>(),bindings=new HashMap<>(),sets=new HashMap<>();
        var variables=new java.util.ArrayList<Variable>();
        for(int i=5;i<words.limit();) {
            int header=words.get(i),size=header>>>16,op=header&65535;
            if(size==0 || size>words.limit()-i)throw invalid("malformed instruction");
            switch(op) {
                case 21 -> {if(size!=4)throw invalid("OpTypeInt");scalars.put(words.get(i+1),new Scalar(words.get(i+3)==0?2:1,words.get(i+2)));}
                case 22 -> {if(size!=3)throw invalid("OpTypeFloat");scalars.put(words.get(i+1),new Scalar(0,words.get(i+2)));}
                case 25 -> {if(size<9)throw invalid("OpTypeImage");images.put(words.get(i+1),new int[]{words.get(i+2),words.get(i+3),words.get(i+4),words.get(i+5),words.get(i+6),words.get(i+7)});}
                case 27 -> {if(size!=3)throw invalid("OpTypeSampledImage");sampledImages.put(words.get(i+1),words.get(i+2));}
                case 32 -> {if(size!=4)throw invalid("OpTypePointer");pointers.put(words.get(i+1),words.get(i+3));}
                case 59 -> {if(size<4)throw invalid("OpVariable");variables.add(new Variable(words.get(i+1),words.get(i+2),words.get(i+3)));}
                case 71 -> {if(size>=4) {if(words.get(i+2)==33)bindings.put(words.get(i+1),words.get(i+3));if(words.get(i+2)==34)sets.put(words.get(i+1),words.get(i+3));}}
                default -> { }
            }
            i+=size;
        }
        Map<Integer,Image> result=new LinkedHashMap<>();
        for(var variable:variables) {
            if(variable.storage()!=0)continue; // UniformConstant only
            Integer pointee=pointers.get(variable.type());
            Integer imageType=pointee==null?null:sampledImages.get(pointee);
            // SPIR-V 1.6 forbids sampled-image buffers: samplerBuffer is then the bare image (Dim Buffer, Sampled 1).
            if(imageType==null&&pointee!=null) {int[] bare=images.get(pointee);if(bare!=null&&bare[1]==5&&bare[5]==1)imageType=pointee;}
            if(imageType==null)continue; // not a combined sampled-image variable
            int[] image=images.get(imageType);
            if(image==null)throw invalid("undefined image type");
            Scalar scalar=scalars.get(image[0]);
            if(scalar==null)throw invalid("undefined sampled scalar type");
            Integer binding=bindings.get(variable.id());
            if(binding==null || sets.getOrDefault(variable.id(),-1)!=0)throw invalid("missing binding or unsupported descriptor set");
            if(binding<0)throw invalid("negative descriptor binding");
            if(image[2]<0 || image[2]>2 || image[3]<0 || image[3]>1 || image[4]<0 || image[4]>1)throw invalid("invalid image operands");
            var info=new Image(image[1],image[3]!=0,image[2],scalar.numericType(),scalar.width(),image[4]!=0,image[5]);
            if(result.putIfAbsent(binding,info)!=null)throw invalid("duplicate combined-image binding");
        }
        return java.util.Collections.unmodifiableMap(result);
    }
}
