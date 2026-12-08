package net.vulkanmod.integration.opengl.shader;

/** GL 3.3 sampler types implemented by this phase. No GL/Vulkan class initialization. */
public enum GlSamplerType {
    SAMPLER_2D("sampler2D",0x0DE1,1,1,false,false,0),
    SAMPLER_2D_ARRAY("sampler2DArray",0x8C1A,5,1,true,false,0),
    SAMPLER_CUBE("samplerCube",0x8513,3,3,false,false,0),
    SAMPLER_3D("sampler3D",0x806F,2,2,false,false,0),
    SHADOW_2D("sampler2DShadow",0x0DE1,1,1,false,true,0),
    SHADOW_2D_ARRAY("sampler2DArrayShadow",0x8C1A,5,1,true,true,0),
    SHADOW_CUBE("samplerCubeShadow",0x8513,3,3,false,true,0),
    INT_2D("isampler2D",0x0DE1,1,1,false,false,1),
    INT_2D_ARRAY("isampler2DArray",0x8C1A,5,1,true,false,1),
    INT_CUBE("isamplerCube",0x8513,3,3,false,false,1),
    INT_3D("isampler3D",0x806F,2,2,false,false,1),
    UINT_2D("usampler2D",0x0DE1,1,1,false,false,2),
    UINT_2D_ARRAY("usampler2DArray",0x8C1A,5,1,true,false,2),
    UINT_CUBE("usamplerCube",0x8513,3,3,false,false,2),
    UINT_3D("usampler3D",0x806F,2,2,false,false,2);

    private final String glsl;
    private final int target,viewType,dim,numericType;
    private final boolean arrayed,shadow;
    GlSamplerType(String glsl,int target,int viewType,int dim,boolean arrayed,boolean shadow,int numericType) {
        this.glsl=glsl;this.target=target;this.viewType=viewType;this.dim=dim;
        this.arrayed=arrayed;this.shadow=shadow;this.numericType=numericType;
    }
    public String glsl(){return glsl;}
    public int target(){return target;}
    /** Vulkan VkImageViewType numeric value (no device/library dependency). */
    public int viewType(){return viewType;}
    /** SPIR-V Dim: 2D=1, 3D=2, Cube=3. */
    public int dim(){return dim;}
    public boolean arrayed(){return arrayed;}
    public boolean shadow(){return shadow;}
    /** 0=float, 1=signed integer, 2=unsigned integer. */
    public int numericType(){return numericType;}
    public boolean integer(){return numericType!=0;}
    public boolean unsigned(){return numericType==2;}
    public static GlSamplerType fromGlsl(String type) {
        for(var value:values())if(value.glsl.equals(type))return value;
        return null;
    }
    public static GlSamplerType fromImage(GlSamplerReflection.Image image) {
        if(image.multisampled() || image.sampled()!=1 || image.width()!=32)return null;
        for(var value:values())if(value.dim==image.dim() && value.arrayed==image.arrayed()
                && (value.shadow?1:0)==image.depth() && value.numericType==image.numericType())return value;
        return null;
    }
}
