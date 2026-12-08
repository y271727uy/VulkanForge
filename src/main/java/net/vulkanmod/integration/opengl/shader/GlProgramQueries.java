package net.vulkanmod.integration.opengl.shader;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import org.lwjgl.system.MemoryUtil;

/** Shared output ABI semantics for the two GL program queries. Suppliers validate
 * object names before this code inspects any destination, including raw pointers. */
public final class GlProgramQueries {
    private GlProgramQueries() { }
    private static final int INVALID_VALUE=0x501;
    private static void invalid(IntConsumer errors){errors.accept(INVALID_VALUE);}
    private static byte[] bytes(String value,int max){
        byte[] all=value.getBytes(StandardCharsets.UTF_8);return java.util.Arrays.copyOf(all,Math.min(all.length,Math.max(0,max-1)));
    }
    private static void put(IntBuffer out,int index,int value){
        if(out.isDirect())MemoryUtil.memPutInt(MemoryUtil.memAddress(out)+4L*index,value);
        else out.put(out.position()+index,value);
    }
    public static void parameter(Supplier<Integer> query,long out,IntConsumer errors){
        Integer value=query.get();if(value==null)return;
        if(out==0){invalid(errors);return;}MemoryUtil.memPutInt(out,value);
    }
    public static void parameter(Supplier<Integer> query,IntBuffer out,IntConsumer errors){
        Integer value=query.get();if(value==null)return;
        if(out==null||out.isReadOnly()||out.remaining()<1){invalid(errors);return;}put(out,0,value);
    }
    public static void parameter(Supplier<Integer> query,int[] out,IntConsumer errors){
        Integer value=query.get();if(value==null)return;
        if(out==null||out.length<1){invalid(errors);return;}out[0]=value;
    }
    public static String source(Supplier<String> query,int max,IntConsumer errors){
        String value=query.get();if(value==null)return null;
        if(max<0){invalid(errors);return null;}
        byte[] data=bytes(value,max);
        if(data.length==0)return "";
        ByteBuffer buffer=MemoryUtil.memAlloc(data.length);
        try {
            buffer.put(data).flip();
            return MemoryUtil.memUTF8(MemoryUtil.memAddress(buffer),data.length);
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }
    public static void source(Supplier<String> query,int max,long length,long out,IntConsumer errors){
        String value=query.get();if(value==null)return;
        if(max<0){invalid(errors);return;}
        if(max>0&&out==0){invalid(errors);return;}
        byte[] data=bytes(value,max);
        if(max>0){for(int i=0;i<data.length;i++)MemoryUtil.memPutByte(out+i,data[i]);MemoryUtil.memPutByte(out+data.length,(byte)0);}
        if(length!=0)MemoryUtil.memPutInt(length,data.length);
    }
    public static void source(Supplier<String> query,IntBuffer length,ByteBuffer out,IntConsumer errors){
        String value=query.get();if(value==null)return;
        int max=out==null?0:out.remaining();
        if(length!=null&&(length.isReadOnly()||length.remaining()<1)||max>0&&out.isReadOnly()){invalid(errors);return;}
        byte[] data=bytes(value,max);
        if(max>0){for(int i=0;i<data.length;i++)out.put(out.position()+i,data[i]);out.put(out.position()+data.length,(byte)0);}
        if(length!=null)put(length,0,data.length);
    }
    public static void source(Supplier<String> query,int[] length,ByteBuffer out,IntConsumer errors){
        String value=query.get();if(value==null)return;
        int max=out==null?0:out.remaining();
        if(length!=null&&length.length<1||max>0&&out.isReadOnly()){invalid(errors);return;}
        byte[] data=bytes(value,max);
        if(max>0){for(int i=0;i<data.length;i++)out.put(out.position()+i,data[i]);out.put(out.position()+data.length,(byte)0);}
        if(length!=null)length[0]=data.length;
    }
    public static void attached(Supplier<int[]> query,int max,long count,long out,IntConsumer errors){
        int[] values=query.get();if(values==null)return;
        if(max<0){invalid(errors);return;}int n=Math.min(max,values.length);
        if(max>0&&out==0){invalid(errors);return;}
        for(int i=0;i<n;i++)MemoryUtil.memPutInt(out+4L*i,values[i]);
        if(count!=0)MemoryUtil.memPutInt(count,n);
    }
    public static void attached(Supplier<int[]> query,IntBuffer count,IntBuffer out,IntConsumer errors){
        int[] values=query.get();if(values==null)return;int max=out==null?0:out.remaining(),n=Math.min(max,values.length);
        if(count!=null&&(count.isReadOnly()||count.remaining()<1)||max>0&&out.isReadOnly()){invalid(errors);return;}
        for(int i=0;i<n;i++)put(out,i,values[i]);
        if(count!=null)put(count,0,n);
    }
    public static void attached(Supplier<int[]> query,int[] count,int[] out,IntConsumer errors){
        int[] values=query.get();if(values==null)return;int n=Math.min(out==null?0:out.length,values.length);
        if(count!=null&&count.length<1){invalid(errors);return;}
        for(int i=0;i<n;i++)out[i]=values[i];if(count!=null)count[0]=n;
    }

    /** Real Store reflection converted to one prepared output transaction. */
    public record Variable(String name,int size,int type) { }
    private static boolean writable(IntBuffer out,boolean optional){return out==null?optional:!out.isReadOnly()&&out.hasRemaining();}
    private static boolean writable(int[] out,boolean optional){return out==null?optional:out.length>0;}
    public static void active(Supplier<Variable> query,int max,long length,long size,long type,long name,IntConsumer errors){
        Variable v=query.get();if(v==null)return;
        if(max<0||size==0||type==0||max>0&&name==0){invalid(errors);return;}
        byte[] data=bytes(v.name,max);
        if(max>0){for(int i=0;i<data.length;i++)MemoryUtil.memPutByte(name+i,data[i]);MemoryUtil.memPutByte(name+data.length,(byte)0);}
        MemoryUtil.memPutInt(size,v.size);MemoryUtil.memPutInt(type,v.type);if(length!=0)MemoryUtil.memPutInt(length,data.length);
    }
    public static void active(Supplier<Variable> query,IntBuffer length,IntBuffer size,IntBuffer type,ByteBuffer name,IntConsumer errors){
        Variable v=query.get();if(v==null)return;int max=name==null?0:name.remaining();
        if(!writable(length,true)||!writable(size,false)||!writable(type,false)||name!=null&&name.isReadOnly()){invalid(errors);return;}
        byte[] data=bytes(v.name,max);
        if(max>0){for(int i=0;i<data.length;i++)name.put(name.position()+i,data[i]);name.put(name.position()+data.length,(byte)0);}
        put(size,0,v.size);put(type,0,v.type);if(length!=null)put(length,0,data.length);
    }
    public static void active(Supplier<Variable> query,int[] length,int[] size,int[] type,ByteBuffer name,IntConsumer errors){
        Variable v=query.get();if(v==null)return;int max=name==null?0:name.remaining();
        if(!writable(length,true)||!writable(size,false)||!writable(type,false)||name!=null&&name.isReadOnly()){invalid(errors);return;}
        byte[] data=bytes(v.name,max);
        if(max>0){for(int i=0;i<data.length;i++)name.put(name.position()+i,data[i]);name.put(name.position()+data.length,(byte)0);}
        size[0]=v.size;type[0]=v.type;if(length!=null)length[0]=data.length;
    }
    public static String active(Supplier<Variable> query,int max,IntBuffer size,IntBuffer type,IntConsumer errors){
        Variable v=query.get();if(v==null)return null;
        if(max<0||!writable(size,false)||!writable(type,false)){invalid(errors);return null;}
        byte[] data=bytes(v.name,max);String result=new String(data,StandardCharsets.UTF_8);
        put(size,0,v.size);put(type,0,v.type);return result;
    }
    public static void integers(Supplier<int[]> query,long output,IntConsumer errors){
        int[] values=query.get();if(values==null)return;if(values.length>0&&output==0){invalid(errors);return;}
        for(int i=0;i<values.length;i++)MemoryUtil.memPutInt(output+4L*i,values[i]);
    }
    public static void integers(Supplier<int[]> query,IntBuffer output,IntConsumer errors){
        int[] values=query.get();if(values==null)return;if(output==null||output.isReadOnly()||output.remaining()<values.length){invalid(errors);return;}
        for(int i=0;i<values.length;i++)put(output,i,values[i]);
    }
    public static void integers(Supplier<int[]> query,int[] output,IntConsumer errors){
        int[] values=query.get();if(values==null)return;if(output==null||output.length<values.length){invalid(errors);return;}
        System.arraycopy(values,0,output,0,values.length);
    }
    public static int[] indices(IntBuffer input){
        if(input==null)throw new GlShaderProgramStore.ApiException(INVALID_VALUE,"null index list");
        int[] result=new int[input.remaining()];for(int i=0;i<result.length;i++)result[i]=input.isDirect()?MemoryUtil.memGetInt(MemoryUtil.memAddress(input)+4L*i):input.get(input.position()+i);return result;
    }
    public static int[] indices(int count,long input){
        if(count<0||count>0&&input==0)throw new GlShaderProgramStore.ApiException(INVALID_VALUE,"invalid index list");
        int[] result=new int[count];for(int i=0;i<count;i++)result[i]=MemoryUtil.memGetInt(input+4L*i);return result;
    }
}
