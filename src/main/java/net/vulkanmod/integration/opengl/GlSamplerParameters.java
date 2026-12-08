package net.vulkanmod.integration.opengl;

import java.util.Arrays;

/** Immutable GL 3.3 sampler state; texture image/base/max levels are separate. */
public final class GlSamplerParameters {
    public enum BorderKind { FLOAT, SIGNED_INTEGER, UNSIGNED_INTEGER }
    public static final int MIN_FILTER=0x2801, MAG_FILTER=0x2800, WRAP_S=0x2802, WRAP_T=0x2803,
            WRAP_R=0x8072, BORDER_COLOR=0x1004, MIN_LOD=0x813A, MAX_LOD=0x813B,
            LOD_BIAS=0x8501, COMPARE_MODE=0x884C, COMPARE_FUNC=0x884D;
    private final int minFilter, magFilter, wrapS, wrapT, wrapR, compareMode, compareFunc;
    private final float minLod, maxLod, lodBias;
    private final BorderKind borderKind;
    private final int[] border;
    private GlSamplerParameters(int minFilter, int magFilter, int wrapS, int wrapT, int wrapR,
            float minLod, float maxLod, float lodBias, int compareMode, int compareFunc,
            BorderKind borderKind, int[] border) {
        this.minFilter=minFilter; this.magFilter=magFilter; this.wrapS=wrapS; this.wrapT=wrapT; this.wrapR=wrapR;
        this.minLod=minLod; this.maxLod=maxLod; this.lodBias=lodBias;
        this.compareMode=compareMode; this.compareFunc=compareFunc; this.borderKind=borderKind; this.border=border.clone();
    }
    public static GlSamplerParameters defaults() {
        return new GlSamplerParameters(0x2702,0x2601,0x2901,0x2901,0x2901,-1000,1000,0,0,0x0203,BorderKind.FLOAT,new int[4]);
    }
    public static boolean accepts(int pname) {
        return switch(pname) { case MIN_FILTER,MAG_FILTER,WRAP_S,WRAP_T,WRAP_R,BORDER_COLOR,MIN_LOD,MAX_LOD,LOD_BIAS,COMPARE_MODE,COMPARE_FUNC -> true; default -> false; };
    }
    public static int components(int pname) { return pname==BORDER_COLOR ? 4 : 1; }
    public static boolean validEnum(int pname, int value) {
        return switch(pname) {
            case MIN_FILTER -> value==0x2600 || value==0x2601 || value>=0x2700 && value<=0x2703;
            case MAG_FILTER -> value==0x2600 || value==0x2601;
            case WRAP_S,WRAP_T,WRAP_R -> value==0x2901 || value==0x8370 || value==0x812F || value==0x812D;
            case COMPARE_MODE -> value==0 || value==0x884E;
            case COMPARE_FUNC -> value>=0x0200 && value<=0x0207;
            case MIN_LOD,MAX_LOD,LOD_BIAS -> true;
            default -> false;
        };
    }
    public static boolean isReal(int pname) { return pname==MIN_LOD || pname==MAX_LOD || pname==LOD_BIAS; }
    /** Caller validates first. LOD bias is clamped at sampling, not storage. */
    public GlSamplerParameters withScalar(int pname, float value) {
        int e=(int)value;
        return new GlSamplerParameters(pname==MIN_FILTER?e:minFilter,pname==MAG_FILTER?e:magFilter,
            pname==WRAP_S?e:wrapS,pname==WRAP_T?e:wrapT,pname==WRAP_R?e:wrapR,
            pname==MIN_LOD?value:minLod,pname==MAX_LOD?value:maxLod,pname==LOD_BIAS?value:lodBias,
            pname==COMPARE_MODE?e:compareMode,pname==COMPARE_FUNC?e:compareFunc,borderKind,border);
    }
    public GlSamplerParameters withBorder(BorderKind kind, int[] bits) {
        if(bits.length!=4) throw new IllegalArgumentException("Four border components required");
        return new GlSamplerParameters(minFilter,magFilter,wrapS,wrapT,wrapR,minLod,maxLod,lodBias,compareMode,compareFunc,kind,bits);
    }
    public double scalar(int pname) {
        return switch(pname) { case MIN_FILTER->minFilter; case MAG_FILTER->magFilter; case WRAP_S->wrapS; case WRAP_T->wrapT; case WRAP_R->wrapR; case MIN_LOD->minLod; case MAX_LOD->maxLod; case LOD_BIAS->lodBias; case COMPARE_MODE->compareMode; case COMPARE_FUNC->compareFunc; default->throw new IllegalArgumentException("Not a scalar sampler pname"); };
    }
    public int minFilter(){return minFilter;} public int magFilter(){return magFilter;}
    public int wrapS(){return wrapS;} public int wrapT(){return wrapT;} public int wrapR(){return wrapR;}
    public float minLod(){return minLod;} public float maxLod(){return maxLod;} public float lodBias(){return lodBias;}
    public int compareMode(){return compareMode;} public int compareFunc(){return compareFunc;}
    public BorderKind borderKind(){return borderKind;}
    /** Raw float bits for FLOAT, raw signed/unsigned components otherwise. Defensive copy. */
    public int[] borderBits(){return border.clone();}
    public float borderFloat(int i) {
        return switch(borderKind) { case FLOAT -> Float.intBitsToFloat(border[i]); case SIGNED_INTEGER -> border[i]; case UNSIGNED_INTEGER -> Integer.toUnsignedLong(border[i]); };
    }
    public int borderInteger(int i) { return border[i]; }
    public static float normalizedSigned(int value) { return (float)((2.0*value+1.0)/4294967295.0); }
    public static int denormalizedSigned(float value) {
        if(value<=-1) return Integer.MIN_VALUE;
        if(value>=1) return Integer.MAX_VALUE;
        return (int)((value*4294967295.0-1.0)/2.0);
    }
    @Override public boolean equals(Object o) {
        if(!(o instanceof GlSamplerParameters p))return false;
        return minFilter==p.minFilter && magFilter==p.magFilter && wrapS==p.wrapS && wrapT==p.wrapT && wrapR==p.wrapR
            && compareMode==p.compareMode && compareFunc==p.compareFunc && borderKind==p.borderKind
            && Float.floatToRawIntBits(minLod)==Float.floatToRawIntBits(p.minLod)
            && Float.floatToRawIntBits(maxLod)==Float.floatToRawIntBits(p.maxLod)
            && Float.floatToRawIntBits(lodBias)==Float.floatToRawIntBits(p.lodBias) && Arrays.equals(border,p.border);
    }
    @Override public int hashCode() {
        int h=Arrays.hashCode(new int[]{minFilter,magFilter,wrapS,wrapT,wrapR,compareMode,compareFunc,
            Float.floatToRawIntBits(minLod),Float.floatToRawIntBits(maxLod),Float.floatToRawIntBits(lodBias),borderKind.ordinal()});
        return 31*h+Arrays.hashCode(border);
    }
}
