package net.vulkanmod.integration.opengl;

import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Shared GLchar output rules for actual program/shader logs and stored shader source.
 * Supplier validates the object and returns its complete real value; null means it already recorded an error.
 * Truncation is in UTF-8 bytes, not Unicode code points, exactly like native GLchar buffers.
 */
public final class GlProgramLogs {
    private static final int INVALID_VALUE=0x501,OUT_OF_MEMORY=0x505;
    private GlProgramLogs() { }
    private static boolean reject(IntConsumer errors,int value){errors.accept(value);return false;}
    private static byte[] bytes(String value,int maximum){
        byte[] full=value.getBytes(StandardCharsets.UTF_8);
        int count=Math.min(full.length,Math.max(0,maximum-1));
        return count==full.length?full:Arrays.copyOf(full,count);
    }
    private static String decode(byte[] bytes){
        if(bytes.length==0)return "";
        ByteBuffer nativeBytes=MemoryUtil.memAlloc(bytes.length);
        try{nativeBytes.put(bytes).flip();return MemoryUtil.memUTF8(MemoryUtil.memAddress(nativeBytes),bytes.length);}
        finally{MemoryUtil.memFree(nativeBytes);}
    }
    private static void putLength(IntBuffer output,int value){
        if(output.isDirect())MemoryUtil.memPutInt(MemoryUtil.memAddress(output),value);
        else output.put(output.position(),value);
    }
    public static String log(Supplier<String> fullValue,int maxLength,IntConsumer errors){
        String value=fullValue.get();if(value==null)return null;
        if(maxLength<0){errors.accept(INVALID_VALUE);return null;}
        try{return decode(bytes(value,maxLength));}
        catch(OutOfMemoryError failure){errors.accept(OUT_OF_MEMORY);return null;}
    }
    public static String log(Supplier<String> fullValue,IntConsumer errors){
        return fullValue.get();
    }
    /** Optional length may be zero. An output pointer is unnecessary when maxLength is zero. */
    public static boolean log(Supplier<String> fullValue,int maxLength,long length,long output,IntConsumer errors){
        String value=fullValue.get();if(value==null)return false;
        if(maxLength<0)return reject(errors,INVALID_VALUE);
        if(maxLength>0&&output==0)return reject(errors,INVALID_VALUE);
        final byte[] bytes;
        try{bytes=bytes(value,maxLength);}catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
        // Every GL-visible validation and allocation has completed before either destination is touched.
        if(maxLength>0){
            for(int i=0;i<bytes.length;i++)MemoryUtil.memPutByte(output+i,bytes[i]);
            MemoryUtil.memPutByte(output+bytes.length,(byte)0);
        }
        if(length!=0)MemoryUtil.memPutInt(length,bytes.length);
        return true;
    }
    public static boolean log(Supplier<String> fullValue,IntBuffer length,ByteBuffer output,IntConsumer errors){
        return log(fullValue,output==null?0:output.remaining(),length,output,errors);
    }
    public static boolean log(Supplier<String> fullValue,int[] length,ByteBuffer output,IntConsumer errors){
        return log(fullValue,output==null?0:output.remaining(),length,output,errors);
    }
    public static boolean log(Supplier<String> fullValue,int maxLength,IntBuffer length,ByteBuffer output,IntConsumer errors){
        String value=fullValue.get();if(value==null)return false;
        if(maxLength<0)return reject(errors,INVALID_VALUE);
        if(length!=null&&(length.isReadOnly()||length.remaining()<1))return reject(errors,INVALID_VALUE);
        if(maxLength>0&&(output==null||output.isReadOnly()||output.remaining()<maxLength))return reject(errors,INVALID_VALUE);
        final byte[] bytes;
        try{bytes=bytes(value,maxLength);}catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
        if(maxLength>0){for(int i=0;i<bytes.length;i++)output.put(output.position()+i,bytes[i]);output.put(output.position()+bytes.length,(byte)0);}
        if(length!=null)putLength(length,bytes.length);
        return true;
    }
    public static boolean log(Supplier<String> fullValue,int maxLength,int[] length,ByteBuffer output,IntConsumer errors){
        String value=fullValue.get();if(value==null)return false;
        if(maxLength<0)return reject(errors,INVALID_VALUE);
        if(length!=null&&length.length<1)return reject(errors,INVALID_VALUE);
        if(maxLength>0&&(output==null||output.isReadOnly()||output.remaining()<maxLength))return reject(errors,INVALID_VALUE);
        final byte[] bytes;
        try{bytes=bytes(value,maxLength);}catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
        if(maxLength>0){for(int i=0;i<bytes.length;i++)output.put(output.position()+i,bytes[i]);output.put(output.position()+bytes.length,(byte)0);}
        if(length!=null)length[0]=bytes.length;
        return true;
    }
    // Text aliases allow GetShaderSource and info logs to share identical container semantics.
    public static String text(Supplier<String> supplier,int maximum,IntConsumer errors){return log(supplier,maximum,errors);}
    public static String text(Supplier<String> supplier,IntConsumer errors){return log(supplier,errors);}
    public static boolean text(Supplier<String> supplier,int maximum,long length,long output,IntConsumer errors){return log(supplier,maximum,length,output,errors);}
    public static boolean text(Supplier<String> supplier,IntBuffer length,ByteBuffer output,IntConsumer errors){return log(supplier,length,output,errors);}
    public static boolean text(Supplier<String> supplier,int[] length,ByteBuffer output,IntConsumer errors){return log(supplier,length,output,errors);}
}
