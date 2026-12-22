package net.vulkanmod.integration.opengl;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Storage of the GL 3.3 internal formats (tables 3.12 to 3.14) and of the legacy luminance/alpha ones. Vulkan devices rarely
 * offer three-channel images, so RGB is stored with an alpha channel that sampling replaces by one.
 */
public final class GlTextureFormats {
    public static final int RED = 0x1903, RG = 0x8227, RGB = 0x1907, RGBA = 0x1908, DEPTH = 0x1902, DEPTH_STENCIL = 0x84F9;
    private static final int ALPHA = 0x1906, LUMINANCE = 0x1909, LUMINANCE_ALPHA = 0x190A, INTENSITY = 0x8049;

    /** {@code candidates}: Vulkan formats in order of preference; none for depth, which {@link GlFormatTranslator} selects. */
    public record Format(int base, int... candidates) {
        public boolean depth() { return base == DEPTH || base == DEPTH_STENCIL; }

        /** Which of R, G, B, A each stored channel holds; -1 is the constant one. */
        public int[] channels() {
            return switch (base) {
                case RG -> new int[]{0, 1};
                case RGB -> new int[]{0, 1, 2, -1};
                case RGBA -> new int[]{0, 1, 2, 3};
                case LUMINANCE_ALPHA -> new int[]{0, 3};
                case ALPHA -> new int[]{3};
                default -> new int[]{0};
            };
        }

        /** GL swizzle values that make the stored channels sample as this format does; null when they already do. */
        public int[] swizzle() {
            return switch (base) {
                case RGB -> new int[]{0x1903, 0x1904, 0x1905, 1};
                case LUMINANCE -> new int[]{0x1903, 0x1903, 0x1903, 1};
                case LUMINANCE_ALPHA -> new int[]{0x1903, 0x1903, 0x1903, 0x1904};
                case ALPHA -> new int[]{0, 0, 0, 0x1903};
                case INTENSITY -> new int[]{0x1903, 0x1903, 0x1903, 0x1903};
                default -> null;
            };
        }

        /** Whether {@code vk} stores an alpha channel that this format does not have, see VulkanImage.opaque. */
        public boolean opaque(int vk) { return base == RGB && GlPixelTransfer.channelBits(vk, 3) > 0; }

        /** Whether the format has component {@code index} of R, G, B, A. */
        public boolean has(int index) {
            return switch (base) {
                case RED -> index == 0;
                case RG -> index < 2;
                case RGB -> index < 3;
                case RGBA -> true;
                case ALPHA, LUMINANCE_ALPHA -> index == 3;
                default -> false;
            };
        }
    }

    private GlTextureFormats() {}

    /** Null when {@code internal} is not an internal format. */
    public static Format of(int internal) {
        return switch (internal) {
            case RED, 0x8229, 0x8225, 0x8DBB -> new Format(RED, VK_FORMAT_R8_UNORM);
            case 0x8F94, 0x8DBC -> new Format(RED, VK_FORMAT_R8_SNORM);
            case 0x822A -> new Format(RED, VK_FORMAT_R16_UNORM, VK_FORMAT_R32_SFLOAT);
            case 0x8F98 -> new Format(RED, VK_FORMAT_R16_SNORM, VK_FORMAT_R32_SFLOAT);
            case RG, 0x822B, 0x8226, 0x8DBD -> new Format(RG, VK_FORMAT_R8G8_UNORM);
            case 0x8F95, 0x8DBE -> new Format(RG, VK_FORMAT_R8G8_SNORM);
            case 0x822C -> new Format(RG, VK_FORMAT_R16G16_UNORM, VK_FORMAT_R32G32_SFLOAT);
            case 0x8F99 -> new Format(RG, VK_FORMAT_R16G16_SNORM, VK_FORMAT_R32G32_SFLOAT);
            case RGB, 0x2A10, 0x804F, 0x8050, 0x8051, 0x84ED -> new Format(RGB, VK_FORMAT_R8G8B8A8_UNORM);
            case 0x8F96 -> new Format(RGB, VK_FORMAT_R8G8B8A8_SNORM);
            case 0x8052 -> new Format(RGB, VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_FORMAT_R16G16B16A16_UNORM);
            case 0x8053, 0x8054 -> new Format(RGB, VK_FORMAT_R16G16B16A16_UNORM, VK_FORMAT_R32G32B32A32_SFLOAT);
            case 0x8F9A -> new Format(RGB, VK_FORMAT_R16G16B16A16_SNORM, VK_FORMAT_R32G32B32A32_SFLOAT);
            case RGBA, 0x8055, 0x8056, 0x8057, 0x8058, 0x84EE -> new Format(RGBA, VK_FORMAT_R8G8B8A8_UNORM);
            case 0x8F97 -> new Format(RGBA, VK_FORMAT_R8G8B8A8_SNORM);
            case 0x8059 -> new Format(RGBA, VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_FORMAT_R16G16B16A16_UNORM);
            case 0x906F -> new Format(RGBA, VK_FORMAT_A2B10G10R10_UINT_PACK32, VK_FORMAT_R16G16B16A16_UINT);
            case 0x805A, 0x805B -> new Format(RGBA, VK_FORMAT_R16G16B16A16_UNORM, VK_FORMAT_R32G32B32A32_SFLOAT);
            case 0x8F9B -> new Format(RGBA, VK_FORMAT_R16G16B16A16_SNORM, VK_FORMAT_R32G32B32A32_SFLOAT);
            case 0x8C40, 0x8C41, 0x8C48 -> new Format(RGB, VK_FORMAT_R8G8B8A8_SRGB);
            case 0x8C42, 0x8C43, 0x8C49 -> new Format(RGBA, VK_FORMAT_R8G8B8A8_SRGB);
            case 0x822D -> new Format(RED, VK_FORMAT_R16_SFLOAT);
            case 0x822F -> new Format(RG, VK_FORMAT_R16G16_SFLOAT);
            case 0x881B, 0x8C3D -> new Format(RGB, VK_FORMAT_R16G16B16A16_SFLOAT); // RGB9_E5 fits losslessly but for its topmost values
            case 0x881A -> new Format(RGBA, VK_FORMAT_R16G16B16A16_SFLOAT);
            case 0x822E -> new Format(RED, VK_FORMAT_R32_SFLOAT);
            case 0x8230 -> new Format(RG, VK_FORMAT_R32G32_SFLOAT);
            case 0x8815 -> new Format(RGB, VK_FORMAT_R32G32B32A32_SFLOAT);
            case 0x8814 -> new Format(RGBA, VK_FORMAT_R32G32B32A32_SFLOAT);
            case 0x8C3A -> new Format(RGB, VK_FORMAT_B10G11R11_UFLOAT_PACK32, VK_FORMAT_R16G16B16A16_SFLOAT);
            case 0x8231 -> new Format(RED, VK_FORMAT_R8_SINT);
            case 0x8232 -> new Format(RED, VK_FORMAT_R8_UINT);
            case 0x8233 -> new Format(RED, VK_FORMAT_R16_SINT);
            case 0x8234 -> new Format(RED, VK_FORMAT_R16_UINT);
            case 0x8235 -> new Format(RED, VK_FORMAT_R32_SINT);
            case 0x8236 -> new Format(RED, VK_FORMAT_R32_UINT);
            case 0x8237 -> new Format(RG, VK_FORMAT_R8G8_SINT);
            case 0x8238 -> new Format(RG, VK_FORMAT_R8G8_UINT);
            case 0x8239 -> new Format(RG, VK_FORMAT_R16G16_SINT);
            case 0x823A -> new Format(RG, VK_FORMAT_R16G16_UINT);
            case 0x823B -> new Format(RG, VK_FORMAT_R32G32_SINT);
            case 0x823C -> new Format(RG, VK_FORMAT_R32G32_UINT);
            case 0x8D8F -> new Format(RGB, VK_FORMAT_R8G8B8A8_SINT);
            case 0x8D7D -> new Format(RGB, VK_FORMAT_R8G8B8A8_UINT);
            case 0x8D89 -> new Format(RGB, VK_FORMAT_R16G16B16A16_SINT);
            case 0x8D77 -> new Format(RGB, VK_FORMAT_R16G16B16A16_UINT);
            case 0x8D83 -> new Format(RGB, VK_FORMAT_R32G32B32A32_SINT);
            case 0x8D71 -> new Format(RGB, VK_FORMAT_R32G32B32A32_UINT);
            case 0x8D8E -> new Format(RGBA, VK_FORMAT_R8G8B8A8_SINT);
            case 0x8D7C -> new Format(RGBA, VK_FORMAT_R8G8B8A8_UINT);
            case 0x8D88 -> new Format(RGBA, VK_FORMAT_R16G16B16A16_SINT);
            case 0x8D76 -> new Format(RGBA, VK_FORMAT_R16G16B16A16_UINT);
            case 0x8D82 -> new Format(RGBA, VK_FORMAT_R32G32B32A32_SINT);
            case 0x8D70 -> new Format(RGBA, VK_FORMAT_R32G32B32A32_UINT);
            case ALPHA, 0x803C -> new Format(ALPHA, VK_FORMAT_R8_UNORM);
            case LUMINANCE, 0x8040 -> new Format(LUMINANCE, VK_FORMAT_R8_UNORM);
            case LUMINANCE_ALPHA, 0x8045 -> new Format(LUMINANCE_ALPHA, VK_FORMAT_R8G8_UNORM);
            case INTENSITY, 0x804B -> new Format(INTENSITY, VK_FORMAT_R8_UNORM);
            case DEPTH, 0x81A5, 0x81A6, 0x81A7, 0x8CAC -> new Format(DEPTH);
            case DEPTH_STENCIL, 0x88F0, 0x8CAD -> new Format(DEPTH_STENCIL);
            default -> null;
        };
    }
}
