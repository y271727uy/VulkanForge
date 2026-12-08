package net.vulkanmod.vulkan.texture;

import java.util.List;
import static org.lwjgl.vulkan.VK10.*;

/** Bit-preserving GL compressed formats. Enumeration is not a device support claim. No decoder exists here. */
public final class GlCompressedFormats {
    public record BlockInfo(int glFormat, int vkFormat, int blockWidth, int blockHeight, int blockDepth, int bytesPerBlock) {
        public long byteSize(int width, int height, int depth, int layers) {
            if (width < 0 || height < 0 || depth < 0 || layers < 0) throw new IllegalArgumentException("Negative image size");
            long blocks = Math.multiplyExact(divUp(width, blockWidth), divUp(height, blockHeight));
            blocks = Math.multiplyExact(blocks, divUp(depth, blockDepth));
            return Math.multiplyExact(Math.multiplyExact(blocks, layers), bytesPerBlock);
        }
        private static long divUp(int n, int divisor) { return ((long)n + divisor - 1) / divisor; }
    }
    private static BlockInfo block(int gl, int vk, int bytes) { return new BlockInfo(gl, vk, 4, 4, 1, bytes); }
    private static final List<BlockInfo> FORMATS = List.of(
        block(0x83F0, VK_FORMAT_BC1_RGB_UNORM_BLOCK, 8), block(0x83F1, VK_FORMAT_BC1_RGBA_UNORM_BLOCK, 8),
        block(0x83F2, VK_FORMAT_BC2_UNORM_BLOCK, 16), block(0x83F3, VK_FORMAT_BC3_UNORM_BLOCK, 16),
        block(0x8C4C, VK_FORMAT_BC1_RGB_SRGB_BLOCK, 8), block(0x8C4D, VK_FORMAT_BC1_RGBA_SRGB_BLOCK, 8),
        block(0x8C4E, VK_FORMAT_BC2_SRGB_BLOCK, 16), block(0x8C4F, VK_FORMAT_BC3_SRGB_BLOCK, 16),
        block(0x8DBB, VK_FORMAT_BC4_UNORM_BLOCK, 8), block(0x8DBC, VK_FORMAT_BC4_SNORM_BLOCK, 8),
        block(0x8DBD, VK_FORMAT_BC5_UNORM_BLOCK, 16), block(0x8DBE, VK_FORMAT_BC5_SNORM_BLOCK, 16),
        block(0x8E8C, VK_FORMAT_BC7_UNORM_BLOCK, 16), block(0x8E8D, VK_FORMAT_BC7_SRGB_BLOCK, 16),
        block(0x8E8E, VK_FORMAT_BC6H_SFLOAT_BLOCK, 16), block(0x8E8F, VK_FORMAT_BC6H_UFLOAT_BLOCK, 16),
        block(0x9270, VK_FORMAT_EAC_R11_UNORM_BLOCK, 8), block(0x9271, VK_FORMAT_EAC_R11_SNORM_BLOCK, 8),
        block(0x9272, VK_FORMAT_EAC_R11G11_UNORM_BLOCK, 16), block(0x9273, VK_FORMAT_EAC_R11G11_SNORM_BLOCK, 16),
        block(0x9274, VK_FORMAT_ETC2_R8G8B8_UNORM_BLOCK, 8), block(0x9275, VK_FORMAT_ETC2_R8G8B8_SRGB_BLOCK, 8),
        block(0x9276, VK_FORMAT_ETC2_R8G8B8A1_UNORM_BLOCK, 8), block(0x9277, VK_FORMAT_ETC2_R8G8B8A1_SRGB_BLOCK, 8),
        block(0x9278, VK_FORMAT_ETC2_R8G8B8A8_UNORM_BLOCK, 16), block(0x9279, VK_FORMAT_ETC2_R8G8B8A8_SRGB_BLOCK, 16));
    public static List<BlockInfo> formats() { return FORMATS; }
    public static List<BlockInfo> all() { return FORMATS; }
    public static BlockInfo forGl(int glFormat) { return FORMATS.stream().filter(f -> f.glFormat == glFormat).findFirst().orElse(null); }
    public static BlockInfo forVk(int vkFormat) { return FORMATS.stream().filter(f -> f.vkFormat == vkFormat).findFirst().orElse(null); }
    /** Feature selection is about the actual logical device, not physical availability alone. */
    public static boolean compressionEnabled(int format, boolean bcEnabled, boolean etc2Enabled) {
        if (forVk(format) == null) return true;
        return format >= VK_FORMAT_BC1_RGB_UNORM_BLOCK && format <= VK_FORMAT_BC7_SRGB_BLOCK ? bcEnabled : etc2Enabled;
    }
    private GlCompressedFormats() { }
}
