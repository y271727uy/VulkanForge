package net.vulkanmod.integration.opengl;
/** Generated: records into GlProgramRuntime so the existing service assertions cover these adapters too. */
public final class GlCoreFunctions {
    public static final java.nio.ByteBuffer MAPPED = java.nio.ByteBuffer.allocate(8);
    private static void call(String function, Object... args) {
        GlProgramRuntime.lastFunction = function; GlProgramRuntime.lastArgs = args;
        if (GlProgramRuntime.failure != null) throw GlProgramRuntime.failure;
        if (GlProgramRuntime.linkageFailure != null) throw GlProgramRuntime.linkageFailure;
    }
    public static void glViewport(int x, int y, int width, int height) { call("glViewport", x, y, width, height); }
    public static void glLineWidth(float width) { call("glLineWidth", width); }
    public static boolean glIsEnabled(int cap) { call("glIsEnabled", cap); return GlProgramRuntime.intResult != 0; }
    public static void glClear(int mask) { call("glClear", mask); }
    public static int glGetError() { call("glGetError"); return GlProgramRuntime.intResult; }
    public static void glClearColor(float red, float green, float blue, float alpha) { call("glClearColor", red, green, blue, alpha); }
    public static void glClearDepth(double depth) { call("glClearDepth", depth); }
    public static void glClearStencil(int stencil) { call("glClearStencil", stencil); }
    public static void glDepthMask(boolean flag) { call("glDepthMask", flag); }
    public static void glDepthFunc(int function) { call("glDepthFunc", function); }
    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) { call("glColorMask", red, green, blue, alpha); }
    public static void glCullFace(int face) { call("glCullFace", face); }
    public static void glFrontFace(int face) { call("glFrontFace", face); }
    public static void glPolygonOffset(float factor, float units) { call("glPolygonOffset", factor, units); }
    public static void glBlendFunc(int source, int destination) { call("glBlendFunc", source, destination); }
    public static void glBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) { call("glBlendFuncSeparate", srcRgb, dstRgb, srcAlpha, dstAlpha); }
    public static void glBlendEquation(int mode) { call("glBlendEquation", mode); }
    public static void glBlendEquationSeparate(int rgb, int alpha) { call("glBlendEquationSeparate", rgb, alpha); }
    public static void glStencilFunc(int function, int reference, int mask) { call("glStencilFunc", function, reference, mask); }
    public static void glStencilMask(int mask) { call("glStencilMask", mask); }
    public static void glStencilOp(int fail, int depthFail, int pass) { call("glStencilOp", fail, depthFail, pass); }
    public static int glGetInteger(int pname) { call("glGetInteger", pname); return GlProgramRuntime.intResult; }
    public static void glHint(int target, int mode) { call("glHint", target, mode); }
    public static void glActiveTexture(int texture) { call("glActiveTexture", texture); }
    public static void glBindTexture(int target, int texture) { call("glBindTexture", target, texture); }
    public static int glGenTextures() { call("glGenTextures"); return GlProgramRuntime.intResult; }
    public static void glDeleteTextures(int texture) { call("glDeleteTextures", texture); }
    public static void glDeleteTextures(java.nio.IntBuffer textures) { call("glDeleteTextures", textures); }
    public static void glPixelStorei(int pname, int param) { call("glPixelStorei", pname, param); }
    public static void glTexParameteri(int target, int pname, int param) { call("glTexParameteri", target, pname, param); }
    public static void glTexParameterf(int target, int pname, float param) { call("glTexParameterf", target, pname, param); }
    public static void glGenerateMipmap(int target) { call("glGenerateMipmap", target); }
    public static int glGetTexParameteri(int target, int pname) { call("glGetTexParameteri", target, pname); return GlProgramRuntime.intResult; }
    public static int glGetTexLevelParameteri(int target, int level, int pname) { call("glGetTexLevelParameteri", target, level, pname); return GlProgramRuntime.intResult; }
    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.ByteBuffer pixels) { call("glTexImage2D", target, level, internalFormat, width, height, border, format, type, pixels); }
    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, long pixels) { call("glTexImage2D", target, level, internalFormat, width, height, border, format, type, pixels); }
    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, long pixels) { call("glTexSubImage2D", target, level, xOffset, yOffset, width, height, format, type, pixels); }
    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.ByteBuffer pixels) { call("glTexSubImage2D", target, level, xOffset, yOffset, width, height, format, type, pixels); }
    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.IntBuffer pixels) { call("glTexSubImage2D", target, level, xOffset, yOffset, width, height, format, type, pixels); }
    public static void glGetTexImage(int target, int level, int format, int type, long pixels) { call("glGetTexImage", target, level, format, type, pixels); }
    public static void glGetTexImage(int target, int level, int format, int type, java.nio.ByteBuffer pixels) { call("glGetTexImage", target, level, format, type, pixels); }
    public static void glGetTexImage(int target, int level, int format, int type, java.nio.IntBuffer pixels) { call("glGetTexImage", target, level, format, type, pixels); }
    public static void glCopyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y, int width, int height) { call("glCopyTexSubImage2D", target, level, xOffset, yOffset, x, y, width, height); }
    public static int glGenBuffers() { call("glGenBuffers"); return GlProgramRuntime.intResult; }
    public static void glBindBuffer(int target, int buffer) { call("glBindBuffer", target, buffer); }
    public static void glBufferData(int target, long size, int usage) { call("glBufferData", target, size, usage); }
    public static void glDeleteBuffers(int buffer) { call("glDeleteBuffers", buffer); }
    public static void glDeleteBuffers(java.nio.IntBuffer buffers) { call("glDeleteBuffers", buffers); }
    public static boolean glUnmapBuffer(int target) { call("glUnmapBuffer", target); return GlProgramRuntime.intResult != 0; }
    public static void glBufferData(int target, java.nio.ByteBuffer data, int usage) { call("glBufferData", target, data, usage); }
    public static void glBufferData(int target, java.nio.FloatBuffer data, int usage) { call("glBufferData", target, data, usage); }
    public static void glBufferData(int target, java.nio.IntBuffer data, int usage) { call("glBufferData", target, data, usage); }
    public static void glBufferData(int target, float[] data, int usage) { call("glBufferData", target, data, usage); }
    public static void glBufferData(int target, int[] data, int usage) { call("glBufferData", target, data, usage); }
    public static void nglBufferData(int target, long size, long data, int usage) { call("nglBufferData", target, size, data, usage); }
    public static void glBufferSubData(int target, long offset, java.nio.ByteBuffer data) { call("glBufferSubData", target, offset, data); }
    public static void glBufferSubData(int target, long offset, java.nio.FloatBuffer data) { call("glBufferSubData", target, offset, data); }
    public static void glBufferSubData(int target, long offset, java.nio.IntBuffer data) { call("glBufferSubData", target, offset, data); }
    public static void glBufferSubData(int target, long offset, float[] data) { call("glBufferSubData", target, offset, data); }
    public static void glBufferSubData(int target, long offset, int[] data) { call("glBufferSubData", target, offset, data); }
    public static void nglBufferSubData(int target, long offset, long size, long data) { call("nglBufferSubData", target, offset, size, data); }
    public static void glGetBufferSubData(int target, long offset, java.nio.ByteBuffer data) { call("glGetBufferSubData", target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, java.nio.FloatBuffer data) { call("glGetBufferSubData", target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, java.nio.IntBuffer data) { call("glGetBufferSubData", target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, float[] data) { call("glGetBufferSubData", target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, int[] data) { call("glGetBufferSubData", target, offset, data); }
    public static void nglGetBufferSubData(int target, long offset, long size, long data) { call("nglGetBufferSubData", target, offset, size, data); }
    public static void glBindBufferBase(int target, int index, int buffer) { call("glBindBufferBase", target, index, buffer); }
    public static void glBindBufferRange(int target, int index, int buffer, long offset, long size) { call("glBindBufferRange", target, index, buffer, offset, size); }
    public static int glCreateBuffers() { call("glCreateBuffers"); return GlProgramRuntime.intResult; }
    public static int glGetUniformBlockIndex(int program, CharSequence name) { call("glGetUniformBlockIndex", program, name); return GlProgramRuntime.intResult; }
    public static void glUniformBlockBinding(int program, int blockIndex, int binding) { call("glUniformBlockBinding", program, blockIndex, binding); }
    public static void glShaderStorageBlockBinding(int program, int blockIndex, int binding) { call("glShaderStorageBlockBinding", program, blockIndex, binding); }
    public static java.nio.ByteBuffer glMapBuffer(int target, int access) { call("glMapBuffer", target, access); return MAPPED; }
    public static java.nio.ByteBuffer glMapBuffer(int target, int access, long length, java.nio.ByteBuffer oldBuffer) { call("glMapBuffer", target, access, length, oldBuffer); return MAPPED; }
    public static int glGenFramebuffers() { call("glGenFramebuffers"); return GlProgramRuntime.intResult; }
    public static void glDeleteFramebuffers(int framebuffer) { call("glDeleteFramebuffers", framebuffer); }
    public static void glFramebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) { call("glFramebufferTexture2D", target, attachment, texTarget, texture, level); }
    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbufferTarget, int renderbuffer) { call("glFramebufferRenderbuffer", target, attachment, renderbufferTarget, renderbuffer); }
    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) { call("glBlitFramebuffer", srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter); }
    public static int glGenRenderbuffers() { call("glGenRenderbuffers"); return GlProgramRuntime.intResult; }
    public static void glBindRenderbuffer(int target, int renderbuffer) { call("glBindRenderbuffer", target, renderbuffer); }
    public static void glRenderbufferStorage(int target, int internalFormat, int width, int height) { call("glRenderbufferStorage", target, internalFormat, width, height); }
    public static void glDeleteRenderbuffers(int renderbuffer) { call("glDeleteRenderbuffers", renderbuffer); }
    public static int glGenVertexArrays() { call("glGenVertexArrays"); return GlProgramRuntime.intResult; }
    public static void glBindVertexArray(int array) { call("glBindVertexArray", array); }
    public static void glDeleteVertexArrays(int array) { call("glDeleteVertexArrays", array); }
    public static void glFlush() { call("glFlush"); }
    public static void glFinish() { call("glFinish"); }
    public static String glGetString(int name) { call("glGetString", name); return GlProgramRuntime.stringResult; }
    public static String glGetShaderInfoLog(int shader) { call("glGetShaderInfoLog", shader); return GlProgramRuntime.stringResult; }
    public static String glGetProgramInfoLog(int program) { call("glGetProgramInfoLog", program); return GlProgramRuntime.stringResult; }
    public static void glStencilFuncSeparate(int face, int function, int reference, int mask) { call("glStencilFuncSeparate", face, function, reference, mask); }
    public static void glStencilMaskSeparate(int face, int mask) { call("glStencilMaskSeparate", face, mask); }
    public static void glStencilOpSeparate(int face, int fail, int depthFail, int pass) { call("glStencilOpSeparate", face, fail, depthFail, pass); }
    public static void glBindSampler(int unit, int sampler) { call("glBindSampler", unit, sampler); }
    public static void glMatrixMode(int mode) { call("glMatrixMode", mode); }
    public static void glPushMatrix() { call("glPushMatrix"); }
    public static void glPopMatrix() { call("glPopMatrix"); }
    public static void glLoadIdentity() { call("glLoadIdentity"); }
    public static void glOrtho(double left, double right, double bottom, double top, double zNear, double zFar) { call("glOrtho", left, right, bottom, top, zNear, zFar); }
    public static void glTranslatef(float x, float y, float z) { call("glTranslatef", x, y, z); }
    public static void glTranslated(double x, double y, double z) { call("glTranslated", x, y, z); }
    public static void glScalef(float x, float y, float z) { call("glScalef", x, y, z); }
    public static void glScaled(double x, double y, double z) { call("glScaled", x, y, z); }
    public static void glRotatef(float angle, float x, float y, float z) { call("glRotatef", angle, x, y, z); }
    public static void glRotated(double angle, double x, double y, double z) { call("glRotated", angle, x, y, z); }
    public static void glMultMatrixf(java.nio.FloatBuffer matrix) { call("glMultMatrixf", matrix); }
    public static void glLoadMatrixf(java.nio.FloatBuffer matrix) { call("glLoadMatrixf", matrix); }
    public static void glPushDebugGroup(int source, int id, CharSequence message) { call("glPushDebugGroup", source, id, message); }
    public static void glPushDebugGroup(int source, int id, java.nio.ByteBuffer message) { call("glPushDebugGroup", source, id, message); }
    public static void glPopDebugGroup() { call("glPopDebugGroup"); }
    public static void glDebugMessageCallback(org.lwjgl.opengl.GLDebugMessageCallbackI callback, long userParam) { call("glDebugMessageCallback", callback, userParam); }
}
