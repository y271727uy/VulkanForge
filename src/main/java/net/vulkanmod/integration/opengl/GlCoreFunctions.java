package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlRenderbuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLDebugMessageCallbackI;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * LWJGL-shaped adapters over the shared GL semantics ({@link GlCompatFunctions} and the {@code VkGl*} objects).
 * Every method keeps the exact name and descriptor of the LWJGL static it replaces, so the call-site dispatch can
 * forward redirected calls one-to-one, whichever {@code GLxx}/{@code GLxxC} class the mod called through.
 * No semantics live here: buffer arguments are unpacked the way LWJGL itself would, then delegated.
 */
public final class GlCoreFunctions {
    private static final int GL_DONT_CARE = 0x1100;
    private static final int GL_FASTEST = 0x1101;
    private static final int GL_NICEST = 0x1102;
    private static final int GL_INFO_LOG_LENGTH = 0x8B84;
    private static final int MAX_TEXTURE_UNITS = 32; // GlCompatState's texture unit count
    private static int vertexArrays;

    private GlCoreFunctions() {
    }

    // --- raster / framebuffer state --------------------------------------------------------------------------
    public static void glViewport(int x, int y, int width, int height) { GlCompatFunctions.viewport(x, y, width, height); }
    public static void glLineWidth(float width) { VRenderSystem.setLineWidth(width); }
    public static boolean glIsEnabled(int cap) { return GlCompatFunctions.isEnabled(cap); }
    public static void glClear(int mask) { GlCompatFunctions.clear(mask); }
    public static int glGetError() { return GlCompatFunctions.getError(); }
    public static void glClearColor(float red, float green, float blue, float alpha) { GlCompatFunctions.clearColor(red, green, blue, alpha); }
    public static void glClearDepth(double depth) { GlCompatFunctions.clearDepth(depth); }
    public static void glClearStencil(int stencil) { GlCompatFunctions.clearStencil(stencil); }
    public static void glDepthMask(boolean flag) { GlCompatFunctions.depthMask(flag); }
    public static void glDepthFunc(int function) { GlCompatFunctions.depthFunc(function); }
    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) { GlCompatFunctions.colorMask(red, green, blue, alpha); }
    public static void glCullFace(int face) { GlCompatFunctions.cullFace(face); }
    public static void glFrontFace(int face) { GlCompatFunctions.frontFace(face); }
    public static void glPolygonOffset(float factor, float units) { GlCompatFunctions.polygonOffset(factor, units); }
    public static void glBlendFunc(int source, int destination) { GlCompatFunctions.blendFunc(source, destination); }
    public static void glBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) { GlCompatFunctions.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha); }
    public static void glBlendEquation(int mode) { GlCompatFunctions.blendEquation(mode); }
    public static void glBlendEquationSeparate(int rgb, int alpha) { GlCompatFunctions.blendEquationSeparate(rgb, alpha); }
    public static void glStencilFunc(int function, int reference, int mask) { GlCompatFunctions.stencilFunc(function, reference, mask); }
    public static void glStencilMask(int mask) { GlCompatFunctions.stencilMask(mask); }
    public static void glStencilOp(int fail, int depthFail, int pass) { GlCompatFunctions.stencilOp(fail, depthFail, pass); }

    public static int glGetInteger(int pname) { return GlCompatQueries.scalar(pname); }

    /** Hints are advisory in GL: an implementation may ignore any valid hint. Only the mode is validated. */
    public static void glHint(int target, int mode) {
        if (mode != GL_DONT_CARE && mode != GL_FASTEST && mode != GL_NICEST) error(GlCompatErrors.GL_INVALID_ENUM);
    }

    // --- textures ----------------------------------------------------------------------------------------------
    public static void glActiveTexture(int texture) { GlCompatFunctions.activeTexture(texture); }
    public static void glBindTexture(int target, int texture) { GlCompatFunctions.bindTexture(target, texture); }
    public static int glGenTextures() { return VkGlTexture.genTextureId(); }
    public static void glDeleteTextures(int texture) { if (texture != 0) VkGlTexture.glDeleteTextures(texture); }
    public static void glDeleteTextures(IntBuffer textures) { GlCompatFunctions.deleteTextures(textures.remaining(), MemoryUtil.memAddress(textures)); }
    public static void glPixelStorei(int pname, int param) { GlCompatFunctions.pixelStore(pname, param); }
    public static void glTexParameteri(int target, int pname, int param) { GlCompatFunctions.texParameter(target, pname, param); }
    public static void glTexParameterf(int target, int pname, float param) { GlCompatFunctions.texParameterf(target, pname, param); }
    public static void glGenerateMipmap(int target) { GlCompatFunctions.generateMipmap(target); }

    public static int glGetTexParameteri(int target, int pname) {
        if (!boundTexture2D(target)) return 0;
        return VkGlTexture.getTexParameteri(target, pname);
    }

    public static int glGetTexLevelParameteri(int target, int level, int pname) {
        if (!boundTexture2D(target)) return 0;
        if (level < 0) {
            error(GlCompatErrors.GL_INVALID_VALUE);
            return 0;
        }
        return VkGlTexture.getTexLevelParameter(target, level, pname);
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, ByteBuffer pixels) {
        GlCompatFunctions.texImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, long pixels) {
        GlCompatFunctions.texImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, long pixels) {
        GlCompatFunctions.texSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, ByteBuffer pixels) {
        GlCompatFunctions.texSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, IntBuffer pixels) {
        GlCompatFunctions.texSubImage2D(target, level, xOffset, yOffset, width, height, format, type,
                pixels == null ? null : MemoryUtil.memByteBuffer(pixels));
    }

    public static void glGetTexImage(int target, int level, int format, int type, long pixels) {
        if (!boundTexture2D(target)) return;
        // The download runs in its own submission; draws into this texture recorded earlier in the frame must be
        // complete first, or the read observes stale contents.
        GlFrameSync.submitAndWait(() -> { VkGlTexture.getTexImage(target, level, format, type, pixels); return null; });
    }

    public static void glGetTexImage(int target, int level, int format, int type, ByteBuffer pixels) {
        glGetTexImage(target, level, format, type, MemoryUtil.memAddress(pixels));
    }

    public static void glGetTexImage(int target, int level, int format, int type, IntBuffer pixels) {
        glGetTexImage(target, level, format, type, MemoryUtil.memAddress(pixels));
    }

    public static void glCopyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y, int width, int height) {
        if (!boundTexture2D(target)) return;
        // Same ordering requirement: the copy is its own submission and must see the frame's earlier draws.
        GlFrameSync.submitAndWait(() -> { VkGlTexture.copyTexSubImage2D(target, level, xOffset, yOffset, x, y, width, height); return null; });
    }

    // --- buffers -----------------------------------------------------------------------------------------------
    public static int glGenBuffers() { return GlCompatFunctions.genBuffer(); }
    public static void glBindBuffer(int target, int buffer) { GlCompatFunctions.bindBuffer(target, buffer); }
    public static void glBufferData(int target, long size, int usage) { GlCompatFunctions.bufferData(target, size, 0L, usage); }
    public static void glDeleteBuffers(int buffer) { if (buffer != 0) VkGlBuffer.glDeleteBuffers(buffer); }
    public static void glDeleteBuffers(IntBuffer buffers) { GlCompatFunctions.deleteBuffers(buffers.remaining(), MemoryUtil.memAddress(buffers)); }
    public static boolean glUnmapBuffer(int target) { return VkGlBuffer.glUnmapBuffer(target); }

    public static void glBufferData(int target, ByteBuffer data, int usage) {
        GlCompatFunctions.bufferData(target, data.remaining(), MemoryUtil.memAddress(data), usage);
    }

    public static void glBufferData(int target, FloatBuffer data, int usage) {
        GlCompatFunctions.bufferData(target, (long) data.remaining() * Float.BYTES, MemoryUtil.memAddress(data), usage);
    }

    public static void glBufferData(int target, IntBuffer data, int usage) {
        GlCompatFunctions.bufferData(target, (long) data.remaining() * Integer.BYTES, MemoryUtil.memAddress(data), usage);
    }

    public static void glBufferData(int target, float[] data, int usage) { GlCompatFunctions.bufferData(target, data, usage); }
    public static void glBufferData(int target, int[] data, int usage) { GlCompatFunctions.bufferData(target, data, usage); }
    public static void nglBufferData(int target, long size, long data, int usage) { GlCompatFunctions.bufferData(target, size, data, usage); }

    public static void glBufferSubData(int target, long offset, ByteBuffer data) {
        GlCompatFunctions.bufferSubData(target, offset, data.remaining(), MemoryUtil.memAddress(data));
    }

    public static void glBufferSubData(int target, long offset, FloatBuffer data) {
        GlCompatFunctions.bufferSubData(target, offset, (long) data.remaining() * Float.BYTES, MemoryUtil.memAddress(data));
    }

    public static void glBufferSubData(int target, long offset, IntBuffer data) {
        GlCompatFunctions.bufferSubData(target, offset, (long) data.remaining() * Integer.BYTES, MemoryUtil.memAddress(data));
    }

    public static void glBufferSubData(int target, long offset, float[] data) { GlCompatFunctions.bufferSubData(target, offset, data); }
    public static void glBufferSubData(int target, long offset, int[] data) { GlCompatFunctions.bufferSubData(target, offset, data); }
    public static void nglBufferSubData(int target, long offset, long size, long data) { GlCompatFunctions.bufferSubData(target, offset, size, data); }

    public static void glGetBufferSubData(int target, long offset, ByteBuffer data) { GlCompatFunctions.getBufferSubData(target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, FloatBuffer data) { GlCompatFunctions.getBufferSubData(target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, IntBuffer data) { GlCompatFunctions.getBufferSubData(target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, float[] data) { GlCompatFunctions.getBufferSubData(target, offset, data); }
    public static void glGetBufferSubData(int target, long offset, int[] data) { GlCompatFunctions.getBufferSubData(target, offset, data); }
    public static void nglGetBufferSubData(int target, long offset, long size, long data) { GlCompatFunctions.getBufferSubData(target, offset, size, data); }

    public static void glBindBufferBase(int target, int index, int buffer) { GlCompatFunctions.bindBufferBase(target, index, buffer); }
    public static void glBindBufferRange(int target, int index, int buffer, long offset, long size) { GlCompatFunctions.bindBufferRange(target, index, buffer, offset, size); }
    public static int glCreateBuffers() { return GlCompatFunctions.genBuffer(); }
    public static int glGetUniformBlockIndex(int program, CharSequence name) { return GlCompatFunctions.getUniformBlockIndex(program, name); }
    public static void glUniformBlockBinding(int program, int blockIndex, int binding) { GlCompatFunctions.uniformBlockBinding(program, blockIndex, binding); }
    public static void glShaderStorageBlockBinding(int program, int blockIndex, int binding) { GlCompatFunctions.shaderStorageBlockBinding(program, blockIndex, binding); }

    public static ByteBuffer glMapBuffer(int target, int access) { return VkGlBuffer.glMapBuffer(target, access); }

    public static ByteBuffer glMapBuffer(int target, int access, long length, ByteBuffer oldBuffer) {
        return VkGlBuffer.glMapBuffer(target, access, length, oldBuffer);
    }

    // --- framebuffers / renderbuffers / vertex arrays ----------------------------------------------------------
    public static int glGenFramebuffers() { return VkGlFramebuffer.genFramebufferId(); }
    public static void glDeleteFramebuffers(int framebuffer) { if (framebuffer != 0) VkGlFramebuffer.deleteFramebuffer(framebuffer); }
    public static void glFramebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) { GlCompatFunctions.framebufferTexture2D(target, attachment, texTarget, texture, level); }
    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbufferTarget, int renderbuffer) { GlCompatFunctions.framebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer); }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        VkGlFramebuffer.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
    }

    public static int glGenRenderbuffers() { return VkGlRenderbuffer.genId(); }
    public static void glBindRenderbuffer(int target, int renderbuffer) { GlCompatFunctions.bindRenderbuffer(target, renderbuffer); }
    public static void glRenderbufferStorage(int target, int internalFormat, int width, int height) { GlCompatFunctions.renderbufferStorage(target, internalFormat, width, height); }
    public static void glDeleteRenderbuffers(int renderbuffer) { if (renderbuffer != 0) VkGlRenderbuffer.deleteRenderbuffer(renderbuffer); }

    /** Vertex array objects are binding names only here; attribute state is not yet part of the compat layer. */
    public static int glGenVertexArrays() { return ++vertexArrays; }
    public static void glBindVertexArray(int array) { VRenderSystem.getCompatState().bindVertexArray(array); }

    public static void glDeleteVertexArrays(int array) {
        if (array != 0 && VRenderSystem.getCompatState().vertexArray() == array) VRenderSystem.getCompatState().bindVertexArray(0);
    }

    // --- synchronisation, identification, programs, stencil, samplers ----------------------------------------------
    /** Recorded work is submitted at frame end at the latest, which is all glFlush promises. */
    public static void glFlush() { }

    /** Really submits and waits for every recorded command (frame recording resumes with restored state). */
    public static void glFinish() { GlFrameSync.finish(); }

    public static String glGetString(int name) {
        String value = GlCompatStrings.get(name);
        if (value == null) error(GlCompatErrors.GL_INVALID_ENUM);
        return value;
    }

    /** LWJGL's single-argument forms query GL_INFO_LOG_LENGTH first, exactly as LWJGL itself does. */
    public static String glGetShaderInfoLog(int shader) {
        return GlProgramRuntime.glGetShaderInfoLog(shader, GlProgramRuntime.glGetShaderi(shader, GL_INFO_LOG_LENGTH));
    }

    public static String glGetProgramInfoLog(int program) {
        return GlProgramRuntime.glGetProgramInfoLog(program, GlProgramRuntime.glGetProgrami(program, GL_INFO_LOG_LENGTH));
    }

    public static void glStencilFuncSeparate(int face, int function, int reference, int mask) { VRenderSystem.stencilFuncSeparate(face, function, reference, mask); }
    public static void glStencilMaskSeparate(int face, int mask) { VRenderSystem.stencilMaskSeparate(face, mask); }
    public static void glStencilOpSeparate(int face, int fail, int depthFail, int pass) { VRenderSystem.stencilOpSeparate(face, fail, depthFail, pass); }

    /**
     * Sampler objects are not implemented (glGenSamplers is unmapped), so no non-zero name can exist: binding one is
     * GL_INVALID_OPERATION. Binding 0 selects the texture's own parameters, which is the only state the layer has.
     */
    public static void glBindSampler(int unit, int sampler) {
        if (unit < 0 || unit >= MAX_TEXTURE_UNITS) error(GlCompatErrors.GL_INVALID_VALUE);
        else if (sampler != 0) error(GlCompatErrors.GL_INVALID_OPERATION);
    }

    // --- commands removed from the core profile -----------------------------------------------------------------
    // Minecraft 1.17+ runs a 3.2 core, forward-compatible context, where the fixed-function matrix stack does not
    // exist: such calls generate GL_INVALID_OPERATION and change nothing (GL 3.0 spec, appendix E). The layer behaves
    // like that context instead of inventing a matrix stack that nothing in a core pipeline would consume.
    public static void glMatrixMode(int mode) { removed(); }
    public static void glPushMatrix() { removed(); }
    public static void glPopMatrix() { removed(); }
    public static void glLoadIdentity() { removed(); }
    public static void glOrtho(double left, double right, double bottom, double top, double zNear, double zFar) { removed(); }
    public static void glTranslatef(float x, float y, float z) { removed(); }
    public static void glTranslated(double x, double y, double z) { removed(); }
    public static void glScalef(float x, float y, float z) { removed(); }
    public static void glScaled(double x, double y, double z) { removed(); }
    public static void glRotatef(float angle, float x, float y, float z) { removed(); }
    public static void glRotated(double angle, double x, double y, double z) { removed(); }
    public static void glMultMatrixf(FloatBuffer matrix) { removed(); }
    public static void glLoadMatrixf(FloatBuffer matrix) { removed(); }

    private static void removed() { error(GlCompatErrors.GL_INVALID_OPERATION); }

    // --- unadvertised entry points --------------------------------------------------------------------------------
    // KHR_debug / GL 4.3 are not advertised (GlCompatCapabilities), so calling these is a client error. They have no
    // rendering effect, so the call is rejected with GL_INVALID_OPERATION instead of reaching a missing native entry.
    public static void glPushDebugGroup(int source, int id, CharSequence message) { error(GlCompatErrors.GL_INVALID_OPERATION); }
    public static void glPushDebugGroup(int source, int id, ByteBuffer message) { error(GlCompatErrors.GL_INVALID_OPERATION); }
    public static void glPopDebugGroup() { error(GlCompatErrors.GL_INVALID_OPERATION); }
    public static void glDebugMessageCallback(GLDebugMessageCallbackI callback, long userParam) { error(GlCompatErrors.GL_INVALID_OPERATION); }

    private static boolean boundTexture2D(int target) {
        if (target != GL11.GL_TEXTURE_2D) {
            error(GlCompatErrors.GL_INVALID_ENUM);
            return false;
        }
        if (VkGlTexture.getBoundTexture() == null) {
            error(GlCompatErrors.GL_INVALID_OPERATION);
            return false;
        }
        return true;
    }

    private static void error(int code) {
        VRenderSystem.getCompatState().errors().record(code);
    }
}
