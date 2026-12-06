package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;

import static org.lwjgl.vulkan.VK10.VK_CULL_MODE_BACK_BIT;
import static org.lwjgl.vulkan.VK10.VK_CULL_MODE_FRONT_AND_BACK;
import static org.lwjgl.vulkan.VK10.VK_CULL_MODE_FRONT_BIT;
import static org.lwjgl.vulkan.VK10.VK_CULL_MODE_NONE;
import static org.lwjgl.vulkan.VK10.VK_FRONT_FACE_CLOCKWISE;
import static org.lwjgl.vulkan.VK10.VK_FRONT_FACE_COUNTER_CLOCKWISE;

/** Exact GL-facing raster translations used when creating static Vulkan pipelines. */
public final class RasterStateTranslations {
    private RasterStateTranslations() {
    }

    /**
     * Converts the canonical GL cull state to VkPipelineRasterizationStateCreateInfo.cullMode.
     * The stored GL face is intentionally ignored while culling is disabled.
     */
    public static int cullMode(boolean enabled, int glCullFace) {
        if (!enabled) {
            return VK_CULL_MODE_NONE;
        }

        return switch (glCullFace) {
            case GL11.GL_FRONT -> VK_CULL_MODE_FRONT_BIT;
            case GL11.GL_BACK -> VK_CULL_MODE_BACK_BIT;
            case GL11.GL_FRONT_AND_BACK -> VK_CULL_MODE_FRONT_AND_BACK;
            default -> throw new IllegalArgumentException("Unsupported GL cull face: " + glCullFace);
        };
    }

    /**
     * Converts GL front-face semantics for the renderer's negative-height viewport.
     * The viewport reverses framebuffer winding, so the Vulkan enum is intentionally
     * opposite the OpenGL enum name.
     */
    public static int frontFace(int glFrontFace) {
        return switch (glFrontFace) {
            case GL11.GL_CW -> VK_FRONT_FACE_COUNTER_CLOCKWISE;
            case GL11.GL_CCW -> VK_FRONT_FACE_CLOCKWISE;
            default -> throw new IllegalArgumentException("Unsupported GL front face: " + glFrontFace);
        };
    }
}
