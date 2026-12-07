package dev.vulkanforge.fixture;

import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL30C;

/** Development-only third-party-shaped call site. Never put this class in the production artifact. */
public final class GlRedirectFboCalls {
    private GlRedirectFboCalls() { }

    public static int[] run(int framebuffer, int restoreRead) {
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            int gl30 = GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
            GL30C.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            int gl30c = GL30C.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER);
            return new int[]{gl30, gl30c};
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, restoreRead);
        }
    }
}
