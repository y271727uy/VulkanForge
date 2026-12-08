package net.vulkanmod.integration.opengl;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import java.util.Objects;
import java.util.function.IntConsumer;
import static org.lwjgl.vulkan.VK10.*;

/** Immutable, device-independent GL-to-Vulkan sampler description and cache key.
 * The sampled image view already selects GL base/max mip levels. Image-view LOD
 * clamping must not be replaced by sampler maxLod=0: that changes min/mag choice.
 * Normative mapping: Vulkan specification, Samplers / Mapping of OpenGL to Vulkan
 * Filter Modes; VUID 01069 (bias), 01973 (LOD), 04085 (custom border feature).
 */
public record GlSamplerDescription(int imageFormat, int imageMipLevels,
        int addressModeU, int addressModeV, int addressModeW,
        int minFilter, int magFilter, int mipmapMode,
        float minLod, float maxLod, float mipLodBias,
        boolean compareEnable, int compareOp, int borderColor,
        GlSamplerParameters.BorderKind borderDomain) {
    private static final int INVALID_ENUM=0x500, INVALID_VALUE=0x501, INVALID_OPERATION=0x502;

    /**
     * Returns null and records a GL error when the backend cannot represent this
     * state. glMaxLodBias is the actually exposed GL_MAX_TEXTURE_LOD_BIAS, while
     * vkMaxLodBias is the physical-device limit. Without shader rewriting they
     * must agree, since both APIs clamp the combined sampler + shader bias.
     * An out-of-device-range sampler bias is rejected, never preclamped.
     * integerImage means the view is sampled with an integer sampled type.
     * Custom border extensions are not enabled by this backend.
     */
    public static GlSamplerDescription describe(GlSamplerParameters p, int imageFormat,
            int imageMipLevels, boolean integerImage, float glMaxLodBias,
            float vkMaxLodBias, IntConsumer errors) {
        Objects.requireNonNull(errors);
        if(p==null || imageFormat==VK_FORMAT_UNDEFINED || imageMipLevels<1 ||
                !Float.isFinite(glMaxLodBias) || !Float.isFinite(vkMaxLodBias) ||
                glMaxLodBias<0 || vkMaxLodBias<0) return fail(errors,INVALID_VALUE);
        if(!GlSamplerParameters.validEnum(GlSamplerParameters.MIN_FILTER,p.minFilter()) ||
                !GlSamplerParameters.validEnum(GlSamplerParameters.MAG_FILTER,p.magFilter()) ||
                !GlSamplerParameters.validEnum(GlSamplerParameters.WRAP_S,p.wrapS()) ||
                !GlSamplerParameters.validEnum(GlSamplerParameters.WRAP_T,p.wrapT()) ||
                !GlSamplerParameters.validEnum(GlSamplerParameters.WRAP_R,p.wrapR()) ||
                !GlSamplerParameters.validEnum(GlSamplerParameters.COMPARE_MODE,p.compareMode()) ||
                !GlSamplerParameters.validEnum(GlSamplerParameters.COMPARE_FUNC,p.compareFunc())) return fail(errors,INVALID_ENUM);
        if(!Float.isFinite(p.minLod()) || !Float.isFinite(p.maxLod()) || !Float.isFinite(p.lodBias()))
            return fail(errors,INVALID_OPERATION);
        // Both APIs clamp sampler.bias + shaderOp.bias, not sampler.bias
        // independently (Vulkan Sampling / LOD Operation). Preclamping a large
        // sampler bias changes results when a shader supplies the opposite bias.
        // Without shader rewriting, reject an unrepresentable value and require
        // the reported GL clamp limit to equal the actual Vulkan clamp limit.
        if(glMaxLodBias!=vkMaxLodBias || Math.abs(p.lodBias())>vkMaxLodBias)
            return fail(errors,INVALID_OPERATION);
        float bias=p.lodBias();
        boolean noMip=p.minFilter()==0x2600 || p.minFilter()==0x2601;
        int min= switch(p.minFilter()) {
            case 0x2600,0x2700,0x2702 -> VK_FILTER_NEAREST;
            default -> VK_FILTER_LINEAR;
        };
        int mag=p.magFilter()==0x2600?VK_FILTER_NEAREST:VK_FILTER_LINEAR;
        int mip=p.minFilter()==0x2702 || p.minFilter()==0x2703?
                VK_SAMPLER_MIPMAP_MODE_LINEAR:VK_SAMPLER_MIPMAP_MODE_NEAREST;
        // Vulkan requires an ordered LOD interval (VUID 01973). Do not
        // reorder GL query state or guess its sampling result. No-mip filters
        // do not use the GL mipmap LOD clamp state.
        if(!noMip && p.minLod()>p.maxLod()) return fail(errors,INVALID_OPERATION);
        float max=noMip?0.25f:p.maxLod();
        float minLod=noMip?0.0f:p.minLod();
        int u=address(p.wrapS()),v=address(p.wrapT()),w=address(p.wrapR());
        boolean usesBorder=u==VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER ||
                v==VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER || w==VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER;
        int border=palette(p,integerImage);
        if(usesBorder && border<0) return fail(errors,INVALID_OPERATION);
        // Inactive border has no effect; use the appropriate zero palette without
        // claiming support for its value when CLAMP_TO_BORDER later becomes active.
        if(border<0) border=integerImage?VK_BORDER_COLOR_INT_TRANSPARENT_BLACK:VK_BORDER_COLOR_FLOAT_TRANSPARENT_BLACK;
        return new GlSamplerDescription(imageFormat,imageMipLevels,u,v,w,min,mag,mip,
                minLod,max,bias,p.compareMode()==0x884E,p.compareFunc()-0x0200,border,p.borderKind());
    }
    private static GlSamplerDescription fail(IntConsumer errors,int error) {errors.accept(error);return null;}
    private static int address(int wrap) {
        return switch(wrap) {
            case 0x2901 -> VK_SAMPLER_ADDRESS_MODE_REPEAT;
            case 0x8370 -> VK_SAMPLER_ADDRESS_MODE_MIRRORED_REPEAT;
            case 0x812F -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
            case 0x812D -> VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_BORDER;
            default -> throw new IllegalArgumentException("Unvalidated GL wrap mode");
        };
    }
    private static int palette(GlSamplerParameters p, boolean integerImage) {
        boolean floating=p.borderKind()==GlSamplerParameters.BorderKind.FLOAT;
        // Cross-type GL border lookup is undefined. Explicitly reject it when
        // active rather than guessing the application's intended numeric domain.
        if(floating==integerImage)return -1;
        boolean black=true,white=true; double alpha=0;
        for(int i=0;i<4;i++) {
            double value=floating?p.borderFloat(i):
                    p.borderKind()==GlSamplerParameters.BorderKind.UNSIGNED_INTEGER?
                            Integer.toUnsignedLong(p.borderInteger(i)):p.borderInteger(i);
            if(i<3){black &= value==0.0;white &= value==1.0;}else alpha=value;
        }
        if(black&&alpha==0)return integerImage?VK_BORDER_COLOR_INT_TRANSPARENT_BLACK:VK_BORDER_COLOR_FLOAT_TRANSPARENT_BLACK;
        if(black&&alpha==1)return integerImage?VK_BORDER_COLOR_INT_OPAQUE_BLACK:VK_BORDER_COLOR_FLOAT_OPAQUE_BLACK;
        if(white&&alpha==1)return integerImage?VK_BORDER_COLOR_INT_OPAQUE_WHITE:VK_BORDER_COLOR_FLOAT_OPAQUE_WHITE;
        return -1;
    }
    /** Fill every VkSamplerCreateInfo field. Allocates host memory only, no Vulkan calls. */
    public VkSamplerCreateInfo createInfo(MemoryStack stack) {
        return VkSamplerCreateInfo.calloc(stack).sType(VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO)
                .pNext(0).flags(0).addressModeU(addressModeU).addressModeV(addressModeV).addressModeW(addressModeW)
                .minFilter(minFilter).magFilter(magFilter).mipmapMode(mipmapMode)
                .minLod(minLod).maxLod(maxLod).mipLodBias(mipLodBias)
                .anisotropyEnable(false).maxAnisotropy(1.0f)
                .compareEnable(compareEnable).compareOp(compareOp).borderColor(borderColor)
                .unnormalizedCoordinates(false);
    }
    // Records use Float.floatToIntBits via Float.compare; reject NaN before key
    // construction above, preserve signed zero and every fractional finite value.
}
