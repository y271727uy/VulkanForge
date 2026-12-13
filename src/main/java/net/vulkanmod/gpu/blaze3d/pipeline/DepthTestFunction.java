package net.vulkanmod.gpu.blaze3d.pipeline;

import org.lwjgl.opengl.GL11;

public enum DepthTestFunction {
    NO_DEPTH_TEST(GL11.GL_ALWAYS),
    EQUAL_DEPTH_TEST(GL11.GL_EQUAL),
    LEQUAL_DEPTH_TEST(GL11.GL_LEQUAL),
    LESS_DEPTH_TEST(GL11.GL_LESS),
    GREATER_DEPTH_TEST(GL11.GL_GREATER);

    private final int glFunction;

    DepthTestFunction(int glFunction) {
        this.glFunction = glFunction;
    }

    /** The GL comparison constant; the Vulkan backend's state tracker takes the same values. */
    public int glFunction() {
        return this.glFunction;
    }
}
