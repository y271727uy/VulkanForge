package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import java.util.function.Consumer;

/** Shared raw-pixel Java wrappers. Buffer element types never substitute the GL pixel type. */
public final class GlTextureFunctions {
    private GlTextureFunctions() { }
    private static void error(int code) { VRenderSystem.getCompatState().errors().record(code); }
    /** {@code dims}: 1, 2 or 3 for the TexImage1D/2D/3D family. */
    public static void image(int target,int level,int internal,int w,int h,int d,int border,int format,int type,Object pixels,int dims) {
        transfer(pixels,false,b -> VkGlTexture.texImage(target,level,internal,w,h,d,border,format,type,b,dims));
    }
    public static void subImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,Object pixels,int dims) {
        transfer(pixels,false,b -> VkGlTexture.texSubImage(target,level,x,y,z,w,h,d,format,type,b,dims));
    }
    public static void compressedImage(int t,int l,int f,int w,int h,int d,int b,ByteBuffer data,int dims) {
        VkGlTexture.compressedTexImage(t,l,f,w,h,d,b,data==null?0:data.remaining(),data,dims);
    }
    public static void compressedSubImage(int t,int l,int x,int y,int z,int w,int h,int d,int f,ByteBuffer data,int dims) {
        VkGlTexture.compressedTexSubImage(t,l,x,y,z,w,h,d,f,data==null?0:data.remaining(),data,dims);
    }
    public static void image(int target,int level,int internal,int w,int h,int d,int border,int format,int type,Object pixels,boolean threeD) {
        transfer(pixels,false,b -> VkGlTexture.texImage(target,level,internal,w,h,d,border,format,type,b,threeD));
    }
    public static void subImage(int target,int level,int x,int y,int z,int w,int h,int d,int format,int type,Object pixels,boolean threeD) {
        transfer(pixels,false,b -> VkGlTexture.texSubImage(target,level,x,y,z,w,h,d,format,type,b,threeD));
    }
    public static void getImage(int target,int level,int format,int type,Object pixels) {
        transferChecked(pixels,true,b -> VkGlTexture.getTextureImage(target,level,format,type,b));
    }
    private static int elementBytes(Object value) {
        if(value instanceof ByteBuffer)return 1;
        if(value instanceof ShortBuffer||value instanceof short[])return 2;
        if(value instanceof IntBuffer||value instanceof FloatBuffer||value instanceof int[]||value instanceof float[])return 4;
        if(value instanceof DoubleBuffer||value instanceof double[])return 8;
        throw new IllegalArgumentException("Internal texture pixel container");
    }
    private static int elements(Object value) {
        if(value instanceof Buffer b)return b.remaining();
        if(value instanceof short[] a)return a.length;
        if(value instanceof int[] a)return a.length;
        if(value instanceof float[] a)return a.length;
        if(value instanceof double[] a)return a.length;
        throw new IllegalArgumentException("Internal texture pixel container");
    }
    private static ByteOrder order(Object value) {
        if(value instanceof ByteBuffer b)return b.order();
        if(value instanceof ShortBuffer b)return b.order();
        if(value instanceof IntBuffer b)return b.order();
        if(value instanceof FloatBuffer b)return b.order();
        if(value instanceof DoubleBuffer b)return b.order();
        return ByteOrder.nativeOrder();
    }
    /** Also usable by offline tests: copy raw bytes, preserve caller positions and skipped output bytes. */
    public static void transfer(Object pixels,boolean output,Consumer<ByteBuffer> operation) {
        transferChecked(pixels,output,b -> { operation.accept(b); return true; });
    }
    public static void transferChecked(Object pixels,boolean output,java.util.function.Predicate<ByteBuffer> operation) {
        if(pixels==null){operation.test(null);return;}
        if(output&&pixels instanceof Buffer b&&b.isReadOnly()){error(GlCompatErrors.GL_INVALID_VALUE);return;}
        long size=(long)elementBytes(pixels)*elements(pixels);
        if(size>Integer.MAX_VALUE){error(0x505);return;}
        if(pixels instanceof Buffer b&&b.isDirect()) {
            operation.test(MemoryUtil.memByteBuffer(MemoryUtil.memAddress(b),(int)size));return;
        }
        ByteBuffer temp;
        try {temp=MemoryUtil.memAlloc((int)size).order(order(pixels));}
        catch(OutOfMemoryError e){error(0x505);return;}
        try {
            copy(pixels,temp,false);
            boolean success=operation.test(temp);
            if(output&&success)copy(pixels,temp,true);
        } finally {MemoryUtil.memFree(temp);}
    }
    public static void gen(IntBuffer names) {
        if(names==null||names.isReadOnly()){error(0x501);return;}
        for(int i=names.position();i<names.limit();i++)names.put(i,VkGlTexture.genTextureId());
    }
    public static void gen(int[] names) {
        if(names==null){error(0x501);return;}
        for(int i=0;i<names.length;i++)names[i]=VkGlTexture.genTextureId();
    }
    public static void delete(IntBuffer names) {
        if(names==null){error(0x501);return;}
        for(int i=names.position();i<names.limit();i++)VkGlTexture.glDeleteTextures(names.get(i));
    }
    public static void delete(int[] names) {
        if(names==null){error(0x501);return;}
        for(int name:names)VkGlTexture.glDeleteTextures(name);
    }
    public static void pixelStore(int pname,float value) {
        // GL converts floating pixel-store arguments to the nearest integer.
        if(!Float.isFinite(value)||(double)value>Integer.MAX_VALUE||(double)value<Integer.MIN_VALUE){error(0x501);return;}
        VkGlTexture.pixelStoreI(pname,Math.round(value));
    }
    public static void compressedImage(int t,int l,int f,int w,int h,int d,int b,ByteBuffer data,boolean threeD) {
        VkGlTexture.compressedTexImage(t,l,f,w,h,d,b,data==null?0:data.remaining(),data,threeD);
    }
    public static void compressedSubImage(int t,int l,int x,int y,int z,int w,int h,int d,int f,ByteBuffer data,boolean threeD) {
        VkGlTexture.compressedTexSubImage(t,l,x,y,z,w,h,d,f,data==null?0:data.remaining(),data,threeD);
    }
    public static void parameterInteger(int t,int p,int value,int kind) {VkGlTexture.textureParameteriv(t,p,new int[]{value,0,0,0},kind);}
    public static void parameterInts(int t,int p,int[] v,int k){VkGlTexture.textureParameteriv(t,p,v,k);}
    public static void parameterInts(int t,int p,IntBuffer v,int k){VkGlTexture.textureParameteriv(t,p,v,k);}
    public static void parameterInts(int t,int p,long v,int k){VkGlTexture.textureParameteriv(t,p,v,k);}
    public static void parameterFloats(int t,int p,float[] v){VkGlTexture.textureParameterfv(t,p,v);}
    public static void parameterFloats(int t,int p,FloatBuffer v){VkGlTexture.textureParameterfv(t,p,v);}
    public static void parameterFloats(int t,int p,long v){VkGlTexture.textureParameterfv(t,p,v);}
    public static void getParameterInts(int t,int p,int[] v,int k){VkGlTexture.getTextureParameteriv(t,p,v,k);}
    public static void getParameterInts(int t,int p,IntBuffer v,int k){VkGlTexture.getTextureParameteriv(t,p,v,k);}
    public static void getParameterInts(int t,int p,long v,int k){VkGlTexture.getTextureParameteriv(t,p,v,k);}
    public static void getParameterFloats(int t,int p,float[] v){VkGlTexture.getTextureParameterfv(t,p,v);}
    public static void getParameterFloats(int t,int p,FloatBuffer v){VkGlTexture.getTextureParameterfv(t,p,v);}
    public static void getParameterFloats(int t,int p,long v){VkGlTexture.getTextureParameterfv(t,p,v);}
    public static int getInteger(int t,int p,int k){int[] v=new int[4];VkGlTexture.getTextureParameteriv(t,p,v,k);return v[0];}
    public static float getFloat(int t,int p){float[] v=new float[4];VkGlTexture.getTextureParameterfv(t,p,v);return v[0];}
    public static void getLevelInts(int t,int l,int p,int[] v){VkGlTexture.getTextureLevelParameteriv(t,l,p,v);}
    public static void getLevelInts(int t,int l,int p,IntBuffer v){VkGlTexture.getTextureLevelParameteriv(t,l,p,v);}
    public static void getLevelInts(int t,int l,int p,long v){VkGlTexture.getTextureLevelParameteriv(t,l,p,v);}
    public static void getLevelFloats(int t,int l,int p,float[] v){VkGlTexture.getTextureLevelParameterfv(t,l,p,v);}
    public static void getLevelFloats(int t,int l,int p,FloatBuffer v){VkGlTexture.getTextureLevelParameterfv(t,l,p,v);}
    public static void getLevelFloats(int t,int l,int p,long v){VkGlTexture.getTextureLevelParameterfv(t,l,p,v);}
    private static void copy(Object value,ByteBuffer bytes,boolean output) {
        int count=elements(value),position=value instanceof Buffer b?b.position():0;
        for(int i=0;i<count;i++) {
            int at=position+i;
            if(value instanceof ByteBuffer b){if(output)b.put(at,bytes.get(i));else bytes.put(i,b.get(at));}
            else if(value instanceof ShortBuffer b){if(output)b.put(at,bytes.getShort(i*2));else bytes.putShort(i*2,b.get(at));}
            else if(value instanceof IntBuffer b){if(output)b.put(at,bytes.getInt(i*4));else bytes.putInt(i*4,b.get(at));}
            else if(value instanceof FloatBuffer b){if(output)b.put(at,Float.intBitsToFloat(bytes.getInt(i*4)));else bytes.putInt(i*4,Float.floatToRawIntBits(b.get(at)));}
            else if(value instanceof DoubleBuffer b){if(output)b.put(at,Double.longBitsToDouble(bytes.getLong(i*8)));else bytes.putLong(i*8,Double.doubleToRawLongBits(b.get(at)));}
            else if(value instanceof short[] a){if(output)a[i]=bytes.getShort(i*2);else bytes.putShort(i*2,a[i]);}
            else if(value instanceof int[] a){if(output)a[i]=bytes.getInt(i*4);else bytes.putInt(i*4,a[i]);}
            else if(value instanceof float[] a){if(output)a[i]=Float.intBitsToFloat(bytes.getInt(i*4));else bytes.putInt(i*4,Float.floatToRawIntBits(a[i]));}
            else if(value instanceof double[] a){if(output)a[i]=Double.longBitsToDouble(bytes.getLong(i*8));else bytes.putLong(i*8,Double.doubleToRawLongBits(a[i]));}
        }
    }
}
