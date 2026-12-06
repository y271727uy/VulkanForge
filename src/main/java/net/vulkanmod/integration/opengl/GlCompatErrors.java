package net.vulkanmod.integration.opengl;

import org.lwjgl.opengl.GL11;

/** First-error ledger for the supported Vulkan-backed OpenGL compatibility surface. */
public final class GlCompatErrors {
    public static final int GL_NO_ERROR = GL11.GL_NO_ERROR;
    public static final int GL_INVALID_ENUM = GL11.GL_INVALID_ENUM;
    public static final int GL_INVALID_VALUE = GL11.GL_INVALID_VALUE;
    public static final int GL_INVALID_OPERATION = GL11.GL_INVALID_OPERATION;

    private int pendingError = GL_NO_ERROR;

    public void record(int error) {
        if (pendingError == GL_NO_ERROR) {
            pendingError = error;
        }
    }

    public int getAndClear() {
        int error = pendingError;
        pendingError = GL_NO_ERROR;
        return error;
    }

    public int peek() {
        return pendingError;
    }

    public void clear() {
        pendingError = GL_NO_ERROR;
    }
}
