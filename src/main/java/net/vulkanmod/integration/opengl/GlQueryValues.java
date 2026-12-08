package net.vulkanmod.integration.opengl;

/** Immutable typed query values. GL3.3 core 6.1.2 p258 and table4.9 p224.
 * Normalized RGBA/depth values use the table's INT conversion even for GetInteger64v.
 * Out-of-domain normalized values and NaNs have no defined GL integer result;
 * this implementation deterministically clamps / returns zero without inventing an error.
 */
public final class GlQueryValues {
    private final long[] integers;
    private final double[] reals;
    private final boolean normalized;
    private final boolean unsigned32;
    private GlQueryValues(long[] integers,double[] reals,boolean normalized){this(integers,reals,normalized,false);}
    private GlQueryValues(long[] integers, double[] reals, boolean normalized,boolean unsigned32) {
        this.unsigned32=unsigned32;
        this.integers=integers==null?null:integers.clone();
        this.reals=reals==null?null:reals.clone(); this.normalized=normalized;
    }
    public static GlQueryValues integers(long... values){return new GlQueryValues(values,null,false);}
    public static GlQueryValues unsignedIntegers(int... raw){
        long[] values=new long[raw.length];for(int i=0;i<raw.length;i++)values[i]=Integer.toUnsignedLong(raw[i]);
        return new GlQueryValues(values,null,false,true);
    }
    public static GlQueryValues real(double... values){return new GlQueryValues(null,values,false);}
    public static GlQueryValues normalized(double... values){return new GlQueryValues(null,values,true);}
    public int count(){return integers!=null?integers.length:reals.length;}
    public boolean bool(int i){return integers!=null?integers[i]!=0:reals[i]!=0.0;}
    public double real(int i){return integers!=null?(double)integers[i]:reals[i];}
    public float floating(int i){
        double value=real(i);
        if(Double.isFinite(value)){
            if(value>Float.MAX_VALUE)return Float.MAX_VALUE;
            if(value< -Float.MAX_VALUE)return -Float.MAX_VALUE;
        }
        return (float)value;
    }
    public long integer64(int i){
        if(integers!=null)return integers[i];
        double value=reals[i];
        if(Double.isNaN(value))return 0;
        if(normalized){
            if(value<=-1)return Integer.MIN_VALUE;
            if(value>=1)return Integer.MAX_VALUE;
            // Table4.9 signed INT c=((2^32-1)*f-1)/2, final signed cast.
            return (long)((4294967295.0*value-1.0)/2.0);
        }
        if(value>=Long.MAX_VALUE)return Long.MAX_VALUE;
        if(value<=Long.MIN_VALUE)return Long.MIN_VALUE;
        return (long)Math.rint(value);
    }
    public int integer(int i){if(unsigned32)return (int)integers[i];long value=integer64(i);return value>Integer.MAX_VALUE?Integer.MAX_VALUE:value<Integer.MIN_VALUE?Integer.MIN_VALUE:(int)value;}
}
