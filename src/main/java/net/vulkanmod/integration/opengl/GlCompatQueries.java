package net.vulkanmod.integration.opengl;

import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.gl.GlBufferLimits;
import net.vulkanmod.gl.VkGlBuffer;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

/** Pointer-form query contract shared by mixin and provider adapters. */
public final class GlCompatQueries {
    public static final int COMPATIBILITY_MAJOR = 3;
    public static final int COMPATIBILITY_MINOR = 0;

    private GlCompatQueries() {
    }

    public static int integerComponentCount(int pname) {
        if (pname == GL11.GL_VIEWPORT || pname == GL11.GL_SCISSOR_BOX) {
            return 4;
        }
        return isSupportedScalar(pname) ? 1 : 0;
    }

    public static boolean writeInteger(int pname, long data) {
        if (data == 0L) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_VALUE);
            return false;
        }

        if (pname == GL11.GL_VIEWPORT) {
            MemoryUtil.memPutInt(data, VRenderSystem.getCompatState().viewportX());
            MemoryUtil.memPutInt(data + Integer.BYTES, VRenderSystem.getCompatState().viewportY());
            MemoryUtil.memPutInt(data + 2L * Integer.BYTES, VRenderSystem.getCompatState().viewportWidth());
            MemoryUtil.memPutInt(data + 3L * Integer.BYTES, VRenderSystem.getCompatState().viewportHeight());
            return true;
        }
        if (pname == GL11.GL_SCISSOR_BOX) {
            MemoryUtil.memPutInt(data, VRenderSystem.getCompatState().scissorX());
            MemoryUtil.memPutInt(data + Integer.BYTES, VRenderSystem.getCompatState().scissorY());
            MemoryUtil.memPutInt(data + 2L * Integer.BYTES, VRenderSystem.getCompatState().scissorWidth());
            MemoryUtil.memPutInt(data + 3L * Integer.BYTES, VRenderSystem.getCompatState().scissorHeight());
            return true;
        }

        if (!isSupportedScalar(pname)) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }

        MemoryUtil.memPutInt(data, scalar(pname));
        return true;
    }

    public static int scalar(int pname) {
        switch (pname) {
            case GL20.GL_MAX_VERTEX_ATTRIBS: return net.vulkanmod.gl.VkGlVertexArray.MAX_ATTRIBUTES;
            case GL31.GL_UNIFORM_BUFFER_BINDING: return VkGlBuffer.getUniformBufferBinding();
            case GL31.GL_MAX_UNIFORM_BUFFER_BINDINGS: return GlBufferLimits.UNIFORM_BUFFER_BINDINGS;
            case GL31.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT: return GlBufferLimits.UNIFORM_BUFFER_OFFSET_ALIGNMENT;
            case GL31.GL_MAX_UNIFORM_BLOCK_SIZE: return GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE;
            case GL31.GL_MAX_VERTEX_UNIFORM_BLOCKS, GL31.GL_MAX_FRAGMENT_UNIFORM_BLOCKS:
                return GlBufferLimits.MAX_EXTERNAL_UNIFORM_BLOCKS;
            case GL31.GL_MAX_COMBINED_UNIFORM_BLOCKS: return 2 * GlBufferLimits.MAX_EXTERNAL_UNIFORM_BLOCKS;
        }
        if (pname == GL30.GL_MAJOR_VERSION) {
            return COMPATIBILITY_MAJOR;
        }
        if (pname == GL30.GL_MINOR_VERSION) {
            return COMPATIBILITY_MINOR;
        }
        if (pname == GL30.GL_NUM_EXTENSIONS || pname == GL30.GL_CONTEXT_FLAGS
                || pname == GL32.GL_CONTEXT_PROFILE_MASK) {
            return 0;
        }
        if (pname == GL11.GL_MAX_TEXTURE_SIZE) {
            return VRenderSystem.maxSupportedTextureSize();
        }
        return VRenderSystem.getCompatState().getInteger(pname);
    }

    private static boolean isSupportedScalar(int pname) {
        return pname == GL20.GL_MAX_VERTEX_ATTRIBS || pname == GL31.GL_UNIFORM_BUFFER_BINDING || pname == GL31.GL_MAX_UNIFORM_BUFFER_BINDINGS
                || pname == GL31.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT || pname == GL31.GL_MAX_UNIFORM_BLOCK_SIZE
                || pname == GL31.GL_MAX_VERTEX_UNIFORM_BLOCKS || pname == GL31.GL_MAX_FRAGMENT_UNIFORM_BLOCKS
                || pname == GL31.GL_MAX_COMBINED_UNIFORM_BLOCKS
                || pname == GL30.GL_MAJOR_VERSION || pname == GL30.GL_MINOR_VERSION
                || pname == GL30.GL_NUM_EXTENSIONS || pname == GL30.GL_CONTEXT_FLAGS
                || pname == GL32.GL_CONTEXT_PROFILE_MASK || pname == GL11.GL_MAX_TEXTURE_SIZE
                || pname == GL13.GL_ACTIVE_TEXTURE || pname == GL11.GL_TEXTURE_BINDING_2D
                || pname == GL15.GL_ARRAY_BUFFER_BINDING || pname == GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING
                || pname == GL30.GL_VERTEX_ARRAY_BINDING || pname == GL30.GL_DRAW_FRAMEBUFFER_BINDING
                || pname == GL30.GL_READ_FRAMEBUFFER_BINDING || pname == GL30.GL_RENDERBUFFER_BINDING
                || pname == GL20.GL_CURRENT_PROGRAM || pname == GL11.GL_DEPTH_FUNC
                || pname == GL11.GL_DEPTH_WRITEMASK || pname == GL14.GL_BLEND_SRC_RGB
                || pname == GL14.GL_BLEND_DST_RGB || pname == GL14.GL_BLEND_SRC_ALPHA
                || pname == GL14.GL_BLEND_DST_ALPHA || pname == GL20.GL_BLEND_EQUATION_RGB
                || pname == GL20.GL_BLEND_EQUATION_ALPHA || pname == GL11.GL_STENCIL_FUNC
                || pname == GL11.GL_STENCIL_REF || pname == GL11.GL_STENCIL_VALUE_MASK
                || pname == GL11.GL_STENCIL_WRITEMASK || pname == GL20.GL_STENCIL_BACK_FUNC
                || pname == GL20.GL_STENCIL_BACK_REF || pname == GL20.GL_STENCIL_BACK_VALUE_MASK
                || pname == GL20.GL_STENCIL_BACK_WRITEMASK || pname == GL11.GL_CULL_FACE_MODE
                || pname == GL11.GL_FRONT_FACE || pname == GL11.GL_STENCIL_CLEAR_VALUE
                || pname == GL11.GL_PACK_ALIGNMENT || pname == GL11.GL_UNPACK_ALIGNMENT
                || pname == GL12.GL_PACK_ROW_LENGTH || pname == GL12.GL_UNPACK_ROW_LENGTH
                || pname == GL12.GL_PACK_SKIP_PIXELS || pname == GL12.GL_UNPACK_SKIP_PIXELS
                || pname == GL12.GL_PACK_SKIP_ROWS || pname == GL12.GL_UNPACK_SKIP_ROWS;
    }
}
