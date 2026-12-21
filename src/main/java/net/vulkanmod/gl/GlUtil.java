package net.vulkanmod.gl;

import net.vulkanmod.integration.opengl.FormatCapabilitySelector;
import net.vulkanmod.integration.opengl.GlFormatTranslator;
import net.vulkanmod.vulkan.shader.SPIRVUtils;
import org.apache.commons.lang3.Validate;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.lwjgl.vulkan.VK10.*;

public abstract class GlUtil {

    public static SPIRVUtils.ShaderKind extToShaderKind(String ext) {
        return switch (ext) {
            case ".vsh" -> SPIRVUtils.ShaderKind.VERTEX_SHADER;
            case ".fsh" -> SPIRVUtils.ShaderKind.FRAGMENT_SHADER;
            default -> throw new RuntimeException("unknown shader type: " + ext);
        };
    }

    //Created buffer will need to be freed
    public static ByteBuffer RGBtoRGBA_buffer(ByteBuffer in) {
        Validate.isTrue(in.remaining() % 3 == 0, "Unexpected buffer stride");

        int outSize = in.remaining() * 4 / 3;
        ByteBuffer out = MemoryUtil.memAlloc(outSize);

        int j = 0;
        for (int i = 0; i < outSize; i+=4, j+=3) {
            out.put(i, in.get(j));
            out.put(i + 1, in.get(j + 1));
            out.put(i + 2, in.get(j + 2));
            out.put(i + 3, (byte) 0xFF);
        }

        return out;
    }

    public static ByteBuffer BGRAtoRGBA_buffer(ByteBuffer in) {
        Validate.isTrue(in.remaining() % 4 == 0, "Unexpected buffer stride");

        int outSize = in.remaining();
        ByteBuffer out = MemoryUtil.memAlloc(outSize);

        long ptr = MemoryUtil.memAddress0(out);

        long srcPtr = MemoryUtil.memAddress0(in);

        // NOTE: this could later write in place without freeing the returned buffer
        for (int i = 0; i < outSize ; i += 4) {
            int color = MemoryUtil.memGetInt(srcPtr + i);

            color = (color << 24) & 0xFF000000 | (color >> 8) & 0xFFFFFF;

            MemoryUtil.memPutInt(ptr + i, color);
        }

        return out;
    }

    public static int vulkanFormat(int glFormat, int type) {
        return switch (glFormat) {
            case GL30.GL_R16F, GL30.GL_R32F -> vulkanFormat(glFormat);
            case GL11.GL_RGBA, GL30.GL_RGBA8, GL11.GL_RGB, GL30.GL_RG, GL11.GL_LUMINANCE_ALPHA ->
                    switch (type) {
                        case GL11.GL_UNSIGNED_BYTE -> VK_FORMAT_R8G8B8A8_UNORM;
                        case GL11.GL_BYTE -> VK_FORMAT_R8G8B8A8_UNORM;
                        case GL30.GL_UNSIGNED_INT_8_8_8_8, GL30.GL_UNSIGNED_INT_8_8_8_8_REV -> VK_FORMAT_R8G8B8A8_UNORM;
                        default -> throw new IllegalStateException("Unexpected type: " + type);
                    };
            case GL30.GL_BGRA ->
                    switch (type) {
                        case GL11.GL_UNSIGNED_BYTE -> VK_FORMAT_B8G8R8A8_UNORM;
                        case GL11.GL_BYTE -> VK_FORMAT_B8G8R8A8_UNORM;
                        case GL30.GL_UNSIGNED_INT_8_8_8_8, GL30.GL_UNSIGNED_INT_8_8_8_8_REV -> VK_FORMAT_B8G8R8A8_UNORM;
                        default -> throw new IllegalStateException("Unexpected type: " + type);
                    };
            case GL30.GL_UNSIGNED_INT_8_8_8_8_REV ->
                    switch (type) {
                        case GL11.GL_UNSIGNED_BYTE -> VK_FORMAT_R8G8B8A8_UINT;
                        case GL11.GL_BYTE -> VK_FORMAT_R8G8B8A8_UNORM;
                        default -> throw new IllegalStateException("Unexpected type: " + type);
                    };
            case GL11.GL_RED, GL30.GL_R8, GL11.GL_LUMINANCE ->
                    switch (type) {
                        case GL11.GL_UNSIGNED_BYTE -> VK_FORMAT_R8_UNORM;
                        default -> throw new IllegalStateException("Unexpected type: " + type);
                    };
            case GL11.GL_DEPTH_COMPONENT, GL14.GL_DEPTH_COMPONENT16,
                 GL30.GL_DEPTH_COMPONENT32, GL30.GL_DEPTH_COMPONENT32F, GL30.GL_DEPTH_COMPONENT24,
                 GL30.GL_STENCIL_INDEX8, GL30.GL_DEPTH24_STENCIL8, GL30.GL_DEPTH32F_STENCIL8 ->
                    selectAttachmentFormat(glFormat);

            default -> throw new IllegalStateException("Unexpected format: " + glFormat);
        };
    }

    // NOTE: candidate for refactor
    public static int vulkanFormat(int glInternalFormat) {
        if (glInternalFormat == GL30.GL_UNSIGNED_INT_8_8_8_8_REV) {
            return VK_FORMAT_R8G8B8A8_UINT;
        }

        GlFormatTranslator.FormatRequest request = GlFormatTranslator.translate(glInternalFormat);
        if (request.isColor()) {
            return request.preferredFormats()[0];
        }

        return selectAttachmentFormat(request);
    }

    public static int getGlFormat(int vFormat) {
        return switch (vFormat) {
            case VK_FORMAT_R8G8B8A8_UNORM -> GL11.GL_RGBA;
            case VK_FORMAT_B8G8R8A8_UNORM -> GL30.GL_BGRA;
            case VK_FORMAT_R8G8_UNORM -> GL30.GL_RG;
            case VK_FORMAT_R8_UNORM -> GL11.GL_RED;
            case VK_FORMAT_R16_SFLOAT -> GL30.GL_R16F;
            case VK_FORMAT_R32_SFLOAT -> GL30.GL_R32F;
            case VK_FORMAT_D16_UNORM -> GL14.GL_DEPTH_COMPONENT16;
            case VK_FORMAT_X8_D24_UNORM_PACK32 -> GL30.GL_DEPTH_COMPONENT24;
            case VK_FORMAT_D32_SFLOAT -> GL30.GL_DEPTH_COMPONENT32F;
            case VK_FORMAT_S8_UINT -> GL30.GL_STENCIL_INDEX8;
            case VK_FORMAT_D24_UNORM_S8_UINT -> GL30.GL_DEPTH24_STENCIL8;
            case VK_FORMAT_D32_SFLOAT_S8_UINT -> GL30.GL_DEPTH32F_STENCIL8;
            default -> throw new IllegalStateException("Unexpected value: " + vFormat);
        };
    }

    public static int getFormatSize(int glFormat, int type) {
        return switch (glFormat) {
            case GL11.GL_RED, GL11.GL_LUMINANCE -> 1;
            case GL30.GL_RG -> 2;
            case GL11.GL_LUMINANCE_ALPHA -> 2;
            case GL11.GL_RGB -> 3;
            case GL11.GL_RGBA, GL30.GL_BGRA -> 4;
            case GL11.GL_DEPTH_COMPONENT, GL14.GL_DEPTH_COMPONENT16, GL30.GL_DEPTH_COMPONENT24,
                 GL30.GL_DEPTH_COMPONENT32, GL30.GL_DEPTH_COMPONENT32F -> switch (type) {
                case GL11.GL_UNSIGNED_BYTE -> 1;
                case GL11.GL_UNSIGNED_SHORT -> 2;
                case GL11.GL_UNSIGNED_INT, GL11.GL_FLOAT -> 4;
                default -> throw new IllegalStateException("Unexpected depth type: " + type);
            };
            case GL30.GL_STENCIL_INDEX8 -> 1;
            case GL30.GL_DEPTH24_STENCIL8, GL30.GL_DEPTH32F_STENCIL8 -> 4;
            default -> throw new IllegalStateException("Unexpected format: " + glFormat);
        };
    }

    private static int selectAttachmentFormat(int glFormat) {
        return selectAttachmentFormat(GlFormatTranslator.translate(glFormat));
    }

    private static int selectAttachmentFormat(GlFormatTranslator.FormatRequest request) {
        FormatCapabilitySelector.Selection selection = FormatCapabilitySelector.selectForDevice(
                request, FormatCapabilitySelector.COMPATIBILITY_DEPTH_STENCIL_FEATURES);
        if (!selection.supported()) {
            throw new IllegalStateException("Unsupported Vulkan format for " + request.semantic()
                    + ": " + selection.reason());
        }
        return selection.format();
    }
}
