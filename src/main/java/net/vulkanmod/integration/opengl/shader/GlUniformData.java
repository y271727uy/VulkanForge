package net.vulkanmod.integration.opengl.shader;

import java.nio.ByteBuffer;

/** Typed CPU uniform storage operations. Values are raw 32-bit words, never
 * converted through signed double arithmetic on the write path. */
public final class GlUniformData {
    private GlUniformData() { }
    public enum Kind { FLOAT, SIGNED, UNSIGNED, BOOLEAN }
    private static GlShaderProgramStore.ApiException invalid(String text){return new GlShaderProgramStore.ApiException(0x502,text);}
    public static int components(int columns,int rows){
        if(columns<1||columns>4||rows<1||rows>4)throw invalid("unsupported uniform shape");
        return columns*rows;
    }
    public static int address(int offset,int arrayStride,int element,int columns,int rows,int matrixStride,boolean rowMajor,int component) {
        long result=(long)offset+(long)arrayStride*element;
        if(columns>1){int column=component/rows,row=component%rows;result+=(long)(rowMajor?row:column)*matrixStride+4L*(rowMajor?column:row);}
        else result+=4L*component;
        if(result<0||result>Integer.MAX_VALUE-4)throw invalid("uniform storage offset overflow");
        return (int)result;
    }
    public static void validateRange(ByteBuffer data,int offset,int arrayStride,int first,int count,int columns,int rows,int matrixStride,boolean rowMajor){
        int components=components(columns,rows);
        if(offset<0||arrayStride<0||first<0||count<0||columns>1&&matrixStride<1)throw invalid("invalid native uniform layout");
        for(int e=0;e<count;e++)for(int c=0;c<components;c++)if(address(offset,arrayStride,first+e,columns,rows,matrixStride,rowMajor,c)>data.capacity()-4)
            throw invalid("uniform native layout exceeds CPU store");
    }
    public static void writeBits(ByteBuffer data,int offset,int arrayStride,int first,int count,int columns,int rows,int matrixStride,boolean rowMajor,int[] values,boolean transpose) {
        validateRange(data,offset,arrayStride,first,count,columns,rows,matrixStride,rowMajor);
        int components=components(columns,rows);
        if(values==null||(long)count*components>values.length)throw new GlShaderProgramStore.ApiException(0x501,"insufficient uniform values");
        for(int e=0;e<count;e++)for(int c=0;c<components;c++){
            int source=e*components+c;
            if(transpose&&columns>1){int column=c/rows,row=c%rows;source=e*components+row*columns+column;}
            data.putInt(address(offset,arrayStride,first+e,columns,rows,matrixStride,rowMajor,c),values[source]);
        }
    }
    public static int[] readBits(ByteBuffer data,int offset,int arrayStride,int element,int columns,int rows,int matrixStride,boolean rowMajor){
        validateRange(data,offset,arrayStride,element,1,columns,rows,matrixStride,rowMajor);
        int[] result=new int[components(columns,rows)];for(int c=0;c<result.length;c++)result[c]=data.getInt(address(offset,arrayStride,element,columns,rows,matrixStride,rowMajor,c));return result;
    }
    public static float toFloat(int bits,Kind kind){return switch(kind){case FLOAT->Float.intBitsToFloat(bits);case SIGNED->bits;case UNSIGNED->(float)Integer.toUnsignedLong(bits);case BOOLEAN->bits==0?0:1;};}
    /** Float-to-integer queries round to nearest; out-of-domain values saturate. */
    public static int toSigned(int bits,Kind kind){
        if(kind==Kind.SIGNED)return bits;if(kind==Kind.BOOLEAN)return bits==0?0:1;
        double value=kind==Kind.FLOAT?Float.intBitsToFloat(bits):Integer.toUnsignedLong(bits);
        if(Double.isNaN(value))return 0;if(value<=Integer.MIN_VALUE)return Integer.MIN_VALUE;if(value>=Integer.MAX_VALUE)return Integer.MAX_VALUE;
        return (int)Math.rint(value);
    }
    public static int toUnsigned(int bits,Kind kind){
        if(kind==Kind.UNSIGNED)return bits;if(kind==Kind.BOOLEAN)return bits==0?0:1;
        double value=kind==Kind.FLOAT?Float.intBitsToFloat(bits):bits;
        if(Double.isNaN(value)||value<=0)return 0;if(value>=4294967295.0)return -1;
        return (int)(long)Math.rint(value);
    }
}
