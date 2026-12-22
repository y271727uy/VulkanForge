package net.vulkanmod.integration.opengl.shader;

/** GL 3.3 sampler types implemented by this phase. No GL/Vulkan class initialization. */
public enum GlSamplerType {
    // 1D: VK_IMAGE_VIEW_TYPE_1D (0), SPIR-V Dim1D (0).
    SAMPLER_1D("sampler1D",0x0DE0,0,0,false,false,0),
    SHADOW_1D("sampler1DShadow",0x0DE0,0,0,false,true,0),
    INT_1D("isampler1D",0x0DE0,0,0,false,false,1),
    UINT_1D("usampler1D",0x0DE0,0,0,false,false,2),
    // 1D arrays: VK_IMAGE_VIEW_TYPE_1D_ARRAY (4), SPIR-V Dim1D arrayed.
    SAMPLER_1D_ARRAY("sampler1DArray",0x8C18,4,0,true,false,0),
    SHADOW_1D_ARRAY("sampler1DArrayShadow",0x8C18,4,0,true,true,0),
    INT_1D_ARRAY("isampler1DArray",0x8C18,4,0,true,false,1),
    UINT_1D_ARRAY("usampler1DArray",0x8C18,4,0,true,false,2),
    // Rectangle textures: Vulkan has no Rect dim. The translator declares them sampler2D and normalizes coordinates,
    // so the native image is 2D (see nativeType()).
    SAMPLER_RECT("sampler2DRect",0x84F5,1,1,false,false,0),
    SHADOW_RECT("sampler2DRectShadow",0x84F5,1,1,false,true,0),
    INT_RECT("isampler2DRect",0x84F5,1,1,false,false,1),
    UINT_RECT("usampler2DRect",0x84F5,1,1,false,false,2),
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
    UINT_3D("usampler3D",0x806F,2,2,false,false,2),
    // Buffer textures: uniform texel buffers, no image view type (-1), SPIR-V Dim Buffer.
    BUFFER("samplerBuffer",0x8C2A,-1,5,false,false,0),
    INT_BUFFER("isamplerBuffer",0x8C2A,-1,5,false,false,1),
    UINT_BUFFER("usamplerBuffer",0x8C2A,-1,5,false,false,2),
    // Multisample textures: texelFetch only, no filtering or comparison.
    SAMPLER_2D_MS("sampler2DMS",0x9100,1,1,false,false,0),
    INT_2D_MS("isampler2DMS",0x9100,1,1,false,false,1),
    UINT_2D_MS("usampler2DMS",0x9100,1,1,false,false,2),
    SAMPLER_2D_MS_ARRAY("sampler2DMSArray",0x9102,5,1,true,false,0),
    INT_2D_MS_ARRAY("isampler2DMSArray",0x9102,5,1,true,false,1),
    UINT_2D_MS_ARRAY("usampler2DMSArray",0x9102,5,1,true,false,2);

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
    /** SPIR-V Dim: 1D=0, 2D=1, 3D=2, Cube=3, Buffer=5. */
    public int dim(){return dim;}
    public boolean arrayed(){return arrayed;}
    public boolean shadow(){return shadow;}
    /** 0=float, 1=signed integer, 2=unsigned integer. */
    public int numericType(){return numericType;}
    public boolean integer(){return numericType!=0;}
    /** GL buffer texture: bound as a Vulkan uniform texel buffer instead of an image. */
    public boolean buffer(){return dim==5;}
    public boolean unsigned(){return numericType==2;}
    /** Reads an image with several samples per texel; Vulkan requires the bound image to agree. */
    public boolean multisampled(){return target==0x9100||target==0x9102;}
    /** Whether an image with {@code samples} samples may be bound to this type. */
    public boolean acceptsSamples(int samples){return samples>1==multisampled();}
    public static GlSamplerType fromGlsl(String type) {
        for(var value:values())if(value.glsl.equals(type))return value;
        return null;
    }
    /** Rectangle textures are sampled through translated 2D samplers. */
    public boolean rectangle(){return target==0x84F5;}
    /** The GLSL type the translated shader declares: the matching 2D type for rectangles, else itself. */
    public GlSamplerType nativeType(){return rectangle()?fromGlsl(glsl.replace("2DRect","2D")):this;}
    public static GlSamplerType fromImage(GlSamplerReflection.Image image) {
        if(image.sampled()!=1 || image.width()!=32)return null;
        for(var value:values())if(!value.rectangle()&&value.multisampled()==image.multisampled()&&value.dim==image.dim() && value.arrayed==image.arrayed()
                && (value.shadow?1:0)==image.depth() && value.numericType==image.numericType())return value;
        return null;
    }
}
