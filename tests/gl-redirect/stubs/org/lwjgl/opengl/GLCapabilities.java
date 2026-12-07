package org.lwjgl.opengl;
/** Native-driver answers deliberately all true: a redirected read must never observe them. */
public final class GLCapabilities {
    public final boolean OpenGL43 = true;
    public final boolean GL_KHR_debug = true;
    public final long glPushDebugGroup = 1234L;
}
