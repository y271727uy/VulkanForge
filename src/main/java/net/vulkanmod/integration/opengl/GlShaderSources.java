package net.vulkanmod.integration.opengl;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.IntBuffer;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** ShaderSource container semantics. Does not own shader objects or call OpenGL.
 * The validator runs before inspecting any caller metadata or native address.
 * A successful call commits exactly once, after preparing every source segment.
 * Limits are explicit backend limits, not claims about GL specification maxima.
 */
public final class GlShaderSources {
    public static final int MAX_SOURCE_BYTES=16*1024*1024;
    public static final int MAX_SOURCE_STRINGS=4096;
    private static final int INVALID_VALUE=0x501,INVALID_OPERATION=0x502,OUT_OF_MEMORY=0x505;
    private GlShaderSources() { }

    private static boolean reject(IntConsumer errors,int code){errors.accept(code);return false;}
    private static boolean count(int count,IntConsumer errors){
        if(count<0)return reject(errors,INVALID_VALUE);
        return count<=MAX_SOURCE_STRINGS||reject(errors,INVALID_OPERATION);
    }
    private static boolean room(ByteArrayOutputStream out,int bytes,IntConsumer errors){
        return bytes>=0&&bytes<=MAX_SOURCE_BYTES-out.size()||reject(errors,INVALID_OPERATION);
    }
    private static int lengthAt(IntBuffer lengths,int relativeIndex){
        return lengths.isDirect()?MemoryUtil.memGetInt(MemoryUtil.memAddress(lengths)+4L*relativeIndex):lengths.get(lengths.position()+relativeIndex);
    }
    private static boolean finish(ByteArrayOutputStream bytes,Consumer<String> commit){
        commit.accept(bytes.toString(StandardCharsets.UTF_8));return true;
    }
    private static boolean appendText(ByteArrayOutputStream out,CharSequence source,IntConsumer errors){
        if(source==null)return reject(errors,INVALID_VALUE);
        // Encode iteratively: large/native-size sources must not use stack-recursive LWJGL encoders.
        var encoder=StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        CharBuffer input=CharBuffer.wrap(source);
        ByteBuffer chunk=ByteBuffer.allocate(8192);
        while(true){
            CoderResult result=encoder.encode(input,chunk,true);
            int size=chunk.position();if(!room(out,size,errors))return false;
            out.write(chunk.array(),0,size);chunk.clear();
            if(result.isUnderflow())break;
            if(result.isError())return reject(errors,INVALID_OPERATION);
        }
        while(true){
            CoderResult result=encoder.flush(chunk);
            int size=chunk.position();if(!room(out,size,errors))return false;
            out.write(chunk.array(),0,size);chunk.clear();
            if(result.isUnderflow())return true;
            if(result.isError())return reject(errors,INVALID_OPERATION);
        }
    }
    private static boolean appendNative(ByteArrayOutputStream out,long address,int length,IntConsumer errors){
        if(address==0&&length!=0)return reject(errors,INVALID_VALUE);
        if(length<0){
            int remaining=MAX_SOURCE_BYTES-out.size();
            int size=0;
            // Iterative bounded strlen; do not decode/re-encode individual pieces before concatenation.
            while(size<remaining&&MemoryUtil.memGetByte(address+size)!=0)size++;
            if(size==remaining&&MemoryUtil.memGetByte(address+size)!=0)return reject(errors,INVALID_OPERATION);
            length=size;
        }
        if(!room(out,length,errors))return false;
        if(length!=0){
            byte[] chunk=new byte[Math.min(8192,length)];
            for(int copied=0;copied<length;){
                int size=Math.min(chunk.length,length-copied);
                MemoryUtil.memByteBuffer(address+copied,size).get(chunk,0,size);
                out.write(chunk,0,size);copied+=size;
            }
        }
        return true;
    }
    /** Full CharSequence content is explicit-length source, including embedded NUL characters. */
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,CharSequence source){
        if(!valid.getAsBoolean())return false;
        try{var bytes=new ByteArrayOutputStream();return appendText(bytes,source,errors)&&finish(bytes,commit);}
        catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
    }
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,CharSequence[] sources){
        if(!valid.getAsBoolean())return false;
        if(sources==null)return reject(errors,INVALID_VALUE);
        if(!count(sources.length,errors))return false;
        try{
            var bytes=new ByteArrayOutputStream();
            for(CharSequence source:sources)if(!appendText(bytes,source,errors))return false;
            return finish(bytes,commit);
        }catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
    }
    /** ByteBuffer convenience uses its complete remaining byte range as an explicit length. */
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,ByteBuffer source){
        if(!valid.getAsBoolean())return false;
        return bufferSource(commit,errors,source,source==null?0:source.remaining());
    }
    /** Negative length requests a NUL terminator within remaining(), not unbounded memory beyond the Java view. */
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,ByteBuffer source,int length){
        if(!valid.getAsBoolean())return false;
        return bufferSource(commit,errors,source,length);
    }
    private static boolean bufferSource(Consumer<String> commit,IntConsumer errors,ByteBuffer source,int length){
        if(source==null)return reject(errors,INVALID_VALUE);
        if(length<0){
            length=0;int remaining=source.remaining();
            while(length<remaining&&source.get(source.position()+length)!=0)length++;
            if(length==remaining)return reject(errors,INVALID_VALUE);
        }
        if(length>source.remaining())return reject(errors,INVALID_VALUE);
        if(length>MAX_SOURCE_BYTES)return reject(errors,INVALID_OPERATION);
        try{
            byte[] bytes=new byte[length];source.duplicate().get(bytes);
            commit.accept(new String(bytes,StandardCharsets.UTF_8));return true;
        }catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
    }
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,PointerBuffer strings){
        return source(valid,commit,errors,strings,(IntBuffer)null);
    }
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,PointerBuffer strings,IntBuffer lengths){
        if(!valid.getAsBoolean())return false;
        if(strings==null)return reject(errors,INVALID_VALUE);
        int count=strings.remaining();if(!count(count,errors))return false;
        if(lengths!=null&&lengths.remaining()<count)return reject(errors,INVALID_VALUE);
        try{
            var bytes=new ByteArrayOutputStream();
            if(lengths!=null){long total=0;for(int i=0;i<count;i++){int n=lengthAt(lengths,i);if(n>0)total+=n;if(total>MAX_SOURCE_BYTES)return reject(errors,INVALID_OPERATION);}}
            for(int i=0;i<count;i++){
                int length=lengths==null?-1:lengthAt(lengths,i);
                if(length>=0&&!room(bytes,length,errors))return false;
                if(!appendNative(bytes,strings.get(strings.position()+i),length,errors))return false;
            }
            return finish(bytes,commit);
        }catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
    }
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,PointerBuffer strings,int[] lengths){
        if(!valid.getAsBoolean())return false;
        if(strings==null)return reject(errors,INVALID_VALUE);
        int count=strings.remaining();if(!count(count,errors))return false;
        if(lengths!=null&&lengths.length<count)return reject(errors,INVALID_VALUE);
        try{
            var bytes=new ByteArrayOutputStream();
            if(lengths!=null){long total=0;for(int i=0;i<count;i++){if(lengths[i]>0)total+=lengths[i];if(total>MAX_SOURCE_BYTES)return reject(errors,INVALID_OPERATION);}}
            for(int i=0;i<count;i++){
                int length=lengths==null?-1:lengths[i];
                if(length>=0&&!room(bytes,length,errors))return false;
                if(!appendNative(bytes,strings.get(strings.position()+i),length,errors))return false;
            }
            return finish(bytes,commit);
        }catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
    }
    public static boolean source(BooleanSupplier valid,Consumer<String> commit,IntConsumer errors,int count,long strings,long lengths){
        if(!valid.getAsBoolean())return false;
        if(!count(count,errors))return false;
        if(count>0&&strings==0)return reject(errors,INVALID_VALUE);
        try{
            var bytes=new ByteArrayOutputStream();
            int[] sizes=new int[count];long total=0;
            for(int i=0;i<count;i++){
                sizes[i]=lengths==0?-1:MemoryUtil.memGetInt(lengths+4L*i);
                if(sizes[i]>0)total+=sizes[i];
                if(total>MAX_SOURCE_BYTES)return reject(errors,INVALID_OPERATION);
            }
            for(int i=0;i<count;i++){
                int length=sizes[i];
                // Explicit lengths are bounded before dereferencing the pointer-to-string entry itself.
                if(length>=0&&!room(bytes,length,errors))return false;
                long address=MemoryUtil.memGetAddress(strings+(long)i*Pointer.POINTER_SIZE);
                if(!appendNative(bytes,address,length,errors))return false;
            }
            return finish(bytes,commit);
        }catch(OutOfMemoryError failure){return reject(errors,OUT_OF_MEMORY);}
    }
}
