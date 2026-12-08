package net.vulkanmod.vulkan.texture;

import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import static org.lwjgl.vulkan.VK10.*;
import static org.lwjgl.vulkan.VK11.VK_IMAGE_CREATE_2D_ARRAY_COMPATIBLE_BIT;

/** Host-only descriptors shared by allocation/view production code and offline tests. */
public final class ImageSubresourcePlan {
    public record Image(int width, int height, int depth, int layers, int levels, int viewType, int samples) {
        public Image(int width, int height, int depth, int layers, int levels, int viewType) {
            this(width,height,depth,layers,levels,viewType,VK_SAMPLE_COUNT_1_BIT);
        }
        public Image {
            if (!validSamples(samples)) throw new IllegalArgumentException("Invalid Vulkan sample count");
            if (samples != VK_SAMPLE_COUNT_1_BIT && (levels != 1 ||
                    viewType != VK_IMAGE_VIEW_TYPE_2D && viewType != VK_IMAGE_VIEW_TYPE_2D_ARRAY))
                throw new IllegalArgumentException("Multisample images require 2D/array type and exactly one mip");
            if (width <= 0 || height <= 0 || depth <= 0 || layers <= 0 || levels <= 0)
                throw new IllegalArgumentException("Positive image dimensions required");
            int type = imageType(viewType);
            if (type != VK_IMAGE_TYPE_3D && depth != 1 || type == VK_IMAGE_TYPE_3D && layers != 1)
                throw new IllegalArgumentException("Depth/layers do not match image type");
            if (type == VK_IMAGE_TYPE_1D && height != 1) throw new IllegalArgumentException("1D height must be one");
            if ((viewType == VK_IMAGE_VIEW_TYPE_1D || viewType == VK_IMAGE_VIEW_TYPE_2D) && layers != 1)
                throw new IllegalArgumentException("Non-array image view requires one layer");
            if (viewType == VK_IMAGE_VIEW_TYPE_CUBE && (layers != 6 || width != height))
                throw new IllegalArgumentException("Cube requires six square faces");
            if (viewType == VK_IMAGE_VIEW_TYPE_CUBE_ARRAY && (layers % 6 != 0 || width != height))
                throw new IllegalArgumentException("Cube array requires groups of six square faces");
            int max = 32 - Integer.numberOfLeadingZeros(Math.max(width, Math.max(height, depth)));
            if (levels > max) throw new IllegalArgumentException("Mip count exceeds extent");
        }
        public int type() { return imageType(viewType); }
        public int flags() { return type() == VK_IMAGE_TYPE_3D ? VK_IMAGE_CREATE_2D_ARRAY_COMPATIBLE_BIT :
                viewType == VK_IMAGE_VIEW_TYPE_CUBE || viewType == VK_IMAGE_VIEW_TYPE_CUBE_ARRAY ? VK_IMAGE_CREATE_CUBE_COMPATIBLE_BIT : 0; }
        public int mipWidth(int level) { checkMip(level); return Math.max(1, width >> level); }
        public int mipHeight(int level) { checkMip(level); return Math.max(1, height >> level); }
        public int mipDepth(int level) { checkMip(level); return Math.max(1, depth >> level); }
        public void checkMip(int level) { if (level < 0 || level >= levels) throw new IllegalArgumentException("Invalid mip level"); }
        public void requireHostTransfer() {
            if (samples != VK_SAMPLE_COUNT_1_BIT) throw new IllegalArgumentException("Host image transfer requires single-sample storage");
        }
        public VkImageCreateInfo describe(VkImageCreateInfo out, int format, int tiling, int usage) {
            if (samples != VK_SAMPLE_COUNT_1_BIT && GlCompressedFormats.forVk(format) != null)
                throw new IllegalArgumentException("Compressed images cannot be multisampled");
            return out.sType$Default().flags(flags()).imageType(type()).format(format)
                .mipLevels(levels).arrayLayers(layers).samples(samples).tiling(tiling)
                .usage(usage).initialLayout(VK_IMAGE_LAYOUT_UNDEFINED).sharingMode(VK_SHARING_MODE_EXCLUSIVE)
                .extent(e -> e.set(width, height, depth));
        }
    }
    public record View(int viewType, int aspect, int baseMip, int levelCount, int baseLayer, int layerCount,
                       int r, int g, int b, int a) {
        public void validate(Image image) {
            image.checkMip(baseMip);
            if (levelCount <= 0 || levelCount > image.levels - baseMip || baseLayer < 0 || layerCount <= 0)
                throw new IllegalArgumentException("Invalid view range");
            if (aspect == 0 || (aspect & ~(VK_IMAGE_ASPECT_COLOR_BIT | VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT)) != 0)
                throw new IllegalArgumentException("Invalid aspect mask");
            for (int swizzle : new int[]{r,g,b,a}) if (swizzle < VK_COMPONENT_SWIZZLE_IDENTITY || swizzle > VK_COMPONENT_SWIZZLE_A)
                throw new IllegalArgumentException("Invalid component swizzle");
            if (image.type() == VK_IMAGE_TYPE_3D) {
                if (viewType == VK_IMAGE_VIEW_TYPE_3D) {
                    if (baseLayer != 0 || layerCount != 1) throw new IllegalArgumentException("3D sampling view layers must be 0/1");
                } else if (viewType == VK_IMAGE_VIEW_TYPE_2D || viewType == VK_IMAGE_VIEW_TYPE_2D_ARRAY) {
                    if (levelCount != 1 || baseLayer > image.mipDepth(baseMip) - layerCount)
                        throw new IllegalArgumentException("3D slice view range exceeds mip depth");
                } else throw new IllegalArgumentException("Incompatible 3D image view");
            } else {
                if (baseLayer > image.layers - layerCount) throw new IllegalArgumentException("View exceeds layers");
                if (image.type() == VK_IMAGE_TYPE_1D && viewType != VK_IMAGE_VIEW_TYPE_1D && viewType != VK_IMAGE_VIEW_TYPE_1D_ARRAY)
                    throw new IllegalArgumentException("Incompatible 1D image view");
                if (image.type() == VK_IMAGE_TYPE_2D && viewType != VK_IMAGE_VIEW_TYPE_2D && viewType != VK_IMAGE_VIEW_TYPE_2D_ARRAY &&
                        viewType != VK_IMAGE_VIEW_TYPE_CUBE && viewType != VK_IMAGE_VIEW_TYPE_CUBE_ARRAY)
                    throw new IllegalArgumentException("Incompatible 2D image view");
                if (viewType == VK_IMAGE_VIEW_TYPE_CUBE || viewType == VK_IMAGE_VIEW_TYPE_CUBE_ARRAY) {
                    if ((image.flags() & VK_IMAGE_CREATE_CUBE_COMPATIBLE_BIT) == 0 || layerCount % 6 != 0 ||
                            viewType == VK_IMAGE_VIEW_TYPE_CUBE && layerCount != 6)
                        throw new IllegalArgumentException("Incompatible cube view");
                }
            }
            if ((viewType == VK_IMAGE_VIEW_TYPE_1D || viewType == VK_IMAGE_VIEW_TYPE_2D) && layerCount != 1)
                throw new IllegalArgumentException("Single-layer view required");
        }
        public VkImageViewCreateInfo describe(VkImageViewCreateInfo out, Image image, long handle, int format) {
            validate(image);
            out.sType$Default().image(handle).viewType(viewType).format(format);
            out.components().set(r,g,b,a);
            out.subresourceRange().aspectMask(aspect).baseMipLevel(baseMip).levelCount(levelCount)
                .baseArrayLayer(baseLayer).layerCount(layerCount);
            return out;
        }
    }
    public static int imageType(int viewType) {
        return switch (viewType) {
            case VK_IMAGE_VIEW_TYPE_1D, VK_IMAGE_VIEW_TYPE_1D_ARRAY -> VK_IMAGE_TYPE_1D;
            case VK_IMAGE_VIEW_TYPE_2D, VK_IMAGE_VIEW_TYPE_2D_ARRAY, VK_IMAGE_VIEW_TYPE_CUBE, VK_IMAGE_VIEW_TYPE_CUBE_ARRAY -> VK_IMAGE_TYPE_2D;
            case VK_IMAGE_VIEW_TYPE_3D -> VK_IMAGE_TYPE_3D;
            default -> throw new IllegalArgumentException("Unknown view type");
        };
    }
    public static int restingLayout(int aspect, int usage) {
        boolean depthStencil=(aspect & (VK_IMAGE_ASPECT_DEPTH_BIT|VK_IMAGE_ASPECT_STENCIL_BIT))!=0;
        if ((usage & (VK_IMAGE_USAGE_SAMPLED_BIT|VK_IMAGE_USAGE_INPUT_ATTACHMENT_BIT))!=0)
            return depthStencil?VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL:VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        if (depthStencil && (usage & VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT)!=0) return VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;
        if (!depthStencil && (usage & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)!=0) return VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
        return VK_IMAGE_LAYOUT_GENERAL;
    }
    public static boolean validSamples(int samples) {
        return samples > 0 && samples <= VK_SAMPLE_COUNT_64_BIT && Integer.bitCount(samples) == 1;
    }
    /** GL request zero selects single sample. Zero result means the format has no sufficient supported count. */
    public static int chooseSampleCount(int requested, int supportedMask) {
        if (requested < 0) throw new IllegalArgumentException("Negative requested samples");
        for (int count=VK_SAMPLE_COUNT_1_BIT; count<=VK_SAMPLE_COUNT_64_BIT; count<<=1)
            if (count >= Math.max(1,requested) && (supportedMask & count) != 0) return count;
        return 0;
    }
    private ImageSubresourcePlan() { }
}
