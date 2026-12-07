package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Java entry points used by the Forge GL call-site coremod. */
public final class GlCallsiteDispatch {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirect");
    // Only audited fixed functions are admitted. Call counts never grow a per-call diagnostic map.
    private static final Counters BIND = new Counters();
    private static final Counters STATUS = new Counters();
    private static final Counters SCISSOR = new Counters();

    private static final java.util.Map<String, Counters> SERVICE_COUNTERS = java.util.Map.ofEntries(
            java.util.Map.entry("glEnable", new Counters()),
            java.util.Map.entry("glDisable", new Counters()),
            java.util.Map.entry("glLogicOp", new Counters()),
            java.util.Map.entry("glCreateShader", new Counters()),
            java.util.Map.entry("nglShaderSource", new Counters()),
            java.util.Map.entry("glCompileShader", new Counters()),
            java.util.Map.entry("glGetShaderi", new Counters()),
            java.util.Map.entry("glGetShaderInfoLog", new Counters()),
            java.util.Map.entry("glDeleteShader", new Counters()),
            java.util.Map.entry("glAttachShader", new Counters()),
            java.util.Map.entry("glCreateProgram", new Counters()),
            java.util.Map.entry("glLinkProgram", new Counters()),
            java.util.Map.entry("glGetProgrami", new Counters()),
            java.util.Map.entry("glGetProgramInfoLog", new Counters()),
            java.util.Map.entry("glUseProgram", new Counters()),
            java.util.Map.entry("glDeleteProgram", new Counters()),
            java.util.Map.entry("glGetUniformLocation", new Counters()),
            java.util.Map.entry("glUniform1f", new Counters()),
            java.util.Map.entry("glUniform2f", new Counters()),
            java.util.Map.entry("glUniform3f", new Counters()),
            java.util.Map.entry("glUniform4f", new Counters()),
            java.util.Map.entry("glUniform1i", new Counters()),
            java.util.Map.entry("glUniform2i", new Counters()),
            java.util.Map.entry("glUniform3i", new Counters()),
            java.util.Map.entry("glUniform4i", new Counters()),
            java.util.Map.entry("glUniformMatrix2fv", new Counters()),
            java.util.Map.entry("glUniformMatrix4fv", new Counters()),
            java.util.Map.entry("glReadPixels", new Counters()),
            java.util.Map.entry("getCapabilities", new Counters()),
            java.util.Map.entry("glGetIntegerv", new Counters()),
            // BEGIN generated core counters
            java.util.Map.entry("glActiveTexture", new Counters()),
            java.util.Map.entry("glBindAttribLocation", new Counters()),
            java.util.Map.entry("glBindBuffer", new Counters()),
            java.util.Map.entry("glBindBufferBase", new Counters()),
            java.util.Map.entry("glBindBufferRange", new Counters()),
            java.util.Map.entry("glBindRenderbuffer", new Counters()),
            java.util.Map.entry("glBindSampler", new Counters()),
            java.util.Map.entry("glBindTexture", new Counters()),
            java.util.Map.entry("glBindVertexArray", new Counters()),
            java.util.Map.entry("glBlendEquation", new Counters()),
            java.util.Map.entry("glBlendEquationSeparate", new Counters()),
            java.util.Map.entry("glBlendFunc", new Counters()),
            java.util.Map.entry("glBlendFuncSeparate", new Counters()),
            java.util.Map.entry("glBlitFramebuffer", new Counters()),
            java.util.Map.entry("glBufferData", new Counters()),
            java.util.Map.entry("glBufferSubData", new Counters()),
            java.util.Map.entry("glClear", new Counters()),
            java.util.Map.entry("glClearColor", new Counters()),
            java.util.Map.entry("glClearDepth", new Counters()),
            java.util.Map.entry("glClearStencil", new Counters()),
            java.util.Map.entry("glClientWaitSync", new Counters()),
            java.util.Map.entry("glColorMask", new Counters()),
            java.util.Map.entry("glCopyTexSubImage2D", new Counters()),
            java.util.Map.entry("glCreateBuffers", new Counters()),
            java.util.Map.entry("glCullFace", new Counters()),
            java.util.Map.entry("glDebugMessageCallback", new Counters()),
            java.util.Map.entry("glDeleteBuffers", new Counters()),
            java.util.Map.entry("glDeleteFramebuffers", new Counters()),
            java.util.Map.entry("glDeleteRenderbuffers", new Counters()),
            java.util.Map.entry("glDeleteSync", new Counters()),
            java.util.Map.entry("glDeleteTextures", new Counters()),
            java.util.Map.entry("glDeleteVertexArrays", new Counters()),
            java.util.Map.entry("glDepthFunc", new Counters()),
            java.util.Map.entry("glDepthMask", new Counters()),
            java.util.Map.entry("glDisableVertexAttribArray", new Counters()),
            java.util.Map.entry("glDrawArrays", new Counters()),
            java.util.Map.entry("glDrawArraysInstanced", new Counters()),
            java.util.Map.entry("glDrawElements", new Counters()),
            java.util.Map.entry("glDrawElementsBaseVertex", new Counters()),
            java.util.Map.entry("glDrawElementsInstanced", new Counters()),
            java.util.Map.entry("glDrawElementsInstancedBaseVertex", new Counters()),
            java.util.Map.entry("glEnableVertexAttribArray", new Counters()),
            java.util.Map.entry("glFenceSync", new Counters()),
            java.util.Map.entry("glFinish", new Counters()),
            java.util.Map.entry("glFlush", new Counters()),
            java.util.Map.entry("glFramebufferRenderbuffer", new Counters()),
            java.util.Map.entry("glFramebufferTexture2D", new Counters()),
            java.util.Map.entry("glFrontFace", new Counters()),
            java.util.Map.entry("glGenBuffers", new Counters()),
            java.util.Map.entry("glGenFramebuffers", new Counters()),
            java.util.Map.entry("glGenRenderbuffers", new Counters()),
            java.util.Map.entry("glGenTextures", new Counters()),
            java.util.Map.entry("glGenVertexArrays", new Counters()),
            java.util.Map.entry("glGenerateMipmap", new Counters()),
            java.util.Map.entry("glGetAttribLocation", new Counters()),
            java.util.Map.entry("glGetBufferSubData", new Counters()),
            java.util.Map.entry("glGetError", new Counters()),
            java.util.Map.entry("glGetInteger", new Counters()),
            java.util.Map.entry("glGetString", new Counters()),
            java.util.Map.entry("glGetSynci", new Counters()),
            java.util.Map.entry("glGetSynciv", new Counters()),
            java.util.Map.entry("glGetTexImage", new Counters()),
            java.util.Map.entry("glGetTexLevelParameteri", new Counters()),
            java.util.Map.entry("glGetTexParameteri", new Counters()),
            java.util.Map.entry("glGetUniformBlockIndex", new Counters()),
            java.util.Map.entry("glHint", new Counters()),
            java.util.Map.entry("glIsEnabled", new Counters()),
            java.util.Map.entry("glIsSync", new Counters()),
            java.util.Map.entry("glIsVertexArray", new Counters()),
            java.util.Map.entry("glLineWidth", new Counters()),
            java.util.Map.entry("glLoadIdentity", new Counters()),
            java.util.Map.entry("glLoadMatrixf", new Counters()),
            java.util.Map.entry("glMapBuffer", new Counters()),
            java.util.Map.entry("glMatrixMode", new Counters()),
            java.util.Map.entry("glMultMatrixf", new Counters()),
            java.util.Map.entry("glOrtho", new Counters()),
            java.util.Map.entry("glPixelStorei", new Counters()),
            java.util.Map.entry("glPolygonOffset", new Counters()),
            java.util.Map.entry("glPopDebugGroup", new Counters()),
            java.util.Map.entry("glPopMatrix", new Counters()),
            java.util.Map.entry("glPushDebugGroup", new Counters()),
            java.util.Map.entry("glPushMatrix", new Counters()),
            java.util.Map.entry("glRenderbufferStorage", new Counters()),
            java.util.Map.entry("glRotated", new Counters()),
            java.util.Map.entry("glRotatef", new Counters()),
            java.util.Map.entry("glScaled", new Counters()),
            java.util.Map.entry("glScalef", new Counters()),
            java.util.Map.entry("glShaderStorageBlockBinding", new Counters()),
            java.util.Map.entry("glStencilFunc", new Counters()),
            java.util.Map.entry("glStencilFuncSeparate", new Counters()),
            java.util.Map.entry("glStencilMask", new Counters()),
            java.util.Map.entry("glStencilMaskSeparate", new Counters()),
            java.util.Map.entry("glStencilOp", new Counters()),
            java.util.Map.entry("glStencilOpSeparate", new Counters()),
            java.util.Map.entry("glTexImage2D", new Counters()),
            java.util.Map.entry("glTexParameterf", new Counters()),
            java.util.Map.entry("glTexParameteri", new Counters()),
            java.util.Map.entry("glTexSubImage2D", new Counters()),
            java.util.Map.entry("glTranslated", new Counters()),
            java.util.Map.entry("glTranslatef", new Counters()),
            java.util.Map.entry("glUniformBlockBinding", new Counters()),
            java.util.Map.entry("glUnmapBuffer", new Counters()),
            java.util.Map.entry("glVertexAttribDivisor", new Counters()),
            java.util.Map.entry("glVertexAttribIPointer", new Counters()),
            java.util.Map.entry("glVertexAttribPointer", new Counters()),
            java.util.Map.entry("glViewport", new Counters()),
            java.util.Map.entry("glWaitSync", new Counters()),
            java.util.Map.entry("nglBufferData", new Counters()),
            java.util.Map.entry("nglBufferSubData", new Counters()),
            java.util.Map.entry("nglClientWaitSync", new Counters()),
            java.util.Map.entry("nglDeleteSync", new Counters()),
            java.util.Map.entry("nglDeleteVertexArrays", new Counters()),
            java.util.Map.entry("nglDrawElements", new Counters()),
            java.util.Map.entry("nglDrawElementsBaseVertex", new Counters()),
            java.util.Map.entry("nglDrawElementsInstanced", new Counters()),
            java.util.Map.entry("nglDrawElementsInstancedBaseVertex", new Counters()),
            java.util.Map.entry("nglGenVertexArrays", new Counters()),
            java.util.Map.entry("nglGetBufferSubData", new Counters()),
            java.util.Map.entry("nglGetSynciv", new Counters()),
            java.util.Map.entry("nglIsSync", new Counters()),
            java.util.Map.entry("nglVertexAttribIPointer", new Counters()),
            java.util.Map.entry("nglVertexAttribPointer", new Counters()),
            java.util.Map.entry("nglWaitSync", new Counters())
            // END generated core counters
    );
    private static final Set<String> REPORTED_REASONS = ConcurrentHashMap.newKeySet();

    private GlCallsiteDispatch() {
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        BIND.entered.incrementAndGet();
        if (canDispatch("glBindFramebuffer", BIND)) {
            try {
                GlCompatFunctions.bindFramebuffer(target, framebuffer);
                BIND.delegatedReturned.incrementAndGet();
            } catch (RuntimeException e) {
                recordFault("glBindFramebuffer", BIND, e);
            }
        }
    }

    public static int glCheckFramebufferStatus(int target) {
        STATUS.entered.incrementAndGet();
        if (canDispatch("glCheckFramebufferStatus", STATUS)) {
            try {
                int result = GlCompatFunctions.checkFramebufferStatus(target);
                STATUS.delegatedReturned.incrementAndGet();
                return result;
            } catch (RuntimeException e) {
                recordFault("glCheckFramebufferStatus", STATUS, e);
            }
        }
        return 0;
    }

    public static void glScissor(int x, int y, int width, int height) {
        SCISSOR.entered.incrementAndGet();
        if (canDispatch("glScissor", SCISSOR)) {
            try {
                GlCompatFunctions.scissor(x, y, width, height);
                SCISSOR.delegatedReturned.incrementAndGet();
            } catch (RuntimeException e) {
                recordFault("glScissor", SCISSOR, e);
            }
        }
    }

    public static void glEnable(int cap) {
        runService("glEnable", () -> GlCompatFunctions.enable(cap));
    }

    public static void glDisable(int cap) {
        runService("glDisable", () -> GlCompatFunctions.disable(cap));
    }

    public static void glLogicOp(int operation) {
        runService("glLogicOp", () -> VRenderSystem.logicOp(operation));
    }

    public static int glCreateShader(int type) {
        return callService("glCreateShader", () -> GlProgramRuntime.glCreateShader(type));
    }

    public static void nglShaderSource(int shader, int count, long strings, long lengths) {
        runService("nglShaderSource", () -> GlProgramRuntime.nglShaderSource(shader, count, strings, lengths));
    }

    public static void glCompileShader(int shader) {
        runService("glCompileShader", () -> GlProgramRuntime.glCompileShader(shader));
    }

    public static int glGetShaderi(int shader, int pname) {
        return callService("glGetShaderi", () -> GlProgramRuntime.glGetShaderi(shader, pname));
    }

    public static String glGetShaderInfoLog(int shader, int maxLength) {
        return callService("glGetShaderInfoLog", () -> GlProgramRuntime.glGetShaderInfoLog(shader, maxLength));
    }

    public static void glDeleteShader(int shader) {
        runService("glDeleteShader", () -> GlProgramRuntime.glDeleteShader(shader));
    }

    public static void glAttachShader(int program, int shader) {
        runService("glAttachShader", () -> GlProgramRuntime.glAttachShader(program, shader));
    }

    public static int glCreateProgram() {
        return callService("glCreateProgram", () -> GlProgramRuntime.glCreateProgram());
    }

    public static void glLinkProgram(int program) {
        runService("glLinkProgram", () -> GlProgramRuntime.glLinkProgram(program));
    }

    public static int glGetProgrami(int program, int pname) {
        return callService("glGetProgrami", () -> GlProgramRuntime.glGetProgrami(program, pname));
    }

    public static String glGetProgramInfoLog(int program, int maxLength) {
        return callService("glGetProgramInfoLog", () -> GlProgramRuntime.glGetProgramInfoLog(program, maxLength));
    }

    public static void glUseProgram(int program) {
        runService("glUseProgram", () -> GlProgramRuntime.glUseProgram(program));
    }

    public static void glDeleteProgram(int program) {
        runService("glDeleteProgram", () -> GlProgramRuntime.glDeleteProgram(program));
    }

    public static int glGetUniformLocation(int program, CharSequence name) {
        return callService("glGetUniformLocation", () -> GlProgramRuntime.glGetUniformLocation(program, name));
    }

    public static void glUniform1f(int location, float v0) {
        runService("glUniform1f", () -> GlProgramRuntime.glUniform1f(location, v0));
    }

    public static void glUniform2f(int location, float v0, float v1) {
        runService("glUniform2f", () -> GlProgramRuntime.glUniform2f(location, v0, v1));
    }

    public static void glUniform3f(int location, float v0, float v1, float v2) {
        runService("glUniform3f", () -> GlProgramRuntime.glUniform3f(location, v0, v1, v2));
    }

    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        runService("glUniform4f", () -> GlProgramRuntime.glUniform4f(location, v0, v1, v2, v3));
    }

    public static void glUniform1i(int location, int v0) {
        runService("glUniform1i", () -> GlProgramRuntime.glUniform1i(location, v0));
    }

    public static void glUniform2i(int location, int v0, int v1) {
        runService("glUniform2i", () -> GlProgramRuntime.glUniform2i(location, v0, v1));
    }

    public static void glUniform3i(int location, int v0, int v1, int v2) {
        runService("glUniform3i", () -> GlProgramRuntime.glUniform3i(location, v0, v1, v2));
    }

    public static void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        runService("glUniform4i", () -> GlProgramRuntime.glUniform4i(location, v0, v1, v2, v3));
    }

    public static void glUniformMatrix2fv(int location, boolean transpose, java.nio.FloatBuffer values) {
        runService("glUniformMatrix2fv", () -> GlProgramRuntime.glUniformMatrix2fv(location, transpose, values));
    }

    public static void glUniformMatrix4fv(int location, boolean transpose, java.nio.FloatBuffer values) {
        runService("glUniformMatrix4fv", () -> GlProgramRuntime.glUniformMatrix4fv(location, transpose, values));
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, java.nio.FloatBuffer pixels) {
        runService("glReadPixels", () -> GlDepthReadback.readPixels(x, y, width, height, format, type, pixels));
    }

    public static void glGetIntegerv(int pname, java.nio.IntBuffer values) {
        runService("glGetIntegerv", () -> GlProgramRuntime.glGetIntegerv(pname, values));
    }

    /** LWJGL's own capabilities object, unchanged: its boolean flags are answered by {@link #capability} instead. */
    public static org.lwjgl.opengl.GLCapabilities getCapabilities() {
        return callService("getCapabilities", org.lwjgl.opengl.GL::getCapabilities);
    }

    /**
     * Target of rewritten {@code GLCapabilities} boolean field reads in redirected classes. The answer describes the
     * compatibility layer, never the native driver, whichever capabilities object the mod read the field from.
     * Pure and thread-safe: it reads no render state.
     */
    public static boolean capability(String name) {
        return GlCompatCapabilities.isSupported(name);
    }

    // BEGIN generated core functions (GlCoreFunctions)
    public static void glViewport(int x, int y, int width, int height) {
        runService("glViewport", () -> GlCoreFunctions.glViewport(x, y, width, height));
    }

    public static void glLineWidth(float width) {
        runService("glLineWidth", () -> GlCoreFunctions.glLineWidth(width));
    }

    public static boolean glIsEnabled(int cap) {
        return callService("glIsEnabled", () -> GlCoreFunctions.glIsEnabled(cap));
    }

    public static void glClear(int mask) {
        runService("glClear", () -> GlCoreFunctions.glClear(mask));
    }

    public static int glGetError() {
        return callService("glGetError", () -> GlCoreFunctions.glGetError());
    }

    public static void glClearColor(float red, float green, float blue, float alpha) {
        runService("glClearColor", () -> GlCoreFunctions.glClearColor(red, green, blue, alpha));
    }

    public static void glClearDepth(double depth) {
        runService("glClearDepth", () -> GlCoreFunctions.glClearDepth(depth));
    }

    public static void glClearStencil(int stencil) {
        runService("glClearStencil", () -> GlCoreFunctions.glClearStencil(stencil));
    }

    public static void glDepthMask(boolean flag) {
        runService("glDepthMask", () -> GlCoreFunctions.glDepthMask(flag));
    }

    public static void glDepthFunc(int function) {
        runService("glDepthFunc", () -> GlCoreFunctions.glDepthFunc(function));
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        runService("glColorMask", () -> GlCoreFunctions.glColorMask(red, green, blue, alpha));
    }

    public static void glCullFace(int face) {
        runService("glCullFace", () -> GlCoreFunctions.glCullFace(face));
    }

    public static void glFrontFace(int face) {
        runService("glFrontFace", () -> GlCoreFunctions.glFrontFace(face));
    }

    public static void glPolygonOffset(float factor, float units) {
        runService("glPolygonOffset", () -> GlCoreFunctions.glPolygonOffset(factor, units));
    }

    public static void glBlendFunc(int source, int destination) {
        runService("glBlendFunc", () -> GlCoreFunctions.glBlendFunc(source, destination));
    }

    public static void glBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        runService("glBlendFuncSeparate", () -> GlCoreFunctions.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha));
    }

    public static void glBlendEquation(int mode) {
        runService("glBlendEquation", () -> GlCoreFunctions.glBlendEquation(mode));
    }

    public static void glBlendEquationSeparate(int rgb, int alpha) {
        runService("glBlendEquationSeparate", () -> GlCoreFunctions.glBlendEquationSeparate(rgb, alpha));
    }

    public static void glStencilFunc(int function, int reference, int mask) {
        runService("glStencilFunc", () -> GlCoreFunctions.glStencilFunc(function, reference, mask));
    }

    public static void glStencilMask(int mask) {
        runService("glStencilMask", () -> GlCoreFunctions.glStencilMask(mask));
    }

    public static void glStencilOp(int fail, int depthFail, int pass) {
        runService("glStencilOp", () -> GlCoreFunctions.glStencilOp(fail, depthFail, pass));
    }

    public static int glGetInteger(int pname) {
        return callService("glGetInteger", () -> GlCoreFunctions.glGetInteger(pname));
    }

    public static void glHint(int target, int mode) {
        runService("glHint", () -> GlCoreFunctions.glHint(target, mode));
    }

    public static void glActiveTexture(int texture) {
        runService("glActiveTexture", () -> GlCoreFunctions.glActiveTexture(texture));
    }

    public static void glBindTexture(int target, int texture) {
        runService("glBindTexture", () -> GlCoreFunctions.glBindTexture(target, texture));
    }

    public static int glGenTextures() {
        return callService("glGenTextures", () -> GlCoreFunctions.glGenTextures());
    }

    public static void glDeleteTextures(int texture) {
        runService("glDeleteTextures", () -> GlCoreFunctions.glDeleteTextures(texture));
    }

    public static void glDeleteTextures(java.nio.IntBuffer textures) {
        runService("glDeleteTextures", () -> GlCoreFunctions.glDeleteTextures(textures));
    }

    public static void glPixelStorei(int pname, int param) {
        runService("glPixelStorei", () -> GlCoreFunctions.glPixelStorei(pname, param));
    }

    public static void glTexParameteri(int target, int pname, int param) {
        runService("glTexParameteri", () -> GlCoreFunctions.glTexParameteri(target, pname, param));
    }

    public static void glTexParameterf(int target, int pname, float param) {
        runService("glTexParameterf", () -> GlCoreFunctions.glTexParameterf(target, pname, param));
    }

    public static void glGenerateMipmap(int target) {
        runService("glGenerateMipmap", () -> GlCoreFunctions.glGenerateMipmap(target));
    }

    public static int glGetTexParameteri(int target, int pname) {
        return callService("glGetTexParameteri", () -> GlCoreFunctions.glGetTexParameteri(target, pname));
    }

    public static int glGetTexLevelParameteri(int target, int level, int pname) {
        return callService("glGetTexLevelParameteri", () -> GlCoreFunctions.glGetTexLevelParameteri(target, level, pname));
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.ByteBuffer pixels) {
        runService("glTexImage2D", () -> GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels));
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, long pixels) {
        runService("glTexImage2D", () -> GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels));
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, long pixels) {
        runService("glTexSubImage2D", () -> GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels));
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.ByteBuffer pixels) {
        runService("glTexSubImage2D", () -> GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels));
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.IntBuffer pixels) {
        runService("glTexSubImage2D", () -> GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels));
    }

    public static void glGetTexImage(int target, int level, int format, int type, long pixels) {
        runService("glGetTexImage", () -> GlCoreFunctions.glGetTexImage(target, level, format, type, pixels));
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.ByteBuffer pixels) {
        runService("glGetTexImage", () -> GlCoreFunctions.glGetTexImage(target, level, format, type, pixels));
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.IntBuffer pixels) {
        runService("glGetTexImage", () -> GlCoreFunctions.glGetTexImage(target, level, format, type, pixels));
    }

    public static void glCopyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y, int width, int height) {
        runService("glCopyTexSubImage2D", () -> GlCoreFunctions.glCopyTexSubImage2D(target, level, xOffset, yOffset, x, y, width, height));
    }

    public static int glGenBuffers() {
        return callService("glGenBuffers", () -> GlCoreFunctions.glGenBuffers());
    }

    public static void glBindBuffer(int target, int buffer) {
        runService("glBindBuffer", () -> GlCoreFunctions.glBindBuffer(target, buffer));
    }

    public static void glBufferData(int target, long size, int usage) {
        runService("glBufferData", () -> GlCoreFunctions.glBufferData(target, size, usage));
    }

    public static void glDeleteBuffers(int buffer) {
        runService("glDeleteBuffers", () -> GlCoreFunctions.glDeleteBuffers(buffer));
    }

    public static void glDeleteBuffers(java.nio.IntBuffer buffers) {
        runService("glDeleteBuffers", () -> GlCoreFunctions.glDeleteBuffers(buffers));
    }

    public static boolean glUnmapBuffer(int target) {
        return callService("glUnmapBuffer", () -> GlCoreFunctions.glUnmapBuffer(target));
    }

    public static void glBufferData(int target, java.nio.ByteBuffer data, int usage) {
        runService("glBufferData", () -> GlCoreFunctions.glBufferData(target, data, usage));
    }

    public static void glBufferData(int target, java.nio.FloatBuffer data, int usage) {
        runService("glBufferData", () -> GlCoreFunctions.glBufferData(target, data, usage));
    }

    public static void glBufferData(int target, java.nio.IntBuffer data, int usage) {
        runService("glBufferData", () -> GlCoreFunctions.glBufferData(target, data, usage));
    }

    public static void glBufferData(int target, float[] data, int usage) {
        runService("glBufferData", () -> GlCoreFunctions.glBufferData(target, data, usage));
    }

    public static void glBufferData(int target, int[] data, int usage) {
        runService("glBufferData", () -> GlCoreFunctions.glBufferData(target, data, usage));
    }

    public static void nglBufferData(int target, long size, long data, int usage) {
        runService("nglBufferData", () -> GlCoreFunctions.nglBufferData(target, size, data, usage));
    }

    public static void glBufferSubData(int target, long offset, java.nio.ByteBuffer data) {
        runService("glBufferSubData", () -> GlCoreFunctions.glBufferSubData(target, offset, data));
    }

    public static void glBufferSubData(int target, long offset, java.nio.FloatBuffer data) {
        runService("glBufferSubData", () -> GlCoreFunctions.glBufferSubData(target, offset, data));
    }

    public static void glBufferSubData(int target, long offset, java.nio.IntBuffer data) {
        runService("glBufferSubData", () -> GlCoreFunctions.glBufferSubData(target, offset, data));
    }

    public static void glBufferSubData(int target, long offset, float[] data) {
        runService("glBufferSubData", () -> GlCoreFunctions.glBufferSubData(target, offset, data));
    }

    public static void glBufferSubData(int target, long offset, int[] data) {
        runService("glBufferSubData", () -> GlCoreFunctions.glBufferSubData(target, offset, data));
    }

    public static void nglBufferSubData(int target, long offset, long size, long data) {
        runService("nglBufferSubData", () -> GlCoreFunctions.nglBufferSubData(target, offset, size, data));
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.ByteBuffer data) {
        runService("glGetBufferSubData", () -> GlCoreFunctions.glGetBufferSubData(target, offset, data));
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.FloatBuffer data) {
        runService("glGetBufferSubData", () -> GlCoreFunctions.glGetBufferSubData(target, offset, data));
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.IntBuffer data) {
        runService("glGetBufferSubData", () -> GlCoreFunctions.glGetBufferSubData(target, offset, data));
    }

    public static void glGetBufferSubData(int target, long offset, float[] data) {
        runService("glGetBufferSubData", () -> GlCoreFunctions.glGetBufferSubData(target, offset, data));
    }

    public static void glGetBufferSubData(int target, long offset, int[] data) {
        runService("glGetBufferSubData", () -> GlCoreFunctions.glGetBufferSubData(target, offset, data));
    }

    public static void nglGetBufferSubData(int target, long offset, long size, long data) {
        runService("nglGetBufferSubData", () -> GlCoreFunctions.nglGetBufferSubData(target, offset, size, data));
    }

    public static void glBindBufferBase(int target, int index, int buffer) {
        runService("glBindBufferBase", () -> GlCoreFunctions.glBindBufferBase(target, index, buffer));
    }

    public static void glBindBufferRange(int target, int index, int buffer, long offset, long size) {
        runService("glBindBufferRange", () -> GlCoreFunctions.glBindBufferRange(target, index, buffer, offset, size));
    }

    public static int glCreateBuffers() {
        return callService("glCreateBuffers", () -> GlCoreFunctions.glCreateBuffers());
    }

    public static int glGetUniformBlockIndex(int program, CharSequence name) {
        return callService("glGetUniformBlockIndex", () -> GlCoreFunctions.glGetUniformBlockIndex(program, name));
    }

    public static void glUniformBlockBinding(int program, int blockIndex, int binding) {
        runService("glUniformBlockBinding", () -> GlCoreFunctions.glUniformBlockBinding(program, blockIndex, binding));
    }

    public static void glShaderStorageBlockBinding(int program, int blockIndex, int binding) {
        runService("glShaderStorageBlockBinding", () -> GlCoreFunctions.glShaderStorageBlockBinding(program, blockIndex, binding));
    }

    public static java.nio.ByteBuffer glMapBuffer(int target, int access) {
        return callService("glMapBuffer", () -> GlCoreFunctions.glMapBuffer(target, access));
    }

    public static java.nio.ByteBuffer glMapBuffer(int target, int access, long length, java.nio.ByteBuffer oldBuffer) {
        return callService("glMapBuffer", () -> GlCoreFunctions.glMapBuffer(target, access, length, oldBuffer));
    }

    public static int glGenFramebuffers() {
        return callService("glGenFramebuffers", () -> GlCoreFunctions.glGenFramebuffers());
    }

    public static void glDeleteFramebuffers(int framebuffer) {
        runService("glDeleteFramebuffers", () -> GlCoreFunctions.glDeleteFramebuffers(framebuffer));
    }

    public static void glFramebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) {
        runService("glFramebufferTexture2D", () -> GlCoreFunctions.glFramebufferTexture2D(target, attachment, texTarget, texture, level));
    }

    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbufferTarget, int renderbuffer) {
        runService("glFramebufferRenderbuffer", () -> GlCoreFunctions.glFramebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer));
    }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        runService("glBlitFramebuffer", () -> GlCoreFunctions.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter));
    }

    public static int glGenRenderbuffers() {
        return callService("glGenRenderbuffers", () -> GlCoreFunctions.glGenRenderbuffers());
    }

    public static void glBindRenderbuffer(int target, int renderbuffer) {
        runService("glBindRenderbuffer", () -> GlCoreFunctions.glBindRenderbuffer(target, renderbuffer));
    }

    public static void glRenderbufferStorage(int target, int internalFormat, int width, int height) {
        runService("glRenderbufferStorage", () -> GlCoreFunctions.glRenderbufferStorage(target, internalFormat, width, height));
    }

    public static void glDeleteRenderbuffers(int renderbuffer) {
        runService("glDeleteRenderbuffers", () -> GlCoreFunctions.glDeleteRenderbuffers(renderbuffer));
    }

    public static int glGenVertexArrays() {
        return callService("glGenVertexArrays", () -> GlCoreFunctions.glGenVertexArrays());
    }

    public static void glGenVertexArrays(java.nio.IntBuffer arrays) {
        runService("glGenVertexArrays", () -> GlCoreFunctions.glGenVertexArrays(arrays));
    }

    public static void nglGenVertexArrays(int count, long arrays) {
        runService("nglGenVertexArrays", () -> GlCoreFunctions.nglGenVertexArrays(count, arrays));
    }

    public static void glBindVertexArray(int array) {
        runService("glBindVertexArray", () -> GlCoreFunctions.glBindVertexArray(array));
    }

    public static boolean glIsVertexArray(int array) {
        return callService("glIsVertexArray", () -> GlCoreFunctions.glIsVertexArray(array));
    }

    public static void glDeleteVertexArrays(int array) {
        runService("glDeleteVertexArrays", () -> GlCoreFunctions.glDeleteVertexArrays(array));
    }

    public static void glDeleteVertexArrays(java.nio.IntBuffer arrays) {
        runService("glDeleteVertexArrays", () -> GlCoreFunctions.glDeleteVertexArrays(arrays));
    }

    public static void nglDeleteVertexArrays(int count, long arrays) {
        runService("nglDeleteVertexArrays", () -> GlCoreFunctions.nglDeleteVertexArrays(count, arrays));
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long offset) {
        runService("glVertexAttribPointer", () -> GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, offset));
    }

    public static void nglVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long offset) {
        runService("nglVertexAttribPointer", () -> GlCoreFunctions.nglVertexAttribPointer(index, size, type, normalized, stride, offset));
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, long offset) {
        runService("glVertexAttribIPointer", () -> GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, offset));
    }

    public static void nglVertexAttribIPointer(int index, int size, int type, int stride, long offset) {
        runService("nglVertexAttribIPointer", () -> GlCoreFunctions.nglVertexAttribIPointer(index, size, type, stride, offset));
    }

    public static void glEnableVertexAttribArray(int index) {
        runService("glEnableVertexAttribArray", () -> GlCoreFunctions.glEnableVertexAttribArray(index));
    }

    public static void glDisableVertexAttribArray(int index) {
        runService("glDisableVertexAttribArray", () -> GlCoreFunctions.glDisableVertexAttribArray(index));
    }

    public static void glVertexAttribDivisor(int index, int divisor) {
        runService("glVertexAttribDivisor", () -> GlCoreFunctions.glVertexAttribDivisor(index, divisor));
    }

    public static int glGetAttribLocation(int program, CharSequence name) {
        return callService("glGetAttribLocation", () -> GlCoreFunctions.glGetAttribLocation(program, name));
    }

    public static void glBindAttribLocation(int program, int index, CharSequence name) {
        runService("glBindAttribLocation", () -> GlCoreFunctions.glBindAttribLocation(program, index, name));
    }

    public static void glDrawArrays(int mode, int first, int count) {
        runService("glDrawArrays", () -> GlCoreFunctions.glDrawArrays(mode, first, count));
    }

    public static void glDrawArraysInstanced(int mode, int first, int count, int instances) {
        runService("glDrawArraysInstanced", () -> GlCoreFunctions.glDrawArraysInstanced(mode, first, count, instances));
    }

    public static void glDrawElements(int mode, int count, int type, long indices) {
        runService("glDrawElements", () -> GlCoreFunctions.glDrawElements(mode, count, type, indices));
    }

    public static void nglDrawElements(int mode, int count, int type, long indices) {
        runService("nglDrawElements", () -> GlCoreFunctions.nglDrawElements(mode, count, type, indices));
    }

    public static void glDrawElementsInstanced(int mode, int count, int type, long indices, int instances) {
        runService("glDrawElementsInstanced", () -> GlCoreFunctions.glDrawElementsInstanced(mode, count, type, indices, instances));
    }

    public static void nglDrawElementsInstanced(int mode, int count, int type, long indices, int instances) {
        runService("nglDrawElementsInstanced", () -> GlCoreFunctions.nglDrawElementsInstanced(mode, count, type, indices, instances));
    }

    public static void glDrawElementsBaseVertex(int mode, int count, int type, long indices, int baseVertex) {
        runService("glDrawElementsBaseVertex", () -> GlCoreFunctions.glDrawElementsBaseVertex(mode, count, type, indices, baseVertex));
    }

    public static void nglDrawElementsBaseVertex(int mode, int count, int type, long indices, int baseVertex) {
        runService("nglDrawElementsBaseVertex", () -> GlCoreFunctions.nglDrawElementsBaseVertex(mode, count, type, indices, baseVertex));
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, int count, int type, long indices, int instances, int baseVertex) {
        runService("glDrawElementsInstancedBaseVertex", () -> GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, count, type, indices, instances, baseVertex));
    }

    public static void nglDrawElementsInstancedBaseVertex(int mode, int count, int type, long indices, int instances, int baseVertex) {
        runService("nglDrawElementsInstancedBaseVertex", () -> GlCoreFunctions.nglDrawElementsInstancedBaseVertex(mode, count, type, indices, instances, baseVertex));
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.ByteBuffer data) {
        runService("glVertexAttribPointer", () -> GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data));
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, java.nio.ByteBuffer data) {
        runService("glVertexAttribIPointer", () -> GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, data));
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.ShortBuffer data) {
        runService("glVertexAttribPointer", () -> GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data));
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, java.nio.ShortBuffer data) {
        runService("glVertexAttribIPointer", () -> GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, data));
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.IntBuffer data) {
        runService("glVertexAttribPointer", () -> GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data));
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, java.nio.IntBuffer data) {
        runService("glVertexAttribIPointer", () -> GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, data));
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.FloatBuffer data) {
        runService("glVertexAttribPointer", () -> GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data));
    }

    public static void glDrawElements(int mode, int type, java.nio.ByteBuffer indices) {
        runService("glDrawElements", () -> GlCoreFunctions.glDrawElements(mode, type, indices));
    }

    public static void glDrawElements(int mode, java.nio.ByteBuffer indices) {
        runService("glDrawElements", () -> GlCoreFunctions.glDrawElements(mode, indices));
    }

    public static void glDrawElements(int mode, java.nio.ShortBuffer indices) {
        runService("glDrawElements", () -> GlCoreFunctions.glDrawElements(mode, indices));
    }

    public static void glDrawElements(int mode, java.nio.IntBuffer indices) {
        runService("glDrawElements", () -> GlCoreFunctions.glDrawElements(mode, indices));
    }

    public static void glDrawElementsInstanced(int mode, int type, java.nio.ByteBuffer indices, int instances) {
        runService("glDrawElementsInstanced", () -> GlCoreFunctions.glDrawElementsInstanced(mode, type, indices, instances));
    }

    public static void glDrawElementsInstanced(int mode, java.nio.ByteBuffer indices, int instances) {
        runService("glDrawElementsInstanced", () -> GlCoreFunctions.glDrawElementsInstanced(mode, indices, instances));
    }

    public static void glDrawElementsInstanced(int mode, java.nio.ShortBuffer indices, int instances) {
        runService("glDrawElementsInstanced", () -> GlCoreFunctions.glDrawElementsInstanced(mode, indices, instances));
    }

    public static void glDrawElementsInstanced(int mode, java.nio.IntBuffer indices, int instances) {
        runService("glDrawElementsInstanced", () -> GlCoreFunctions.glDrawElementsInstanced(mode, indices, instances));
    }

    public static void glDrawElementsBaseVertex(int mode, int type, java.nio.ByteBuffer indices, int baseVertex) {
        runService("glDrawElementsBaseVertex", () -> GlCoreFunctions.glDrawElementsBaseVertex(mode, type, indices, baseVertex));
    }

    public static void glDrawElementsBaseVertex(int mode, java.nio.ByteBuffer indices, int baseVertex) {
        runService("glDrawElementsBaseVertex", () -> GlCoreFunctions.glDrawElementsBaseVertex(mode, indices, baseVertex));
    }

    public static void glDrawElementsBaseVertex(int mode, java.nio.ShortBuffer indices, int baseVertex) {
        runService("glDrawElementsBaseVertex", () -> GlCoreFunctions.glDrawElementsBaseVertex(mode, indices, baseVertex));
    }

    public static void glDrawElementsBaseVertex(int mode, java.nio.IntBuffer indices, int baseVertex) {
        runService("glDrawElementsBaseVertex", () -> GlCoreFunctions.glDrawElementsBaseVertex(mode, indices, baseVertex));
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, int type, java.nio.ByteBuffer indices, int instances, int baseVertex) {
        runService("glDrawElementsInstancedBaseVertex", () -> GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, type, indices, instances, baseVertex));
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, java.nio.ByteBuffer indices, int instances, int baseVertex) {
        runService("glDrawElementsInstancedBaseVertex", () -> GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, indices, instances, baseVertex));
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, java.nio.ShortBuffer indices, int instances, int baseVertex) {
        runService("glDrawElementsInstancedBaseVertex", () -> GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, indices, instances, baseVertex));
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, java.nio.IntBuffer indices, int instances, int baseVertex) {
        runService("glDrawElementsInstancedBaseVertex", () -> GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, indices, instances, baseVertex));
    }

    public static long glFenceSync(int condition, int flags) {
        return callService("glFenceSync", () -> GlCoreFunctions.glFenceSync(condition, flags));
    }

    public static int glClientWaitSync(long sync, int flags, long timeout) {
        return callService("glClientWaitSync", () -> GlCoreFunctions.glClientWaitSync(sync, flags, timeout));
    }

    public static int nglClientWaitSync(long sync, int flags, long timeout) {
        return callService("nglClientWaitSync", () -> GlCoreFunctions.nglClientWaitSync(sync, flags, timeout));
    }

    public static void glWaitSync(long sync, int flags, long timeout) {
        runService("glWaitSync", () -> GlCoreFunctions.glWaitSync(sync, flags, timeout));
    }

    public static void nglWaitSync(long sync, int flags, long timeout) {
        runService("nglWaitSync", () -> GlCoreFunctions.nglWaitSync(sync, flags, timeout));
    }

    public static void nglDeleteSync(long sync) {
        runService("nglDeleteSync", () -> GlCoreFunctions.nglDeleteSync(sync));
    }

    public static boolean nglIsSync(long sync) {
        return callService("nglIsSync", () -> GlCoreFunctions.nglIsSync(sync));
    }

    public static void glDeleteSync(long sync) {
        runService("glDeleteSync", () -> GlCoreFunctions.glDeleteSync(sync));
    }

    public static boolean glIsSync(long sync) {
        return callService("glIsSync", () -> GlCoreFunctions.glIsSync(sync));
    }

    public static void glGetSynciv(long sync, int pname, java.nio.IntBuffer length, java.nio.IntBuffer values) {
        runService("glGetSynciv", () -> GlCoreFunctions.glGetSynciv(sync, pname, length, values));
    }

    public static void glGetSynciv(long sync, int pname, int[] length, int[] values) {
        runService("glGetSynciv", () -> GlCoreFunctions.glGetSynciv(sync, pname, length, values));
    }

    public static void nglGetSynciv(long sync, int pname, int bufSize, long length, long values) {
        runService("nglGetSynciv", () -> GlCoreFunctions.nglGetSynciv(sync, pname, bufSize, length, values));
    }

    public static int glGetSynci(long sync, int pname, java.nio.IntBuffer length) {
        return callService("glGetSynci", () -> GlCoreFunctions.glGetSynci(sync, pname, length));
    }

    public static void glFlush() {
        runService("glFlush", () -> GlCoreFunctions.glFlush());
    }

    public static void glFinish() {
        runService("glFinish", () -> GlCoreFunctions.glFinish());
    }

    public static String glGetString(int name) {
        return callService("glGetString", () -> GlCoreFunctions.glGetString(name));
    }

    public static String glGetShaderInfoLog(int shader) {
        return callService("glGetShaderInfoLog", () -> GlCoreFunctions.glGetShaderInfoLog(shader));
    }

    public static String glGetProgramInfoLog(int program) {
        return callService("glGetProgramInfoLog", () -> GlCoreFunctions.glGetProgramInfoLog(program));
    }

    public static void glStencilFuncSeparate(int face, int function, int reference, int mask) {
        runService("glStencilFuncSeparate", () -> GlCoreFunctions.glStencilFuncSeparate(face, function, reference, mask));
    }

    public static void glStencilMaskSeparate(int face, int mask) {
        runService("glStencilMaskSeparate", () -> GlCoreFunctions.glStencilMaskSeparate(face, mask));
    }

    public static void glStencilOpSeparate(int face, int fail, int depthFail, int pass) {
        runService("glStencilOpSeparate", () -> GlCoreFunctions.glStencilOpSeparate(face, fail, depthFail, pass));
    }

    public static void glBindSampler(int unit, int sampler) {
        runService("glBindSampler", () -> GlCoreFunctions.glBindSampler(unit, sampler));
    }

    public static void glMatrixMode(int mode) {
        runService("glMatrixMode", () -> GlCoreFunctions.glMatrixMode(mode));
    }

    public static void glPushMatrix() {
        runService("glPushMatrix", () -> GlCoreFunctions.glPushMatrix());
    }

    public static void glPopMatrix() {
        runService("glPopMatrix", () -> GlCoreFunctions.glPopMatrix());
    }

    public static void glLoadIdentity() {
        runService("glLoadIdentity", () -> GlCoreFunctions.glLoadIdentity());
    }

    public static void glOrtho(double left, double right, double bottom, double top, double zNear, double zFar) {
        runService("glOrtho", () -> GlCoreFunctions.glOrtho(left, right, bottom, top, zNear, zFar));
    }

    public static void glTranslatef(float x, float y, float z) {
        runService("glTranslatef", () -> GlCoreFunctions.glTranslatef(x, y, z));
    }

    public static void glTranslated(double x, double y, double z) {
        runService("glTranslated", () -> GlCoreFunctions.glTranslated(x, y, z));
    }

    public static void glScalef(float x, float y, float z) {
        runService("glScalef", () -> GlCoreFunctions.glScalef(x, y, z));
    }

    public static void glScaled(double x, double y, double z) {
        runService("glScaled", () -> GlCoreFunctions.glScaled(x, y, z));
    }

    public static void glRotatef(float angle, float x, float y, float z) {
        runService("glRotatef", () -> GlCoreFunctions.glRotatef(angle, x, y, z));
    }

    public static void glRotated(double angle, double x, double y, double z) {
        runService("glRotated", () -> GlCoreFunctions.glRotated(angle, x, y, z));
    }

    public static void glMultMatrixf(java.nio.FloatBuffer matrix) {
        runService("glMultMatrixf", () -> GlCoreFunctions.glMultMatrixf(matrix));
    }

    public static void glLoadMatrixf(java.nio.FloatBuffer matrix) {
        runService("glLoadMatrixf", () -> GlCoreFunctions.glLoadMatrixf(matrix));
    }

    public static void glPushDebugGroup(int source, int id, CharSequence message) {
        runService("glPushDebugGroup", () -> GlCoreFunctions.glPushDebugGroup(source, id, message));
    }

    public static void glPushDebugGroup(int source, int id, java.nio.ByteBuffer message) {
        runService("glPushDebugGroup", () -> GlCoreFunctions.glPushDebugGroup(source, id, message));
    }

    public static void glPopDebugGroup() {
        runService("glPopDebugGroup", () -> GlCoreFunctions.glPopDebugGroup());
    }

    public static void glDebugMessageCallback(org.lwjgl.opengl.GLDebugMessageCallbackI callback, long userParam) {
        runService("glDebugMessageCallback", () -> GlCoreFunctions.glDebugMessageCallback(callback, userParam));
    }

    // END generated core functions

    /** New audited services must surface failures instead of returning invented GL success. */
    private static <T> T callService(String function, java.util.function.Supplier<T> action) {
        Counters counters = SERVICE_COUNTERS.get(function);
        counters.entered.incrementAndGet();
        if (!canDispatch(function, counters)) {
            throw new IllegalStateException("GL redirect rejected " + function + ": render thread or Renderer not ready");
        }
        try {
            T result = action.get();
            // A real compile/link false status is a normal delegated return, not a dispatch fault.
            counters.delegatedReturned.incrementAndGet();
            return result;
        } catch (RuntimeException | LinkageError failure) {
            recordFault(function, counters, failure);
            throw failure;
        }
    }

    private static void runService(String function, Runnable action) {
        callService(function, () -> { action.run(); return null; });
    }

    private static boolean canDispatch(String function, Counters counters) {
        if (!RenderSystem.isOnRenderThread()) {
            counters.wrongThread.incrementAndGet();
            reportRejection(function, "wrong-thread");
            var provider = GlCompatRuntime.provider();
            if (provider != null) {
                provider.diagnostics().wrongThreadCall();
                provider.diagnostics().recordThreadError(GlCompatErrors.GL_INVALID_OPERATION);
            }
            // Do not mutate the render-thread-owned compatibility state from this thread.
            return false;
        }
        if (Renderer.getInstance() == null) {
            counters.rendererNotReady.incrementAndGet();
            reportRejection(function, "renderer-not-ready");
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            return false;
        }
        return true;
    }

    private static void reportRejection(String function, String reason) {
        if (REPORTED_REASONS.add(function + ':' + reason)) {
            LOGGER.warn("VULKANMOD_GL_REDIRECT dispatch rejected function={} reason={}", function, reason);
        }
    }

    private static void recordFault(String function, Counters counters, Throwable exception) {
        counters.faults.incrementAndGet();
        if (REPORTED_REASONS.add(function + ":fault")) {
            LOGGER.error("VULKANMOD_GL_REDIRECT dispatch failed in {}", function, exception);
        }
        VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
    }

    /**
     * Internal diagnostics only. A delegated return is not evidence of semantic or visual success.
     * Counters are sampled individually, not transactionally; in-flight calls may leave entered ahead.
     */
    static Snapshot diagnostics(String function) {
        Counters counters = switch (function) {
            case "glBindFramebuffer" -> BIND;
            case "glCheckFramebufferStatus" -> STATUS;
            case "glScissor" -> SCISSOR;
            default -> SERVICE_COUNTERS.get(function);
        };
        if (counters == null) throw new IllegalArgumentException("Unknown GL dispatch function: " + function);
        return new Snapshot(counters.entered.get(), counters.delegatedReturned.get(),
                counters.wrongThread.get(), counters.rendererNotReady.get(), counters.faults.get());
    }

    record Snapshot(long entered, long delegatedReturned, long wrongThread, long rendererNotReady, long faults) {
    }

    private static final class Counters {
        final AtomicLong entered = new AtomicLong();
        final AtomicLong delegatedReturned = new AtomicLong();
        final AtomicLong wrongThread = new AtomicLong();
        final AtomicLong rendererNotReady = new AtomicLong();
        final AtomicLong faults = new AtomicLong();
    }
}
