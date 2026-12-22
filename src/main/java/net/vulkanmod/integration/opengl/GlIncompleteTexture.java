package net.vulkanmod.integration.opengl;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.opengl.shader.GlSamplerType;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.vulkan.VK10.*;

/**
 * GL 3.3 3.8.14: sampling an incomplete texture (or a unit with no texture image) is no error; it returns
 * (0, 0, 0, 1). Vulkan has no such state, so these samplers read a one-texel image of the matching type instead.
 */
public final class GlIncompleteTexture {
    private record Key(int viewType, int numericType, boolean shadow, boolean multisampled) { }
    public record Placeholder(VulkanImage image, VTextureSelector.SampledView view) { }

    private static final Map<Key, Placeholder> PLACEHOLDERS = new HashMap<>();
    private static final Set<String> REPORTED = new HashSet<>();

    private GlIncompleteTexture() { }

    private static int format(GlSamplerType type) {
        return type.shadow() ? VK_FORMAT_D32_SFLOAT : switch (type.numericType()) {
            case 1 -> VK_FORMAT_R8G8B8A8_SINT;
            case 2 -> VK_FORMAT_R8G8B8A8_UINT;
            default -> VK_FORMAT_R8G8B8A8_UNORM;
        };
    }

    private static int layers(GlSamplerType type) { return type.viewType() == VK_IMAGE_VIEW_TYPE_CUBE ? 6 : 1; }

    /** Sample count of the placeholder, or 0 when the device cannot create one. Allocates nothing. */
    private static int samples(GlSamplerType type) {
        int usage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
        if (type.buffer()) return 0;
        if (!type.multisampled())
            return VulkanImage.isFormatSupported(format(type), type.viewType(), usage, 1, 1, 1, layers(type), 1) ? 1 : 0;
        int samples = VulkanImage.chooseSupportedSampleCount(2,
                VulkanImage.supportedSampleCounts(format(type), type.viewType(), usage, 1, 1, 1, 1, 1));
        return samples > 1 ? samples : 0;
    }

    public static boolean supported(GlSamplerType type) { return samples(type) != 0; }

    /** Null when the device cannot represent it; the caller then rejects the draw as before. */
    public static Placeholder get(GlSamplerType type) {
        Key key = new Key(type.viewType(), type.numericType(), type.shadow(), type.multisampled());
        Placeholder placeholder = PLACEHOLDERS.get(key);
        if (placeholder != null) return placeholder;
        int samples = samples(type);
        if (samples == 0) return null;
        VulkanImage image = VulkanImage.builder(1, 1).setName("GL incomplete " + type.glsl()).setFormat(format(type))
                .setViewType(type.viewType()).setArrayLayers(layers(type)).setSamples(samples)
                .setUsage(VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT).setClamp(true).createVulkanImage();
        try {
            ImageUtil.clearToOpaqueBlack(image);
        } catch (RuntimeException | Error failure) {
            image.free();
            throw failure;
        }
        placeholder = new Placeholder(image, new VTextureSelector.SampledView(
                type.shadow() ? image.getDepthSampleImageView() : image.getImageView(),
                type.shadow() ? image.getDepthCompareSampler() : image.getSampler(), 0, 1));
        PLACEHOLDERS.put(key, placeholder);
        return placeholder;
    }

    /** GL stays silent here, which makes an unexpectedly black draw hard to trace: name the sampler once. */
    static void report(int program, String sampler, int unit) {
        if (REPORTED.add(program + "/" + sampler))
            Initializer.LOGGER.warn("GL program {} samples an incomplete texture: sampler {} on unit {} reads (0, 0, 0, 1)",
                    program, sampler, unit);
    }

    /** Final teardown, before the last memory drain. */
    public static void destroy() {
        PLACEHOLDERS.values().forEach(placeholder -> placeholder.image().free());
        PLACEHOLDERS.clear();
        REPORTED.clear();
    }
}
