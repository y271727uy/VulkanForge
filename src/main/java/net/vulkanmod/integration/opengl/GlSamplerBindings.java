package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.GlSamplerObjects;
import java.util.function.IntConsumer;
import static org.lwjgl.vulkan.VK10.*;

/** Per-draw GL-unit resolution shared by MC and compatibility descriptors.
 * No cached GL object or sampler name: deletion, parameter mutation and context
 * reset must be observed on the next resolution, even for cached pipelines.
 */
public final class GlSamplerBindings {
    private GlSamplerBindings() { }
    public record UnitBinding(int name, GlSamplerParameters parameters) { }
    /** Store identity distinguishes context resets, even if names/values repeat. */
    public record Snapshot(GlSamplerObjects store, java.util.List<UnitBinding> units,boolean cubeMapSeamless) {
        public Snapshot { units = java.util.List.copyOf(units); }
        public Snapshot(GlSamplerObjects store,java.util.List<UnitBinding> units){this(store,units,false);}
    }
    public static Snapshot snapshot(GlSamplerObjects store) {return snapshot(store,false);}
    public static Snapshot snapshot(GlSamplerObjects store,boolean cubeMapSeamless) {
        var units = new java.util.ArrayList<UnitBinding>(store.unitCount());
        for (int unit=0; unit<store.unitCount(); unit++) {
            int name=store.binding(unit);
            units.add(new UnitBinding(name,name==0?null:store.parameters(name)));
        }
        return new Snapshot(store,units,cubeMapSeamless);
    }

    public record ImageInfo(int format, int viewType, int mipLevels,
                            int formatFeatures, boolean identitySwizzle,
                            int arrayLayers,int depth,boolean cubeMapSeamless) {
        public ImageInfo(int format,int viewType,int mipLevels,int formatFeatures,boolean identitySwizzle) {
            this(format,viewType,mipLevels,formatFeatures,identitySwizzle,
                    viewType==VK_IMAGE_VIEW_TYPE_CUBE?6:1,1,false);
        }
    }
    @FunctionalInterface public interface SamplerFactory {
        long create(GlSamplerParameters parameters, ImageInfo image);
    }
    /** Already recorded GL error. Renderer catches only this type to reject the draw. */
    public static final class RejectedDraw extends RuntimeException {
        public RejectedDraw() { super("GL sampler state cannot be represented for this draw",null,false,false); }
    }
    public static long require(long handle) {
        if(handle==0L)throw new RejectedDraw();
        return handle;
    }
    private static final GlSamplerParameters MULTISAMPLE_FETCH=GlSamplerParameters.defaults()
            .withScalar(GlSamplerParameters.MIN_FILTER,0x2600).withScalar(GlSamplerParameters.MAG_FILTER,0x2600)
            .withScalar(GlSamplerParameters.WRAP_S,0x812F).withScalar(GlSamplerParameters.WRAP_T,0x812F)
            .withScalar(GlSamplerParameters.WRAP_R,0x812F);
    private static long fail(IntConsumer errors) {errors.accept(GlCompatErrors.GL_INVALID_OPERATION);return 0L;}

    /** glUnit=-1 marks a descriptor with no GL-unit source. A zero GL sampler
     * preserves the supplied legacy handle exactly, including MC's mip bias.
     * The caller must pass the current context's store, not retain an old one.
     */
    public static long resolve(GlSamplerObjects store, int glUnit, String qualifier,
            ImageInfo image, long legacySampler, SamplerFactory factory, IntConsumer errors) {
        if(glUnit == -1)return legacySampler!=0?legacySampler:fail(errors);
        if(store==null || glUnit<0 || glUnit>=store.unitCount())return fail(errors);
        int name=store.binding(glUnit);
        if(name==0)return legacySampler!=0?legacySampler:fail(errors);
        GlSamplerParameters p=store.parameters(name);
        if(p==null)return 0L; // store has recorded the object error
        return resolveParameters(p,qualifier,image,factory,errors);
    }
    /** Explicit GL texture parameters when sampler binding is zero; used by the
     * compatibility program path, while ordinary MC zero bindings stay legacy. */
    public static long resolveParameters(GlSamplerParameters p,String qualifier,ImageInfo image,
            SamplerFactory factory,IntConsumer errors) {
        var samplerType=net.vulkanmod.integration.opengl.shader.GlSamplerType.fromGlsl(qualifier);
        if(p==null || samplerType==null || image==null || image.format()==VK_FORMAT_UNDEFINED || image.mipLevels()<1 ||
                image.viewType()!=samplerType.viewType() || image.arrayLayers()<1 || image.depth()<1 ||
                (samplerType.target()==0x8513 && (image.arrayLayers()!=6 || image.depth()!=1)) ||
                (samplerType.target()==0x806F && image.arrayLayers()!=1) ||
                (samplerType.target()==0x0DE1 && (image.arrayLayers()!=1 || image.depth()!=1)) ||
                (samplerType.target()==0x0DE0 && (image.arrayLayers()!=1 || image.depth()!=1)) ||
                (samplerType.target()==0x84F5 && (image.arrayLayers()!=1 || image.depth()!=1)) ||
                (samplerType.target()==0x8C18 && image.depth()!=1) ||
                (samplerType.target()==0x8C1A && image.depth()!=1) ||
                (samplerType.target()==0x9100 && (image.arrayLayers()!=1 || image.depth()!=1)) ||
                (samplerType.target()==0x9102 && image.depth()!=1) ||
                (image.formatFeatures()&VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT)==0)return fail(errors);
        int type=numericType(image.format());
        if(type!=samplerType.numericType())return fail(errors);
        // texelFetch ignores sampler state, so a bound sampler object must neither reject nor alter the read.
        if(samplerType.multisampled())return factory.create(MULTISAMPLE_FETCH,image);
        boolean compare=p.compareMode()==0x884E;
        if(samplerType.shadow()!=compare || samplerType.shadow()&&!isDepthFormat(image.format()))return fail(errors);
        boolean linear=p.magFilter()==0x2601 || p.minFilter()==0x2601 ||
                p.minFilter()==0x2701 || p.minFilter()==0x2702 || p.minFilter()==0x2703;
        if(type!=0 && (p.magFilter()!=0x2600 || (p.minFilter()!=0x2600 && p.minFilter()!=0x2700)))return fail(errors);
        if(linear && (image.formatFeatures()&VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT)==0)return fail(errors);
        // Vulkan cube filtering is seamless. Nonseamless linear cube needs an
        // enabled extension or shader implementation; never silently use seamless.
        if(samplerType.target()==0x8513 && linear && !image.cubeMapSeamless())return fail(errors);
        // Without EXT_border_color_swizzle, active border+nonidentity component
        // mapping is not guaranteed. Cube sampling ignores wrap/border entirely.
        if(samplerType.target()!=0x8513 && !image.identitySwizzle() &&
                (p.wrapS()==0x812D || p.wrapT()==0x812D || p.wrapR()==0x812D))return fail(errors);
        if(samplerType.target()==0x8513) {
            p=p.withScalar(GlSamplerParameters.WRAP_S,0x812F)
                    .withScalar(GlSamplerParameters.WRAP_T,0x812F)
                    .withScalar(GlSamplerParameters.WRAP_R,0x812F);
        }
        return factory.create(p,image);
    }
    public static boolean isIntegerFormat(int format) {return numericType(format)!=0;}
    public static boolean isDepthFormat(int format) {
        return switch(format) {
            case VK_FORMAT_D16_UNORM,VK_FORMAT_X8_D24_UNORM_PACK32,VK_FORMAT_D32_SFLOAT,
                    VK_FORMAT_D16_UNORM_S8_UINT,VK_FORMAT_D24_UNORM_S8_UINT,VK_FORMAT_D32_SFLOAT_S8_UINT -> true;
            default -> false;
        };
    }
    private static int numericType(int format) {
        return switch(format) {
            case VK_FORMAT_R8_SINT,VK_FORMAT_R8G8_SINT,VK_FORMAT_R8G8B8_SINT,VK_FORMAT_B8G8R8_SINT,
                    VK_FORMAT_R8G8B8A8_SINT,VK_FORMAT_B8G8R8A8_SINT,VK_FORMAT_A8B8G8R8_SINT_PACK32,
                    VK_FORMAT_A2R10G10B10_SINT_PACK32,VK_FORMAT_A2B10G10R10_SINT_PACK32,
                    VK_FORMAT_R16_SINT,VK_FORMAT_R16G16_SINT,VK_FORMAT_R16G16B16_SINT,VK_FORMAT_R16G16B16A16_SINT,
                    VK_FORMAT_R32_SINT,VK_FORMAT_R32G32_SINT,VK_FORMAT_R32G32B32_SINT,VK_FORMAT_R32G32B32A32_SINT -> 1;
            case VK_FORMAT_R8_UINT,VK_FORMAT_R8G8_UINT,VK_FORMAT_R8G8B8_UINT,VK_FORMAT_B8G8R8_UINT,
                    VK_FORMAT_R8G8B8A8_UINT,VK_FORMAT_B8G8R8A8_UINT,VK_FORMAT_A8B8G8R8_UINT_PACK32,
                    VK_FORMAT_A2R10G10B10_UINT_PACK32,VK_FORMAT_A2B10G10R10_UINT_PACK32,
                    VK_FORMAT_R16_UINT,VK_FORMAT_R16G16_UINT,VK_FORMAT_R16G16B16_UINT,VK_FORMAT_R16G16B16A16_UINT,
                    VK_FORMAT_R32_UINT,VK_FORMAT_R32G32_UINT,VK_FORMAT_R32G32B32_UINT,VK_FORMAT_R32G32B32A32_UINT,
                    VK_FORMAT_S8_UINT -> 2;
            default -> 0;
        };
    }
}
