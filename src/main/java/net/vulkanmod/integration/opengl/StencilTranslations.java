package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import static org.lwjgl.vulkan.VK10.*;

/** Exact GL-to-Vulkan stencil enum translations used by pipeline creation. */
public final class StencilTranslations {
    private StencilTranslations() {
    }

    public static int compareOp(int glCompareFunction) {
        return switch (glCompareFunction) {
            case GL11.GL_NEVER -> VK_COMPARE_OP_NEVER;
            case GL11.GL_LESS -> VK_COMPARE_OP_LESS;
            case GL11.GL_EQUAL -> VK_COMPARE_OP_EQUAL;
            case GL11.GL_LEQUAL -> VK_COMPARE_OP_LESS_OR_EQUAL;
            case GL11.GL_GREATER -> VK_COMPARE_OP_GREATER;
            case GL11.GL_NOTEQUAL -> VK_COMPARE_OP_NOT_EQUAL;
            case GL11.GL_GEQUAL -> VK_COMPARE_OP_GREATER_OR_EQUAL;
            case GL11.GL_ALWAYS -> VK_COMPARE_OP_ALWAYS;
            default -> throw new IllegalArgumentException("Unsupported GL compare function: " + glCompareFunction);
        };
    }

    public static int stencilOp(int glStencilOperation) {
        return switch (glStencilOperation) {
            case GL11.GL_KEEP -> VK_STENCIL_OP_KEEP;
            case GL11.GL_ZERO -> VK_STENCIL_OP_ZERO;
            case GL11.GL_REPLACE -> VK_STENCIL_OP_REPLACE;
            case GL11.GL_INCR -> VK_STENCIL_OP_INCREMENT_AND_CLAMP;
            case GL14.GL_INCR_WRAP -> VK_STENCIL_OP_INCREMENT_AND_WRAP;
            case GL11.GL_DECR -> VK_STENCIL_OP_DECREMENT_AND_CLAMP;
            case GL14.GL_DECR_WRAP -> VK_STENCIL_OP_DECREMENT_AND_WRAP;
            case GL11.GL_INVERT -> VK_STENCIL_OP_INVERT;
            default -> throw new IllegalArgumentException("Unsupported GL stencil operation: " + glStencilOperation);
        };
    }
}
