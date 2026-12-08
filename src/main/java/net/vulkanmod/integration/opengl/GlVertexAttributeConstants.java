package net.vulkanmod.integration.opengl;

import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import java.util.function.IntConsumer;

/** Context-owned current generic attributes. No VAO state or Vulkan objects live here. */
public final class GlVertexAttributeConstants {
    public static final int FLOAT=0x1406, DOUBLE=0x140A, BYTE=0x1400, UNSIGNED_BYTE=0x1401,
            SHORT=0x1402, UNSIGNED_SHORT=0x1403, INT=0x1404, UNSIGNED_INT=0x1405;
    public static final int INT_2_10_10_10_REV=0x8D9F, UNSIGNED_INT_2_10_10_10_REV=0x8368;
    public static final int QUERY_FLOAT=0, QUERY_DOUBLE=1, QUERY_INT=2, QUERY_SIGNED=3, QUERY_UNSIGNED=4;
    private static final int INVALID_ENUM=0x500, INVALID_VALUE=0x501, INVALID_OPERATION=0x502;
    private final IntConsumer errors;
    private final Runnable onChange;
    private final double[][] values;
    /** 0 floating, 1 signed integer, 2 unsigned integer. */
    private final int[] kinds;
    public GlVertexAttributeConstants(IntConsumer errors) { this(16,errors); }
    public GlVertexAttributeConstants(int count,IntConsumer errors) { this(count,errors,()->{}); }
    public GlVertexAttributeConstants(int count,IntConsumer errors,Runnable onChange) {
        if(count<=0)throw new IllegalArgumentException("Positive attribute count required");
        this.errors=java.util.Objects.requireNonNull(errors);this.onChange=java.util.Objects.requireNonNull(onChange);
        values=new double[count][4];kinds=new int[count];reset();
    }
    public void reset(){for(int i=0;i<values.length;i++){java.util.Arrays.fill(values[i],0);values[i][3]=1;kinds[i]=0;}onChange.run();}
    public int count(){return values.length;}
    private boolean index(int index){if(index<0||index>=values.length){errors.accept(INVALID_VALUE);return false;}return true;}
    private boolean size(int n){if(n<1||n>4){errors.accept(INVALID_VALUE);return false;}return true;}
    private void assign(int index,double[] v,int kind){System.arraycopy(v,0,values[index],0,4);kinds[index]=kind;onChange.run();}
    /** Ordinary f/d/s entry points. Missing components are (0,0,0,1). */
    public void set(int index,double... input) {
        if(!index(index))return;
        if(input==null){errors.accept(INVALID_VALUE);return;}if(!size(input.length))return;
        double[] v={0,0,0,1};System.arraycopy(input,0,v,0,input.length);assign(index,v,0);
    }
    public void setInteger(int index,boolean unsigned,int... input) {
        if(!index(index))return;
        if(input==null){errors.accept(INVALID_VALUE);return;}if(!size(input.length))return;
        double[] v={0,0,0,1};for(int i=0;i<input.length;i++)v[i]=unsigned?Integer.toUnsignedLong(input[i]):input[i];assign(index,v,unsigned?2:1);
    }
    private static int width(int type){return switch(type){case BYTE,UNSIGNED_BYTE->1;case SHORT,UNSIGNED_SHORT->2;case INT,UNSIGNED_INT,FLOAT->4;case DOUBLE->8;default->0;};}
    private static boolean integral(int type){return type==BYTE||type==UNSIGNED_BYTE||type==SHORT||type==UNSIGNED_SHORT||type==INT||type==UNSIGNED_INT;}
    private static boolean unsigned(int type){return type==UNSIGNED_BYTE||type==UNSIGNED_SHORT||type==UNSIGNED_INT;}
    private static long narrow(long value,int type){return switch(type){case BYTE->(byte)value;case UNSIGNED_BYTE->value&255;case SHORT->(short)value;case UNSIGNED_SHORT->value&65535;case INT->(int)value;case UNSIGNED_INT->value&0xffffffffL;default->value;};}
    /** GL3.3 section 2.1.2 signed normalized conversion (equation 2.2). */
    public static double normalized(long value,int bits,boolean unsigned) {
        return unsigned?value/((double)(1L<<bits)-1):(2.0*value+1.0)/((double)(1L<<bits)-1);
    }
    public void setNormalized(int index,int type,long... input) {
        if(!index(index))return;
        if(!integral(type)){errors.accept(INVALID_ENUM);return;}
        if(input==null){errors.accept(INVALID_VALUE);return;}if(!size(input.length))return;
        double[] v={0,0,0,1};for(int i=0;i<input.length;i++)v[i]=normalized(narrow(input[i],type),width(type)*8,unsigned(type));assign(index,v,0);
    }
    private boolean packed(int index,int size,int type) {
        if(!index(index)||!size(size))return false;
        if(type!=INT_2_10_10_10_REV&&type!=UNSIGNED_INT_2_10_10_10_REV){errors.accept(INVALID_ENUM);return false;}return true;
    }
    public void setPacked(int index,int size,int type,boolean normalized,int packed) {
        if(!packed(index,size,type))return;
        double[] v={0,0,0,1};boolean u=type==UNSIGNED_INT_2_10_10_10_REV;
        for(int i=0;i<size;i++) {
            int bits=i==3?2:10,raw=(packed>>>(i*10))&((1<<bits)-1);
            int x=u?raw:(raw<<(32-bits))>>(32-bits);
            v[i]=normalized?normalized(x,bits,u):x;
        }
        assign(index,v,0);
    }
    public void setPacked(int index,int size,int type,boolean normalized,IntBuffer input) {
        if(!packed(index,size,type))return;
        if(input==null||!input.hasRemaining()){errors.accept(INVALID_VALUE);return;}setPacked(index,size,type,normalized,input.get(input.position()));
    }
    public void setPacked(int index,int size,int type,boolean normalized,int[] input) {
        if(!packed(index,size,type))return;
        if(input==null||input.length<1){errors.accept(INVALID_VALUE);return;}setPacked(index,size,type,normalized,input[0]);
    }
    public void setPackedPointer(int index,int size,int type,boolean normalized,long input) {
        if(!packed(index,size,type))return;
        if(input==0){errors.accept(INVALID_VALUE);return;}setPacked(index,size,type,normalized,MemoryUtil.memGetInt(input));
    }
    private boolean vector(int index,int size,int type,boolean normalized,boolean integer) {
        if(!index(index)||!size(size))return false;
        if(width(type)==0||((normalized||integer)&&!integral(type))){errors.accept(INVALID_ENUM);return false;}return true;
    }
    private void vectorValues(int index,int size,int type,boolean normalized,boolean integer,double[] input) {
        double[] v={0,0,0,1};for(int i=0;i<size;i++)v[i]=normalized?normalized((long)input[i],width(type)*8,unsigned(type)):input[i];assign(index,v,integer?(unsigned(type)?2:1):0);
    }
    /** Typed vector helper for every glVertexAttrib*v / I*v native entry point. */
    public void setVector(int index,int size,int type,boolean normalized,boolean integer,long input) {
        if(!vector(index,size,type,normalized,integer))return;
        if(input==0){errors.accept(INVALID_VALUE);return;}
        double[] v=new double[size];for(int i=0;i<size;i++){
            long p=input+(long)i*width(type);
            v[i]=switch(type){case BYTE->MemoryUtil.memGetByte(p);case UNSIGNED_BYTE->Byte.toUnsignedInt(MemoryUtil.memGetByte(p));case SHORT->MemoryUtil.memGetShort(p);case UNSIGNED_SHORT->Short.toUnsignedInt(MemoryUtil.memGetShort(p));case INT->MemoryUtil.memGetInt(p);case UNSIGNED_INT->Integer.toUnsignedLong(MemoryUtil.memGetInt(p));case FLOAT->MemoryUtil.memGetFloat(p);case DOUBLE->MemoryUtil.memGetDouble(p);default->throw new AssertionError();};
        }vectorValues(index,size,type,normalized,integer,v);
    }
    /** NIO position/limit are never changed; heap, direct and read-only input are supported. */
    public void setVector(int index,int size,int type,boolean normalized,boolean integer,Buffer input) {
        if(!vector(index,size,type,normalized,integer))return;
        boolean matches=switch(type){case BYTE,UNSIGNED_BYTE->input instanceof ByteBuffer;case SHORT,UNSIGNED_SHORT->input instanceof ShortBuffer;case INT,UNSIGNED_INT->input instanceof IntBuffer;case FLOAT->input instanceof FloatBuffer;case DOUBLE->input instanceof DoubleBuffer;default->false;};
        if(!matches||input.remaining()<size){errors.accept(INVALID_VALUE);return;}
        double[] v=new double[size];for(int i=0;i<size;i++) {int p=input.position()+i;
            v[i]=switch(type){case BYTE->((ByteBuffer)input).get(p);case UNSIGNED_BYTE->Byte.toUnsignedInt(((ByteBuffer)input).get(p));case SHORT->((ShortBuffer)input).get(p);case UNSIGNED_SHORT->Short.toUnsignedInt(((ShortBuffer)input).get(p));case INT->((IntBuffer)input).get(p);case UNSIGNED_INT->Integer.toUnsignedLong(((IntBuffer)input).get(p));case FLOAT->((FloatBuffer)input).get(p);case DOUBLE->((DoubleBuffer)input).get(p);default->throw new AssertionError();};
        }vectorValues(index,size,type,normalized,integer,v);
    }
    /** Primitive array type must match the GL source type. */
    public void setVector(int index,int size,int type,boolean normalized,boolean integer,Object input) {
        Buffer b=input instanceof byte[] v?ByteBuffer.wrap(v):input instanceof short[] v?ShortBuffer.wrap(v):input instanceof int[] v?IntBuffer.wrap(v):input instanceof float[] v?FloatBuffer.wrap(v):input instanceof double[] v?DoubleBuffer.wrap(v):null;
        setVector(index,size,type,normalized,integer,b);
    }
    /** Numeric conversion for consumption by a floating shader input; uint never goes through signed int. */
    public float floatValue(int index,int component){return (float)values[index][component];}
    public double doubleValue(int index,int component){return values[index][component];}
    public int integerValue(int index,int component,boolean unsigned){
        double value=values[index][component];
        if(kinds[index]!=0)return (int)(long)value;
        return unsigned?(int)(long)value:(int)value;
    }
    public int kind(int index){return kinds[index];}
    private boolean current(int index){return index(index);}
    public boolean queryCurrent(int index,int outputKind,long output) {
        if(!current(index))return false;
        if(outputKind<QUERY_FLOAT||outputKind>QUERY_UNSIGNED){errors.accept(INVALID_ENUM);return false;}
        if(output==0){errors.accept(INVALID_VALUE);return false;}
        for(int i=0;i<4;i++)write(output,i,outputKind,values[index][i],kinds[index]);return true;
    }
    /** Ordinary integer state queries use nearest conversion with representable-range saturation. */
    public static int nearestInteger(double value) {
        if(Double.isNaN(value))return 0;
        if(value>=Integer.MAX_VALUE)return Integer.MAX_VALUE;
        if(value<=Integer.MIN_VALUE)return Integer.MIN_VALUE;
        return (int)Math.round(value);
    }
    /** Shared query numeric conversion; ordinary integer query rounds to nearest integer. */
    public static void write(long output,int component,int outputKind,double value,int kind) {
        switch(outputKind){case QUERY_FLOAT->MemoryUtil.memPutFloat(output+component*4L,(float)value);case QUERY_DOUBLE->MemoryUtil.memPutDouble(output+component*8L,value);case QUERY_INT->MemoryUtil.memPutInt(output+component*4L,nearestInteger(value));case QUERY_SIGNED,QUERY_UNSIGNED->MemoryUtil.memPutInt(output+component*4L,(int)(long)value);default->throw new IllegalArgumentException("query output kind");}
    }
}
