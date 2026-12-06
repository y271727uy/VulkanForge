package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;

import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_COLOR_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_DEPTH_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_STENCIL_BIT;

/** Pure translation of the covered glClear bitfield to Vulkan clear aspect groups. */
public final class GlClearMask {
    private GlClearMask() {
    }

    public static int[] vulkanAspectMasks(int mask, boolean combinedDepthStencil) {
        int supported = GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT;
        if (mask == 0 || (mask & ~supported) != 0) {
            throw new IllegalArgumentException("Unsupported GL clear mask: " + mask);
        }

        boolean color = (mask & GL11.GL_COLOR_BUFFER_BIT) != 0;
        boolean depth = (mask & GL11.GL_DEPTH_BUFFER_BIT) != 0;
        boolean stencil = (mask & GL11.GL_STENCIL_BUFFER_BIT) != 0;
        int count = (color ? 1 : 0)
                + (depth && stencil && combinedDepthStencil ? 1 : 0)
                + (depth && !(stencil && combinedDepthStencil) ? 1 : 0)
                + (stencil && !(depth && combinedDepthStencil) ? 1 : 0);
        int[] aspects = new int[count];
        int index = 0;
        if (color) {
            aspects[index++] = VK_IMAGE_ASPECT_COLOR_BIT;
        }
        if (depth && stencil && combinedDepthStencil) {
            aspects[index++] = VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT;
        }
        else {
            if (depth) aspects[index++] = VK_IMAGE_ASPECT_DEPTH_BIT;
            if (stencil) aspects[index++] = VK_IMAGE_ASPECT_STENCIL_BIT;
        }
        return aspects;
    }
}
