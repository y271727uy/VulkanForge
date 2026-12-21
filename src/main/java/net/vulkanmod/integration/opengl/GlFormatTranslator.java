package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import static org.lwjgl.vulkan.VK10.*;

/** Converts supported GL internal formats into semantic requests before Vulkan selection. */
public final class GlFormatTranslator {
    public enum Semantic {
        COLOR,
        DEPTH,
        DEPTH16,
        DEPTH24,
        DEPTH32,
        DEPTH32F,
        STENCIL8,
        DEPTH24_STENCIL8,
        DEPTH32F_STENCIL8
    }

    public record FormatRequest(Semantic semantic, int[] preferredFormats) {
        public FormatRequest {
            preferredFormats = preferredFormats.clone();
        }

        @Override
        public int[] preferredFormats() {
            return preferredFormats.clone();
        }

        public FormatRequest requireDepthOrStencil() {
            if (semantic == Semantic.COLOR) {
                throw new IllegalArgumentException("Color format is not a depth/stencil request");
            }
            return this;
        }

        public boolean isColor() {
            return semantic == Semantic.COLOR;
        }

        public boolean hasDepth() {
            return switch (semantic) {
                case DEPTH, DEPTH16, DEPTH24, DEPTH32, DEPTH32F, DEPTH24_STENCIL8, DEPTH32F_STENCIL8 -> true;
                case COLOR, STENCIL8 -> false;
            };
        }

        public boolean hasStencil() {
            return semantic == Semantic.STENCIL8
                    || semantic == Semantic.DEPTH24_STENCIL8
                    || semantic == Semantic.DEPTH32F_STENCIL8;
        }
    }

    private GlFormatTranslator() {
    }

    public static FormatRequest translate(int glInternalFormat) {
        return switch (glInternalFormat) {
            case GL30.GL_R8 -> request(Semantic.COLOR, VK_FORMAT_R8_UNORM);
            case GL30.GL_R16F -> request(Semantic.COLOR, VK_FORMAT_R16_SFLOAT);
            case GL30.GL_R32F -> request(Semantic.COLOR, VK_FORMAT_R32_SFLOAT);
            case GL11.GL_RGBA, GL30.GL_RGBA8, GL11.GL_RGB, GL30.GL_RG, GL11.GL_LUMINANCE_ALPHA ->
                    request(Semantic.COLOR, VK_FORMAT_R8G8B8A8_UNORM);
            case GL11.GL_DEPTH_COMPONENT -> request(Semantic.DEPTH,
                    VK_FORMAT_D32_SFLOAT, VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_D16_UNORM);
            case GL14.GL_DEPTH_COMPONENT16 -> request(Semantic.DEPTH16, VK_FORMAT_D16_UNORM);
            case GL30.GL_DEPTH_COMPONENT24 -> request(Semantic.DEPTH24,
                    VK_FORMAT_X8_D24_UNORM_PACK32, VK_FORMAT_D32_SFLOAT);
            case GL14.GL_DEPTH_COMPONENT32 -> request(Semantic.DEPTH32, VK_FORMAT_D32_SFLOAT);
            case GL30.GL_DEPTH_COMPONENT32F -> request(Semantic.DEPTH32F, VK_FORMAT_D32_SFLOAT);
            case GL30.GL_STENCIL_INDEX8 -> request(Semantic.STENCIL8,
                    VK_FORMAT_S8_UINT, VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_D32_SFLOAT_S8_UINT);
            case GL30.GL_DEPTH24_STENCIL8 -> request(Semantic.DEPTH24_STENCIL8,
                    VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_D32_SFLOAT_S8_UINT);
            case GL30.GL_DEPTH32F_STENCIL8 -> request(Semantic.DEPTH32F_STENCIL8,
                    VK_FORMAT_D32_SFLOAT_S8_UINT);
            default -> throw new IllegalArgumentException("Unsupported GL internal format: " + glInternalFormat);
        };
    }

    private static FormatRequest request(Semantic semantic, int... formats) {
        return new FormatRequest(semantic, formats);
    }
}
