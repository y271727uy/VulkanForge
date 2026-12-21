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
    static final String COUNTERS_FLAG = "vulkanmod.glRedirect.counters";
    /**
     * Per-function call counters are diagnostics only: off by default so a redirected GL call costs a thread check
     * and a Renderer check, with no map lookup, atomics or allocation. A static final flag lets the JIT drop them.
     */
    private static final boolean COUNTERS = Boolean.getBoolean(COUNTERS_FLAG);
    // Only audited fixed functions are admitted. Call counts never grow a per-call diagnostic map.
    private static final Counters BIND = new Counters();
    private static final Counters STATUS = new Counters();
    private static final Counters SCISSOR = new Counters();

    private static final java.util.Map<String, Counters> SERVICE_COUNTERS = java.util.Map.<String, Counters>ofEntries(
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
            java.util.Map.entry("createCapabilities", new Counters()),
            java.util.Map.entry("getFunctionProvider", new Counters()),
            java.util.Map.entry("glGetIntegerv", new Counters()),
            // BEGIN generated core counters
            java.util.Map.entry("glActiveTexture", new Counters()),
            java.util.Map.entry("glBeginQuery", new Counters()),
            java.util.Map.entry("glBindAttribLocation", new Counters()),
            java.util.Map.entry("glBindBuffer", new Counters()),
            java.util.Map.entry("glMemoryBarrier", new Counters()),
            java.util.Map.entry("glDispatchCompute", new Counters()),
            java.util.Map.entry("glBindImageTexture", new Counters()),
            java.util.Map.entry("glGetProgramInterfacei", new Counters()),
            java.util.Map.entry("glGetProgramResourceName", new Counters()),
            java.util.Map.entry("glGetProgramResourceiv", new Counters()),
            java.util.Map.entry("nglMultiDrawElementsIndirectCount", new Counters()),
            java.util.Map.entry("nglMultiDrawElementsIndirectCountARB", new Counters()),
            java.util.Map.entry("glGetTextureLevelParameteriv", new Counters()),
            java.util.Map.entry("glGetTextureParameteriv", new Counters()),
            java.util.Map.entry("glGetTextureLevelParameterivEXT", new Counters()),
            java.util.Map.entry("glGetTextureParameterivEXT", new Counters()),
            java.util.Map.entry("glBindBufferBase", new Counters()),
            java.util.Map.entry("glBindBufferRange", new Counters()),
            java.util.Map.entry("glBindFragDataLocation", new Counters()),
            java.util.Map.entry("glBindFragDataLocationIndexed", new Counters()),
            java.util.Map.entry("glBindRenderbuffer", new Counters()),
            java.util.Map.entry("glBindSampler", new Counters()),
            java.util.Map.entry("glBindTexture", new Counters()),
            java.util.Map.entry("glBindTextureUnit", new Counters()),
            java.util.Map.entry("glBindVertexArray", new Counters()),
            java.util.Map.entry("glBindVertexBuffer", new Counters()),
            java.util.Map.entry("glBlendColor", new Counters()),
            java.util.Map.entry("glBlendEquation", new Counters()),
            java.util.Map.entry("glBlendEquationSeparate", new Counters()),
            java.util.Map.entry("glBlendFunc", new Counters()),
            java.util.Map.entry("glBlendFuncSeparate", new Counters()),
            java.util.Map.entry("glBlitFramebuffer", new Counters()),
            java.util.Map.entry("glBufferData", new Counters()),
            java.util.Map.entry("glBufferStorage", new Counters()),
            java.util.Map.entry("glBufferSubData", new Counters()),
            java.util.Map.entry("glClampColor", new Counters()),
            java.util.Map.entry("glClear", new Counters()),
            java.util.Map.entry("glClearBufferfi", new Counters()),
            java.util.Map.entry("glClearBufferfv", new Counters()),
            java.util.Map.entry("glClearBufferiv", new Counters()),
            java.util.Map.entry("glClearBufferuiv", new Counters()),
            java.util.Map.entry("glClearColor", new Counters()),
            java.util.Map.entry("glClearDepth", new Counters()),
            java.util.Map.entry("glClearStencil", new Counters()),
            java.util.Map.entry("glClientWaitSync", new Counters()),
            java.util.Map.entry("glColorMask", new Counters()),
            java.util.Map.entry("glColorMaski", new Counters()),
            java.util.Map.entry("glCompressedTexImage1D", new Counters()),
            java.util.Map.entry("glCompressedTexImage2D", new Counters()),
            java.util.Map.entry("glCompressedTexImage3D", new Counters()),
            java.util.Map.entry("glCompressedTexSubImage1D", new Counters()),
            java.util.Map.entry("glCompressedTexSubImage2D", new Counters()),
            java.util.Map.entry("glCompressedTexSubImage3D", new Counters()),
            java.util.Map.entry("glCopyBufferSubData", new Counters()),
            java.util.Map.entry("glCopyImageSubData", new Counters()),
            java.util.Map.entry("glCopyNamedBufferSubData", new Counters()),
            java.util.Map.entry("glCopyTexImage1D", new Counters()),
            java.util.Map.entry("glCopyTexImage2D", new Counters()),
            java.util.Map.entry("glCopyTexSubImage1D", new Counters()),
            java.util.Map.entry("glCopyTexSubImage2D", new Counters()),
            java.util.Map.entry("glCopyTexSubImage3D", new Counters()),
            java.util.Map.entry("glCreateBuffers", new Counters()),
            java.util.Map.entry("glCreateTextures", new Counters()),
            java.util.Map.entry("glCreateVertexArrays", new Counters()),
            java.util.Map.entry("glCullFace", new Counters()),
            java.util.Map.entry("glDebugMessageControl", new Counters()),
            java.util.Map.entry("glDebugMessageControlARB", new Counters()),
            java.util.Map.entry("glDebugMessageEnableAMD", new Counters()),
            java.util.Map.entry("glDebugMessageCallback", new Counters()),
            java.util.Map.entry("glDebugMessageCallbackAMD", new Counters()),
            java.util.Map.entry("glDebugMessageCallbackARB", new Counters()),
            java.util.Map.entry("glDeleteBuffers", new Counters()),
            java.util.Map.entry("glDeleteFramebuffers", new Counters()),
            java.util.Map.entry("glDeleteQueries", new Counters()),
            java.util.Map.entry("glDeleteRenderbuffers", new Counters()),
            java.util.Map.entry("glDeleteSamplers", new Counters()),
            java.util.Map.entry("glDeleteSync", new Counters()),
            java.util.Map.entry("glDeleteTextures", new Counters()),
            java.util.Map.entry("glDeleteVertexArrays", new Counters()),
            java.util.Map.entry("glDepthFunc", new Counters()),
            java.util.Map.entry("glDepthMask", new Counters()),
            java.util.Map.entry("glDepthRange", new Counters()),
            java.util.Map.entry("glDetachShader", new Counters()),
            java.util.Map.entry("glDisableVertexArrayAttrib", new Counters()),
            java.util.Map.entry("glDisableVertexAttribArray", new Counters()),
            java.util.Map.entry("glDisablei", new Counters()),
            java.util.Map.entry("glDrawArrays", new Counters()),
            java.util.Map.entry("glDrawArraysIndirect", new Counters()),
            java.util.Map.entry("glDrawArraysInstanced", new Counters()),
            java.util.Map.entry("glDrawArraysInstancedBaseInstance", new Counters()),
            java.util.Map.entry("glDrawBuffer", new Counters()),
            java.util.Map.entry("glDrawBuffers", new Counters()),
            java.util.Map.entry("glDrawElements", new Counters()),
            java.util.Map.entry("glDrawElementsBaseVertex", new Counters()),
            java.util.Map.entry("glDrawElementsIndirect", new Counters()),
            java.util.Map.entry("glDrawElementsInstanced", new Counters()),
            java.util.Map.entry("glDrawElementsInstancedBaseInstance", new Counters()),
            java.util.Map.entry("glDrawElementsInstancedBaseVertex", new Counters()),
            java.util.Map.entry("glDrawElementsInstancedBaseVertexBaseInstance", new Counters()),
            java.util.Map.entry("glDrawRangeElements", new Counters()),
            java.util.Map.entry("glDrawRangeElementsBaseVertex", new Counters()),
            java.util.Map.entry("glEnableVertexArrayAttrib", new Counters()),
            java.util.Map.entry("glEnableVertexAttribArray", new Counters()),
            java.util.Map.entry("glEnablei", new Counters()),
            java.util.Map.entry("glEndQuery", new Counters()),
            java.util.Map.entry("glFenceSync", new Counters()),
            java.util.Map.entry("glFinish", new Counters()),
            java.util.Map.entry("glFlush", new Counters()),
            java.util.Map.entry("glFlushMappedBufferRange", new Counters()),
            java.util.Map.entry("glFlushMappedNamedBufferRange", new Counters()),
            java.util.Map.entry("glFramebufferRenderbuffer", new Counters()),
            java.util.Map.entry("glFramebufferTexture", new Counters()),
            java.util.Map.entry("glFramebufferTexture1D", new Counters()),
            java.util.Map.entry("glFramebufferTexture2D", new Counters()),
            java.util.Map.entry("glFramebufferTexture3D", new Counters()),
            java.util.Map.entry("glFramebufferTextureLayer", new Counters()),
            java.util.Map.entry("glFrontFace", new Counters()),
            java.util.Map.entry("glGenBuffers", new Counters()),
            java.util.Map.entry("glGenFramebuffers", new Counters()),
            java.util.Map.entry("glGenQueries", new Counters()),
            java.util.Map.entry("glGenRenderbuffers", new Counters()),
            java.util.Map.entry("glGenSamplers", new Counters()),
            java.util.Map.entry("glGenTextures", new Counters()),
            java.util.Map.entry("glColor4f", new Counters()),
            java.util.Map.entry("glFogf", new Counters()),
            java.util.Map.entry("glVertexAttribIPointerEXT", new Counters()),
            java.util.Map.entry("glGenVertexArrays", new Counters()),
            java.util.Map.entry("glGenerateMipmap", new Counters()),
            java.util.Map.entry("glGenerateTextureMipmap", new Counters()),
            java.util.Map.entry("glGetActiveAttrib", new Counters()),
            java.util.Map.entry("glGetActiveUniform", new Counters()),
            java.util.Map.entry("glGetActiveUniformBlockName", new Counters()),
            java.util.Map.entry("glGetActiveUniformBlocki", new Counters()),
            java.util.Map.entry("glGetActiveUniformBlockiv", new Counters()),
            java.util.Map.entry("glGetActiveUniformName", new Counters()),
            java.util.Map.entry("glGetActiveUniformsi", new Counters()),
            java.util.Map.entry("glGetActiveUniformsiv", new Counters()),
            java.util.Map.entry("glGetAttachedShaders", new Counters()),
            java.util.Map.entry("glGetAttribLocation", new Counters()),
            java.util.Map.entry("glGetBoolean", new Counters()),
            java.util.Map.entry("glGetBooleani", new Counters()),
            java.util.Map.entry("glGetBooleani_v", new Counters()),
            java.util.Map.entry("glGetBooleanv", new Counters()),
            java.util.Map.entry("glGetBufferParameteri", new Counters()),
            java.util.Map.entry("glGetBufferParameteri64", new Counters()),
            java.util.Map.entry("glGetBufferParameteri64v", new Counters()),
            java.util.Map.entry("glGetBufferParameteriv", new Counters()),
            java.util.Map.entry("glGetBufferPointer", new Counters()),
            java.util.Map.entry("glGetBufferPointerv", new Counters()),
            java.util.Map.entry("glGetBufferSubData", new Counters()),
            java.util.Map.entry("glGetCompressedTexImage", new Counters()),
            java.util.Map.entry("glGetDouble", new Counters()),
            java.util.Map.entry("glGetDoublev", new Counters()),
            java.util.Map.entry("glGetError", new Counters()),
            java.util.Map.entry("glGetFloat", new Counters()),
            java.util.Map.entry("glGetFloatv", new Counters()),
            java.util.Map.entry("glGetFragDataIndex", new Counters()),
            java.util.Map.entry("glGetFragDataLocation", new Counters()),
            java.util.Map.entry("glGetFramebufferAttachmentParameteri", new Counters()),
            java.util.Map.entry("glGetFramebufferAttachmentParameteriv", new Counters()),
            java.util.Map.entry("glGetInteger", new Counters()),
            java.util.Map.entry("glGetInteger64", new Counters()),
            java.util.Map.entry("glGetInteger64i", new Counters()),
            java.util.Map.entry("glGetInteger64i_v", new Counters()),
            java.util.Map.entry("glGetInteger64v", new Counters()),
            java.util.Map.entry("glGetIntegeri", new Counters()),
            java.util.Map.entry("glGetIntegeri_v", new Counters()),
            java.util.Map.entry("glGetInternalformati", new Counters()),
            java.util.Map.entry("glGetInternalformativ", new Counters()),
            java.util.Map.entry("glGetMultisamplef", new Counters()),
            java.util.Map.entry("glGetMultisamplefv", new Counters()),
            java.util.Map.entry("glGetNamedBufferParameteri", new Counters()),
            java.util.Map.entry("glGetNamedBufferParameteri64", new Counters()),
            java.util.Map.entry("glGetNamedBufferParameteri64v", new Counters()),
            java.util.Map.entry("glGetNamedBufferParameteriv", new Counters()),
            java.util.Map.entry("glGetNamedBufferSubData", new Counters()),
            java.util.Map.entry("glGetPointer", new Counters()),
            java.util.Map.entry("glGetPointerv", new Counters()),
            java.util.Map.entry("glGetProgramiv", new Counters()),
            java.util.Map.entry("glGetQueryObjecti", new Counters()),
            java.util.Map.entry("glGetQueryObjecti64", new Counters()),
            java.util.Map.entry("glGetQueryObjecti64v", new Counters()),
            java.util.Map.entry("glGetQueryObjectiv", new Counters()),
            java.util.Map.entry("glGetQueryObjectui", new Counters()),
            java.util.Map.entry("glGetQueryObjectui64", new Counters()),
            java.util.Map.entry("glGetQueryObjectui64v", new Counters()),
            java.util.Map.entry("glGetQueryObjectuiv", new Counters()),
            java.util.Map.entry("glGetQueryi", new Counters()),
            java.util.Map.entry("glGetQueryiv", new Counters()),
            java.util.Map.entry("glGetRenderbufferParameteri", new Counters()),
            java.util.Map.entry("glGetRenderbufferParameteriv", new Counters()),
            java.util.Map.entry("glGetSamplerParameterIi", new Counters()),
            java.util.Map.entry("glGetSamplerParameterIiv", new Counters()),
            java.util.Map.entry("glGetSamplerParameterIui", new Counters()),
            java.util.Map.entry("glGetSamplerParameterIuiv", new Counters()),
            java.util.Map.entry("glGetSamplerParameterf", new Counters()),
            java.util.Map.entry("glGetSamplerParameterfv", new Counters()),
            java.util.Map.entry("glGetSamplerParameteri", new Counters()),
            java.util.Map.entry("glGetSamplerParameteriv", new Counters()),
            java.util.Map.entry("glGetShaderSource", new Counters()),
            java.util.Map.entry("glGetShaderiv", new Counters()),
            java.util.Map.entry("glGetString", new Counters()),
            java.util.Map.entry("glGetStringi", new Counters()),
            java.util.Map.entry("glGetSynci", new Counters()),
            java.util.Map.entry("glGetSynciv", new Counters()),
            java.util.Map.entry("glGetTexImage", new Counters()),
            java.util.Map.entry("glGetTexLevelParameterf", new Counters()),
            java.util.Map.entry("glGetTexLevelParameterfv", new Counters()),
            java.util.Map.entry("glGetTexLevelParameteri", new Counters()),
            java.util.Map.entry("glGetTexLevelParameteriv", new Counters()),
            java.util.Map.entry("glGetTexParameterIi", new Counters()),
            java.util.Map.entry("glGetTexParameterIiv", new Counters()),
            java.util.Map.entry("glGetTexParameterIui", new Counters()),
            java.util.Map.entry("glGetTexParameterIuiv", new Counters()),
            java.util.Map.entry("glGetTexParameterf", new Counters()),
            java.util.Map.entry("glGetTexParameterfv", new Counters()),
            java.util.Map.entry("glGetTexParameteri", new Counters()),
            java.util.Map.entry("glGetTexParameteriv", new Counters()),
            java.util.Map.entry("glGetTextureImage", new Counters()),
            java.util.Map.entry("glGetTextureLevelParameteri", new Counters()),
            java.util.Map.entry("glGetTextureParameteri", new Counters()),
            java.util.Map.entry("glGetUniformBlockIndex", new Counters()),
            java.util.Map.entry("glGetUniformIndices", new Counters()),
            java.util.Map.entry("glGetUniformf", new Counters()),
            java.util.Map.entry("glGetUniformfv", new Counters()),
            java.util.Map.entry("glGetUniformi", new Counters()),
            java.util.Map.entry("glGetUniformiv", new Counters()),
            java.util.Map.entry("glGetUniformui", new Counters()),
            java.util.Map.entry("glGetUniformuiv", new Counters()),
            java.util.Map.entry("glGetVertexAttribIi", new Counters()),
            java.util.Map.entry("glGetVertexAttribIiv", new Counters()),
            java.util.Map.entry("glGetVertexAttribIui", new Counters()),
            java.util.Map.entry("glGetVertexAttribIuiv", new Counters()),
            java.util.Map.entry("glGetVertexAttribPointer", new Counters()),
            java.util.Map.entry("glGetVertexAttribPointerv", new Counters()),
            java.util.Map.entry("glGetVertexAttribdv", new Counters()),
            java.util.Map.entry("glGetVertexAttribfv", new Counters()),
            java.util.Map.entry("glGetVertexAttribi", new Counters()),
            java.util.Map.entry("glGetVertexAttribiv", new Counters()),
            java.util.Map.entry("glHint", new Counters()),
            java.util.Map.entry("glInvalidateBufferSubData", new Counters()),
            java.util.Map.entry("glInvalidateFramebuffer", new Counters()),
            java.util.Map.entry("glIsBuffer", new Counters()),
            java.util.Map.entry("glIsEnabled", new Counters()),
            java.util.Map.entry("glIsEnabledi", new Counters()),
            java.util.Map.entry("glIsFramebuffer", new Counters()),
            java.util.Map.entry("glIsProgram", new Counters()),
            java.util.Map.entry("glIsQuery", new Counters()),
            java.util.Map.entry("glIsRenderbuffer", new Counters()),
            java.util.Map.entry("glIsSampler", new Counters()),
            java.util.Map.entry("glIsShader", new Counters()),
            java.util.Map.entry("glIsSync", new Counters()),
            java.util.Map.entry("glIsTexture", new Counters()),
            java.util.Map.entry("glIsVertexArray", new Counters()),
            java.util.Map.entry("glLineWidth", new Counters()),
            java.util.Map.entry("glLoadIdentity", new Counters()),
            java.util.Map.entry("glLoadMatrixf", new Counters()),
            java.util.Map.entry("glMapBuffer", new Counters()),
            java.util.Map.entry("glMapBufferRange", new Counters()),
            java.util.Map.entry("glMapNamedBuffer", new Counters()),
            java.util.Map.entry("glMapNamedBufferRange", new Counters()),
            java.util.Map.entry("glMatrixMode", new Counters()),
            java.util.Map.entry("glMultMatrixf", new Counters()),
            java.util.Map.entry("glMultiDrawArrays", new Counters()),
            java.util.Map.entry("glMultiDrawArraysIndirect", new Counters()),
            java.util.Map.entry("glMultiDrawElements", new Counters()),
            java.util.Map.entry("glMultiDrawElementsBaseVertex", new Counters()),
            java.util.Map.entry("glMultiDrawElementsIndirect", new Counters()),
            java.util.Map.entry("glNamedBufferData", new Counters()),
            java.util.Map.entry("glNamedBufferStorage", new Counters()),
            java.util.Map.entry("glNamedBufferSubData", new Counters()),
            java.util.Map.entry("glObjectLabel", new Counters()),
            java.util.Map.entry("glOrtho", new Counters()),
            java.util.Map.entry("glPixelStoref", new Counters()),
            java.util.Map.entry("glPixelStorei", new Counters()),
            java.util.Map.entry("glPointParameterf", new Counters()),
            java.util.Map.entry("glPointParameterfv", new Counters()),
            java.util.Map.entry("glPointParameteri", new Counters()),
            java.util.Map.entry("glPointParameteriv", new Counters()),
            java.util.Map.entry("glPointSize", new Counters()),
            java.util.Map.entry("glPolygonMode", new Counters()),
            java.util.Map.entry("glPolygonOffset", new Counters()),
            java.util.Map.entry("glPopDebugGroup", new Counters()),
            java.util.Map.entry("glPopMatrix", new Counters()),
            java.util.Map.entry("glPrimitiveRestartIndex", new Counters()),
            java.util.Map.entry("glProvokingVertex", new Counters()),
            java.util.Map.entry("glPushDebugGroup", new Counters()),
            java.util.Map.entry("glPushMatrix", new Counters()),
            java.util.Map.entry("glQueryCounter", new Counters()),
            java.util.Map.entry("glReadBuffer", new Counters()),
            java.util.Map.entry("glRenderbufferStorage", new Counters()),
            java.util.Map.entry("glRenderbufferStorageMultisample", new Counters()),
            java.util.Map.entry("glRotated", new Counters()),
            java.util.Map.entry("glRotatef", new Counters()),
            java.util.Map.entry("glSampleCoverage", new Counters()),
            java.util.Map.entry("glSampleMaski", new Counters()),
            java.util.Map.entry("glSamplerParameterIiv", new Counters()),
            java.util.Map.entry("glSamplerParameterIuiv", new Counters()),
            java.util.Map.entry("glSamplerParameterf", new Counters()),
            java.util.Map.entry("glSamplerParameterfv", new Counters()),
            java.util.Map.entry("glSamplerParameteri", new Counters()),
            java.util.Map.entry("glSamplerParameteriv", new Counters()),
            java.util.Map.entry("glScaled", new Counters()),
            java.util.Map.entry("glScalef", new Counters()),
            java.util.Map.entry("glShaderBinary", new Counters()),
            java.util.Map.entry("glShaderSource", new Counters()),
            java.util.Map.entry("glShaderStorageBlockBinding", new Counters()),
            java.util.Map.entry("glSpecializeShader", new Counters()),
            java.util.Map.entry("glSpecializeShaderARB", new Counters()),
            java.util.Map.entry("glStencilFunc", new Counters()),
            java.util.Map.entry("glStencilFuncSeparate", new Counters()),
            java.util.Map.entry("glStencilMask", new Counters()),
            java.util.Map.entry("glStencilMaskSeparate", new Counters()),
            java.util.Map.entry("glStencilOp", new Counters()),
            java.util.Map.entry("glStencilOpSeparate", new Counters()),
            java.util.Map.entry("glTexBuffer", new Counters()),
            java.util.Map.entry("glTexImage1D", new Counters()),
            java.util.Map.entry("glTexImage2D", new Counters()),
            java.util.Map.entry("glTexImage3D", new Counters()),
            java.util.Map.entry("glTexParameterIi", new Counters()),
            java.util.Map.entry("glTexParameterIiv", new Counters()),
            java.util.Map.entry("glTexParameterIui", new Counters()),
            java.util.Map.entry("glTexParameterIuiv", new Counters()),
            java.util.Map.entry("glTexParameterf", new Counters()),
            java.util.Map.entry("glTexParameterfv", new Counters()),
            java.util.Map.entry("glTexParameteri", new Counters()),
            java.util.Map.entry("glTexParameteriv", new Counters()),
            java.util.Map.entry("glTexStorage2D", new Counters()),
            java.util.Map.entry("glTexSubImage1D", new Counters()),
            java.util.Map.entry("glTexSubImage2D", new Counters()),
            java.util.Map.entry("glTexSubImage3D", new Counters()),
            java.util.Map.entry("glTextureBarrier", new Counters()),
            java.util.Map.entry("glTextureBarrierNV", new Counters()),
            java.util.Map.entry("glTextureParameteri", new Counters()),
            java.util.Map.entry("glTextureParameteriv", new Counters()),
            java.util.Map.entry("glTextureStorage2D", new Counters()),
            java.util.Map.entry("glTextureSubImage2D", new Counters()),
            java.util.Map.entry("glTranslated", new Counters()),
            java.util.Map.entry("glTranslatef", new Counters()),
            java.util.Map.entry("glUniform1dv", new Counters()),
            java.util.Map.entry("glUniform1fv", new Counters()),
            java.util.Map.entry("glUniform1iv", new Counters()),
            java.util.Map.entry("glUniform1ui", new Counters()),
            java.util.Map.entry("glUniform1uiv", new Counters()),
            java.util.Map.entry("glUniform2dv", new Counters()),
            java.util.Map.entry("glUniform2fv", new Counters()),
            java.util.Map.entry("glUniform2iv", new Counters()),
            java.util.Map.entry("glUniform2ui", new Counters()),
            java.util.Map.entry("glUniform2uiv", new Counters()),
            java.util.Map.entry("glUniform3dv", new Counters()),
            java.util.Map.entry("glUniform3fv", new Counters()),
            java.util.Map.entry("glUniform3iv", new Counters()),
            java.util.Map.entry("glUniform3ui", new Counters()),
            java.util.Map.entry("glUniform3uiv", new Counters()),
            java.util.Map.entry("glUniform4dv", new Counters()),
            java.util.Map.entry("glUniform4fv", new Counters()),
            java.util.Map.entry("glUniform4iv", new Counters()),
            java.util.Map.entry("glUniform4ui", new Counters()),
            java.util.Map.entry("glUniform4uiv", new Counters()),
            java.util.Map.entry("glUniformBlockBinding", new Counters()),
            java.util.Map.entry("glUniformMatrix2dv", new Counters()),
            java.util.Map.entry("glUniformMatrix2x3dv", new Counters()),
            java.util.Map.entry("glUniformMatrix2x3fv", new Counters()),
            java.util.Map.entry("glUniformMatrix2x4dv", new Counters()),
            java.util.Map.entry("glUniformMatrix2x4fv", new Counters()),
            java.util.Map.entry("glUniformMatrix3dv", new Counters()),
            java.util.Map.entry("glUniformMatrix3fv", new Counters()),
            java.util.Map.entry("glUniformMatrix3x2dv", new Counters()),
            java.util.Map.entry("glUniformMatrix3x2fv", new Counters()),
            java.util.Map.entry("glUniformMatrix3x4dv", new Counters()),
            java.util.Map.entry("glUniformMatrix3x4fv", new Counters()),
            java.util.Map.entry("glUniformMatrix4dv", new Counters()),
            java.util.Map.entry("glUniformMatrix4x2dv", new Counters()),
            java.util.Map.entry("glUniformMatrix4x2fv", new Counters()),
            java.util.Map.entry("glUniformMatrix4x3dv", new Counters()),
            java.util.Map.entry("glUniformMatrix4x3fv", new Counters()),
            java.util.Map.entry("glUnmapBuffer", new Counters()),
            java.util.Map.entry("glUnmapNamedBuffer", new Counters()),
            java.util.Map.entry("glValidateProgram", new Counters()),
            java.util.Map.entry("glVertexArrayAttribBinding", new Counters()),
            java.util.Map.entry("glVertexArrayAttribFormat", new Counters()),
            java.util.Map.entry("glVertexArrayAttribIFormat", new Counters()),
            java.util.Map.entry("glVertexArrayBindingDivisor", new Counters()),
            java.util.Map.entry("glVertexArrayElementBuffer", new Counters()),
            java.util.Map.entry("glVertexArrayVertexBuffer", new Counters()),
            java.util.Map.entry("glVertexArrayVertexBuffers", new Counters()),
            java.util.Map.entry("glVertexAttrib1d", new Counters()),
            java.util.Map.entry("glVertexAttrib1dv", new Counters()),
            java.util.Map.entry("glVertexAttrib1f", new Counters()),
            java.util.Map.entry("glVertexAttrib1fv", new Counters()),
            java.util.Map.entry("glVertexAttrib1s", new Counters()),
            java.util.Map.entry("glVertexAttrib1sv", new Counters()),
            java.util.Map.entry("glVertexAttrib2d", new Counters()),
            java.util.Map.entry("glVertexAttrib2dv", new Counters()),
            java.util.Map.entry("glVertexAttrib2f", new Counters()),
            java.util.Map.entry("glVertexAttrib2fv", new Counters()),
            java.util.Map.entry("glVertexAttrib2s", new Counters()),
            java.util.Map.entry("glVertexAttrib2sv", new Counters()),
            java.util.Map.entry("glVertexAttrib3d", new Counters()),
            java.util.Map.entry("glVertexAttrib3dv", new Counters()),
            java.util.Map.entry("glVertexAttrib3f", new Counters()),
            java.util.Map.entry("glVertexAttrib3fv", new Counters()),
            java.util.Map.entry("glVertexAttrib3s", new Counters()),
            java.util.Map.entry("glVertexAttrib3sv", new Counters()),
            java.util.Map.entry("glVertexAttrib4Nbv", new Counters()),
            java.util.Map.entry("glVertexAttrib4Niv", new Counters()),
            java.util.Map.entry("glVertexAttrib4Nsv", new Counters()),
            java.util.Map.entry("glVertexAttrib4Nub", new Counters()),
            java.util.Map.entry("glVertexAttrib4Nubv", new Counters()),
            java.util.Map.entry("glVertexAttrib4Nuiv", new Counters()),
            java.util.Map.entry("glVertexAttrib4Nusv", new Counters()),
            java.util.Map.entry("glVertexAttrib4bv", new Counters()),
            java.util.Map.entry("glVertexAttrib4d", new Counters()),
            java.util.Map.entry("glVertexAttrib4dv", new Counters()),
            java.util.Map.entry("glVertexAttrib4f", new Counters()),
            java.util.Map.entry("glVertexAttrib4fv", new Counters()),
            java.util.Map.entry("glVertexAttrib4iv", new Counters()),
            java.util.Map.entry("glVertexAttrib4s", new Counters()),
            java.util.Map.entry("glVertexAttrib4sv", new Counters()),
            java.util.Map.entry("glVertexAttrib4ubv", new Counters()),
            java.util.Map.entry("glVertexAttrib4uiv", new Counters()),
            java.util.Map.entry("glVertexAttrib4usv", new Counters()),
            java.util.Map.entry("glVertexAttribBinding", new Counters()),
            java.util.Map.entry("glVertexAttribDivisor", new Counters()),
            java.util.Map.entry("glVertexAttribDivisorARB", new Counters()),
            java.util.Map.entry("glVertexAttribFormat", new Counters()),
            java.util.Map.entry("glVertexAttribI1i", new Counters()),
            java.util.Map.entry("glVertexAttribI1iv", new Counters()),
            java.util.Map.entry("glVertexAttribI1ui", new Counters()),
            java.util.Map.entry("glVertexAttribI1uiv", new Counters()),
            java.util.Map.entry("glVertexAttribI2i", new Counters()),
            java.util.Map.entry("glVertexAttribI2iv", new Counters()),
            java.util.Map.entry("glVertexAttribI2ui", new Counters()),
            java.util.Map.entry("glVertexAttribI2uiv", new Counters()),
            java.util.Map.entry("glVertexAttribI3i", new Counters()),
            java.util.Map.entry("glVertexAttribI3iv", new Counters()),
            java.util.Map.entry("glVertexAttribI3ui", new Counters()),
            java.util.Map.entry("glVertexAttribI3uiv", new Counters()),
            java.util.Map.entry("glVertexAttribI4bv", new Counters()),
            java.util.Map.entry("glVertexAttribI4i", new Counters()),
            java.util.Map.entry("glVertexAttribI4iv", new Counters()),
            java.util.Map.entry("glVertexAttribI4sv", new Counters()),
            java.util.Map.entry("glVertexAttribI4ubv", new Counters()),
            java.util.Map.entry("glVertexAttribI4ui", new Counters()),
            java.util.Map.entry("glVertexAttribI4uiv", new Counters()),
            java.util.Map.entry("glVertexAttribI4usv", new Counters()),
            java.util.Map.entry("glVertexAttribIFormat", new Counters()),
            java.util.Map.entry("glVertexAttribIPointer", new Counters()),
            java.util.Map.entry("glVertexAttribP1ui", new Counters()),
            java.util.Map.entry("glVertexAttribP1uiv", new Counters()),
            java.util.Map.entry("glVertexAttribP2ui", new Counters()),
            java.util.Map.entry("glVertexAttribP2uiv", new Counters()),
            java.util.Map.entry("glVertexAttribP3ui", new Counters()),
            java.util.Map.entry("glVertexAttribP3uiv", new Counters()),
            java.util.Map.entry("glVertexAttribP4ui", new Counters()),
            java.util.Map.entry("glVertexAttribP4uiv", new Counters()),
            java.util.Map.entry("glVertexAttribPointer", new Counters()),
            java.util.Map.entry("glVertexBindingDivisor", new Counters()),
            java.util.Map.entry("glViewport", new Counters()),
            java.util.Map.entry("glWaitSync", new Counters()),
            java.util.Map.entry("nglBindAttribLocation", new Counters()),
            java.util.Map.entry("nglBindFragDataLocation", new Counters()),
            java.util.Map.entry("nglBindFragDataLocationIndexed", new Counters()),
            java.util.Map.entry("nglBufferData", new Counters()),
            java.util.Map.entry("nglBufferStorage", new Counters()),
            java.util.Map.entry("nglBufferSubData", new Counters()),
            java.util.Map.entry("nglClearBufferfv", new Counters()),
            java.util.Map.entry("nglClearBufferiv", new Counters()),
            java.util.Map.entry("nglClearBufferuiv", new Counters()),
            java.util.Map.entry("nglClientWaitSync", new Counters()),
            java.util.Map.entry("nglCompressedTexImage1D", new Counters()),
            java.util.Map.entry("nglCompressedTexImage2D", new Counters()),
            java.util.Map.entry("nglCompressedTexImage3D", new Counters()),
            java.util.Map.entry("nglCompressedTexSubImage1D", new Counters()),
            java.util.Map.entry("nglCompressedTexSubImage2D", new Counters()),
            java.util.Map.entry("nglCompressedTexSubImage3D", new Counters()),
            java.util.Map.entry("nglCreateBuffers", new Counters()),
            java.util.Map.entry("nglCreateVertexArrays", new Counters()),
            java.util.Map.entry("nglDeleteBuffers", new Counters()),
            java.util.Map.entry("nglDeleteFramebuffers", new Counters()),
            java.util.Map.entry("nglDeleteQueries", new Counters()),
            java.util.Map.entry("nglDeleteRenderbuffers", new Counters()),
            java.util.Map.entry("nglDeleteSamplers", new Counters()),
            java.util.Map.entry("nglDeleteSync", new Counters()),
            java.util.Map.entry("nglDeleteTextures", new Counters()),
            java.util.Map.entry("nglDeleteVertexArrays", new Counters()),
            java.util.Map.entry("nglDrawArraysIndirect", new Counters()),
            java.util.Map.entry("nglDrawBuffers", new Counters()),
            java.util.Map.entry("nglDrawElements", new Counters()),
            java.util.Map.entry("nglDrawElementsBaseVertex", new Counters()),
            java.util.Map.entry("nglDrawElementsIndirect", new Counters()),
            java.util.Map.entry("nglDrawElementsInstanced", new Counters()),
            java.util.Map.entry("nglDrawElementsInstancedBaseInstance", new Counters()),
            java.util.Map.entry("nglDrawElementsInstancedBaseVertex", new Counters()),
            java.util.Map.entry("nglDrawElementsInstancedBaseVertexBaseInstance", new Counters()),
            java.util.Map.entry("nglDrawRangeElements", new Counters()),
            java.util.Map.entry("nglDrawRangeElementsBaseVertex", new Counters()),
            java.util.Map.entry("nglGenBuffers", new Counters()),
            java.util.Map.entry("nglGenFramebuffers", new Counters()),
            java.util.Map.entry("nglGenQueries", new Counters()),
            java.util.Map.entry("nglGenRenderbuffers", new Counters()),
            java.util.Map.entry("nglGenSamplers", new Counters()),
            java.util.Map.entry("nglGenTextures", new Counters()),
            java.util.Map.entry("nglGenVertexArrays", new Counters()),
            java.util.Map.entry("nglGetActiveAttrib", new Counters()),
            java.util.Map.entry("nglGetActiveUniform", new Counters()),
            java.util.Map.entry("nglGetActiveUniformBlockName", new Counters()),
            java.util.Map.entry("nglGetActiveUniformBlockiv", new Counters()),
            java.util.Map.entry("nglGetActiveUniformName", new Counters()),
            java.util.Map.entry("nglGetActiveUniformsiv", new Counters()),
            java.util.Map.entry("nglGetAttachedShaders", new Counters()),
            java.util.Map.entry("nglGetAttribLocation", new Counters()),
            java.util.Map.entry("nglGetBooleani_v", new Counters()),
            java.util.Map.entry("nglGetBooleanv", new Counters()),
            java.util.Map.entry("nglGetBufferParameteri64v", new Counters()),
            java.util.Map.entry("nglGetBufferParameteriv", new Counters()),
            java.util.Map.entry("nglGetBufferPointerv", new Counters()),
            java.util.Map.entry("nglGetBufferSubData", new Counters()),
            java.util.Map.entry("nglGetCompressedTexImage", new Counters()),
            java.util.Map.entry("nglGetDoublev", new Counters()),
            java.util.Map.entry("nglGetFloatv", new Counters()),
            java.util.Map.entry("nglGetFragDataIndex", new Counters()),
            java.util.Map.entry("nglGetFragDataLocation", new Counters()),
            java.util.Map.entry("nglGetFramebufferAttachmentParameteriv", new Counters()),
            java.util.Map.entry("nglGetInteger64i_v", new Counters()),
            java.util.Map.entry("nglGetInteger64v", new Counters()),
            java.util.Map.entry("nglGetIntegeri_v", new Counters()),
            java.util.Map.entry("nglGetIntegerv", new Counters()),
            java.util.Map.entry("nglGetMultisamplefv", new Counters()),
            java.util.Map.entry("nglGetNamedBufferParameteri64v", new Counters()),
            java.util.Map.entry("nglGetNamedBufferParameteriv", new Counters()),
            java.util.Map.entry("nglGetNamedBufferSubData", new Counters()),
            java.util.Map.entry("nglGetPointerv", new Counters()),
            java.util.Map.entry("nglGetProgramInfoLog", new Counters()),
            java.util.Map.entry("nglGetProgramiv", new Counters()),
            java.util.Map.entry("nglGetQueryObjecti64v", new Counters()),
            java.util.Map.entry("nglGetQueryObjectiv", new Counters()),
            java.util.Map.entry("nglGetQueryObjectui64v", new Counters()),
            java.util.Map.entry("nglGetQueryObjectuiv", new Counters()),
            java.util.Map.entry("nglGetQueryiv", new Counters()),
            java.util.Map.entry("nglGetRenderbufferParameteriv", new Counters()),
            java.util.Map.entry("nglGetSamplerParameterIiv", new Counters()),
            java.util.Map.entry("nglGetSamplerParameterIuiv", new Counters()),
            java.util.Map.entry("nglGetSamplerParameterfv", new Counters()),
            java.util.Map.entry("nglGetSamplerParameteriv", new Counters()),
            java.util.Map.entry("nglGetShaderInfoLog", new Counters()),
            java.util.Map.entry("nglGetShaderSource", new Counters()),
            java.util.Map.entry("nglGetShaderiv", new Counters()),
            java.util.Map.entry("nglGetString", new Counters()),
            java.util.Map.entry("nglGetStringi", new Counters()),
            java.util.Map.entry("nglGetSynciv", new Counters()),
            java.util.Map.entry("nglGetTexImage", new Counters()),
            java.util.Map.entry("nglGetTexLevelParameterfv", new Counters()),
            java.util.Map.entry("nglGetTexLevelParameteriv", new Counters()),
            java.util.Map.entry("nglGetTexParameterIiv", new Counters()),
            java.util.Map.entry("nglGetTexParameterIuiv", new Counters()),
            java.util.Map.entry("nglGetTexParameterfv", new Counters()),
            java.util.Map.entry("nglGetTexParameteriv", new Counters()),
            java.util.Map.entry("nglGetUniformBlockIndex", new Counters()),
            java.util.Map.entry("nglGetUniformIndices", new Counters()),
            java.util.Map.entry("nglGetUniformLocation", new Counters()),
            java.util.Map.entry("nglGetUniformfv", new Counters()),
            java.util.Map.entry("nglGetUniformiv", new Counters()),
            java.util.Map.entry("nglGetUniformuiv", new Counters()),
            java.util.Map.entry("nglGetVertexAttribIiv", new Counters()),
            java.util.Map.entry("nglGetVertexAttribIuiv", new Counters()),
            java.util.Map.entry("nglGetVertexAttribPointerv", new Counters()),
            java.util.Map.entry("nglGetVertexAttribdv", new Counters()),
            java.util.Map.entry("nglGetVertexAttribfv", new Counters()),
            java.util.Map.entry("nglGetVertexAttribiv", new Counters()),
            java.util.Map.entry("nglIsSync", new Counters()),
            java.util.Map.entry("nglMapBuffer", new Counters()),
            java.util.Map.entry("nglMapBufferRange", new Counters()),
            java.util.Map.entry("nglMapNamedBuffer", new Counters()),
            java.util.Map.entry("nglMapNamedBufferRange", new Counters()),
            java.util.Map.entry("nglMultiDrawArrays", new Counters()),
            java.util.Map.entry("nglMultiDrawArraysIndirect", new Counters()),
            java.util.Map.entry("nglMultiDrawElements", new Counters()),
            java.util.Map.entry("nglMultiDrawElementsBaseVertex", new Counters()),
            java.util.Map.entry("nglMultiDrawElementsIndirect", new Counters()),
            java.util.Map.entry("nglNamedBufferData", new Counters()),
            java.util.Map.entry("nglNamedBufferStorage", new Counters()),
            java.util.Map.entry("nglNamedBufferSubData", new Counters()),
            java.util.Map.entry("nglObjectLabel", new Counters()),
            java.util.Map.entry("nglPointParameterfv", new Counters()),
            java.util.Map.entry("nglPointParameteriv", new Counters()),
            java.util.Map.entry("nglReadPixels", new Counters()),
            java.util.Map.entry("nglSamplerParameterIiv", new Counters()),
            java.util.Map.entry("nglSamplerParameterIuiv", new Counters()),
            java.util.Map.entry("nglSamplerParameterfv", new Counters()),
            java.util.Map.entry("nglSamplerParameteriv", new Counters()),
            java.util.Map.entry("nglTexImage1D", new Counters()),
            java.util.Map.entry("nglTexImage2D", new Counters()),
            java.util.Map.entry("nglTexImage3D", new Counters()),
            java.util.Map.entry("nglTexParameterIiv", new Counters()),
            java.util.Map.entry("nglTexParameterIuiv", new Counters()),
            java.util.Map.entry("nglTexParameterfv", new Counters()),
            java.util.Map.entry("nglTexParameteriv", new Counters()),
            java.util.Map.entry("nglTexSubImage1D", new Counters()),
            java.util.Map.entry("nglTexSubImage2D", new Counters()),
            java.util.Map.entry("nglTexSubImage3D", new Counters()),
            java.util.Map.entry("nglUniform1dv", new Counters()),
            java.util.Map.entry("nglUniform1fv", new Counters()),
            java.util.Map.entry("nglUniform1iv", new Counters()),
            java.util.Map.entry("nglUniform1uiv", new Counters()),
            java.util.Map.entry("nglUniform2dv", new Counters()),
            java.util.Map.entry("nglUniform2fv", new Counters()),
            java.util.Map.entry("nglUniform2iv", new Counters()),
            java.util.Map.entry("nglUniform2uiv", new Counters()),
            java.util.Map.entry("nglUniform3dv", new Counters()),
            java.util.Map.entry("nglUniform3fv", new Counters()),
            java.util.Map.entry("nglUniform3iv", new Counters()),
            java.util.Map.entry("nglUniform3uiv", new Counters()),
            java.util.Map.entry("nglUniform4dv", new Counters()),
            java.util.Map.entry("nglUniform4fv", new Counters()),
            java.util.Map.entry("nglUniform4iv", new Counters()),
            java.util.Map.entry("nglUniform4uiv", new Counters()),
            java.util.Map.entry("nglUniformMatrix2dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix2fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix2x3dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix2x3fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix2x4dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix2x4fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix3dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix3fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix3x2dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix3x2fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix3x4dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix3x4fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix4dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix4fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix4x2dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix4x2fv", new Counters()),
            java.util.Map.entry("nglUniformMatrix4x3dv", new Counters()),
            java.util.Map.entry("nglUniformMatrix4x3fv", new Counters()),
            java.util.Map.entry("nglVertexArrayVertexBuffers", new Counters()),
            java.util.Map.entry("nglVertexAttrib1dv", new Counters()),
            java.util.Map.entry("nglVertexAttrib1fv", new Counters()),
            java.util.Map.entry("nglVertexAttrib1sv", new Counters()),
            java.util.Map.entry("nglVertexAttrib2dv", new Counters()),
            java.util.Map.entry("nglVertexAttrib2fv", new Counters()),
            java.util.Map.entry("nglVertexAttrib2sv", new Counters()),
            java.util.Map.entry("nglVertexAttrib3dv", new Counters()),
            java.util.Map.entry("nglVertexAttrib3fv", new Counters()),
            java.util.Map.entry("nglVertexAttrib3sv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4Nbv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4Niv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4Nsv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4Nubv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4Nuiv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4Nusv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4bv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4dv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4fv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4iv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4sv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4ubv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4uiv", new Counters()),
            java.util.Map.entry("nglVertexAttrib4usv", new Counters()),
            java.util.Map.entry("nglVertexAttribI1iv", new Counters()),
            java.util.Map.entry("nglVertexAttribI1uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribI2iv", new Counters()),
            java.util.Map.entry("nglVertexAttribI2uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribI3iv", new Counters()),
            java.util.Map.entry("nglVertexAttribI3uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribI4bv", new Counters()),
            java.util.Map.entry("nglVertexAttribI4iv", new Counters()),
            java.util.Map.entry("nglVertexAttribI4sv", new Counters()),
            java.util.Map.entry("nglVertexAttribI4ubv", new Counters()),
            java.util.Map.entry("nglVertexAttribI4uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribI4usv", new Counters()),
            java.util.Map.entry("nglVertexAttribIPointer", new Counters()),
            java.util.Map.entry("nglVertexAttribP1uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribP2uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribP3uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribP4uiv", new Counters()),
            java.util.Map.entry("nglVertexAttribPointer", new Counters()),
            java.util.Map.entry("nglWaitSync", new Counters())
            // END generated core counters
    );
    private static final Set<String> REPORTED_REASONS = ConcurrentHashMap.newKeySet();

    private GlCallsiteDispatch() {
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        if (COUNTERS) BIND.entered.incrementAndGet();
        if (canDispatch("glBindFramebuffer", false)) {
            try {
                GlCompatFunctions.bindFramebuffer(target, framebuffer);
            } catch (RuntimeException e) {
                recordFault("glBindFramebuffer", e);
            }
        }
    }

    public static int glCheckFramebufferStatus(int target) {
        if (COUNTERS) STATUS.entered.incrementAndGet();
        if (canDispatch("glCheckFramebufferStatus", false)) {
            try {
                return GlCompatFunctions.checkFramebufferStatus(target);
            } catch (RuntimeException e) {
                recordFault("glCheckFramebufferStatus", e);
            }
        }
        return 0;
    }

    public static void glScissor(int x, int y, int width, int height) {
        if (COUNTERS) SCISSOR.entered.incrementAndGet();
        if (canDispatch("glScissor", false)) {
            try {
                GlCompatFunctions.scissor(x, y, width, height);
            } catch (RuntimeException e) {
                recordFault("glScissor", e);
            }
        }
    }

    public static void glEnable(int cap) {
        enter("glEnable");
        try {
            GlCompatFunctions.enable(cap);
        } catch (RuntimeException | LinkageError failure) {
            fault("glEnable", failure);
            throw failure;
        }
    }

    public static void glDisable(int cap) {
        enter("glDisable");
        try {
            GlCompatFunctions.disable(cap);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDisable", failure);
            throw failure;
        }
    }

    public static void glLogicOp(int operation) {
        enter("glLogicOp");
        try {
            VRenderSystem.logicOp(operation);
        } catch (RuntimeException | LinkageError failure) {
            fault("glLogicOp", failure);
            throw failure;
        }
    }

    public static int glCreateShader(int type) {
        enter("glCreateShader");
        try {
            return GlProgramRuntime.glCreateShader(type);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateShader", failure);
            throw failure;
        }
    }

    public static void nglShaderSource(int shader, int count, long strings, long lengths) {
        enter("nglShaderSource");
        try {
            GlCoreFunctions.nglShaderSource(shader, count, strings, lengths);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglShaderSource", failure);
            throw failure;
        }
    }

    public static void glCompileShader(int shader) {
        enter("glCompileShader");
        try {
            GlProgramRuntime.glCompileShader(shader);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompileShader", failure);
            throw failure;
        }
    }

    public static int glGetShaderi(int shader, int pname) {
        enter("glGetShaderi");
        try {
            return GlCoreFunctions.glGetShaderi(shader, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderi", failure);
            throw failure;
        }
    }

    public static String glGetShaderInfoLog(int shader, int maxLength) {
        enter("glGetShaderInfoLog");
        try {
            return GlCoreFunctions.glGetShaderInfoLog(shader, maxLength);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderInfoLog", failure);
            throw failure;
        }
    }

    public static void glDeleteShader(int shader) {
        enter("glDeleteShader");
        try {
            GlProgramRuntime.glDeleteShader(shader);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteShader", failure);
            throw failure;
        }
    }

    public static void glAttachShader(int program, int shader) {
        enter("glAttachShader");
        try {
            GlProgramRuntime.glAttachShader(program, shader);
        } catch (RuntimeException | LinkageError failure) {
            fault("glAttachShader", failure);
            throw failure;
        }
    }

    public static int glCreateProgram() {
        enter("glCreateProgram");
        try {
            return GlProgramRuntime.glCreateProgram();
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateProgram", failure);
            throw failure;
        }
    }

    public static void glLinkProgram(int program) {
        enter("glLinkProgram");
        try {
            GlProgramRuntime.glLinkProgram(program);
        } catch (RuntimeException | LinkageError failure) {
            fault("glLinkProgram", failure);
            throw failure;
        }
    }

    public static int glGetProgrami(int program, int pname) {
        enter("glGetProgrami");
        try {
            return GlCoreFunctions.glGetProgrami(program, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgrami", failure);
            throw failure;
        }
    }

    public static String glGetProgramInfoLog(int program, int maxLength) {
        enter("glGetProgramInfoLog");
        try {
            return GlCoreFunctions.glGetProgramInfoLog(program, maxLength);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramInfoLog", failure);
            throw failure;
        }
    }

    public static void glUseProgram(int program) {
        enter("glUseProgram");
        try {
            GlProgramRuntime.glUseProgram(program);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUseProgram", failure);
            throw failure;
        }
    }

    public static void glDeleteProgram(int program) {
        enter("glDeleteProgram");
        try {
            GlProgramRuntime.glDeleteProgram(program);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteProgram", failure);
            throw failure;
        }
    }

    public static int glGetUniformLocation(int program, CharSequence name) {
        enter("glGetUniformLocation");
        try {
            return GlCoreFunctions.glGetUniformLocation(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformLocation", failure);
            throw failure;
        }
    }

    public static void glUniform1f(int location, float v0) {
        enter("glUniform1f");
        try {
            GlCoreFunctions.glUniform1f(location, v0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1f", failure);
            throw failure;
        }
    }

    public static void glUniform2f(int location, float v0, float v1) {
        enter("glUniform2f");
        try {
            GlCoreFunctions.glUniform2f(location, v0, v1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2f", failure);
            throw failure;
        }
    }

    public static void glUniform3f(int location, float v0, float v1, float v2) {
        enter("glUniform3f");
        try {
            GlCoreFunctions.glUniform3f(location, v0, v1, v2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3f", failure);
            throw failure;
        }
    }

    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        enter("glUniform4f");
        try {
            GlCoreFunctions.glUniform4f(location, v0, v1, v2, v3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4f", failure);
            throw failure;
        }
    }

    public static void glUniform1i(int location, int v0) {
        enter("glUniform1i");
        try {
            GlCoreFunctions.glUniform1i(location, v0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1i", failure);
            throw failure;
        }
    }

    public static void glUniform2i(int location, int v0, int v1) {
        enter("glUniform2i");
        try {
            GlCoreFunctions.glUniform2i(location, v0, v1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2i", failure);
            throw failure;
        }
    }

    public static void glUniform3i(int location, int v0, int v1, int v2) {
        enter("glUniform3i");
        try {
            GlCoreFunctions.glUniform3i(location, v0, v1, v2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3i", failure);
            throw failure;
        }
    }

    public static void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        enter("glUniform4i");
        try {
            GlCoreFunctions.glUniform4i(location, v0, v1, v2, v3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4i", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2fv(int location, boolean transpose, java.nio.FloatBuffer values) {
        enter("glUniformMatrix2fv");
        try {
            GlCoreFunctions.glUniformMatrix2fv(location, transpose, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4fv(int location, boolean transpose, java.nio.FloatBuffer values) {
        enter("glUniformMatrix4fv");
        try {
            GlCoreFunctions.glUniformMatrix4fv(location, transpose, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4fv", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glReadPixels");
        try {
            GlDepthReadback.readPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void glGetIntegerv(int pname, java.nio.IntBuffer values) {
        enter("glGetIntegerv", isContextMetadata(pname));
        try {
            GlCoreFunctions.glGetIntegerv(pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetIntegerv", failure);
            throw failure;
        }
    }

    /**
     * Honest stand-in for LWJGL's capabilities object. Under Vulkan there is no native GL context on any thread, so
     * the real {@code GL.getCapabilities()} throws. Mods typically probe capabilities from class initialisers or mod
     * construction, on any thread, so like {@link #capability} this is pure: no render state and no service gate.
     * Boolean flag reads in redirected classes are answered by {@link #capability}; the object itself has every flag
     * false and every function address 0, so even an unrewritten read cannot claim a feature.
     */
    public static org.lwjgl.opengl.GLCapabilities getCapabilities() {
        if (COUNTERS) counters("getCapabilities").entered.incrementAndGet();
        try {
            return EmptyCapabilities.INSTANCE;
        } catch (RuntimeException | LinkageError failure) {
            recordFault("getCapabilities", failure);
            throw failure;
        }
    }

    /**
     * There is no native context to create capabilities for: a redirected class gets the same honest object as
     * {@link #getCapabilities()}, whose flags it reads through {@link #capability}.
     */
    public static org.lwjgl.opengl.GLCapabilities createCapabilities() {
        if (COUNTERS) counters("createCapabilities").entered.incrementAndGet();
        return EmptyCapabilities.INSTANCE;
    }

    /** LWJGL's own provider (the semantic provider once installed); this class is never redirected itself. */
    public static org.lwjgl.system.FunctionProvider getFunctionProvider() {
        if (COUNTERS) counters("getFunctionProvider").entered.incrementAndGet();
        return org.lwjgl.opengl.GL.getFunctionProvider();
    }

    /** Allocated without running the constructor, which needs a live context: all fields keep their zero value. */
    private static final class EmptyCapabilities {
        static final org.lwjgl.opengl.GLCapabilities INSTANCE = allocate();

        private static org.lwjgl.opengl.GLCapabilities allocate() {
            try {
                java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
                field.setAccessible(true);
                sun.misc.Unsafe unsafe = (sun.misc.Unsafe) field.get(null);
                return (org.lwjgl.opengl.GLCapabilities) unsafe.allocateInstance(org.lwjgl.opengl.GLCapabilities.class);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot create the empty GL capabilities object", failure);
            }
        }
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
    public static void nglUniform1fv(int p0, int p1, long p2) {
        enter("nglUniform1fv");
        try {
            GlCoreFunctions.nglUniform1fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform1fv", failure);
            throw failure;
        }
    }

    public static void glUniform1fv(int p0, java.nio.FloatBuffer p1) {
        enter("glUniform1fv");
        try {
            GlCoreFunctions.glUniform1fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1fv", failure);
            throw failure;
        }
    }

    public static void nglUniform2fv(int p0, int p1, long p2) {
        enter("nglUniform2fv");
        try {
            GlCoreFunctions.nglUniform2fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform2fv", failure);
            throw failure;
        }
    }

    public static void glUniform2fv(int p0, java.nio.FloatBuffer p1) {
        enter("glUniform2fv");
        try {
            GlCoreFunctions.glUniform2fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2fv", failure);
            throw failure;
        }
    }

    public static void nglUniform3fv(int p0, int p1, long p2) {
        enter("nglUniform3fv");
        try {
            GlCoreFunctions.nglUniform3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform3fv", failure);
            throw failure;
        }
    }

    public static void glUniform3fv(int p0, java.nio.FloatBuffer p1) {
        enter("glUniform3fv");
        try {
            GlCoreFunctions.glUniform3fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3fv", failure);
            throw failure;
        }
    }

    public static void nglUniform4fv(int p0, int p1, long p2) {
        enter("nglUniform4fv");
        try {
            GlCoreFunctions.nglUniform4fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform4fv", failure);
            throw failure;
        }
    }

    public static void glUniform4fv(int p0, java.nio.FloatBuffer p1) {
        enter("glUniform4fv");
        try {
            GlCoreFunctions.glUniform4fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4fv", failure);
            throw failure;
        }
    }

    public static void nglUniform1iv(int p0, int p1, long p2) {
        enter("nglUniform1iv");
        try {
            GlCoreFunctions.nglUniform1iv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform1iv", failure);
            throw failure;
        }
    }

    public static void glUniform1iv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform1iv");
        try {
            GlCoreFunctions.glUniform1iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1iv", failure);
            throw failure;
        }
    }

    public static void nglUniform2iv(int p0, int p1, long p2) {
        enter("nglUniform2iv");
        try {
            GlCoreFunctions.nglUniform2iv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform2iv", failure);
            throw failure;
        }
    }

    public static void glUniform2iv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform2iv");
        try {
            GlCoreFunctions.glUniform2iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2iv", failure);
            throw failure;
        }
    }

    public static void nglUniform3iv(int p0, int p1, long p2) {
        enter("nglUniform3iv");
        try {
            GlCoreFunctions.nglUniform3iv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform3iv", failure);
            throw failure;
        }
    }

    public static void glUniform3iv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform3iv");
        try {
            GlCoreFunctions.glUniform3iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3iv", failure);
            throw failure;
        }
    }

    public static void nglUniform4iv(int p0, int p1, long p2) {
        enter("nglUniform4iv");
        try {
            GlCoreFunctions.nglUniform4iv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform4iv", failure);
            throw failure;
        }
    }

    public static void glUniform4iv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform4iv");
        try {
            GlCoreFunctions.glUniform4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4iv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix2fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix2fv");
        try {
            GlCoreFunctions.nglUniformMatrix2fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix2fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix3fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix3fv");
        try {
            GlCoreFunctions.nglUniformMatrix3fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix3fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix3fv");
        try {
            GlCoreFunctions.glUniformMatrix3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix4fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix4fv");
        try {
            GlCoreFunctions.nglUniformMatrix4fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix4fv", failure);
            throw failure;
        }
    }

    public static void nglGetUniformfv(int p0, int p1, long p2) {
        enter("nglGetUniformfv");
        try {
            GlCoreFunctions.nglGetUniformfv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetUniformfv", failure);
            throw failure;
        }
    }

    public static void glGetUniformfv(int p0, int p1, java.nio.FloatBuffer p2) {
        enter("glGetUniformfv");
        try {
            GlCoreFunctions.glGetUniformfv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformfv", failure);
            throw failure;
        }
    }

    public static float glGetUniformf(int p0, int p1) {
        enter("glGetUniformf");
        try {
            return GlCoreFunctions.glGetUniformf(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformf", failure);
            throw failure;
        }
    }

    public static void nglGetUniformiv(int p0, int p1, long p2) {
        enter("nglGetUniformiv");
        try {
            GlCoreFunctions.nglGetUniformiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetUniformiv", failure);
            throw failure;
        }
    }

    public static void glGetUniformiv(int p0, int p1, java.nio.IntBuffer p2) {
        enter("glGetUniformiv");
        try {
            GlCoreFunctions.glGetUniformiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformiv", failure);
            throw failure;
        }
    }

    public static int glGetUniformi(int p0, int p1) {
        enter("glGetUniformi");
        try {
            return GlCoreFunctions.glGetUniformi(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformi", failure);
            throw failure;
        }
    }

    public static void glUniform1fv(int p0, float[] p1) {
        enter("glUniform1fv");
        try {
            GlCoreFunctions.glUniform1fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1fv", failure);
            throw failure;
        }
    }

    public static void glUniform2fv(int p0, float[] p1) {
        enter("glUniform2fv");
        try {
            GlCoreFunctions.glUniform2fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2fv", failure);
            throw failure;
        }
    }

    public static void glUniform3fv(int p0, float[] p1) {
        enter("glUniform3fv");
        try {
            GlCoreFunctions.glUniform3fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3fv", failure);
            throw failure;
        }
    }

    public static void glUniform4fv(int p0, float[] p1) {
        enter("glUniform4fv");
        try {
            GlCoreFunctions.glUniform4fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4fv", failure);
            throw failure;
        }
    }

    public static void glUniform1iv(int p0, int[] p1) {
        enter("glUniform1iv");
        try {
            GlCoreFunctions.glUniform1iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1iv", failure);
            throw failure;
        }
    }

    public static void glUniform2iv(int p0, int[] p1) {
        enter("glUniform2iv");
        try {
            GlCoreFunctions.glUniform2iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2iv", failure);
            throw failure;
        }
    }

    public static void glUniform3iv(int p0, int[] p1) {
        enter("glUniform3iv");
        try {
            GlCoreFunctions.glUniform3iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3iv", failure);
            throw failure;
        }
    }

    public static void glUniform4iv(int p0, int[] p1) {
        enter("glUniform4iv");
        try {
            GlCoreFunctions.glUniform4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4iv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix2fv");
        try {
            GlCoreFunctions.glUniformMatrix2fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2fv", failure);
            throw failure;
        }
    }

    public static void nglUniform1dv(int p0, int p1, long p2) {
        enter("nglUniform1dv");
        try {
            GlCoreFunctions.nglUniform1dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform1dv", failure);
            throw failure;
        }
    }

    public static void glUniform1dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glUniform1dv");
        try {
            GlCoreFunctions.glUniform1dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1dv", failure);
            throw failure;
        }
    }

    public static void glUniform1dv(int p0, double[] p1) {
        enter("glUniform1dv");
        try {
            GlCoreFunctions.glUniform1dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1dv", failure);
            throw failure;
        }
    }

    public static void nglUniform2dv(int p0, int p1, long p2) {
        enter("nglUniform2dv");
        try {
            GlCoreFunctions.nglUniform2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform2dv", failure);
            throw failure;
        }
    }

    public static void glUniform2dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glUniform2dv");
        try {
            GlCoreFunctions.glUniform2dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2dv", failure);
            throw failure;
        }
    }

    public static void glUniform2dv(int p0, double[] p1) {
        enter("glUniform2dv");
        try {
            GlCoreFunctions.glUniform2dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2dv", failure);
            throw failure;
        }
    }

    public static void nglUniform3dv(int p0, int p1, long p2) {
        enter("nglUniform3dv");
        try {
            GlCoreFunctions.nglUniform3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform3dv", failure);
            throw failure;
        }
    }

    public static void glUniform3dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glUniform3dv");
        try {
            GlCoreFunctions.glUniform3dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3dv", failure);
            throw failure;
        }
    }

    public static void glUniform3dv(int p0, double[] p1) {
        enter("glUniform3dv");
        try {
            GlCoreFunctions.glUniform3dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3dv", failure);
            throw failure;
        }
    }

    public static void nglUniform4dv(int p0, int p1, long p2) {
        enter("nglUniform4dv");
        try {
            GlCoreFunctions.nglUniform4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform4dv", failure);
            throw failure;
        }
    }

    public static void glUniform4dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glUniform4dv");
        try {
            GlCoreFunctions.glUniform4dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4dv", failure);
            throw failure;
        }
    }

    public static void glUniform4dv(int p0, double[] p1) {
        enter("glUniform4dv");
        try {
            GlCoreFunctions.glUniform4dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix2dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix2dv");
        try {
            GlCoreFunctions.nglUniformMatrix2dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix2dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix2dv");
        try {
            GlCoreFunctions.glUniformMatrix2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix2dv");
        try {
            GlCoreFunctions.glUniformMatrix2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix3dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix3dv");
        try {
            GlCoreFunctions.nglUniformMatrix3dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix3dv");
        try {
            GlCoreFunctions.glUniformMatrix3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix3dv");
        try {
            GlCoreFunctions.glUniformMatrix3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix4dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix4dv");
        try {
            GlCoreFunctions.nglUniformMatrix4dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix4dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix4dv");
        try {
            GlCoreFunctions.glUniformMatrix4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix4dv");
        try {
            GlCoreFunctions.glUniformMatrix4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix2x3dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix2x3dv");
        try {
            GlCoreFunctions.nglUniformMatrix2x3dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix2x3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x3dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix2x3dv");
        try {
            GlCoreFunctions.glUniformMatrix2x3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x3dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix2x3dv");
        try {
            GlCoreFunctions.glUniformMatrix2x3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x3dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix3x2dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix3x2dv");
        try {
            GlCoreFunctions.nglUniformMatrix3x2dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix3x2dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x2dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix3x2dv");
        try {
            GlCoreFunctions.glUniformMatrix3x2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x2dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x2dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix3x2dv");
        try {
            GlCoreFunctions.glUniformMatrix3x2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x2dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix2x4dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix2x4dv");
        try {
            GlCoreFunctions.nglUniformMatrix2x4dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix2x4dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x4dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix2x4dv");
        try {
            GlCoreFunctions.glUniformMatrix2x4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x4dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x4dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix2x4dv");
        try {
            GlCoreFunctions.glUniformMatrix2x4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x4dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix4x2dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix4x2dv");
        try {
            GlCoreFunctions.nglUniformMatrix4x2dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix4x2dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x2dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix4x2dv");
        try {
            GlCoreFunctions.glUniformMatrix4x2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x2dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x2dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix4x2dv");
        try {
            GlCoreFunctions.glUniformMatrix4x2dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x2dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix3x4dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix3x4dv");
        try {
            GlCoreFunctions.nglUniformMatrix3x4dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix3x4dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x4dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix3x4dv");
        try {
            GlCoreFunctions.glUniformMatrix3x4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x4dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x4dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix3x4dv");
        try {
            GlCoreFunctions.glUniformMatrix3x4dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x4dv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix4x3dv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix4x3dv");
        try {
            GlCoreFunctions.nglUniformMatrix4x3dv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix4x3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x3dv(int p0, boolean p1, java.nio.DoubleBuffer p2) {
        enter("glUniformMatrix4x3dv");
        try {
            GlCoreFunctions.glUniformMatrix4x3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x3dv(int p0, boolean p1, double[] p2) {
        enter("glUniformMatrix4x3dv");
        try {
            GlCoreFunctions.glUniformMatrix4x3dv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x3dv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix3fv");
        try {
            GlCoreFunctions.glUniformMatrix3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix4fv");
        try {
            GlCoreFunctions.glUniformMatrix4fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4fv", failure);
            throw failure;
        }
    }

    public static void glGetUniformfv(int p0, int p1, float[] p2) {
        enter("glGetUniformfv");
        try {
            GlCoreFunctions.glGetUniformfv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformfv", failure);
            throw failure;
        }
    }

    public static void glGetUniformiv(int p0, int p1, int[] p2) {
        enter("glGetUniformiv");
        try {
            GlCoreFunctions.glGetUniformiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformiv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix2x3fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix2x3fv");
        try {
            GlCoreFunctions.nglUniformMatrix2x3fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix2x3fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x3fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix2x3fv");
        try {
            GlCoreFunctions.glUniformMatrix2x3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x3fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix3x2fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix3x2fv");
        try {
            GlCoreFunctions.nglUniformMatrix3x2fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix3x2fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x2fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix3x2fv");
        try {
            GlCoreFunctions.glUniformMatrix3x2fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x2fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix2x4fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix2x4fv");
        try {
            GlCoreFunctions.nglUniformMatrix2x4fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix2x4fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x4fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix2x4fv");
        try {
            GlCoreFunctions.glUniformMatrix2x4fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x4fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix4x2fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix4x2fv");
        try {
            GlCoreFunctions.nglUniformMatrix4x2fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix4x2fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x2fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix4x2fv");
        try {
            GlCoreFunctions.glUniformMatrix4x2fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x2fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix3x4fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix3x4fv");
        try {
            GlCoreFunctions.nglUniformMatrix3x4fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix3x4fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x4fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix3x4fv");
        try {
            GlCoreFunctions.glUniformMatrix3x4fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x4fv", failure);
            throw failure;
        }
    }

    public static void nglUniformMatrix4x3fv(int p0, int p1, boolean p2, long p3) {
        enter("nglUniformMatrix4x3fv");
        try {
            GlCoreFunctions.nglUniformMatrix4x3fv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniformMatrix4x3fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x3fv(int p0, boolean p1, java.nio.FloatBuffer p2) {
        enter("glUniformMatrix4x3fv");
        try {
            GlCoreFunctions.glUniformMatrix4x3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x3fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x3fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix2x3fv");
        try {
            GlCoreFunctions.glUniformMatrix2x3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x3fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x2fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix3x2fv");
        try {
            GlCoreFunctions.glUniformMatrix3x2fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x2fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix2x4fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix2x4fv");
        try {
            GlCoreFunctions.glUniformMatrix2x4fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix2x4fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x2fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix4x2fv");
        try {
            GlCoreFunctions.glUniformMatrix4x2fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x2fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix3x4fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix3x4fv");
        try {
            GlCoreFunctions.glUniformMatrix3x4fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix3x4fv", failure);
            throw failure;
        }
    }

    public static void glUniformMatrix4x3fv(int p0, boolean p1, float[] p2) {
        enter("glUniformMatrix4x3fv");
        try {
            GlCoreFunctions.glUniformMatrix4x3fv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformMatrix4x3fv", failure);
            throw failure;
        }
    }

    public static void glUniform1ui(int p0, int p1) {
        enter("glUniform1ui");
        try {
            GlCoreFunctions.glUniform1ui(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1ui", failure);
            throw failure;
        }
    }

    public static void glUniform2ui(int p0, int p1, int p2) {
        enter("glUniform2ui");
        try {
            GlCoreFunctions.glUniform2ui(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2ui", failure);
            throw failure;
        }
    }

    public static void glUniform3ui(int p0, int p1, int p2, int p3) {
        enter("glUniform3ui");
        try {
            GlCoreFunctions.glUniform3ui(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3ui", failure);
            throw failure;
        }
    }

    public static void glUniform4ui(int p0, int p1, int p2, int p3, int p4) {
        enter("glUniform4ui");
        try {
            GlCoreFunctions.glUniform4ui(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4ui", failure);
            throw failure;
        }
    }

    public static void nglUniform1uiv(int p0, int p1, long p2) {
        enter("nglUniform1uiv");
        try {
            GlCoreFunctions.nglUniform1uiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform1uiv", failure);
            throw failure;
        }
    }

    public static void glUniform1uiv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform1uiv");
        try {
            GlCoreFunctions.glUniform1uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1uiv", failure);
            throw failure;
        }
    }

    public static void nglUniform2uiv(int p0, int p1, long p2) {
        enter("nglUniform2uiv");
        try {
            GlCoreFunctions.nglUniform2uiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform2uiv", failure);
            throw failure;
        }
    }

    public static void glUniform2uiv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform2uiv");
        try {
            GlCoreFunctions.glUniform2uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2uiv", failure);
            throw failure;
        }
    }

    public static void nglUniform3uiv(int p0, int p1, long p2) {
        enter("nglUniform3uiv");
        try {
            GlCoreFunctions.nglUniform3uiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform3uiv", failure);
            throw failure;
        }
    }

    public static void glUniform3uiv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform3uiv");
        try {
            GlCoreFunctions.glUniform3uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3uiv", failure);
            throw failure;
        }
    }

    public static void nglUniform4uiv(int p0, int p1, long p2) {
        enter("nglUniform4uiv");
        try {
            GlCoreFunctions.nglUniform4uiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglUniform4uiv", failure);
            throw failure;
        }
    }

    public static void glUniform4uiv(int p0, java.nio.IntBuffer p1) {
        enter("glUniform4uiv");
        try {
            GlCoreFunctions.glUniform4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4uiv", failure);
            throw failure;
        }
    }

    public static void nglGetUniformuiv(int p0, int p1, long p2) {
        enter("nglGetUniformuiv");
        try {
            GlCoreFunctions.nglGetUniformuiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetUniformuiv", failure);
            throw failure;
        }
    }

    public static void glGetUniformuiv(int p0, int p1, java.nio.IntBuffer p2) {
        enter("glGetUniformuiv");
        try {
            GlCoreFunctions.glGetUniformuiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformuiv", failure);
            throw failure;
        }
    }

    public static int glGetUniformui(int p0, int p1) {
        enter("glGetUniformui");
        try {
            return GlCoreFunctions.glGetUniformui(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformui", failure);
            throw failure;
        }
    }

    public static void glUniform1uiv(int p0, int[] p1) {
        enter("glUniform1uiv");
        try {
            GlCoreFunctions.glUniform1uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform1uiv", failure);
            throw failure;
        }
    }

    public static void glUniform2uiv(int p0, int[] p1) {
        enter("glUniform2uiv");
        try {
            GlCoreFunctions.glUniform2uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform2uiv", failure);
            throw failure;
        }
    }

    public static void glUniform3uiv(int p0, int[] p1) {
        enter("glUniform3uiv");
        try {
            GlCoreFunctions.glUniform3uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform3uiv", failure);
            throw failure;
        }
    }

    public static void glUniform4uiv(int p0, int[] p1) {
        enter("glUniform4uiv");
        try {
            GlCoreFunctions.glUniform4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniform4uiv", failure);
            throw failure;
        }
    }

    public static void glGetUniformuiv(int p0, int p1, int[] p2) {
        enter("glGetUniformuiv");
        try {
            GlCoreFunctions.glGetUniformuiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformuiv", failure);
            throw failure;
        }
    }

    public static void glShaderSource(int p0, org.lwjgl.PointerBuffer p1, java.nio.IntBuffer p2) {
        enter("glShaderSource");
        try {
            GlCoreFunctions.glShaderSource(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glShaderSource", failure);
            throw failure;
        }
    }

    public static void glShaderSource(int p0, CharSequence[] p1) {
        enter("glShaderSource");
        try {
            GlCoreFunctions.glShaderSource(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glShaderSource", failure);
            throw failure;
        }
    }

    public static void glShaderSource(int p0, CharSequence p1) {
        enter("glShaderSource");
        try {
            GlCoreFunctions.glShaderSource(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glShaderSource", failure);
            throw failure;
        }
    }

    public static void glValidateProgram(int p0) {
        enter("glValidateProgram");
        try {
            GlCoreFunctions.glValidateProgram(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glValidateProgram", failure);
            throw failure;
        }
    }

    public static void nglGetShaderInfoLog(int p0, int p1, long p2, long p3) {
        enter("nglGetShaderInfoLog");
        try {
            GlCoreFunctions.nglGetShaderInfoLog(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetShaderInfoLog", failure);
            throw failure;
        }
    }

    public static void glGetShaderInfoLog(int p0, java.nio.IntBuffer p1, java.nio.ByteBuffer p2) {
        enter("glGetShaderInfoLog");
        try {
            GlCoreFunctions.glGetShaderInfoLog(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderInfoLog", failure);
            throw failure;
        }
    }

    public static String glGetShaderInfoLog(int p0) {
        enter("glGetShaderInfoLog");
        try {
            return GlCoreFunctions.glGetShaderInfoLog(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderInfoLog", failure);
            throw failure;
        }
    }

    public static void nglGetProgramInfoLog(int p0, int p1, long p2, long p3) {
        enter("nglGetProgramInfoLog");
        try {
            GlCoreFunctions.nglGetProgramInfoLog(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetProgramInfoLog", failure);
            throw failure;
        }
    }

    public static void glGetProgramInfoLog(int p0, java.nio.IntBuffer p1, java.nio.ByteBuffer p2) {
        enter("glGetProgramInfoLog");
        try {
            GlCoreFunctions.glGetProgramInfoLog(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramInfoLog", failure);
            throw failure;
        }
    }

    public static String glGetProgramInfoLog(int p0) {
        enter("glGetProgramInfoLog");
        try {
            return GlCoreFunctions.glGetProgramInfoLog(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramInfoLog", failure);
            throw failure;
        }
    }

    public static int nglGetUniformLocation(int p0, long p1) {
        enter("nglGetUniformLocation");
        try {
            return GlCoreFunctions.nglGetUniformLocation(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetUniformLocation", failure);
            throw failure;
        }
    }

    public static int glGetUniformLocation(int p0, java.nio.ByteBuffer p1) {
        enter("glGetUniformLocation");
        try {
            return GlCoreFunctions.glGetUniformLocation(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformLocation", failure);
            throw failure;
        }
    }

    public static void nglGetActiveUniform(int p0, int p1, int p2, long p3, long p4, long p5, long p6) {
        enter("nglGetActiveUniform");
        try {
            GlCoreFunctions.nglGetActiveUniform(p0, p1, p2, p3, p4, p5, p6);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetActiveUniform", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniform(int p0, int p1, java.nio.IntBuffer p2, java.nio.IntBuffer p3, java.nio.IntBuffer p4, java.nio.ByteBuffer p5) {
        enter("glGetActiveUniform");
        try {
            GlCoreFunctions.glGetActiveUniform(p0, p1, p2, p3, p4, p5);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniform", failure);
            throw failure;
        }
    }

    public static String glGetActiveUniform(int p0, int p1, int p2, java.nio.IntBuffer p3, java.nio.IntBuffer p4) {
        enter("glGetActiveUniform");
        try {
            return GlCoreFunctions.glGetActiveUniform(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniform", failure);
            throw failure;
        }
    }

    public static String glGetActiveUniform(int p0, int p1, java.nio.IntBuffer p2, java.nio.IntBuffer p3) {
        enter("glGetActiveUniform");
        try {
            return GlCoreFunctions.glGetActiveUniform(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniform", failure);
            throw failure;
        }
    }

    public static void nglBindAttribLocation(int p0, int p1, long p2) {
        enter("nglBindAttribLocation");
        try {
            GlCoreFunctions.nglBindAttribLocation(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglBindAttribLocation", failure);
            throw failure;
        }
    }

    public static void glBindAttribLocation(int p0, int p1, java.nio.ByteBuffer p2) {
        enter("glBindAttribLocation");
        try {
            GlCoreFunctions.glBindAttribLocation(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindAttribLocation", failure);
            throw failure;
        }
    }

    public static void glBindAttribLocation(int p0, int p1, CharSequence p2) {
        enter("glBindAttribLocation");
        try {
            GlCoreFunctions.glBindAttribLocation(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindAttribLocation", failure);
            throw failure;
        }
    }

    public static void nglGetActiveAttrib(int p0, int p1, int p2, long p3, long p4, long p5, long p6) {
        enter("nglGetActiveAttrib");
        try {
            GlCoreFunctions.nglGetActiveAttrib(p0, p1, p2, p3, p4, p5, p6);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetActiveAttrib", failure);
            throw failure;
        }
    }

    public static void glGetActiveAttrib(int p0, int p1, java.nio.IntBuffer p2, java.nio.IntBuffer p3, java.nio.IntBuffer p4, java.nio.ByteBuffer p5) {
        enter("glGetActiveAttrib");
        try {
            GlCoreFunctions.glGetActiveAttrib(p0, p1, p2, p3, p4, p5);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveAttrib", failure);
            throw failure;
        }
    }

    public static String glGetActiveAttrib(int p0, int p1, int p2, java.nio.IntBuffer p3, java.nio.IntBuffer p4) {
        enter("glGetActiveAttrib");
        try {
            return GlCoreFunctions.glGetActiveAttrib(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveAttrib", failure);
            throw failure;
        }
    }

    public static String glGetActiveAttrib(int p0, int p1, java.nio.IntBuffer p2, java.nio.IntBuffer p3) {
        enter("glGetActiveAttrib");
        try {
            return GlCoreFunctions.glGetActiveAttrib(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveAttrib", failure);
            throw failure;
        }
    }

    public static int nglGetAttribLocation(int p0, long p1) {
        enter("nglGetAttribLocation");
        try {
            return GlCoreFunctions.nglGetAttribLocation(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetAttribLocation", failure);
            throw failure;
        }
    }

    public static int glGetAttribLocation(int p0, java.nio.ByteBuffer p1) {
        enter("glGetAttribLocation");
        try {
            return GlCoreFunctions.glGetAttribLocation(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetAttribLocation", failure);
            throw failure;
        }
    }

    public static int glGetAttribLocation(int p0, CharSequence p1) {
        enter("glGetAttribLocation");
        try {
            return GlCoreFunctions.glGetAttribLocation(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetAttribLocation", failure);
            throw failure;
        }
    }

    public static void glShaderSource(int p0, org.lwjgl.PointerBuffer p1, int[] p2) {
        enter("glShaderSource");
        try {
            GlCoreFunctions.glShaderSource(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glShaderSource", failure);
            throw failure;
        }
    }

    public static void glGetShaderInfoLog(int p0, int[] p1, java.nio.ByteBuffer p2) {
        enter("glGetShaderInfoLog");
        try {
            GlCoreFunctions.glGetShaderInfoLog(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderInfoLog", failure);
            throw failure;
        }
    }

    public static void glGetProgramInfoLog(int p0, int[] p1, java.nio.ByteBuffer p2) {
        enter("glGetProgramInfoLog");
        try {
            GlCoreFunctions.glGetProgramInfoLog(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramInfoLog", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniform(int p0, int p1, int[] p2, int[] p3, int[] p4, java.nio.ByteBuffer p5) {
        enter("glGetActiveUniform");
        try {
            GlCoreFunctions.glGetActiveUniform(p0, p1, p2, p3, p4, p5);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniform", failure);
            throw failure;
        }
    }

    public static void glGetActiveAttrib(int p0, int p1, int[] p2, int[] p3, int[] p4, java.nio.ByteBuffer p5) {
        enter("glGetActiveAttrib");
        try {
            GlCoreFunctions.glGetActiveAttrib(p0, p1, p2, p3, p4, p5);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveAttrib", failure);
            throw failure;
        }
    }

    public static int glGetUniformIndices(int program, CharSequence name) {
        enter("glGetUniformIndices");
        try {
            return GlCoreFunctions.glGetUniformIndices(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformIndices", failure);
            throw failure;
        }
    }

    public static void nglGetUniformIndices(int p0, int p1, long p2, long p3) {
        enter("nglGetUniformIndices");
        try {
            GlCoreFunctions.nglGetUniformIndices(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetUniformIndices", failure);
            throw failure;
        }
    }

    public static void glGetUniformIndices(int p0, org.lwjgl.PointerBuffer p1, java.nio.IntBuffer p2) {
        enter("glGetUniformIndices");
        try {
            GlCoreFunctions.glGetUniformIndices(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformIndices", failure);
            throw failure;
        }
    }

    public static void glGetUniformIndices(int p0, CharSequence[] p1, java.nio.IntBuffer p2) {
        enter("glGetUniformIndices");
        try {
            GlCoreFunctions.glGetUniformIndices(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformIndices", failure);
            throw failure;
        }
    }

    public static void nglGetActiveUniformsiv(int p0, int p1, long p2, int p3, long p4) {
        enter("nglGetActiveUniformsiv");
        try {
            GlCoreFunctions.nglGetActiveUniformsiv(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetActiveUniformsiv", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformsiv(int p0, java.nio.IntBuffer p1, int p2, java.nio.IntBuffer p3) {
        enter("glGetActiveUniformsiv");
        try {
            GlCoreFunctions.glGetActiveUniformsiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformsiv", failure);
            throw failure;
        }
    }

    public static int glGetActiveUniformsi(int p0, int p1, int p2) {
        enter("glGetActiveUniformsi");
        try {
            return GlCoreFunctions.glGetActiveUniformsi(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformsi", failure);
            throw failure;
        }
    }

    public static void nglGetActiveUniformName(int p0, int p1, int p2, long p3, long p4) {
        enter("nglGetActiveUniformName");
        try {
            GlCoreFunctions.nglGetActiveUniformName(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetActiveUniformName", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformName(int p0, int p1, java.nio.IntBuffer p2, java.nio.ByteBuffer p3) {
        enter("glGetActiveUniformName");
        try {
            GlCoreFunctions.glGetActiveUniformName(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformName", failure);
            throw failure;
        }
    }

    public static String glGetActiveUniformName(int p0, int p1, int p2) {
        enter("glGetActiveUniformName");
        try {
            return GlCoreFunctions.glGetActiveUniformName(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformName", failure);
            throw failure;
        }
    }

    public static String glGetActiveUniformName(int p0, int p1) {
        enter("glGetActiveUniformName");
        try {
            return GlCoreFunctions.glGetActiveUniformName(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformName", failure);
            throw failure;
        }
    }

    public static int nglGetUniformBlockIndex(int p0, long p1) {
        enter("nglGetUniformBlockIndex");
        try {
            return GlCoreFunctions.nglGetUniformBlockIndex(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetUniformBlockIndex", failure);
            throw failure;
        }
    }

    public static int glGetUniformBlockIndex(int p0, java.nio.ByteBuffer p1) {
        enter("glGetUniformBlockIndex");
        try {
            return GlCoreFunctions.glGetUniformBlockIndex(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformBlockIndex", failure);
            throw failure;
        }
    }

    public static int glGetUniformBlockIndex(int p0, CharSequence p1) {
        enter("glGetUniformBlockIndex");
        try {
            return GlCoreFunctions.glGetUniformBlockIndex(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformBlockIndex", failure);
            throw failure;
        }
    }

    public static void nglGetActiveUniformBlockiv(int p0, int p1, int p2, long p3) {
        enter("nglGetActiveUniformBlockiv");
        try {
            GlCoreFunctions.nglGetActiveUniformBlockiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetActiveUniformBlockiv", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformBlockiv(int p0, int p1, int p2, java.nio.IntBuffer p3) {
        enter("glGetActiveUniformBlockiv");
        try {
            GlCoreFunctions.glGetActiveUniformBlockiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlockiv", failure);
            throw failure;
        }
    }

    public static int glGetActiveUniformBlocki(int p0, int p1, int p2) {
        enter("glGetActiveUniformBlocki");
        try {
            return GlCoreFunctions.glGetActiveUniformBlocki(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlocki", failure);
            throw failure;
        }
    }

    public static void nglGetActiveUniformBlockName(int p0, int p1, int p2, long p3, long p4) {
        enter("nglGetActiveUniformBlockName");
        try {
            GlCoreFunctions.nglGetActiveUniformBlockName(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetActiveUniformBlockName", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformBlockName(int p0, int p1, java.nio.IntBuffer p2, java.nio.ByteBuffer p3) {
        enter("glGetActiveUniformBlockName");
        try {
            GlCoreFunctions.glGetActiveUniformBlockName(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlockName", failure);
            throw failure;
        }
    }

    public static String glGetActiveUniformBlockName(int p0, int p1, int p2) {
        enter("glGetActiveUniformBlockName");
        try {
            return GlCoreFunctions.glGetActiveUniformBlockName(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlockName", failure);
            throw failure;
        }
    }

    public static String glGetActiveUniformBlockName(int p0, int p1) {
        enter("glGetActiveUniformBlockName");
        try {
            return GlCoreFunctions.glGetActiveUniformBlockName(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlockName", failure);
            throw failure;
        }
    }

    public static void glUniformBlockBinding(int p0, int p1, int p2) {
        enter("glUniformBlockBinding");
        try {
            GlCoreFunctions.glUniformBlockBinding(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUniformBlockBinding", failure);
            throw failure;
        }
    }

    public static void glGetUniformIndices(int p0, org.lwjgl.PointerBuffer p1, int[] p2) {
        enter("glGetUniformIndices");
        try {
            GlCoreFunctions.glGetUniformIndices(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetUniformIndices", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformsiv(int p0, int[] p1, int p2, int[] p3) {
        enter("glGetActiveUniformsiv");
        try {
            GlCoreFunctions.glGetActiveUniformsiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformsiv", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformName(int p0, int p1, int[] p2, java.nio.ByteBuffer p3) {
        enter("glGetActiveUniformName");
        try {
            GlCoreFunctions.glGetActiveUniformName(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformName", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformBlockiv(int p0, int p1, int p2, int[] p3) {
        enter("glGetActiveUniformBlockiv");
        try {
            GlCoreFunctions.glGetActiveUniformBlockiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlockiv", failure);
            throw failure;
        }
    }

    public static void glGetActiveUniformBlockName(int p0, int p1, int[] p2, java.nio.ByteBuffer p3) {
        enter("glGetActiveUniformBlockName");
        try {
            GlCoreFunctions.glGetActiveUniformBlockName(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetActiveUniformBlockName", failure);
            throw failure;
        }
    }

    public static void nglGetShaderiv(int shader, int pname, long params) {
        enter("nglGetShaderiv");
        try {
            GlCoreFunctions.nglGetShaderiv(shader, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetShaderiv", failure);
            throw failure;
        }
    }

    public static void glGetShaderiv(int shader, int pname, java.nio.IntBuffer params) {
        enter("glGetShaderiv");
        try {
            GlCoreFunctions.glGetShaderiv(shader, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderiv", failure);
            throw failure;
        }
    }

    public static void glGetShaderiv(int shader, int pname, int[] params) {
        enter("glGetShaderiv");
        try {
            GlCoreFunctions.glGetShaderiv(shader, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderiv", failure);
            throw failure;
        }
    }

    public static void nglGetProgramiv(int program, int pname, long params) {
        enter("nglGetProgramiv");
        try {
            GlCoreFunctions.nglGetProgramiv(program, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetProgramiv", failure);
            throw failure;
        }
    }

    public static void glGetProgramiv(int program, int pname, java.nio.IntBuffer params) {
        enter("glGetProgramiv");
        try {
            GlCoreFunctions.glGetProgramiv(program, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramiv", failure);
            throw failure;
        }
    }

    public static void glGetProgramiv(int program, int pname, int[] params) {
        enter("glGetProgramiv");
        try {
            GlCoreFunctions.glGetProgramiv(program, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramiv", failure);
            throw failure;
        }
    }

    public static void nglGetAttachedShaders(int program, int maxCount, long count, long shaders) {
        enter("nglGetAttachedShaders");
        try {
            GlCoreFunctions.nglGetAttachedShaders(program, maxCount, count, shaders);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetAttachedShaders", failure);
            throw failure;
        }
    }

    public static void glGetAttachedShaders(int program, java.nio.IntBuffer count, java.nio.IntBuffer shaders) {
        enter("glGetAttachedShaders");
        try {
            GlCoreFunctions.glGetAttachedShaders(program, count, shaders);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetAttachedShaders", failure);
            throw failure;
        }
    }

    public static void glGetAttachedShaders(int program, int[] count, int[] shaders) {
        enter("glGetAttachedShaders");
        try {
            GlCoreFunctions.glGetAttachedShaders(program, count, shaders);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetAttachedShaders", failure);
            throw failure;
        }
    }

    public static void nglGetShaderSource(int shader, int maxLength, long length, long source) {
        enter("nglGetShaderSource");
        try {
            GlCoreFunctions.nglGetShaderSource(shader, maxLength, length, source);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetShaderSource", failure);
            throw failure;
        }
    }

    public static void glGetShaderSource(int shader, java.nio.IntBuffer length, java.nio.ByteBuffer source) {
        enter("glGetShaderSource");
        try {
            GlCoreFunctions.glGetShaderSource(shader, length, source);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderSource", failure);
            throw failure;
        }
    }

    public static void glGetShaderSource(int shader, int[] length, java.nio.ByteBuffer source) {
        enter("glGetShaderSource");
        try {
            GlCoreFunctions.glGetShaderSource(shader, length, source);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderSource", failure);
            throw failure;
        }
    }

    public static String glGetShaderSource(int shader, int maxLength) {
        enter("glGetShaderSource");
        try {
            return GlCoreFunctions.glGetShaderSource(shader, maxLength);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderSource", failure);
            throw failure;
        }
    }

    public static String glGetShaderSource(int shader) {
        enter("glGetShaderSource");
        try {
            return GlCoreFunctions.glGetShaderSource(shader);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetShaderSource", failure);
            throw failure;
        }
    }

    public static boolean glIsShader(int shader) {
        enter("glIsShader");
        try {
            return GlCoreFunctions.glIsShader(shader);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsShader", failure);
            throw failure;
        }
    }

    public static boolean glIsProgram(int program) {
        enter("glIsProgram");
        try {
            return GlCoreFunctions.glIsProgram(program);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsProgram", failure);
            throw failure;
        }
    }

    public static void glDetachShader(int program, int shader) {
        enter("glDetachShader");
        try {
            GlCoreFunctions.glDetachShader(program, shader);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDetachShader", failure);
            throw failure;
        }
    }

    public static void glViewport(int x, int y, int width, int height) {
        enter("glViewport");
        try {
            GlCoreFunctions.glViewport(x, y, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glViewport", failure);
            throw failure;
        }
    }

    public static void glLineWidth(float width) {
        enter("glLineWidth");
        try {
            GlCoreFunctions.glLineWidth(width);
        } catch (RuntimeException | LinkageError failure) {
            fault("glLineWidth", failure);
            throw failure;
        }
    }

    public static boolean glIsEnabled(int cap) {
        enter("glIsEnabled");
        try {
            return GlCoreFunctions.glIsEnabled(cap);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsEnabled", failure);
            throw failure;
        }
    }

    public static void glClear(int mask) {
        enter("glClear");
        try {
            GlCoreFunctions.glClear(mask);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClear", failure);
            throw failure;
        }
    }

    public static int glGetError() {
        enter("glGetError");
        try {
            return GlCoreFunctions.glGetError();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetError", failure);
            throw failure;
        }
    }

    public static void glClearColor(float red, float green, float blue, float alpha) {
        enter("glClearColor");
        try {
            GlCoreFunctions.glClearColor(red, green, blue, alpha);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearColor", failure);
            throw failure;
        }
    }

    public static void glClearDepth(double depth) {
        enter("glClearDepth");
        try {
            GlCoreFunctions.glClearDepth(depth);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearDepth", failure);
            throw failure;
        }
    }

    public static void glClearStencil(int stencil) {
        enter("glClearStencil");
        try {
            GlCoreFunctions.glClearStencil(stencil);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearStencil", failure);
            throw failure;
        }
    }

    public static void glDepthMask(boolean flag) {
        enter("glDepthMask");
        try {
            GlCoreFunctions.glDepthMask(flag);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDepthMask", failure);
            throw failure;
        }
    }

    public static void glDepthFunc(int function) {
        enter("glDepthFunc");
        try {
            GlCoreFunctions.glDepthFunc(function);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDepthFunc", failure);
            throw failure;
        }
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        enter("glColorMask");
        try {
            GlCoreFunctions.glColorMask(red, green, blue, alpha);
        } catch (RuntimeException | LinkageError failure) {
            fault("glColorMask", failure);
            throw failure;
        }
    }

    public static void glCullFace(int face) {
        enter("glCullFace");
        try {
            GlCoreFunctions.glCullFace(face);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCullFace", failure);
            throw failure;
        }
    }

    public static void glFrontFace(int face) {
        enter("glFrontFace");
        try {
            GlCoreFunctions.glFrontFace(face);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFrontFace", failure);
            throw failure;
        }
    }

    public static void glPolygonOffset(float factor, float units) {
        enter("glPolygonOffset");
        try {
            GlCoreFunctions.glPolygonOffset(factor, units);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPolygonOffset", failure);
            throw failure;
        }
    }

    public static void glBlendFunc(int source, int destination) {
        enter("glBlendFunc");
        try {
            GlCoreFunctions.glBlendFunc(source, destination);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBlendFunc", failure);
            throw failure;
        }
    }

    public static void glBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        enter("glBlendFuncSeparate");
        try {
            GlCoreFunctions.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBlendFuncSeparate", failure);
            throw failure;
        }
    }

    public static void glBlendEquation(int mode) {
        enter("glBlendEquation");
        try {
            GlCoreFunctions.glBlendEquation(mode);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBlendEquation", failure);
            throw failure;
        }
    }

    public static void glBlendEquationSeparate(int rgb, int alpha) {
        enter("glBlendEquationSeparate");
        try {
            GlCoreFunctions.glBlendEquationSeparate(rgb, alpha);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBlendEquationSeparate", failure);
            throw failure;
        }
    }

    public static void glStencilFunc(int function, int reference, int mask) {
        enter("glStencilFunc");
        try {
            GlCoreFunctions.glStencilFunc(function, reference, mask);
        } catch (RuntimeException | LinkageError failure) {
            fault("glStencilFunc", failure);
            throw failure;
        }
    }

    public static void glStencilMask(int mask) {
        enter("glStencilMask");
        try {
            GlCoreFunctions.glStencilMask(mask);
        } catch (RuntimeException | LinkageError failure) {
            fault("glStencilMask", failure);
            throw failure;
        }
    }

    public static void glStencilOp(int fail, int depthFail, int pass) {
        enter("glStencilOp");
        try {
            GlCoreFunctions.glStencilOp(fail, depthFail, pass);
        } catch (RuntimeException | LinkageError failure) {
            fault("glStencilOp", failure);
            throw failure;
        }
    }

    public static void glHint(int target, int mode) {
        enter("glHint");
        try {
            GlCoreFunctions.glHint(target, mode);
        } catch (RuntimeException | LinkageError failure) {
            fault("glHint", failure);
            throw failure;
        }
    }

    public static void nglGetBooleanv(int p0, long p1) {
        enter("nglGetBooleanv");
        try {
            GlCoreFunctions.nglGetBooleanv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetBooleanv", failure);
            throw failure;
        }
    }

    public static void glGetBooleanv(int p0, java.nio.ByteBuffer p1) {
        enter("glGetBooleanv");
        try {
            GlCoreFunctions.glGetBooleanv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBooleanv", failure);
            throw failure;
        }
    }

    public static boolean glGetBoolean(int p0) {
        enter("glGetBoolean");
        try {
            return GlCoreFunctions.glGetBoolean(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBoolean", failure);
            throw failure;
        }
    }

    public static void nglGetFloatv(int p0, long p1) {
        enter("nglGetFloatv");
        try {
            GlCoreFunctions.nglGetFloatv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetFloatv", failure);
            throw failure;
        }
    }

    public static void glGetFloatv(int p0, java.nio.FloatBuffer p1) {
        enter("glGetFloatv");
        try {
            GlCoreFunctions.glGetFloatv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFloatv", failure);
            throw failure;
        }
    }

    public static float glGetFloat(int p0) {
        enter("glGetFloat");
        try {
            return GlCoreFunctions.glGetFloat(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFloat", failure);
            throw failure;
        }
    }

    public static void nglGetIntegerv(int p0, long p1) {
        enter("nglGetIntegerv", isContextMetadata(p0));
        try {
            GlCoreFunctions.nglGetIntegerv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetIntegerv", failure);
            throw failure;
        }
    }

    public static int glGetInteger(int p0) {
        enter("glGetInteger", isContextMetadata(p0));
        try {
            return GlCoreFunctions.glGetInteger(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger", failure);
            throw failure;
        }
    }

    public static void nglGetDoublev(int p0, long p1) {
        enter("nglGetDoublev");
        try {
            GlCoreFunctions.nglGetDoublev(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetDoublev", failure);
            throw failure;
        }
    }

    public static void glGetDoublev(int p0, java.nio.DoubleBuffer p1) {
        enter("glGetDoublev");
        try {
            GlCoreFunctions.glGetDoublev(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetDoublev", failure);
            throw failure;
        }
    }

    public static double glGetDouble(int p0) {
        enter("glGetDouble");
        try {
            return GlCoreFunctions.glGetDouble(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetDouble", failure);
            throw failure;
        }
    }

    public static void glGetFloatv(int p0, float[] p1) {
        enter("glGetFloatv");
        try {
            GlCoreFunctions.glGetFloatv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFloatv", failure);
            throw failure;
        }
    }

    public static void glGetIntegerv(int p0, int[] p1) {
        enter("glGetIntegerv", isContextMetadata(p0));
        try {
            GlCoreFunctions.glGetIntegerv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetIntegerv", failure);
            throw failure;
        }
    }

    public static void glGetDoublev(int p0, double[] p1) {
        enter("glGetDoublev");
        try {
            GlCoreFunctions.glGetDoublev(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetDoublev", failure);
            throw failure;
        }
    }

    public static void nglGetPointerv(int pname, long params) {
        enter("nglGetPointerv");
        try {
            GlCoreFunctions.nglGetPointerv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetPointerv", failure);
            throw failure;
        }
    }

    public static void glGetPointerv(int pname, org.lwjgl.PointerBuffer params) {
        enter("glGetPointerv");
        try {
            GlCoreFunctions.glGetPointerv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetPointerv", failure);
            throw failure;
        }
    }

    public static long glGetPointer(int pname) {
        enter("glGetPointer");
        try {
            return GlCoreFunctions.glGetPointer(pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetPointer", failure);
            throw failure;
        }
    }

    public static long nglGetStringi(int p0, int p1) {
        enter("nglGetStringi", true);
        try {
            return GlCoreFunctions.nglGetStringi(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetStringi", failure);
            throw failure;
        }
    }

    public static String glGetStringi(int p0, int p1) {
        enter("glGetStringi", true);
        try {
            return GlCoreFunctions.glGetStringi(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetStringi", failure);
            throw failure;
        }
    }

    public static void nglGetBooleani_v(int p0, int p1, long p2) {
        enter("nglGetBooleani_v");
        try {
            GlCoreFunctions.nglGetBooleani_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetBooleani_v", failure);
            throw failure;
        }
    }

    public static void glGetBooleani_v(int p0, int p1, java.nio.ByteBuffer p2) {
        enter("glGetBooleani_v");
        try {
            GlCoreFunctions.glGetBooleani_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBooleani_v", failure);
            throw failure;
        }
    }

    public static boolean glGetBooleani(int p0, int p1) {
        enter("glGetBooleani");
        try {
            return GlCoreFunctions.glGetBooleani(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBooleani", failure);
            throw failure;
        }
    }

    public static void nglGetIntegeri_v(int p0, int p1, long p2) {
        enter("nglGetIntegeri_v");
        try {
            GlCoreFunctions.nglGetIntegeri_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetIntegeri_v", failure);
            throw failure;
        }
    }

    public static void glGetIntegeri_v(int p0, int p1, java.nio.IntBuffer p2) {
        enter("glGetIntegeri_v");
        try {
            GlCoreFunctions.glGetIntegeri_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetIntegeri_v", failure);
            throw failure;
        }
    }

    public static int glGetIntegeri(int p0, int p1) {
        enter("glGetIntegeri");
        try {
            return GlCoreFunctions.glGetIntegeri(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetIntegeri", failure);
            throw failure;
        }
    }

    public static void glGetIntegeri_v(int p0, int p1, int[] p2) {
        enter("glGetIntegeri_v");
        try {
            GlCoreFunctions.glGetIntegeri_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetIntegeri_v", failure);
            throw failure;
        }
    }

    public static void nglGetInteger64v(int p0, long p1) {
        enter("nglGetInteger64v");
        try {
            GlCoreFunctions.nglGetInteger64v(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetInteger64v", failure);
            throw failure;
        }
    }

    public static void glGetInteger64v(int p0, java.nio.LongBuffer p1) {
        enter("glGetInteger64v");
        try {
            GlCoreFunctions.glGetInteger64v(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger64v", failure);
            throw failure;
        }
    }

    public static long glGetInteger64(int p0) {
        enter("glGetInteger64");
        try {
            return GlCoreFunctions.glGetInteger64(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger64", failure);
            throw failure;
        }
    }

    public static void nglGetInteger64i_v(int p0, int p1, long p2) {
        enter("nglGetInteger64i_v");
        try {
            GlCoreFunctions.nglGetInteger64i_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetInteger64i_v", failure);
            throw failure;
        }
    }

    public static void glGetInteger64i_v(int p0, int p1, java.nio.LongBuffer p2) {
        enter("glGetInteger64i_v");
        try {
            GlCoreFunctions.glGetInteger64i_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger64i_v", failure);
            throw failure;
        }
    }

    public static long glGetInteger64i(int p0, int p1) {
        enter("glGetInteger64i");
        try {
            return GlCoreFunctions.glGetInteger64i(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger64i", failure);
            throw failure;
        }
    }

    public static void glGetInteger64v(int p0, long[] p1) {
        enter("glGetInteger64v");
        try {
            GlCoreFunctions.glGetInteger64v(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger64v", failure);
            throw failure;
        }
    }

    public static void glGetInteger64i_v(int p0, int p1, long[] p2) {
        enter("glGetInteger64i_v");
        try {
            GlCoreFunctions.glGetInteger64i_v(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInteger64i_v", failure);
            throw failure;
        }
    }

    public static void glBlendColor(float p0, float p1, float p2, float p3) {
        enter("glBlendColor");
        try {
            GlCoreFunctions.glBlendColor(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBlendColor", failure);
            throw failure;
        }
    }

    public static void glDepthRange(double p0, double p1) {
        enter("glDepthRange");
        try {
            GlCoreFunctions.glDepthRange(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDepthRange", failure);
            throw failure;
        }
    }

    public static void glPolygonMode(int p0, int p1) {
        enter("glPolygonMode");
        try {
            GlCoreFunctions.glPolygonMode(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPolygonMode", failure);
            throw failure;
        }
    }

    public static void glPointSize(float p0) {
        enter("glPointSize");
        try {
            GlCoreFunctions.glPointSize(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointSize", failure);
            throw failure;
        }
    }

    public static void glSampleCoverage(float p0, boolean p1) {
        enter("glSampleCoverage");
        try {
            GlCoreFunctions.glSampleCoverage(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSampleCoverage", failure);
            throw failure;
        }
    }

    public static void glSampleMaski(int p0, int p1) {
        enter("glSampleMaski");
        try {
            GlCoreFunctions.glSampleMaski(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSampleMaski", failure);
            throw failure;
        }
    }

    public static void glProvokingVertex(int p0) {
        enter("glProvokingVertex");
        try {
            GlCoreFunctions.glProvokingVertex(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glProvokingVertex", failure);
            throw failure;
        }
    }

    public static void glPrimitiveRestartIndex(int p0) {
        enter("glPrimitiveRestartIndex");
        try {
            GlCoreFunctions.glPrimitiveRestartIndex(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPrimitiveRestartIndex", failure);
            throw failure;
        }
    }

    public static void glClampColor(int p0, int p1) {
        enter("glClampColor");
        try {
            GlCoreFunctions.glClampColor(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClampColor", failure);
            throw failure;
        }
    }

    public static void glActiveTexture(int texture) {
        enter("glActiveTexture");
        try {
            GlCoreFunctions.glActiveTexture(texture);
        } catch (RuntimeException | LinkageError failure) {
            fault("glActiveTexture", failure);
            throw failure;
        }
    }

    public static void glBindTexture(int target, int texture) {
        enter("glBindTexture");
        try {
            GlCoreFunctions.glBindTexture(target, texture);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindTexture", failure);
            throw failure;
        }
    }

    public static void glTexBuffer(int target, int internalformat, int buffer) {
        enter("glTexBuffer");
        try {
            GlCoreFunctions.glTexBuffer(target, internalformat, buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexBuffer", failure);
            throw failure;
        }
    }

    public static int glGenTextures() {
        enter("glGenTextures");
        try {
            return GlCoreFunctions.glGenTextures();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenTextures", failure);
            throw failure;
        }
    }

    public static void nglGenTextures(int count, long textures) {
        enter("nglGenTextures");
        try {
            GlCoreFunctions.nglGenTextures(count, textures);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenTextures", failure);
            throw failure;
        }
    }

    public static void glGenTextures(java.nio.IntBuffer textures) {
        enter("glGenTextures");
        try {
            GlCoreFunctions.glGenTextures(textures);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenTextures", failure);
            throw failure;
        }
    }

    public static void glGenTextures(int[] textures) {
        enter("glGenTextures");
        try {
            GlCoreFunctions.glGenTextures(textures);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenTextures", failure);
            throw failure;
        }
    }

    public static void glDeleteTextures(int texture) {
        enter("glDeleteTextures");
        try {
            GlCoreFunctions.glDeleteTextures(texture);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteTextures", failure);
            throw failure;
        }
    }

    public static void nglDeleteTextures(int count, long textures) {
        enter("nglDeleteTextures");
        try {
            GlCoreFunctions.nglDeleteTextures(count, textures);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteTextures", failure);
            throw failure;
        }
    }

    public static void glDeleteTextures(java.nio.IntBuffer textures) {
        enter("glDeleteTextures");
        try {
            GlCoreFunctions.glDeleteTextures(textures);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteTextures", failure);
            throw failure;
        }
    }

    public static void glDeleteTextures(int[] textures) {
        enter("glDeleteTextures");
        try {
            GlCoreFunctions.glDeleteTextures(textures);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteTextures", failure);
            throw failure;
        }
    }

    public static boolean glIsTexture(int texture) {
        enter("glIsTexture");
        try {
            return GlCoreFunctions.glIsTexture(texture);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsTexture", failure);
            throw failure;
        }
    }

    public static void glPixelStorei(int pname, int param) {
        enter("glPixelStorei");
        try {
            GlCoreFunctions.glPixelStorei(pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPixelStorei", failure);
            throw failure;
        }
    }

    public static void glPixelStoref(int pname, float param) {
        enter("glPixelStoref");
        try {
            GlCoreFunctions.glPixelStoref(pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPixelStoref", failure);
            throw failure;
        }
    }

    public static void glGenerateMipmap(int target) {
        enter("glGenerateMipmap");
        try {
            GlCoreFunctions.glGenerateMipmap(target);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenerateMipmap", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, long pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void nglTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, long pixels) {
        enter("nglTexImage1D");
        try {
            GlCoreFunctions.nglTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, long pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void nglTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, long pixels) {
        enter("nglTexSubImage1D");
        try {
            GlCoreFunctions.nglTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, java.nio.IntBuffer pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, java.nio.IntBuffer pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, short[] pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, short[] pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, int[] pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, int[] pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, float[] pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, float[] pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage1D(int target, int level, int internalFormat, int width, int border, int format, int type, double[] pixels) {
        enter("glTexImage1D");
        try {
            GlCoreFunctions.glTexImage1D(target, level, internalFormat, width, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage1D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage1D(int target, int level, int xOffset, int width, int format, int type, double[] pixels) {
        enter("glTexSubImage1D");
        try {
            GlCoreFunctions.glTexSubImage1D(target, level, xOffset, width, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glCopyTexImage1D(int target, int level, int internalFormat, int x, int y, int width, int border) {
        enter("glCopyTexImage1D");
        try {
            GlCoreFunctions.glCopyTexImage1D(target, level, internalFormat, x, y, width, border);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyTexImage1D", failure);
            throw failure;
        }
    }

    public static void glCopyTexSubImage1D(int target, int level, int xOffset, int x, int y, int width) {
        enter("glCopyTexSubImage1D");
        try {
            GlCoreFunctions.glCopyTexSubImage1D(target, level, xOffset, x, y, width);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexImage1D(int target, int level, int internalFormat, int width, int border, int imageSize, long data) {
        enter("glCompressedTexImage1D");
        try {
            GlCoreFunctions.glCompressedTexImage1D(target, level, internalFormat, width, border, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexImage1D", failure);
            throw failure;
        }
    }

    public static void nglCompressedTexImage1D(int target, int level, int internalFormat, int width, int border, int imageSize, long data) {
        enter("nglCompressedTexImage1D");
        try {
            GlCoreFunctions.nglCompressedTexImage1D(target, level, internalFormat, width, border, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCompressedTexImage1D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexImage1D(int target, int level, int internalFormat, int width, int border, java.nio.ByteBuffer data) {
        enter("glCompressedTexImage1D");
        try {
            GlCoreFunctions.glCompressedTexImage1D(target, level, internalFormat, width, border, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexImage1D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexSubImage1D(int target, int level, int xOffset, int width, int format, int imageSize, long data) {
        enter("glCompressedTexSubImage1D");
        try {
            GlCoreFunctions.glCompressedTexSubImage1D(target, level, xOffset, width, format, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void nglCompressedTexSubImage1D(int target, int level, int xOffset, int width, int format, int imageSize, long data) {
        enter("nglCompressedTexSubImage1D");
        try {
            GlCoreFunctions.nglCompressedTexSubImage1D(target, level, xOffset, width, format, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCompressedTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexSubImage1D(int target, int level, int xOffset, int width, int format, java.nio.ByteBuffer data) {
        enter("glCompressedTexSubImage1D");
        try {
            GlCoreFunctions.glCompressedTexSubImage1D(target, level, xOffset, width, format, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexSubImage1D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, long pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, long pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.IntBuffer pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.IntBuffer pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, short[] pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, short[] pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, int[] pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, int[] pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, float[] pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, float[] pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, double[] pixels) {
        enter("glTexImage2D");
        try {
            GlCoreFunctions.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage2D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, double[] pixels) {
        enter("glTexSubImage2D");
        try {
            GlCoreFunctions.glTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void nglTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int format, int type, long pixels) {
        enter("nglTexImage2D");
        try {
            GlCoreFunctions.nglTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexImage2D", failure);
            throw failure;
        }
    }

    public static void nglTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int type, long pixels) {
        enter("nglTexSubImage2D");
        try {
            GlCoreFunctions.nglTexSubImage2D(target, level, xOffset, yOffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glCopyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y, int width, int height) {
        enter("glCopyTexSubImage2D");
        try {
            GlCoreFunctions.glCopyTexSubImage2D(target, level, xOffset, yOffset, x, y, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int imageSize, long data) {
        enter("glCompressedTexImage2D");
        try {
            GlCoreFunctions.glCompressedTexImage2D(target, level, internalFormat, width, height, border, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexImage2D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int imageSize, long data) {
        enter("glCompressedTexSubImage2D");
        try {
            GlCoreFunctions.glCompressedTexSubImage2D(target, level, xOffset, yOffset, width, height, format, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void nglCompressedTexImage2D(int target, int level, int internalFormat, int width, int height, int border, int imageSize, long data) {
        enter("nglCompressedTexImage2D");
        try {
            GlCoreFunctions.nglCompressedTexImage2D(target, level, internalFormat, width, height, border, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCompressedTexImage2D", failure);
            throw failure;
        }
    }

    public static void nglCompressedTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, int imageSize, long data) {
        enter("nglCompressedTexSubImage2D");
        try {
            GlCoreFunctions.nglCompressedTexSubImage2D(target, level, xOffset, yOffset, width, height, format, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCompressedTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexImage2D(int target, int level, int internalFormat, int width, int height, int border, java.nio.ByteBuffer data) {
        enter("glCompressedTexImage2D");
        try {
            GlCoreFunctions.glCompressedTexImage2D(target, level, internalFormat, width, height, border, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexImage2D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexSubImage2D(int target, int level, int xOffset, int yOffset, int width, int height, int format, java.nio.ByteBuffer data) {
        enter("glCompressedTexSubImage2D");
        try {
            GlCoreFunctions.glCompressedTexSubImage2D(target, level, xOffset, yOffset, width, height, format, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexSubImage2D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, long pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, long pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, java.nio.IntBuffer pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, java.nio.IntBuffer pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, short[] pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, short[] pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, int[] pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, int[] pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, float[] pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, float[] pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, double[] pixels) {
        enter("glTexImage3D");
        try {
            GlCoreFunctions.glTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexImage3D", failure);
            throw failure;
        }
    }

    public static void glTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, double[] pixels) {
        enter("glTexSubImage3D");
        try {
            GlCoreFunctions.glTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void nglTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int format, int type, long pixels) {
        enter("nglTexImage3D");
        try {
            GlCoreFunctions.nglTexImage3D(target, level, internalFormat, width, height, depth, border, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexImage3D", failure);
            throw failure;
        }
    }

    public static void nglTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int type, long pixels) {
        enter("nglTexSubImage3D");
        try {
            GlCoreFunctions.nglTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glCopyTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int x, int y, int width, int height) {
        enter("glCopyTexSubImage3D");
        try {
            GlCoreFunctions.glCopyTexSubImage3D(target, level, xOffset, yOffset, zOffset, x, y, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int imageSize, long data) {
        enter("glCompressedTexImage3D");
        try {
            GlCoreFunctions.glCompressedTexImage3D(target, level, internalFormat, width, height, depth, border, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexImage3D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int imageSize, long data) {
        enter("glCompressedTexSubImage3D");
        try {
            GlCoreFunctions.glCompressedTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void nglCompressedTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, int imageSize, long data) {
        enter("nglCompressedTexImage3D");
        try {
            GlCoreFunctions.nglCompressedTexImage3D(target, level, internalFormat, width, height, depth, border, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCompressedTexImage3D", failure);
            throw failure;
        }
    }

    public static void nglCompressedTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, int imageSize, long data) {
        enter("nglCompressedTexSubImage3D");
        try {
            GlCoreFunctions.nglCompressedTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, imageSize, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCompressedTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexImage3D(int target, int level, int internalFormat, int width, int height, int depth, int border, java.nio.ByteBuffer data) {
        enter("glCompressedTexImage3D");
        try {
            GlCoreFunctions.glCompressedTexImage3D(target, level, internalFormat, width, height, depth, border, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexImage3D", failure);
            throw failure;
        }
    }

    public static void glCompressedTexSubImage3D(int target, int level, int xOffset, int yOffset, int zOffset, int width, int height, int depth, int format, java.nio.ByteBuffer data) {
        enter("glCompressedTexSubImage3D");
        try {
            GlCoreFunctions.glCompressedTexSubImage3D(target, level, xOffset, yOffset, zOffset, width, height, depth, format, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCompressedTexSubImage3D", failure);
            throw failure;
        }
    }

    public static void glCopyTexImage2D(int target, int level, int internalFormat, int x, int y, int width, int height, int border) {
        enter("glCopyTexImage2D");
        try {
            GlCoreFunctions.glCopyTexImage2D(target, level, internalFormat, x, y, width, height, border);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyTexImage2D", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, long pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.ByteBuffer pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.IntBuffer pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.FloatBuffer pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, java.nio.DoubleBuffer pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, short[] pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, int[] pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, float[] pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetTexImage(int target, int level, int format, int type, double[] pixels) {
        enter("glGetTexImage");
        try {
            GlCoreFunctions.glGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexImage", failure);
            throw failure;
        }
    }

    public static void nglGetTexImage(int target, int level, int format, int type, long pixels) {
        enter("nglGetTexImage");
        try {
            GlCoreFunctions.nglGetTexImage(target, level, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexImage", failure);
            throw failure;
        }
    }

    public static void glGetCompressedTexImage(int target, int level, long pixels) {
        enter("glGetCompressedTexImage");
        try {
            GlCoreFunctions.glGetCompressedTexImage(target, level, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetCompressedTexImage", failure);
            throw failure;
        }
    }

    public static void nglGetCompressedTexImage(int target, int level, long pixels) {
        enter("nglGetCompressedTexImage");
        try {
            GlCoreFunctions.nglGetCompressedTexImage(target, level, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetCompressedTexImage", failure);
            throw failure;
        }
    }

    public static void glGetCompressedTexImage(int target, int level, java.nio.ByteBuffer pixels) {
        enter("glGetCompressedTexImage");
        try {
            GlCoreFunctions.glGetCompressedTexImage(target, level, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetCompressedTexImage", failure);
            throw failure;
        }
    }

    public static void glTexParameteri(int target, int pname, int param) {
        enter("glTexParameteri");
        try {
            GlCoreFunctions.glTexParameteri(target, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameteri", failure);
            throw failure;
        }
    }

    public static void glTexParameterf(int target, int pname, float param) {
        enter("glTexParameterf");
        try {
            GlCoreFunctions.glTexParameterf(target, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterf", failure);
            throw failure;
        }
    }

    public static void glTexParameteriv(int target, int pname, java.nio.IntBuffer params) {
        enter("glTexParameteriv");
        try {
            GlCoreFunctions.glTexParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameteriv", failure);
            throw failure;
        }
    }

    public static void glTexParameteriv(int target, int pname, int[] params) {
        enter("glTexParameteriv");
        try {
            GlCoreFunctions.glTexParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameteriv", failure);
            throw failure;
        }
    }

    public static void nglTexParameteriv(int target, int pname, long params) {
        enter("nglTexParameteriv");
        try {
            GlCoreFunctions.nglTexParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameteriv(int target, int pname, java.nio.IntBuffer params) {
        enter("glGetTexParameteriv");
        try {
            GlCoreFunctions.glGetTexParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameteriv(int target, int pname, int[] params) {
        enter("glGetTexParameteriv");
        try {
            GlCoreFunctions.glGetTexParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameteriv", failure);
            throw failure;
        }
    }

    public static void nglGetTexParameteriv(int target, int pname, long params) {
        enter("nglGetTexParameteriv");
        try {
            GlCoreFunctions.nglGetTexParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexParameteriv", failure);
            throw failure;
        }
    }

    public static int glGetTexParameteri(int target, int pname) {
        enter("glGetTexParameteri");
        try {
            return GlCoreFunctions.glGetTexParameteri(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameteri", failure);
            throw failure;
        }
    }

    public static void glTexParameterIiv(int target, int pname, java.nio.IntBuffer params) {
        enter("glTexParameterIiv");
        try {
            GlCoreFunctions.glTexParameterIiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterIiv", failure);
            throw failure;
        }
    }

    public static void glTexParameterIiv(int target, int pname, int[] params) {
        enter("glTexParameterIiv");
        try {
            GlCoreFunctions.glTexParameterIiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterIiv", failure);
            throw failure;
        }
    }

    public static void nglTexParameterIiv(int target, int pname, long params) {
        enter("nglTexParameterIiv");
        try {
            GlCoreFunctions.nglTexParameterIiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexParameterIiv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameterIiv(int target, int pname, java.nio.IntBuffer params) {
        enter("glGetTexParameterIiv");
        try {
            GlCoreFunctions.glGetTexParameterIiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterIiv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameterIiv(int target, int pname, int[] params) {
        enter("glGetTexParameterIiv");
        try {
            GlCoreFunctions.glGetTexParameterIiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterIiv", failure);
            throw failure;
        }
    }

    public static void nglGetTexParameterIiv(int target, int pname, long params) {
        enter("nglGetTexParameterIiv");
        try {
            GlCoreFunctions.nglGetTexParameterIiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexParameterIiv", failure);
            throw failure;
        }
    }

    public static int glGetTexParameterIi(int target, int pname) {
        enter("glGetTexParameterIi");
        try {
            return GlCoreFunctions.glGetTexParameterIi(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterIi", failure);
            throw failure;
        }
    }

    public static void glTexParameterIi(int target, int pname, int param) {
        enter("glTexParameterIi");
        try {
            GlCoreFunctions.glTexParameterIi(target, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterIi", failure);
            throw failure;
        }
    }

    public static void glTexParameterIuiv(int target, int pname, java.nio.IntBuffer params) {
        enter("glTexParameterIuiv");
        try {
            GlCoreFunctions.glTexParameterIuiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterIuiv", failure);
            throw failure;
        }
    }

    public static void glTexParameterIuiv(int target, int pname, int[] params) {
        enter("glTexParameterIuiv");
        try {
            GlCoreFunctions.glTexParameterIuiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterIuiv", failure);
            throw failure;
        }
    }

    public static void nglTexParameterIuiv(int target, int pname, long params) {
        enter("nglTexParameterIuiv");
        try {
            GlCoreFunctions.nglTexParameterIuiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexParameterIuiv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameterIuiv(int target, int pname, java.nio.IntBuffer params) {
        enter("glGetTexParameterIuiv");
        try {
            GlCoreFunctions.glGetTexParameterIuiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterIuiv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameterIuiv(int target, int pname, int[] params) {
        enter("glGetTexParameterIuiv");
        try {
            GlCoreFunctions.glGetTexParameterIuiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterIuiv", failure);
            throw failure;
        }
    }

    public static void nglGetTexParameterIuiv(int target, int pname, long params) {
        enter("nglGetTexParameterIuiv");
        try {
            GlCoreFunctions.nglGetTexParameterIuiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexParameterIuiv", failure);
            throw failure;
        }
    }

    public static int glGetTexParameterIui(int target, int pname) {
        enter("glGetTexParameterIui");
        try {
            return GlCoreFunctions.glGetTexParameterIui(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterIui", failure);
            throw failure;
        }
    }

    public static void glTexParameterIui(int target, int pname, int param) {
        enter("glTexParameterIui");
        try {
            GlCoreFunctions.glTexParameterIui(target, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterIui", failure);
            throw failure;
        }
    }

    public static void glTexParameterfv(int target, int pname, java.nio.FloatBuffer params) {
        enter("glTexParameterfv");
        try {
            GlCoreFunctions.glTexParameterfv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterfv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameterfv(int target, int pname, java.nio.FloatBuffer params) {
        enter("glGetTexParameterfv");
        try {
            GlCoreFunctions.glGetTexParameterfv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterfv", failure);
            throw failure;
        }
    }

    public static void glTexParameterfv(int target, int pname, float[] params) {
        enter("glTexParameterfv");
        try {
            GlCoreFunctions.glTexParameterfv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexParameterfv", failure);
            throw failure;
        }
    }

    public static void glGetTexParameterfv(int target, int pname, float[] params) {
        enter("glGetTexParameterfv");
        try {
            GlCoreFunctions.glGetTexParameterfv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterfv", failure);
            throw failure;
        }
    }

    public static void nglTexParameterfv(int target, int pname, long params) {
        enter("nglTexParameterfv");
        try {
            GlCoreFunctions.nglTexParameterfv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglTexParameterfv", failure);
            throw failure;
        }
    }

    public static void nglGetTexParameterfv(int target, int pname, long params) {
        enter("nglGetTexParameterfv");
        try {
            GlCoreFunctions.nglGetTexParameterfv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexParameterfv", failure);
            throw failure;
        }
    }

    public static float glGetTexParameterf(int target, int pname) {
        enter("glGetTexParameterf");
        try {
            return GlCoreFunctions.glGetTexParameterf(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexParameterf", failure);
            throw failure;
        }
    }

    public static void glGetTexLevelParameteriv(int target, int level, int pname, java.nio.IntBuffer params) {
        enter("glGetTexLevelParameteriv");
        try {
            GlCoreFunctions.glGetTexLevelParameteriv(target, level, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexLevelParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetTexLevelParameteriv(int target, int level, int pname, int[] params) {
        enter("glGetTexLevelParameteriv");
        try {
            GlCoreFunctions.glGetTexLevelParameteriv(target, level, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexLevelParameteriv", failure);
            throw failure;
        }
    }

    public static void nglGetTexLevelParameteriv(int target, int level, int pname, long params) {
        enter("nglGetTexLevelParameteriv");
        try {
            GlCoreFunctions.nglGetTexLevelParameteriv(target, level, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexLevelParameteriv", failure);
            throw failure;
        }
    }

    public static int glGetTexLevelParameteri(int target, int level, int pname) {
        enter("glGetTexLevelParameteri");
        try {
            return GlCoreFunctions.glGetTexLevelParameteri(target, level, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexLevelParameteri", failure);
            throw failure;
        }
    }

    public static void glGetTexLevelParameterfv(int target, int level, int pname, java.nio.FloatBuffer params) {
        enter("glGetTexLevelParameterfv");
        try {
            GlCoreFunctions.glGetTexLevelParameterfv(target, level, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexLevelParameterfv", failure);
            throw failure;
        }
    }

    public static void glGetTexLevelParameterfv(int target, int level, int pname, float[] params) {
        enter("glGetTexLevelParameterfv");
        try {
            GlCoreFunctions.glGetTexLevelParameterfv(target, level, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexLevelParameterfv", failure);
            throw failure;
        }
    }

    public static void nglGetTexLevelParameterfv(int target, int level, int pname, long params) {
        enter("nglGetTexLevelParameterfv");
        try {
            GlCoreFunctions.nglGetTexLevelParameterfv(target, level, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetTexLevelParameterfv", failure);
            throw failure;
        }
    }

    public static float glGetTexLevelParameterf(int target, int level, int pname) {
        enter("glGetTexLevelParameterf");
        try {
            return GlCoreFunctions.glGetTexLevelParameterf(target, level, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTexLevelParameterf", failure);
            throw failure;
        }
    }

    public static int glGenBuffers() {
        enter("glGenBuffers");
        try {
            return GlCoreFunctions.glGenBuffers();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenBuffers", failure);
            throw failure;
        }
    }

    public static void glGenBuffers(java.nio.IntBuffer buffers) {
        enter("glGenBuffers");
        try {
            GlCoreFunctions.glGenBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenBuffers", failure);
            throw failure;
        }
    }

    public static void glGenBuffers(int[] buffers) {
        enter("glGenBuffers");
        try {
            GlCoreFunctions.glGenBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenBuffers", failure);
            throw failure;
        }
    }

    public static void nglGenBuffers(int count, long buffers) {
        enter("nglGenBuffers");
        try {
            GlCoreFunctions.nglGenBuffers(count, buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenBuffers", failure);
            throw failure;
        }
    }

    public static void glBindBuffer(int target, int buffer) {
        enter("glBindBuffer");
        try {
            GlCoreFunctions.glBindBuffer(target, buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindBuffer", failure);
            throw failure;
        }
    }

    public static boolean glIsBuffer(int buffer) {
        enter("glIsBuffer");
        try {
            return GlCoreFunctions.glIsBuffer(buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsBuffer", failure);
            throw failure;
        }
    }

    public static void glDeleteBuffers(int buffer) {
        enter("glDeleteBuffers");
        try {
            GlCoreFunctions.glDeleteBuffers(buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteBuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteBuffers(java.nio.IntBuffer buffers) {
        enter("glDeleteBuffers");
        try {
            GlCoreFunctions.glDeleteBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteBuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteBuffers(int[] buffers) {
        enter("glDeleteBuffers");
        try {
            GlCoreFunctions.glDeleteBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteBuffers", failure);
            throw failure;
        }
    }

    public static void nglDeleteBuffers(int count, long buffers) {
        enter("nglDeleteBuffers");
        try {
            GlCoreFunctions.nglDeleteBuffers(count, buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteBuffers", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, long size, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, size, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void nglBufferData(int target, long size, long data, int usage) {
        enter("nglBufferData");
        try {
            GlCoreFunctions.nglBufferData(target, size, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, java.nio.ByteBuffer data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, java.nio.ShortBuffer data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, java.nio.IntBuffer data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, java.nio.LongBuffer data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, java.nio.FloatBuffer data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, java.nio.DoubleBuffer data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, short[] data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, int[] data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, long[] data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, float[] data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void glBufferData(int target, double[] data, int usage) {
        enter("glBufferData");
        try {
            GlCoreFunctions.glBufferData(target, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferData", failure);
            throw failure;
        }
    }

    public static void nglBufferSubData(int target, long offset, long size, long data) {
        enter("nglBufferSubData");
        try {
            GlCoreFunctions.nglBufferSubData(target, offset, size, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, java.nio.ByteBuffer data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, java.nio.ShortBuffer data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, java.nio.IntBuffer data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, java.nio.LongBuffer data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, java.nio.FloatBuffer data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, java.nio.DoubleBuffer data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, short[] data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, int[] data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, long[] data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, float[] data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void glBufferSubData(int target, long offset, double[] data) {
        enter("glBufferSubData");
        try {
            GlCoreFunctions.glBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferSubData", failure);
            throw failure;
        }
    }

    public static void nglGetBufferSubData(int target, long offset, long size, long data) {
        enter("nglGetBufferSubData");
        try {
            GlCoreFunctions.nglGetBufferSubData(target, offset, size, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.ByteBuffer data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.ShortBuffer data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.IntBuffer data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.LongBuffer data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.FloatBuffer data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, java.nio.DoubleBuffer data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, short[] data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, int[] data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, long[] data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, float[] data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetBufferSubData(int target, long offset, double[] data) {
        enter("glGetBufferSubData");
        try {
            GlCoreFunctions.glGetBufferSubData(target, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferSubData", failure);
            throw failure;
        }
    }

    public static void glMemoryBarrier(int p0) {
        enter("glMemoryBarrier");
        try {
            GlCompute.barrier(p0);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMemoryBarrier", failure);
            throw failure;
        }
    }

    public static void glDispatchCompute(int p0, int p1, int p2) {
        enter("glDispatchCompute");
        try {
            GlCompute.dispatch(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDispatchCompute", failure);
            throw failure;
        }
    }

    public static void glBindImageTexture(int p0, int p1, int p2, boolean p3, int p4, int p5, int p6) {
        enter("glBindImageTexture");
        try {
            GlCompute.bindImage(p0, p1, p2, p3, p4, p5, p6);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindImageTexture", failure);
            throw failure;
        }
    }

    public static int glGetProgramInterfacei(int p0, int p1, int p2) {
        enter("glGetProgramInterfacei");
        try {
            return GlResources.query(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramInterfacei", failure);
            throw failure;
        }
    }

    public static String glGetProgramResourceName(int p0, int p1, int p2, int p3) {
        enter("glGetProgramResourceName");
        try {
            return GlResources.name(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramResourceName", failure);
            throw failure;
        }
    }

    public static String glGetProgramResourceName(int p0, int p1, int p2) {
        enter("glGetProgramResourceName");
        try {
            return GlResources.name(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramResourceName", failure);
            throw failure;
        }
    }

    public static void glGetProgramResourceiv(int p0, int p1, int p2, java.nio.IntBuffer p3, java.nio.IntBuffer p4, java.nio.IntBuffer p5) {
        enter("glGetProgramResourceiv");
        try {
            GlResources.properties(p0, p1, p2, p3, p4, p5);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramResourceiv", failure);
            throw failure;
        }
    }

    public static void glGetProgramResourceiv(int p0, int p1, int p2, int[] p3, int[] p4, int[] p5) {
        enter("glGetProgramResourceiv");
        try {
            GlResources.properties(p0, p1, p2, p3, p4, p5);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetProgramResourceiv", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawElementsIndirectCount(int a, int b, long c, long d, int e, int f) {
        enter("nglMultiDrawElementsIndirectCount");
        try {
            GlMultiDraw.elementsIndirectCount(a,b,c,d,e,f);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawElementsIndirectCount", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawElementsIndirectCountARB(int a, int b, long c, long d, int e, int f) {
        enter("nglMultiDrawElementsIndirectCountARB");
        try {
            GlMultiDraw.elementsIndirectCount(a,b,c,d,e,f);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawElementsIndirectCountARB", failure);
            throw failure;
        }
    }

    public static void glGetTextureLevelParameteriv(int a, int b, int c, int[] d) {
        enter("glGetTextureLevelParameteriv");
        try {
            net.vulkanmod.gl.VkGlTexture.namedTextureLevel(a,0,b,c,d);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureLevelParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetTextureParameteriv(int a, int b, int[] c) {
        enter("glGetTextureParameteriv");
        try {
            net.vulkanmod.gl.VkGlTexture.namedTextureParameter(a,0,b,c);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetTextureLevelParameterivEXT(int a, int b, int c, int d, int[] e) {
        enter("glGetTextureLevelParameterivEXT");
        try {
            net.vulkanmod.gl.VkGlTexture.namedTextureLevel(a,b,c,d,e);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureLevelParameterivEXT", failure);
            throw failure;
        }
    }

    public static void glGetTextureParameterivEXT(int a, int b, int c, int[] d) {
        enter("glGetTextureParameterivEXT");
        try {
            net.vulkanmod.gl.VkGlTexture.namedTextureParameter(a,b,c,d);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureParameterivEXT", failure);
            throw failure;
        }
    }

    public static void glBindBufferBase(int target, int index, int buffer) {
        enter("glBindBufferBase");
        try {
            GlCoreFunctions.glBindBufferBase(target, index, buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindBufferBase", failure);
            throw failure;
        }
    }

    public static void glBindBufferRange(int target, int index, int buffer, long offset, long size) {
        enter("glBindBufferRange");
        try {
            GlCoreFunctions.glBindBufferRange(target, index, buffer, offset, size);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindBufferRange", failure);
            throw failure;
        }
    }

    public static int glCreateBuffers() {
        enter("glCreateBuffers");
        try {
            return GlCoreFunctions.glCreateBuffers();
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateBuffers", failure);
            throw failure;
        }
    }

    public static void glShaderStorageBlockBinding(int program, int blockIndex, int binding) {
        enter("glShaderStorageBlockBinding");
        try {
            GlCoreFunctions.glShaderStorageBlockBinding(program, blockIndex, binding);
        } catch (RuntimeException | LinkageError failure) {
            fault("glShaderStorageBlockBinding", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapBuffer(int target, int access) {
        enter("glMapBuffer");
        try {
            return GlCoreFunctions.glMapBuffer(target, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapBuffer", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapBuffer(int target, int access, java.nio.ByteBuffer oldBuffer) {
        enter("glMapBuffer");
        try {
            return GlCoreFunctions.glMapBuffer(target, access, oldBuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapBuffer", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapBuffer(int target, int access, long length, java.nio.ByteBuffer oldBuffer) {
        enter("glMapBuffer");
        try {
            return GlCoreFunctions.glMapBuffer(target, access, length, oldBuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapBuffer", failure);
            throw failure;
        }
    }

    public static long nglMapBuffer(int target, int access) {
        enter("nglMapBuffer");
        try {
            return GlCoreFunctions.nglMapBuffer(target, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMapBuffer", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapBufferRange(int target, long offset, long length, int access) {
        enter("glMapBufferRange");
        try {
            return GlCoreFunctions.glMapBufferRange(target, offset, length, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapBufferRange", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapBufferRange(int target, long offset, long length, int access, java.nio.ByteBuffer oldBuffer) {
        enter("glMapBufferRange");
        try {
            return GlCoreFunctions.glMapBufferRange(target, offset, length, access, oldBuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapBufferRange", failure);
            throw failure;
        }
    }

    public static long nglMapBufferRange(int target, long offset, long length, int access) {
        enter("nglMapBufferRange");
        try {
            return GlCoreFunctions.nglMapBufferRange(target, offset, length, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMapBufferRange", failure);
            throw failure;
        }
    }

    public static void glFlushMappedBufferRange(int target, long offset, long length) {
        enter("glFlushMappedBufferRange");
        try {
            GlCoreFunctions.glFlushMappedBufferRange(target, offset, length);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFlushMappedBufferRange", failure);
            throw failure;
        }
    }

    public static boolean glUnmapBuffer(int target) {
        enter("glUnmapBuffer");
        try {
            return GlCoreFunctions.glUnmapBuffer(target);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUnmapBuffer", failure);
            throw failure;
        }
    }

    public static void glCopyBufferSubData(int readTarget, int writeTarget, long readOffset, long writeOffset, long size) {
        enter("glCopyBufferSubData");
        try {
            GlCoreFunctions.glCopyBufferSubData(readTarget, writeTarget, readOffset, writeOffset, size);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyBufferSubData", failure);
            throw failure;
        }
    }

    public static void nglGetBufferParameteriv(int target, int pname, long params) {
        enter("nglGetBufferParameteriv");
        try {
            GlCoreFunctions.nglGetBufferParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetBufferParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetBufferParameteriv(int target, int pname, java.nio.IntBuffer params) {
        enter("glGetBufferParameteriv");
        try {
            GlCoreFunctions.glGetBufferParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetBufferParameteriv(int target, int pname, int[] params) {
        enter("glGetBufferParameteriv");
        try {
            GlCoreFunctions.glGetBufferParameteriv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferParameteriv", failure);
            throw failure;
        }
    }

    public static int glGetBufferParameteri(int target, int pname) {
        enter("glGetBufferParameteri");
        try {
            return GlCoreFunctions.glGetBufferParameteri(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferParameteri", failure);
            throw failure;
        }
    }

    public static void nglGetBufferParameteri64v(int target, int pname, long params) {
        enter("nglGetBufferParameteri64v");
        try {
            GlCoreFunctions.nglGetBufferParameteri64v(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetBufferParameteri64v", failure);
            throw failure;
        }
    }

    public static void glGetBufferParameteri64v(int target, int pname, java.nio.LongBuffer params) {
        enter("glGetBufferParameteri64v");
        try {
            GlCoreFunctions.glGetBufferParameteri64v(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferParameteri64v", failure);
            throw failure;
        }
    }

    public static void glGetBufferParameteri64v(int target, int pname, long[] params) {
        enter("glGetBufferParameteri64v");
        try {
            GlCoreFunctions.glGetBufferParameteri64v(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferParameteri64v", failure);
            throw failure;
        }
    }

    public static long glGetBufferParameteri64(int target, int pname) {
        enter("glGetBufferParameteri64");
        try {
            return GlCoreFunctions.glGetBufferParameteri64(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferParameteri64", failure);
            throw failure;
        }
    }

    public static void nglGetBufferPointerv(int target, int pname, long params) {
        enter("nglGetBufferPointerv");
        try {
            GlCoreFunctions.nglGetBufferPointerv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetBufferPointerv", failure);
            throw failure;
        }
    }

    public static void glGetBufferPointerv(int target, int pname, org.lwjgl.PointerBuffer params) {
        enter("glGetBufferPointerv");
        try {
            GlCoreFunctions.glGetBufferPointerv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferPointerv", failure);
            throw failure;
        }
    }

    public static long glGetBufferPointer(int target, int pname) {
        enter("glGetBufferPointer");
        try {
            return GlCoreFunctions.glGetBufferPointer(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetBufferPointer", failure);
            throw failure;
        }
    }

    public static int glGenFramebuffers() {
        enter("glGenFramebuffers");
        try {
            return GlCoreFunctions.glGenFramebuffers();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenFramebuffers", failure);
            throw failure;
        }
    }

    public static void glGenFramebuffers(java.nio.IntBuffer names) {
        enter("glGenFramebuffers");
        try {
            GlCoreFunctions.glGenFramebuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenFramebuffers", failure);
            throw failure;
        }
    }

    public static void glGenFramebuffers(int[] names) {
        enter("glGenFramebuffers");
        try {
            GlCoreFunctions.glGenFramebuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenFramebuffers", failure);
            throw failure;
        }
    }

    public static void nglGenFramebuffers(int count, long names) {
        enter("nglGenFramebuffers");
        try {
            GlCoreFunctions.nglGenFramebuffers(count, names);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenFramebuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteFramebuffers(int name) {
        enter("glDeleteFramebuffers");
        try {
            GlCoreFunctions.glDeleteFramebuffers(name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteFramebuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteFramebuffers(java.nio.IntBuffer names) {
        enter("glDeleteFramebuffers");
        try {
            GlCoreFunctions.glDeleteFramebuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteFramebuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteFramebuffers(int[] names) {
        enter("glDeleteFramebuffers");
        try {
            GlCoreFunctions.glDeleteFramebuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteFramebuffers", failure);
            throw failure;
        }
    }

    public static void nglDeleteFramebuffers(int count, long names) {
        enter("nglDeleteFramebuffers");
        try {
            GlCoreFunctions.nglDeleteFramebuffers(count, names);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteFramebuffers", failure);
            throw failure;
        }
    }

    public static boolean glIsFramebuffer(int name) {
        enter("glIsFramebuffer");
        try {
            return GlCoreFunctions.glIsFramebuffer(name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsFramebuffer", failure);
            throw failure;
        }
    }

    public static int glGenRenderbuffers() {
        enter("glGenRenderbuffers");
        try {
            return GlCoreFunctions.glGenRenderbuffers();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenRenderbuffers", failure);
            throw failure;
        }
    }

    public static void glGenRenderbuffers(java.nio.IntBuffer names) {
        enter("glGenRenderbuffers");
        try {
            GlCoreFunctions.glGenRenderbuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenRenderbuffers", failure);
            throw failure;
        }
    }

    public static void glGenRenderbuffers(int[] names) {
        enter("glGenRenderbuffers");
        try {
            GlCoreFunctions.glGenRenderbuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenRenderbuffers", failure);
            throw failure;
        }
    }

    public static void nglGenRenderbuffers(int count, long names) {
        enter("nglGenRenderbuffers");
        try {
            GlCoreFunctions.nglGenRenderbuffers(count, names);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenRenderbuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteRenderbuffers(int name) {
        enter("glDeleteRenderbuffers");
        try {
            GlCoreFunctions.glDeleteRenderbuffers(name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteRenderbuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteRenderbuffers(java.nio.IntBuffer names) {
        enter("glDeleteRenderbuffers");
        try {
            GlCoreFunctions.glDeleteRenderbuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteRenderbuffers", failure);
            throw failure;
        }
    }

    public static void glDeleteRenderbuffers(int[] names) {
        enter("glDeleteRenderbuffers");
        try {
            GlCoreFunctions.glDeleteRenderbuffers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteRenderbuffers", failure);
            throw failure;
        }
    }

    public static void nglDeleteRenderbuffers(int count, long names) {
        enter("nglDeleteRenderbuffers");
        try {
            GlCoreFunctions.nglDeleteRenderbuffers(count, names);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteRenderbuffers", failure);
            throw failure;
        }
    }

    public static boolean glIsRenderbuffer(int name) {
        enter("glIsRenderbuffer");
        try {
            return GlCoreFunctions.glIsRenderbuffer(name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsRenderbuffer", failure);
            throw failure;
        }
    }

    public static void glFramebufferTexture1D(int target, int attachment, int texTarget, int texture, int level) {
        enter("glFramebufferTexture1D");
        try {
            GlCoreFunctions.glFramebufferTexture1D(target, attachment, texTarget, texture, level);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFramebufferTexture1D", failure);
            throw failure;
        }
    }

    public static void glFramebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) {
        enter("glFramebufferTexture2D");
        try {
            GlCoreFunctions.glFramebufferTexture2D(target, attachment, texTarget, texture, level);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFramebufferTexture2D", failure);
            throw failure;
        }
    }

    public static void glFramebufferTexture3D(int target, int attachment, int texTarget, int texture, int level, int zOffset) {
        enter("glFramebufferTexture3D");
        try {
            GlCoreFunctions.glFramebufferTexture3D(target, attachment, texTarget, texture, level, zOffset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFramebufferTexture3D", failure);
            throw failure;
        }
    }

    public static void glFramebufferTextureLayer(int target, int attachment, int texture, int level, int layer) {
        enter("glFramebufferTextureLayer");
        try {
            GlCoreFunctions.glFramebufferTextureLayer(target, attachment, texture, level, layer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFramebufferTextureLayer", failure);
            throw failure;
        }
    }

    public static void glFramebufferTexture(int target, int attachment, int texture, int level) {
        enter("glFramebufferTexture");
        try {
            GlCoreFunctions.glFramebufferTexture(target, attachment, texture, level);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFramebufferTexture", failure);
            throw failure;
        }
    }

    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbufferTarget, int renderbuffer) {
        enter("glFramebufferRenderbuffer");
        try {
            GlCoreFunctions.glFramebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFramebufferRenderbuffer", failure);
            throw failure;
        }
    }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1, int mask, int filter) {
        enter("glBlitFramebuffer");
        try {
            GlCoreFunctions.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBlitFramebuffer", failure);
            throw failure;
        }
    }

    public static void glBindRenderbuffer(int target, int renderbuffer) {
        enter("glBindRenderbuffer");
        try {
            GlCoreFunctions.glBindRenderbuffer(target, renderbuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindRenderbuffer", failure);
            throw failure;
        }
    }

    public static void glRenderbufferStorage(int target, int internalFormat, int width, int height) {
        enter("glRenderbufferStorage");
        try {
            GlCoreFunctions.glRenderbufferStorage(target, internalFormat, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glRenderbufferStorage", failure);
            throw failure;
        }
    }

    public static void glRenderbufferStorageMultisample(int target, int samples, int internalFormat, int width, int height) {
        enter("glRenderbufferStorageMultisample");
        try {
            GlCoreFunctions.glRenderbufferStorageMultisample(target, samples, internalFormat, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glRenderbufferStorageMultisample", failure);
            throw failure;
        }
    }

    public static void glClearBufferiv(int buffer, int drawbuffer, java.nio.IntBuffer values) {
        enter("glClearBufferiv");
        try {
            GlCoreFunctions.glClearBufferiv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferiv", failure);
            throw failure;
        }
    }

    public static void glClearBufferiv(int buffer, int drawbuffer, int[] values) {
        enter("glClearBufferiv");
        try {
            GlCoreFunctions.glClearBufferiv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferiv", failure);
            throw failure;
        }
    }

    public static void nglClearBufferiv(int buffer, int drawbuffer, long values) {
        enter("nglClearBufferiv");
        try {
            GlCoreFunctions.nglClearBufferiv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglClearBufferiv", failure);
            throw failure;
        }
    }

    public static void glClearBufferuiv(int buffer, int drawbuffer, java.nio.IntBuffer values) {
        enter("glClearBufferuiv");
        try {
            GlCoreFunctions.glClearBufferuiv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferuiv", failure);
            throw failure;
        }
    }

    public static void glClearBufferuiv(int buffer, int drawbuffer, int[] values) {
        enter("glClearBufferuiv");
        try {
            GlCoreFunctions.glClearBufferuiv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferuiv", failure);
            throw failure;
        }
    }

    public static void nglClearBufferuiv(int buffer, int drawbuffer, long values) {
        enter("nglClearBufferuiv");
        try {
            GlCoreFunctions.nglClearBufferuiv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglClearBufferuiv", failure);
            throw failure;
        }
    }

    public static void glClearBufferfv(int buffer, int drawbuffer, java.nio.FloatBuffer values) {
        enter("glClearBufferfv");
        try {
            GlCoreFunctions.glClearBufferfv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferfv", failure);
            throw failure;
        }
    }

    public static void glClearBufferfv(int buffer, int drawbuffer, float[] values) {
        enter("glClearBufferfv");
        try {
            GlCoreFunctions.glClearBufferfv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferfv", failure);
            throw failure;
        }
    }

    public static void nglClearBufferfv(int buffer, int drawbuffer, long values) {
        enter("nglClearBufferfv");
        try {
            GlCoreFunctions.nglClearBufferfv(buffer, drawbuffer, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglClearBufferfv", failure);
            throw failure;
        }
    }

    public static void glClearBufferfi(int buffer, int drawbuffer, float depth, int stencil) {
        enter("glClearBufferfi");
        try {
            GlCoreFunctions.glClearBufferfi(buffer, drawbuffer, depth, stencil);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClearBufferfi", failure);
            throw failure;
        }
    }

    public static void glDrawBuffers(java.nio.IntBuffer buffers) {
        enter("glDrawBuffers");
        try {
            GlCoreFunctions.glDrawBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawBuffers", failure);
            throw failure;
        }
    }

    public static void glDrawBuffers(int[] buffers) {
        enter("glDrawBuffers");
        try {
            GlCoreFunctions.glDrawBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawBuffers", failure);
            throw failure;
        }
    }

    public static void glDrawBuffers(int buffer) {
        enter("glDrawBuffers");
        try {
            GlCoreFunctions.glDrawBuffers(buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawBuffers", failure);
            throw failure;
        }
    }

    public static void nglDrawBuffers(int count, long buffers) {
        enter("nglDrawBuffers");
        try {
            GlCoreFunctions.nglDrawBuffers(count, buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawBuffers", failure);
            throw failure;
        }
    }

    public static void glDrawBuffer(int buffer) {
        enter("glDrawBuffer");
        try {
            GlCoreFunctions.glDrawBuffer(buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawBuffer", failure);
            throw failure;
        }
    }

    public static void glReadBuffer(int buffer) {
        enter("glReadBuffer");
        try {
            GlCoreFunctions.glReadBuffer(buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadBuffer", failure);
            throw failure;
        }
    }

    public static void glColorMaski(int index, boolean red, boolean green, boolean blue, boolean alpha) {
        enter("glColorMaski");
        try {
            GlCoreFunctions.glColorMaski(index, red, green, blue, alpha);
        } catch (RuntimeException | LinkageError failure) {
            fault("glColorMaski", failure);
            throw failure;
        }
    }

    public static void glEnablei(int cap, int index) {
        enter("glEnablei");
        try {
            GlCoreFunctions.glEnablei(cap, index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glEnablei", failure);
            throw failure;
        }
    }

    public static void glDisablei(int cap, int index) {
        enter("glDisablei");
        try {
            GlCoreFunctions.glDisablei(cap, index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDisablei", failure);
            throw failure;
        }
    }

    public static boolean glIsEnabledi(int cap, int index) {
        enter("glIsEnabledi");
        try {
            return GlCoreFunctions.glIsEnabledi(cap, index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsEnabledi", failure);
            throw failure;
        }
    }

    public static int glGetFramebufferAttachmentParameteri(int target, int attachment, int pname) {
        enter("glGetFramebufferAttachmentParameteri");
        try {
            return GlCoreFunctions.glGetFramebufferAttachmentParameteri(target, attachment, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFramebufferAttachmentParameteri", failure);
            throw failure;
        }
    }

    public static void glGetFramebufferAttachmentParameteriv(int target, int attachment, int pname, java.nio.IntBuffer values) {
        enter("glGetFramebufferAttachmentParameteriv");
        try {
            GlCoreFunctions.glGetFramebufferAttachmentParameteriv(target, attachment, pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFramebufferAttachmentParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetFramebufferAttachmentParameteriv(int target, int attachment, int pname, int[] values) {
        enter("glGetFramebufferAttachmentParameteriv");
        try {
            GlCoreFunctions.glGetFramebufferAttachmentParameteriv(target, attachment, pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFramebufferAttachmentParameteriv", failure);
            throw failure;
        }
    }

    public static void nglGetFramebufferAttachmentParameteriv(int target, int attachment, int pname, long values) {
        enter("nglGetFramebufferAttachmentParameteriv");
        try {
            GlCoreFunctions.nglGetFramebufferAttachmentParameteriv(target, attachment, pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetFramebufferAttachmentParameteriv", failure);
            throw failure;
        }
    }

    public static int glGetRenderbufferParameteri(int target, int pname) {
        enter("glGetRenderbufferParameteri");
        try {
            return GlCoreFunctions.glGetRenderbufferParameteri(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetRenderbufferParameteri", failure);
            throw failure;
        }
    }

    public static void glGetRenderbufferParameteriv(int target, int pname, java.nio.IntBuffer values) {
        enter("glGetRenderbufferParameteriv");
        try {
            GlCoreFunctions.glGetRenderbufferParameteriv(target, pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetRenderbufferParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetRenderbufferParameteriv(int target, int pname, int[] values) {
        enter("glGetRenderbufferParameteriv");
        try {
            GlCoreFunctions.glGetRenderbufferParameteriv(target, pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetRenderbufferParameteriv", failure);
            throw failure;
        }
    }

    public static void nglGetRenderbufferParameteriv(int target, int pname, long values) {
        enter("nglGetRenderbufferParameteriv");
        try {
            GlCoreFunctions.nglGetRenderbufferParameteriv(target, pname, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetRenderbufferParameteriv", failure);
            throw failure;
        }
    }

    public static void glBindFragDataLocation(int program, int color, java.nio.ByteBuffer name) {
        enter("glBindFragDataLocation");
        try {
            GlCoreFunctions.glBindFragDataLocation(program, color, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindFragDataLocation", failure);
            throw failure;
        }
    }

    public static int glGetFragDataLocation(int program, java.nio.ByteBuffer name) {
        enter("glGetFragDataLocation");
        try {
            return GlCoreFunctions.glGetFragDataLocation(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFragDataLocation", failure);
            throw failure;
        }
    }

    public static void glBindFragDataLocation(int program, int color, CharSequence name) {
        enter("glBindFragDataLocation");
        try {
            GlCoreFunctions.glBindFragDataLocation(program, color, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindFragDataLocation", failure);
            throw failure;
        }
    }

    public static int glGetFragDataLocation(int program, CharSequence name) {
        enter("glGetFragDataLocation");
        try {
            return GlCoreFunctions.glGetFragDataLocation(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFragDataLocation", failure);
            throw failure;
        }
    }

    public static void nglBindFragDataLocation(int program, int color, long name) {
        enter("nglBindFragDataLocation");
        try {
            GlCoreFunctions.nglBindFragDataLocation(program, color, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglBindFragDataLocation", failure);
            throw failure;
        }
    }

    public static int nglGetFragDataLocation(int program, long name) {
        enter("nglGetFragDataLocation");
        try {
            return GlCoreFunctions.nglGetFragDataLocation(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetFragDataLocation", failure);
            throw failure;
        }
    }

    public static void glBindFragDataLocationIndexed(int program, int colorNumber, int index, java.nio.ByteBuffer name) {
        enter("glBindFragDataLocationIndexed");
        try {
            GlCoreFunctions.glBindFragDataLocationIndexed(program, colorNumber, index, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindFragDataLocationIndexed", failure);
            throw failure;
        }
    }

    public static void glBindFragDataLocationIndexed(int program, int colorNumber, int index, CharSequence name) {
        enter("glBindFragDataLocationIndexed");
        try {
            GlCoreFunctions.glBindFragDataLocationIndexed(program, colorNumber, index, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindFragDataLocationIndexed", failure);
            throw failure;
        }
    }

    public static void nglBindFragDataLocationIndexed(int program, int colorNumber, int index, long name) {
        enter("nglBindFragDataLocationIndexed");
        try {
            GlCoreFunctions.nglBindFragDataLocationIndexed(program, colorNumber, index, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglBindFragDataLocationIndexed", failure);
            throw failure;
        }
    }

    public static int glGetFragDataIndex(int program, java.nio.ByteBuffer name) {
        enter("glGetFragDataIndex");
        try {
            return GlCoreFunctions.glGetFragDataIndex(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFragDataIndex", failure);
            throw failure;
        }
    }

    public static int glGetFragDataIndex(int program, CharSequence name) {
        enter("glGetFragDataIndex");
        try {
            return GlCoreFunctions.glGetFragDataIndex(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetFragDataIndex", failure);
            throw failure;
        }
    }

    public static int nglGetFragDataIndex(int program, long name) {
        enter("nglGetFragDataIndex");
        try {
            return GlCoreFunctions.nglGetFragDataIndex(program, name);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetFragDataIndex", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1f(int p0, float p1) {
        enter("glVertexAttrib1f");
        try {
            GlCoreFunctions.glVertexAttrib1f(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1f", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1s(int p0, short p1) {
        enter("glVertexAttrib1s");
        try {
            GlCoreFunctions.glVertexAttrib1s(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1s", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1d(int p0, double p1) {
        enter("glVertexAttrib1d");
        try {
            GlCoreFunctions.glVertexAttrib1d(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1d", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2f(int p0, float p1, float p2) {
        enter("glVertexAttrib2f");
        try {
            GlCoreFunctions.glVertexAttrib2f(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2f", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2s(int p0, short p1, short p2) {
        enter("glVertexAttrib2s");
        try {
            GlCoreFunctions.glVertexAttrib2s(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2s", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2d(int p0, double p1, double p2) {
        enter("glVertexAttrib2d");
        try {
            GlCoreFunctions.glVertexAttrib2d(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2d", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3f(int p0, float p1, float p2, float p3) {
        enter("glVertexAttrib3f");
        try {
            GlCoreFunctions.glVertexAttrib3f(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3f", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3s(int p0, short p1, short p2, short p3) {
        enter("glVertexAttrib3s");
        try {
            GlCoreFunctions.glVertexAttrib3s(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3s", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3d(int p0, double p1, double p2, double p3) {
        enter("glVertexAttrib3d");
        try {
            GlCoreFunctions.glVertexAttrib3d(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3d", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4f(int p0, float p1, float p2, float p3, float p4) {
        enter("glVertexAttrib4f");
        try {
            GlCoreFunctions.glVertexAttrib4f(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4f", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4s(int p0, short p1, short p2, short p3, short p4) {
        enter("glVertexAttrib4s");
        try {
            GlCoreFunctions.glVertexAttrib4s(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4s", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4d(int p0, double p1, double p2, double p3, double p4) {
        enter("glVertexAttrib4d");
        try {
            GlCoreFunctions.glVertexAttrib4d(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4d", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nub(int p0, byte p1, byte p2, byte p3, byte p4) {
        enter("glVertexAttrib4Nub");
        try {
            GlCoreFunctions.glVertexAttrib4Nub(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nub", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib1fv(int p0, long p1) {
        enter("nglVertexAttrib1fv");
        try {
            GlCoreFunctions.nglVertexAttrib1fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib1fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1fv(int p0, java.nio.FloatBuffer p1) {
        enter("glVertexAttrib1fv");
        try {
            GlCoreFunctions.glVertexAttrib1fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1fv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib1sv(int p0, long p1) {
        enter("nglVertexAttrib1sv");
        try {
            GlCoreFunctions.nglVertexAttrib1sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib1sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1sv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib1sv");
        try {
            GlCoreFunctions.glVertexAttrib1sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1sv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib1dv(int p0, long p1) {
        enter("nglVertexAttrib1dv");
        try {
            GlCoreFunctions.nglVertexAttrib1dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib1dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glVertexAttrib1dv");
        try {
            GlCoreFunctions.glVertexAttrib1dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1dv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib2fv(int p0, long p1) {
        enter("nglVertexAttrib2fv");
        try {
            GlCoreFunctions.nglVertexAttrib2fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib2fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2fv(int p0, java.nio.FloatBuffer p1) {
        enter("glVertexAttrib2fv");
        try {
            GlCoreFunctions.glVertexAttrib2fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2fv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib2sv(int p0, long p1) {
        enter("nglVertexAttrib2sv");
        try {
            GlCoreFunctions.nglVertexAttrib2sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib2sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2sv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib2sv");
        try {
            GlCoreFunctions.glVertexAttrib2sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2sv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib2dv(int p0, long p1) {
        enter("nglVertexAttrib2dv");
        try {
            GlCoreFunctions.nglVertexAttrib2dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib2dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glVertexAttrib2dv");
        try {
            GlCoreFunctions.glVertexAttrib2dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2dv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib3fv(int p0, long p1) {
        enter("nglVertexAttrib3fv");
        try {
            GlCoreFunctions.nglVertexAttrib3fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib3fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3fv(int p0, java.nio.FloatBuffer p1) {
        enter("glVertexAttrib3fv");
        try {
            GlCoreFunctions.glVertexAttrib3fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3fv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib3sv(int p0, long p1) {
        enter("nglVertexAttrib3sv");
        try {
            GlCoreFunctions.nglVertexAttrib3sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib3sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3sv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib3sv");
        try {
            GlCoreFunctions.glVertexAttrib3sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3sv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib3dv(int p0, long p1) {
        enter("nglVertexAttrib3dv");
        try {
            GlCoreFunctions.nglVertexAttrib3dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib3dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glVertexAttrib3dv");
        try {
            GlCoreFunctions.glVertexAttrib3dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3dv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4fv(int p0, long p1) {
        enter("nglVertexAttrib4fv");
        try {
            GlCoreFunctions.nglVertexAttrib4fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4fv(int p0, java.nio.FloatBuffer p1) {
        enter("glVertexAttrib4fv");
        try {
            GlCoreFunctions.glVertexAttrib4fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4fv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4sv(int p0, long p1) {
        enter("nglVertexAttrib4sv");
        try {
            GlCoreFunctions.nglVertexAttrib4sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4sv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib4sv");
        try {
            GlCoreFunctions.glVertexAttrib4sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4sv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4dv(int p0, long p1) {
        enter("nglVertexAttrib4dv");
        try {
            GlCoreFunctions.nglVertexAttrib4dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4dv(int p0, java.nio.DoubleBuffer p1) {
        enter("glVertexAttrib4dv");
        try {
            GlCoreFunctions.glVertexAttrib4dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4dv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4iv(int p0, long p1) {
        enter("nglVertexAttrib4iv");
        try {
            GlCoreFunctions.nglVertexAttrib4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4iv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttrib4iv");
        try {
            GlCoreFunctions.glVertexAttrib4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4iv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4bv(int p0, long p1) {
        enter("nglVertexAttrib4bv");
        try {
            GlCoreFunctions.nglVertexAttrib4bv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4bv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4bv(int p0, java.nio.ByteBuffer p1) {
        enter("glVertexAttrib4bv");
        try {
            GlCoreFunctions.glVertexAttrib4bv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4bv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4ubv(int p0, long p1) {
        enter("nglVertexAttrib4ubv");
        try {
            GlCoreFunctions.nglVertexAttrib4ubv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4ubv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4ubv(int p0, java.nio.ByteBuffer p1) {
        enter("glVertexAttrib4ubv");
        try {
            GlCoreFunctions.glVertexAttrib4ubv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4ubv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4usv(int p0, long p1) {
        enter("nglVertexAttrib4usv");
        try {
            GlCoreFunctions.nglVertexAttrib4usv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4usv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4usv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib4usv");
        try {
            GlCoreFunctions.glVertexAttrib4usv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4usv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4uiv(int p0, long p1) {
        enter("nglVertexAttrib4uiv");
        try {
            GlCoreFunctions.nglVertexAttrib4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4uiv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttrib4uiv");
        try {
            GlCoreFunctions.glVertexAttrib4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4Nbv(int p0, long p1) {
        enter("nglVertexAttrib4Nbv");
        try {
            GlCoreFunctions.nglVertexAttrib4Nbv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4Nbv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nbv(int p0, java.nio.ByteBuffer p1) {
        enter("glVertexAttrib4Nbv");
        try {
            GlCoreFunctions.glVertexAttrib4Nbv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nbv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4Nsv(int p0, long p1) {
        enter("nglVertexAttrib4Nsv");
        try {
            GlCoreFunctions.nglVertexAttrib4Nsv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4Nsv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nsv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib4Nsv");
        try {
            GlCoreFunctions.glVertexAttrib4Nsv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nsv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4Niv(int p0, long p1) {
        enter("nglVertexAttrib4Niv");
        try {
            GlCoreFunctions.nglVertexAttrib4Niv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4Niv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Niv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttrib4Niv");
        try {
            GlCoreFunctions.glVertexAttrib4Niv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Niv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4Nubv(int p0, long p1) {
        enter("nglVertexAttrib4Nubv");
        try {
            GlCoreFunctions.nglVertexAttrib4Nubv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4Nubv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nubv(int p0, java.nio.ByteBuffer p1) {
        enter("glVertexAttrib4Nubv");
        try {
            GlCoreFunctions.glVertexAttrib4Nubv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nubv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4Nusv(int p0, long p1) {
        enter("nglVertexAttrib4Nusv");
        try {
            GlCoreFunctions.nglVertexAttrib4Nusv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4Nusv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nusv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttrib4Nusv");
        try {
            GlCoreFunctions.glVertexAttrib4Nusv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nusv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttrib4Nuiv(int p0, long p1) {
        enter("nglVertexAttrib4Nuiv");
        try {
            GlCoreFunctions.nglVertexAttrib4Nuiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttrib4Nuiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nuiv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttrib4Nuiv");
        try {
            GlCoreFunctions.glVertexAttrib4Nuiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nuiv", failure);
            throw failure;
        }
    }

    public static void nglGetVertexAttribiv(int p0, int p1, long p2) {
        enter("nglGetVertexAttribiv");
        try {
            GlCoreFunctions.nglGetVertexAttribiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetVertexAttribiv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribiv(int p0, int p1, java.nio.IntBuffer p2) {
        enter("glGetVertexAttribiv");
        try {
            GlCoreFunctions.glGetVertexAttribiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribiv", failure);
            throw failure;
        }
    }

    public static int glGetVertexAttribi(int p0, int p1) {
        enter("glGetVertexAttribi");
        try {
            return GlCoreFunctions.glGetVertexAttribi(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribi", failure);
            throw failure;
        }
    }

    public static void nglGetVertexAttribfv(int p0, int p1, long p2) {
        enter("nglGetVertexAttribfv");
        try {
            GlCoreFunctions.nglGetVertexAttribfv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetVertexAttribfv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribfv(int p0, int p1, java.nio.FloatBuffer p2) {
        enter("glGetVertexAttribfv");
        try {
            GlCoreFunctions.glGetVertexAttribfv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribfv", failure);
            throw failure;
        }
    }

    public static void nglGetVertexAttribdv(int p0, int p1, long p2) {
        enter("nglGetVertexAttribdv");
        try {
            GlCoreFunctions.nglGetVertexAttribdv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetVertexAttribdv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribdv(int p0, int p1, java.nio.DoubleBuffer p2) {
        enter("glGetVertexAttribdv");
        try {
            GlCoreFunctions.glGetVertexAttribdv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribdv", failure);
            throw failure;
        }
    }

    public static void nglGetVertexAttribPointerv(int p0, int p1, long p2) {
        enter("nglGetVertexAttribPointerv");
        try {
            GlCoreFunctions.nglGetVertexAttribPointerv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetVertexAttribPointerv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribPointerv(int p0, int p1, org.lwjgl.PointerBuffer p2) {
        enter("glGetVertexAttribPointerv");
        try {
            GlCoreFunctions.glGetVertexAttribPointerv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribPointerv", failure);
            throw failure;
        }
    }

    public static long glGetVertexAttribPointer(int p0, int p1) {
        enter("glGetVertexAttribPointer");
        try {
            return GlCoreFunctions.glGetVertexAttribPointer(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1fv(int p0, float[] p1) {
        enter("glVertexAttrib1fv");
        try {
            GlCoreFunctions.glVertexAttrib1fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1sv(int p0, short[] p1) {
        enter("glVertexAttrib1sv");
        try {
            GlCoreFunctions.glVertexAttrib1sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib1dv(int p0, double[] p1) {
        enter("glVertexAttrib1dv");
        try {
            GlCoreFunctions.glVertexAttrib1dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib1dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2fv(int p0, float[] p1) {
        enter("glVertexAttrib2fv");
        try {
            GlCoreFunctions.glVertexAttrib2fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2sv(int p0, short[] p1) {
        enter("glVertexAttrib2sv");
        try {
            GlCoreFunctions.glVertexAttrib2sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib2dv(int p0, double[] p1) {
        enter("glVertexAttrib2dv");
        try {
            GlCoreFunctions.glVertexAttrib2dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib2dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3fv(int p0, float[] p1) {
        enter("glVertexAttrib3fv");
        try {
            GlCoreFunctions.glVertexAttrib3fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3sv(int p0, short[] p1) {
        enter("glVertexAttrib3sv");
        try {
            GlCoreFunctions.glVertexAttrib3sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib3dv(int p0, double[] p1) {
        enter("glVertexAttrib3dv");
        try {
            GlCoreFunctions.glVertexAttrib3dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib3dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4fv(int p0, float[] p1) {
        enter("glVertexAttrib4fv");
        try {
            GlCoreFunctions.glVertexAttrib4fv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4fv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4sv(int p0, short[] p1) {
        enter("glVertexAttrib4sv");
        try {
            GlCoreFunctions.glVertexAttrib4sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4dv(int p0, double[] p1) {
        enter("glVertexAttrib4dv");
        try {
            GlCoreFunctions.glVertexAttrib4dv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4dv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4iv(int p0, int[] p1) {
        enter("glVertexAttrib4iv");
        try {
            GlCoreFunctions.glVertexAttrib4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4usv(int p0, short[] p1) {
        enter("glVertexAttrib4usv");
        try {
            GlCoreFunctions.glVertexAttrib4usv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4usv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4uiv(int p0, int[] p1) {
        enter("glVertexAttrib4uiv");
        try {
            GlCoreFunctions.glVertexAttrib4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nsv(int p0, short[] p1) {
        enter("glVertexAttrib4Nsv");
        try {
            GlCoreFunctions.glVertexAttrib4Nsv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nsv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Niv(int p0, int[] p1) {
        enter("glVertexAttrib4Niv");
        try {
            GlCoreFunctions.glVertexAttrib4Niv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Niv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nusv(int p0, short[] p1) {
        enter("glVertexAttrib4Nusv");
        try {
            GlCoreFunctions.glVertexAttrib4Nusv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nusv", failure);
            throw failure;
        }
    }

    public static void glVertexAttrib4Nuiv(int p0, int[] p1) {
        enter("glVertexAttrib4Nuiv");
        try {
            GlCoreFunctions.glVertexAttrib4Nuiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttrib4Nuiv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribiv(int p0, int p1, int[] p2) {
        enter("glGetVertexAttribiv");
        try {
            GlCoreFunctions.glGetVertexAttribiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribiv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribfv(int p0, int p1, float[] p2) {
        enter("glGetVertexAttribfv");
        try {
            GlCoreFunctions.glGetVertexAttribfv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribfv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribdv(int p0, int p1, double[] p2) {
        enter("glGetVertexAttribdv");
        try {
            GlCoreFunctions.glGetVertexAttribdv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribdv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI1i(int p0, int p1) {
        enter("glVertexAttribI1i");
        try {
            GlCoreFunctions.glVertexAttribI1i(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI1i", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI2i(int p0, int p1, int p2) {
        enter("glVertexAttribI2i");
        try {
            GlCoreFunctions.glVertexAttribI2i(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI2i", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI3i(int p0, int p1, int p2, int p3) {
        enter("glVertexAttribI3i");
        try {
            GlCoreFunctions.glVertexAttribI3i(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI3i", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4i(int p0, int p1, int p2, int p3, int p4) {
        enter("glVertexAttribI4i");
        try {
            GlCoreFunctions.glVertexAttribI4i(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4i", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI1ui(int p0, int p1) {
        enter("glVertexAttribI1ui");
        try {
            GlCoreFunctions.glVertexAttribI1ui(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI1ui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI2ui(int p0, int p1, int p2) {
        enter("glVertexAttribI2ui");
        try {
            GlCoreFunctions.glVertexAttribI2ui(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI2ui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI3ui(int p0, int p1, int p2, int p3) {
        enter("glVertexAttribI3ui");
        try {
            GlCoreFunctions.glVertexAttribI3ui(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI3ui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4ui(int p0, int p1, int p2, int p3, int p4) {
        enter("glVertexAttribI4ui");
        try {
            GlCoreFunctions.glVertexAttribI4ui(p0, p1, p2, p3, p4);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4ui", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI1iv(int p0, long p1) {
        enter("nglVertexAttribI1iv");
        try {
            GlCoreFunctions.nglVertexAttribI1iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI1iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI1iv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI1iv");
        try {
            GlCoreFunctions.glVertexAttribI1iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI1iv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI2iv(int p0, long p1) {
        enter("nglVertexAttribI2iv");
        try {
            GlCoreFunctions.nglVertexAttribI2iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI2iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI2iv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI2iv");
        try {
            GlCoreFunctions.glVertexAttribI2iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI2iv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI3iv(int p0, long p1) {
        enter("nglVertexAttribI3iv");
        try {
            GlCoreFunctions.nglVertexAttribI3iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI3iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI3iv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI3iv");
        try {
            GlCoreFunctions.glVertexAttribI3iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI3iv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI4iv(int p0, long p1) {
        enter("nglVertexAttribI4iv");
        try {
            GlCoreFunctions.nglVertexAttribI4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI4iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4iv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI4iv");
        try {
            GlCoreFunctions.glVertexAttribI4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4iv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI1uiv(int p0, long p1) {
        enter("nglVertexAttribI1uiv");
        try {
            GlCoreFunctions.nglVertexAttribI1uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI1uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI1uiv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI1uiv");
        try {
            GlCoreFunctions.glVertexAttribI1uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI1uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI2uiv(int p0, long p1) {
        enter("nglVertexAttribI2uiv");
        try {
            GlCoreFunctions.nglVertexAttribI2uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI2uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI2uiv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI2uiv");
        try {
            GlCoreFunctions.glVertexAttribI2uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI2uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI3uiv(int p0, long p1) {
        enter("nglVertexAttribI3uiv");
        try {
            GlCoreFunctions.nglVertexAttribI3uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI3uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI3uiv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI3uiv");
        try {
            GlCoreFunctions.glVertexAttribI3uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI3uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI4uiv(int p0, long p1) {
        enter("nglVertexAttribI4uiv");
        try {
            GlCoreFunctions.nglVertexAttribI4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI4uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4uiv(int p0, java.nio.IntBuffer p1) {
        enter("glVertexAttribI4uiv");
        try {
            GlCoreFunctions.glVertexAttribI4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI4bv(int p0, long p1) {
        enter("nglVertexAttribI4bv");
        try {
            GlCoreFunctions.nglVertexAttribI4bv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI4bv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4bv(int p0, java.nio.ByteBuffer p1) {
        enter("glVertexAttribI4bv");
        try {
            GlCoreFunctions.glVertexAttribI4bv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4bv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI4sv(int p0, long p1) {
        enter("nglVertexAttribI4sv");
        try {
            GlCoreFunctions.nglVertexAttribI4sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI4sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4sv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttribI4sv");
        try {
            GlCoreFunctions.glVertexAttribI4sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4sv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI4ubv(int p0, long p1) {
        enter("nglVertexAttribI4ubv");
        try {
            GlCoreFunctions.nglVertexAttribI4ubv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI4ubv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4ubv(int p0, java.nio.ByteBuffer p1) {
        enter("glVertexAttribI4ubv");
        try {
            GlCoreFunctions.glVertexAttribI4ubv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4ubv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribI4usv(int p0, long p1) {
        enter("nglVertexAttribI4usv");
        try {
            GlCoreFunctions.nglVertexAttribI4usv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribI4usv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4usv(int p0, java.nio.ShortBuffer p1) {
        enter("glVertexAttribI4usv");
        try {
            GlCoreFunctions.glVertexAttribI4usv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4usv", failure);
            throw failure;
        }
    }

    public static void nglGetVertexAttribIiv(int p0, int p1, long p2) {
        enter("nglGetVertexAttribIiv");
        try {
            GlCoreFunctions.nglGetVertexAttribIiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetVertexAttribIiv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribIiv(int p0, int p1, java.nio.IntBuffer p2) {
        enter("glGetVertexAttribIiv");
        try {
            GlCoreFunctions.glGetVertexAttribIiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribIiv", failure);
            throw failure;
        }
    }

    public static int glGetVertexAttribIi(int p0, int p1) {
        enter("glGetVertexAttribIi");
        try {
            return GlCoreFunctions.glGetVertexAttribIi(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribIi", failure);
            throw failure;
        }
    }

    public static void nglGetVertexAttribIuiv(int p0, int p1, long p2) {
        enter("nglGetVertexAttribIuiv");
        try {
            GlCoreFunctions.nglGetVertexAttribIuiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetVertexAttribIuiv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribIuiv(int p0, int p1, java.nio.IntBuffer p2) {
        enter("glGetVertexAttribIuiv");
        try {
            GlCoreFunctions.glGetVertexAttribIuiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribIuiv", failure);
            throw failure;
        }
    }

    public static int glGetVertexAttribIui(int p0, int p1) {
        enter("glGetVertexAttribIui");
        try {
            return GlCoreFunctions.glGetVertexAttribIui(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribIui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI1iv(int p0, int[] p1) {
        enter("glVertexAttribI1iv");
        try {
            GlCoreFunctions.glVertexAttribI1iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI1iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI2iv(int p0, int[] p1) {
        enter("glVertexAttribI2iv");
        try {
            GlCoreFunctions.glVertexAttribI2iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI2iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI3iv(int p0, int[] p1) {
        enter("glVertexAttribI3iv");
        try {
            GlCoreFunctions.glVertexAttribI3iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI3iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4iv(int p0, int[] p1) {
        enter("glVertexAttribI4iv");
        try {
            GlCoreFunctions.glVertexAttribI4iv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4iv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI1uiv(int p0, int[] p1) {
        enter("glVertexAttribI1uiv");
        try {
            GlCoreFunctions.glVertexAttribI1uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI1uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI2uiv(int p0, int[] p1) {
        enter("glVertexAttribI2uiv");
        try {
            GlCoreFunctions.glVertexAttribI2uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI2uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI3uiv(int p0, int[] p1) {
        enter("glVertexAttribI3uiv");
        try {
            GlCoreFunctions.glVertexAttribI3uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI3uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4uiv(int p0, int[] p1) {
        enter("glVertexAttribI4uiv");
        try {
            GlCoreFunctions.glVertexAttribI4uiv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4sv(int p0, short[] p1) {
        enter("glVertexAttribI4sv");
        try {
            GlCoreFunctions.glVertexAttribI4sv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4sv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribI4usv(int p0, short[] p1) {
        enter("glVertexAttribI4usv");
        try {
            GlCoreFunctions.glVertexAttribI4usv(p0, p1);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribI4usv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribIiv(int p0, int p1, int[] p2) {
        enter("glGetVertexAttribIiv");
        try {
            GlCoreFunctions.glGetVertexAttribIiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribIiv", failure);
            throw failure;
        }
    }

    public static void glGetVertexAttribIuiv(int p0, int p1, int[] p2) {
        enter("glGetVertexAttribIuiv");
        try {
            GlCoreFunctions.glGetVertexAttribIuiv(p0, p1, p2);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetVertexAttribIuiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP1ui(int p0, int p1, boolean p2, int p3) {
        enter("glVertexAttribP1ui");
        try {
            GlCoreFunctions.glVertexAttribP1ui(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP1ui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP2ui(int p0, int p1, boolean p2, int p3) {
        enter("glVertexAttribP2ui");
        try {
            GlCoreFunctions.glVertexAttribP2ui(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP2ui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP3ui(int p0, int p1, boolean p2, int p3) {
        enter("glVertexAttribP3ui");
        try {
            GlCoreFunctions.glVertexAttribP3ui(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP3ui", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP4ui(int p0, int p1, boolean p2, int p3) {
        enter("glVertexAttribP4ui");
        try {
            GlCoreFunctions.glVertexAttribP4ui(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP4ui", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribP1uiv(int p0, int p1, boolean p2, long p3) {
        enter("nglVertexAttribP1uiv");
        try {
            GlCoreFunctions.nglVertexAttribP1uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribP1uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP1uiv(int p0, int p1, boolean p2, java.nio.IntBuffer p3) {
        enter("glVertexAttribP1uiv");
        try {
            GlCoreFunctions.glVertexAttribP1uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP1uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribP2uiv(int p0, int p1, boolean p2, long p3) {
        enter("nglVertexAttribP2uiv");
        try {
            GlCoreFunctions.nglVertexAttribP2uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribP2uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP2uiv(int p0, int p1, boolean p2, java.nio.IntBuffer p3) {
        enter("glVertexAttribP2uiv");
        try {
            GlCoreFunctions.glVertexAttribP2uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP2uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribP3uiv(int p0, int p1, boolean p2, long p3) {
        enter("nglVertexAttribP3uiv");
        try {
            GlCoreFunctions.nglVertexAttribP3uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribP3uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP3uiv(int p0, int p1, boolean p2, java.nio.IntBuffer p3) {
        enter("glVertexAttribP3uiv");
        try {
            GlCoreFunctions.glVertexAttribP3uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP3uiv", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribP4uiv(int p0, int p1, boolean p2, long p3) {
        enter("nglVertexAttribP4uiv");
        try {
            GlCoreFunctions.nglVertexAttribP4uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribP4uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP4uiv(int p0, int p1, boolean p2, java.nio.IntBuffer p3) {
        enter("glVertexAttribP4uiv");
        try {
            GlCoreFunctions.glVertexAttribP4uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP4uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP1uiv(int p0, int p1, boolean p2, int[] p3) {
        enter("glVertexAttribP1uiv");
        try {
            GlCoreFunctions.glVertexAttribP1uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP1uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP2uiv(int p0, int p1, boolean p2, int[] p3) {
        enter("glVertexAttribP2uiv");
        try {
            GlCoreFunctions.glVertexAttribP2uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP2uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP3uiv(int p0, int p1, boolean p2, int[] p3) {
        enter("glVertexAttribP3uiv");
        try {
            GlCoreFunctions.glVertexAttribP3uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP3uiv", failure);
            throw failure;
        }
    }

    public static void glVertexAttribP4uiv(int p0, int p1, boolean p2, int[] p3) {
        enter("glVertexAttribP4uiv");
        try {
            GlCoreFunctions.glVertexAttribP4uiv(p0, p1, p2, p3);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribP4uiv", failure);
            throw failure;
        }
    }

    public static void glCreateBuffers(java.nio.IntBuffer buffers) {
        enter("glCreateBuffers");
        try {
            GlCoreFunctions.glCreateBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateBuffers", failure);
            throw failure;
        }
    }

    public static void glCreateBuffers(int[] buffers) {
        enter("glCreateBuffers");
        try {
            GlCoreFunctions.glCreateBuffers(buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateBuffers", failure);
            throw failure;
        }
    }

    public static void nglCreateBuffers(int n, long buffers) {
        enter("nglCreateBuffers");
        try {
            GlCoreFunctions.nglCreateBuffers(n, buffers);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCreateBuffers", failure);
            throw failure;
        }
    }

    public static void glCopyNamedBufferSubData(int readBuffer, int writeBuffer, long readOffset, long writeOffset, long size) {
        enter("glCopyNamedBufferSubData");
        try {
            GlCoreFunctions.glCopyNamedBufferSubData(readBuffer, writeBuffer, readOffset, writeOffset, size);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void nglBufferStorage(int target, long size, long data, int flags) {
        enter("nglBufferStorage");
        try {
            GlCoreFunctions.nglBufferStorage(target, size, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, long size, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, size, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void nglNamedBufferStorage(int buffer, long size, long data, int flags) {
        enter("nglNamedBufferStorage");
        try {
            GlCoreFunctions.nglNamedBufferStorage(buffer, size, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, long size, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, size, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, java.nio.ByteBuffer data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, java.nio.ByteBuffer data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, java.nio.ShortBuffer data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, java.nio.ShortBuffer data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, java.nio.IntBuffer data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, java.nio.IntBuffer data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, java.nio.FloatBuffer data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, java.nio.FloatBuffer data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, java.nio.DoubleBuffer data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, java.nio.DoubleBuffer data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, short[] data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, short[] data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, int[] data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, int[] data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, float[] data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, float[] data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void glBufferStorage(int target, double[] data, int flags) {
        enter("glBufferStorage");
        try {
            GlCoreFunctions.glBufferStorage(target, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBufferStorage", failure);
            throw failure;
        }
    }

    public static void glNamedBufferStorage(int buffer, double[] data, int flags) {
        enter("glNamedBufferStorage");
        try {
            GlCoreFunctions.glNamedBufferStorage(buffer, data, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferStorage", failure);
            throw failure;
        }
    }

    public static void nglNamedBufferData(int buffer, long size, long data, int usage) {
        enter("nglNamedBufferData");
        try {
            GlCoreFunctions.nglNamedBufferData(buffer, size, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, long size, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, size, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, java.nio.ByteBuffer data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, java.nio.ShortBuffer data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, java.nio.IntBuffer data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, java.nio.LongBuffer data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, java.nio.FloatBuffer data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, java.nio.DoubleBuffer data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, short[] data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, int[] data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, long[] data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, float[] data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferData(int buffer, double[] data, int usage) {
        enter("glNamedBufferData");
        try {
            GlCoreFunctions.glNamedBufferData(buffer, data, usage);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferData", failure);
            throw failure;
        }
    }

    public static void nglNamedBufferSubData(int buffer, long offset, long size, long data) {
        enter("nglNamedBufferSubData");
        try {
            GlCoreFunctions.nglNamedBufferSubData(buffer, offset, size, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void nglGetNamedBufferSubData(int buffer, long offset, long size, long data) {
        enter("nglGetNamedBufferSubData");
        try {
            GlCoreFunctions.nglGetNamedBufferSubData(buffer, offset, size, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, java.nio.ByteBuffer data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, java.nio.ByteBuffer data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, java.nio.ShortBuffer data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, java.nio.ShortBuffer data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, java.nio.IntBuffer data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, java.nio.IntBuffer data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, java.nio.LongBuffer data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, java.nio.LongBuffer data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, java.nio.FloatBuffer data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, java.nio.FloatBuffer data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, java.nio.DoubleBuffer data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, java.nio.DoubleBuffer data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, short[] data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, short[] data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, int[] data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, int[] data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, long[] data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, long[] data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, float[] data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, float[] data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glNamedBufferSubData(int buffer, long offset, double[] data) {
        enter("glNamedBufferSubData");
        try {
            GlCoreFunctions.glNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferSubData(int buffer, long offset, double[] data) {
        enter("glGetNamedBufferSubData");
        try {
            GlCoreFunctions.glGetNamedBufferSubData(buffer, offset, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferSubData", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapNamedBuffer(int buffer, int access) {
        enter("glMapNamedBuffer");
        try {
            return GlCoreFunctions.glMapNamedBuffer(buffer, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapNamedBuffer", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapNamedBuffer(int buffer, int access, java.nio.ByteBuffer oldBuffer) {
        enter("glMapNamedBuffer");
        try {
            return GlCoreFunctions.glMapNamedBuffer(buffer, access, oldBuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapNamedBuffer", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapNamedBuffer(int buffer, int access, long length, java.nio.ByteBuffer oldBuffer) {
        enter("glMapNamedBuffer");
        try {
            return GlCoreFunctions.glMapNamedBuffer(buffer, access, length, oldBuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapNamedBuffer", failure);
            throw failure;
        }
    }

    public static long nglMapNamedBuffer(int buffer, int access) {
        enter("nglMapNamedBuffer");
        try {
            return GlCoreFunctions.nglMapNamedBuffer(buffer, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMapNamedBuffer", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapNamedBufferRange(int buffer, long offset, long length, int access) {
        enter("glMapNamedBufferRange");
        try {
            return GlCoreFunctions.glMapNamedBufferRange(buffer, offset, length, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapNamedBufferRange", failure);
            throw failure;
        }
    }

    public static java.nio.ByteBuffer glMapNamedBufferRange(int buffer, long offset, long length, int access, java.nio.ByteBuffer oldBuffer) {
        enter("glMapNamedBufferRange");
        try {
            return GlCoreFunctions.glMapNamedBufferRange(buffer, offset, length, access, oldBuffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMapNamedBufferRange", failure);
            throw failure;
        }
    }

    public static long nglMapNamedBufferRange(int buffer, long offset, long length, int access) {
        enter("nglMapNamedBufferRange");
        try {
            return GlCoreFunctions.nglMapNamedBufferRange(buffer, offset, length, access);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMapNamedBufferRange", failure);
            throw failure;
        }
    }

    public static boolean glUnmapNamedBuffer(int buffer) {
        enter("glUnmapNamedBuffer");
        try {
            return GlCoreFunctions.glUnmapNamedBuffer(buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glUnmapNamedBuffer", failure);
            throw failure;
        }
    }

    public static void glFlushMappedNamedBufferRange(int buffer, long offset, long length) {
        enter("glFlushMappedNamedBufferRange");
        try {
            GlCoreFunctions.glFlushMappedNamedBufferRange(buffer, offset, length);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFlushMappedNamedBufferRange", failure);
            throw failure;
        }
    }

    public static void nglGetNamedBufferParameteriv(int buffer, int pname, long params) {
        enter("nglGetNamedBufferParameteriv");
        try {
            GlCoreFunctions.nglGetNamedBufferParameteriv(buffer, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetNamedBufferParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferParameteriv(int buffer, int pname, java.nio.IntBuffer params) {
        enter("glGetNamedBufferParameteriv");
        try {
            GlCoreFunctions.glGetNamedBufferParameteriv(buffer, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferParameteriv(int buffer, int pname, int[] params) {
        enter("glGetNamedBufferParameteriv");
        try {
            GlCoreFunctions.glGetNamedBufferParameteriv(buffer, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferParameteriv", failure);
            throw failure;
        }
    }

    public static int glGetNamedBufferParameteri(int buffer, int pname) {
        enter("glGetNamedBufferParameteri");
        try {
            return GlCoreFunctions.glGetNamedBufferParameteri(buffer, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferParameteri", failure);
            throw failure;
        }
    }

    public static void nglGetNamedBufferParameteri64v(int buffer, int pname, long params) {
        enter("nglGetNamedBufferParameteri64v");
        try {
            GlCoreFunctions.nglGetNamedBufferParameteri64v(buffer, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetNamedBufferParameteri64v", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferParameteri64v(int buffer, int pname, java.nio.LongBuffer params) {
        enter("glGetNamedBufferParameteri64v");
        try {
            GlCoreFunctions.glGetNamedBufferParameteri64v(buffer, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferParameteri64v", failure);
            throw failure;
        }
    }

    public static void glGetNamedBufferParameteri64v(int buffer, int pname, long[] params) {
        enter("glGetNamedBufferParameteri64v");
        try {
            GlCoreFunctions.glGetNamedBufferParameteri64v(buffer, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferParameteri64v", failure);
            throw failure;
        }
    }

    public static long glGetNamedBufferParameteri64(int buffer, int pname) {
        enter("glGetNamedBufferParameteri64");
        try {
            return GlCoreFunctions.glGetNamedBufferParameteri64(buffer, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetNamedBufferParameteri64", failure);
            throw failure;
        }
    }

    public static void glBindVertexBuffer(int bindingindex, int buffer, long offset, int stride) {
        enter("glBindVertexBuffer");
        try {
            GlCoreFunctions.glBindVertexBuffer(bindingindex, buffer, offset, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindVertexBuffer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribFormat(int attribindex, int size, int type, boolean normalized, int relativeoffset) {
        enter("glVertexAttribFormat");
        try {
            GlCoreFunctions.glVertexAttribFormat(attribindex, size, type, normalized, relativeoffset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribFormat", failure);
            throw failure;
        }
    }

    public static void glVertexAttribIFormat(int attribindex, int size, int type, int relativeoffset) {
        enter("glVertexAttribIFormat");
        try {
            GlCoreFunctions.glVertexAttribIFormat(attribindex, size, type, relativeoffset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribIFormat", failure);
            throw failure;
        }
    }

    public static void glVertexAttribBinding(int attribindex, int bindingindex) {
        enter("glVertexAttribBinding");
        try {
            GlCoreFunctions.glVertexAttribBinding(attribindex, bindingindex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribBinding", failure);
            throw failure;
        }
    }

    public static void glVertexAttribDivisorARB(int index, int divisor) {
        enter("glVertexAttribDivisorARB");
        try {
            GlCoreFunctions.glVertexAttribDivisorARB(index, divisor);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribDivisorARB", failure);
            throw failure;
        }
    }

    public static int glCreateVertexArrays() {
        enter("glCreateVertexArrays");
        try {
            return GlCoreFunctions.glCreateVertexArrays();
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateVertexArrays", failure);
            throw failure;
        }
    }

    public static void glCreateVertexArrays(java.nio.IntBuffer arrays) {
        enter("glCreateVertexArrays");
        try {
            GlCoreFunctions.glCreateVertexArrays(arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateVertexArrays", failure);
            throw failure;
        }
    }

    public static void glCreateVertexArrays(int[] arrays) {
        enter("glCreateVertexArrays");
        try {
            GlCoreFunctions.glCreateVertexArrays(arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateVertexArrays", failure);
            throw failure;
        }
    }

    public static void nglCreateVertexArrays(int n, long arrays) {
        enter("nglCreateVertexArrays");
        try {
            GlCoreFunctions.nglCreateVertexArrays(n, arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglCreateVertexArrays", failure);
            throw failure;
        }
    }

    public static void glEnableVertexArrayAttrib(int vaobj, int index) {
        enter("glEnableVertexArrayAttrib");
        try {
            GlCoreFunctions.glEnableVertexArrayAttrib(vaobj, index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glEnableVertexArrayAttrib", failure);
            throw failure;
        }
    }

    public static void glDisableVertexArrayAttrib(int vaobj, int index) {
        enter("glDisableVertexArrayAttrib");
        try {
            GlCoreFunctions.glDisableVertexArrayAttrib(vaobj, index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDisableVertexArrayAttrib", failure);
            throw failure;
        }
    }

    public static void glVertexArrayElementBuffer(int vaobj, int buffer) {
        enter("glVertexArrayElementBuffer");
        try {
            GlCoreFunctions.glVertexArrayElementBuffer(vaobj, buffer);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayElementBuffer", failure);
            throw failure;
        }
    }

    public static void glVertexArrayVertexBuffer(int vaobj, int bindingindex, int buffer, long offset, int stride) {
        enter("glVertexArrayVertexBuffer");
        try {
            GlCoreFunctions.glVertexArrayVertexBuffer(vaobj, bindingindex, buffer, offset, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayVertexBuffer", failure);
            throw failure;
        }
    }

    public static void nglVertexArrayVertexBuffers(int vaobj, int first, int count, long buffers, long offsets, long strides) {
        enter("nglVertexArrayVertexBuffers");
        try {
            GlCoreFunctions.nglVertexArrayVertexBuffers(vaobj, first, count, buffers, offsets, strides);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexArrayVertexBuffers", failure);
            throw failure;
        }
    }

    public static void glVertexArrayVertexBuffers(int vaobj, int first, java.nio.IntBuffer buffers, org.lwjgl.PointerBuffer offsets, java.nio.IntBuffer strides) {
        enter("glVertexArrayVertexBuffers");
        try {
            GlCoreFunctions.glVertexArrayVertexBuffers(vaobj, first, buffers, offsets, strides);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayVertexBuffers", failure);
            throw failure;
        }
    }

    public static void glVertexArrayAttribFormat(int vaobj, int attribindex, int size, int type, boolean normalized, int relativeoffset) {
        enter("glVertexArrayAttribFormat");
        try {
            GlCoreFunctions.glVertexArrayAttribFormat(vaobj, attribindex, size, type, normalized, relativeoffset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayAttribFormat", failure);
            throw failure;
        }
    }

    public static void glVertexArrayAttribIFormat(int vaobj, int attribindex, int size, int type, int relativeoffset) {
        enter("glVertexArrayAttribIFormat");
        try {
            GlCoreFunctions.glVertexArrayAttribIFormat(vaobj, attribindex, size, type, relativeoffset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayAttribIFormat", failure);
            throw failure;
        }
    }

    public static void glVertexArrayAttribBinding(int vaobj, int attribindex, int bindingindex) {
        enter("glVertexArrayAttribBinding");
        try {
            GlCoreFunctions.glVertexArrayAttribBinding(vaobj, attribindex, bindingindex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayAttribBinding", failure);
            throw failure;
        }
    }

    public static void glVertexArrayBindingDivisor(int vaobj, int bindingindex, int divisor) {
        enter("glVertexArrayBindingDivisor");
        try {
            GlCoreFunctions.glVertexArrayBindingDivisor(vaobj, bindingindex, divisor);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexArrayBindingDivisor", failure);
            throw failure;
        }
    }

    public static void glDrawArraysIndirect(int mode, long indirect) {
        enter("glDrawArraysIndirect");
        try {
            GlCoreFunctions.glDrawArraysIndirect(mode, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void nglDrawArraysIndirect(int mode, long indirect) {
        enter("nglDrawArraysIndirect");
        try {
            GlCoreFunctions.nglDrawArraysIndirect(mode, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawElementsIndirect(int mode, int type, long indirect) {
        enter("glDrawElementsIndirect");
        try {
            GlCoreFunctions.glDrawElementsIndirect(mode, type, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void nglDrawElementsIndirect(int mode, int type, long indirect) {
        enter("nglDrawElementsIndirect");
        try {
            GlCoreFunctions.nglDrawElementsIndirect(mode, type, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawArraysIndirect(int mode, long indirect, int drawcount, int stride) {
        enter("glMultiDrawArraysIndirect");
        try {
            GlCoreFunctions.glMultiDrawArraysIndirect(mode, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawArraysIndirect(int mode, long indirect, int drawcount, int stride) {
        enter("nglMultiDrawArraysIndirect");
        try {
            GlCoreFunctions.nglMultiDrawArraysIndirect(mode, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElementsIndirect(int mode, int type, long indirect, int drawcount, int stride) {
        enter("glMultiDrawElementsIndirect");
        try {
            GlCoreFunctions.glMultiDrawElementsIndirect(mode, type, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawElementsIndirect(int mode, int type, long indirect, int drawcount, int stride) {
        enter("nglMultiDrawElementsIndirect");
        try {
            GlCoreFunctions.nglMultiDrawElementsIndirect(mode, type, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawArraysIndirect(int mode, java.nio.ByteBuffer indirect) {
        enter("glDrawArraysIndirect");
        try {
            GlCoreFunctions.glDrawArraysIndirect(mode, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawElementsIndirect(int mode, int type, java.nio.ByteBuffer indirect) {
        enter("glDrawElementsIndirect");
        try {
            GlCoreFunctions.glDrawElementsIndirect(mode, type, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawArraysIndirect(int mode, java.nio.ByteBuffer indirect, int drawcount, int stride) {
        enter("glMultiDrawArraysIndirect");
        try {
            GlCoreFunctions.glMultiDrawArraysIndirect(mode, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElementsIndirect(int mode, int type, java.nio.ByteBuffer indirect, int drawcount, int stride) {
        enter("glMultiDrawElementsIndirect");
        try {
            GlCoreFunctions.glMultiDrawElementsIndirect(mode, type, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawArraysIndirect(int mode, java.nio.IntBuffer indirect) {
        enter("glDrawArraysIndirect");
        try {
            GlCoreFunctions.glDrawArraysIndirect(mode, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawElementsIndirect(int mode, int type, java.nio.IntBuffer indirect) {
        enter("glDrawElementsIndirect");
        try {
            GlCoreFunctions.glDrawElementsIndirect(mode, type, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawArraysIndirect(int mode, java.nio.IntBuffer indirect, int drawcount, int stride) {
        enter("glMultiDrawArraysIndirect");
        try {
            GlCoreFunctions.glMultiDrawArraysIndirect(mode, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElementsIndirect(int mode, int type, java.nio.IntBuffer indirect, int drawcount, int stride) {
        enter("glMultiDrawElementsIndirect");
        try {
            GlCoreFunctions.glMultiDrawElementsIndirect(mode, type, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawArraysIndirect(int mode, int[] indirect) {
        enter("glDrawArraysIndirect");
        try {
            GlCoreFunctions.glDrawArraysIndirect(mode, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawElementsIndirect(int mode, int type, int[] indirect) {
        enter("glDrawElementsIndirect");
        try {
            GlCoreFunctions.glDrawElementsIndirect(mode, type, indirect);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawArraysIndirect(int mode, int[] indirect, int drawcount, int stride) {
        enter("glMultiDrawArraysIndirect");
        try {
            GlCoreFunctions.glMultiDrawArraysIndirect(mode, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawArraysIndirect", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElementsIndirect(int mode, int type, int[] indirect, int drawcount, int stride) {
        enter("glMultiDrawElementsIndirect");
        try {
            GlCoreFunctions.glMultiDrawElementsIndirect(mode, type, indirect, drawcount, stride);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElementsIndirect", failure);
            throw failure;
        }
    }

    public static void glDrawArraysInstancedBaseInstance(int mode, int first, int count, int primcount, int baseinstance) {
        enter("glDrawArraysInstancedBaseInstance");
        try {
            GlCoreFunctions.glDrawArraysInstancedBaseInstance(mode, first, count, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArraysInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseInstance(int mode, int count, int type, long indices, int primcount, int baseinstance) {
        enter("glDrawElementsInstancedBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseInstance(mode, count, type, indices, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void nglDrawElementsInstancedBaseInstance(int mode, int count, int type, long indices, int primcount, int baseinstance) {
        enter("nglDrawElementsInstancedBaseInstance");
        try {
            GlCoreFunctions.nglDrawElementsInstancedBaseInstance(mode, count, type, indices, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElementsInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertexBaseInstance(int mode, int count, int type, long indices, int primcount, int basevertex, int baseinstance) {
        enter("glDrawElementsInstancedBaseVertexBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertexBaseInstance(mode, count, type, indices, primcount, basevertex, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertexBaseInstance", failure);
            throw failure;
        }
    }

    public static void nglDrawElementsInstancedBaseVertexBaseInstance(int mode, int count, int type, long indices, int primcount, int basevertex, int baseinstance) {
        enter("nglDrawElementsInstancedBaseVertexBaseInstance");
        try {
            GlCoreFunctions.nglDrawElementsInstancedBaseVertexBaseInstance(mode, count, type, indices, primcount, basevertex, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElementsInstancedBaseVertexBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseInstance(int mode, int type, java.nio.ByteBuffer indices, int primcount, int baseinstance) {
        enter("glDrawElementsInstancedBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseInstance(mode, type, indices, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseInstance(int mode, java.nio.ByteBuffer indices, int primcount, int baseinstance) {
        enter("glDrawElementsInstancedBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseInstance(mode, indices, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertexBaseInstance(int mode, java.nio.ByteBuffer indices, int primcount, int basevertex, int baseinstance) {
        enter("glDrawElementsInstancedBaseVertexBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertexBaseInstance(mode, indices, primcount, basevertex, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertexBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseInstance(int mode, java.nio.ShortBuffer indices, int primcount, int baseinstance) {
        enter("glDrawElementsInstancedBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseInstance(mode, indices, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertexBaseInstance(int mode, java.nio.ShortBuffer indices, int primcount, int basevertex, int baseinstance) {
        enter("glDrawElementsInstancedBaseVertexBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertexBaseInstance(mode, indices, primcount, basevertex, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertexBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseInstance(int mode, java.nio.IntBuffer indices, int primcount, int baseinstance) {
        enter("glDrawElementsInstancedBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseInstance(mode, indices, primcount, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertexBaseInstance(int mode, java.nio.IntBuffer indices, int primcount, int basevertex, int baseinstance) {
        enter("glDrawElementsInstancedBaseVertexBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertexBaseInstance(mode, indices, primcount, basevertex, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertexBaseInstance", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertexBaseInstance(int mode, int type, java.nio.ByteBuffer indices, int primcount, int basevertex, int baseinstance) {
        enter("glDrawElementsInstancedBaseVertexBaseInstance");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertexBaseInstance(mode, type, indices, primcount, basevertex, baseinstance);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertexBaseInstance", failure);
            throw failure;
        }
    }

    public static void glColor4f(float red, float green, float blue, float alpha) {
        enter("glColor4f");
        try {
            GlCoreFunctions.glColor4f(red, green, blue, alpha);
        } catch (RuntimeException | LinkageError failure) {
            fault("glColor4f", failure);
            throw failure;
        }
    }

    public static void glFogf(int pname, float param) {
        enter("glFogf");
        try {
            GlCoreFunctions.glFogf(pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFogf", failure);
            throw failure;
        }
    }

    public static void glVertexAttribIPointerEXT(int index, int size, int type, int stride, long offset) {
        enter("glVertexAttribIPointerEXT");
        try {
            GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, offset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribIPointerEXT", failure);
            throw failure;
        }
    }

    public static int glGenVertexArrays() {
        enter("glGenVertexArrays");
        try {
            return GlCoreFunctions.glGenVertexArrays();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenVertexArrays", failure);
            throw failure;
        }
    }

    public static void glGenVertexArrays(java.nio.IntBuffer arrays) {
        enter("glGenVertexArrays");
        try {
            GlCoreFunctions.glGenVertexArrays(arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenVertexArrays", failure);
            throw failure;
        }
    }

    public static void nglGenVertexArrays(int count, long arrays) {
        enter("nglGenVertexArrays");
        try {
            GlCoreFunctions.nglGenVertexArrays(count, arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenVertexArrays", failure);
            throw failure;
        }
    }

    public static void glBindVertexArray(int array) {
        enter("glBindVertexArray");
        try {
            GlCoreFunctions.glBindVertexArray(array);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindVertexArray", failure);
            throw failure;
        }
    }

    public static boolean glIsVertexArray(int array) {
        enter("glIsVertexArray");
        try {
            return GlCoreFunctions.glIsVertexArray(array);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsVertexArray", failure);
            throw failure;
        }
    }

    public static void glDeleteVertexArrays(int array) {
        enter("glDeleteVertexArrays");
        try {
            GlCoreFunctions.glDeleteVertexArrays(array);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteVertexArrays", failure);
            throw failure;
        }
    }

    public static void glDeleteVertexArrays(java.nio.IntBuffer arrays) {
        enter("glDeleteVertexArrays");
        try {
            GlCoreFunctions.glDeleteVertexArrays(arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteVertexArrays", failure);
            throw failure;
        }
    }

    public static void nglDeleteVertexArrays(int count, long arrays) {
        enter("nglDeleteVertexArrays");
        try {
            GlCoreFunctions.nglDeleteVertexArrays(count, arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteVertexArrays", failure);
            throw failure;
        }
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long offset) {
        enter("glVertexAttribPointer");
        try {
            GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, offset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, long offset) {
        enter("nglVertexAttribPointer");
        try {
            GlCoreFunctions.nglVertexAttribPointer(index, size, type, normalized, stride, offset);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, long offset) {
        enter("glVertexAttribIPointer");
        try {
            GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, offset);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribIPointer", failure);
            throw failure;
        }
    }

    public static void nglVertexAttribIPointer(int index, int size, int type, int stride, long offset) {
        enter("nglVertexAttribIPointer");
        try {
            GlCoreFunctions.nglVertexAttribIPointer(index, size, type, stride, offset);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglVertexAttribIPointer", failure);
            throw failure;
        }
    }

    public static void glEnableVertexAttribArray(int index) {
        enter("glEnableVertexAttribArray");
        try {
            GlCoreFunctions.glEnableVertexAttribArray(index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glEnableVertexAttribArray", failure);
            throw failure;
        }
    }

    public static void glDisableVertexAttribArray(int index) {
        enter("glDisableVertexAttribArray");
        try {
            GlCoreFunctions.glDisableVertexAttribArray(index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDisableVertexAttribArray", failure);
            throw failure;
        }
    }

    public static void glVertexAttribDivisor(int index, int divisor) {
        enter("glVertexAttribDivisor");
        try {
            GlCoreFunctions.glVertexAttribDivisor(index, divisor);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribDivisor", failure);
            throw failure;
        }
    }

    public static void glVertexBindingDivisor(int bindingindex, int divisor) {
        enter("glVertexBindingDivisor");
        try {
            GlCoreFunctions.glVertexBindingDivisor(bindingindex, divisor);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexBindingDivisor", failure);
            throw failure;
        }
    }

    public static void glDrawArrays(int mode, int first, int count) {
        enter("glDrawArrays");
        try {
            GlCoreFunctions.glDrawArrays(mode, first, count);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArrays", failure);
            throw failure;
        }
    }

    public static void glDrawArraysInstanced(int mode, int first, int count, int instances) {
        enter("glDrawArraysInstanced");
        try {
            GlCoreFunctions.glDrawArraysInstanced(mode, first, count, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawArraysInstanced", failure);
            throw failure;
        }
    }

    public static void glDrawElements(int mode, int count, int type, long indices) {
        enter("glDrawElements");
        try {
            GlCoreFunctions.glDrawElements(mode, count, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElements", failure);
            throw failure;
        }
    }

    public static void nglDrawElements(int mode, int count, int type, long indices) {
        enter("nglDrawElements");
        try {
            GlCoreFunctions.nglDrawElements(mode, count, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElements", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstanced(int mode, int count, int type, long indices, int instances) {
        enter("glDrawElementsInstanced");
        try {
            GlCoreFunctions.glDrawElementsInstanced(mode, count, type, indices, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstanced", failure);
            throw failure;
        }
    }

    public static void nglDrawElementsInstanced(int mode, int count, int type, long indices, int instances) {
        enter("nglDrawElementsInstanced");
        try {
            GlCoreFunctions.nglDrawElementsInstanced(mode, count, type, indices, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElementsInstanced", failure);
            throw failure;
        }
    }

    public static void glDrawElementsBaseVertex(int mode, int count, int type, long indices, int baseVertex) {
        enter("glDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsBaseVertex(mode, count, type, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void nglDrawElementsBaseVertex(int mode, int count, int type, long indices, int baseVertex) {
        enter("nglDrawElementsBaseVertex");
        try {
            GlCoreFunctions.nglDrawElementsBaseVertex(mode, count, type, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, int count, int type, long indices, int instances, int baseVertex) {
        enter("glDrawElementsInstancedBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, count, type, indices, instances, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertex", failure);
            throw failure;
        }
    }

    public static void nglDrawElementsInstancedBaseVertex(int mode, int count, int type, long indices, int instances, int baseVertex) {
        enter("nglDrawElementsInstancedBaseVertex");
        try {
            GlCoreFunctions.nglDrawElementsInstancedBaseVertex(mode, count, type, indices, instances, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawElementsInstancedBaseVertex", failure);
            throw failure;
        }
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.ByteBuffer data) {
        enter("glVertexAttribPointer");
        try {
            GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, java.nio.ByteBuffer data) {
        enter("glVertexAttribIPointer");
        try {
            GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribIPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.ShortBuffer data) {
        enter("glVertexAttribPointer");
        try {
            GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, java.nio.ShortBuffer data) {
        enter("glVertexAttribIPointer");
        try {
            GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribIPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.IntBuffer data) {
        enter("glVertexAttribPointer");
        try {
            GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribIPointer(int index, int size, int type, int stride, java.nio.IntBuffer data) {
        enter("glVertexAttribIPointer");
        try {
            GlCoreFunctions.glVertexAttribIPointer(index, size, type, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribIPointer", failure);
            throw failure;
        }
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized, int stride, java.nio.FloatBuffer data) {
        enter("glVertexAttribPointer");
        try {
            GlCoreFunctions.glVertexAttribPointer(index, size, type, normalized, stride, data);
        } catch (RuntimeException | LinkageError failure) {
            fault("glVertexAttribPointer", failure);
            throw failure;
        }
    }

    public static void glDrawElements(int mode, int type, java.nio.ByteBuffer indices) {
        enter("glDrawElements");
        try {
            GlCoreFunctions.glDrawElements(mode, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElements", failure);
            throw failure;
        }
    }

    public static void glDrawElements(int mode, java.nio.ByteBuffer indices) {
        enter("glDrawElements");
        try {
            GlCoreFunctions.glDrawElements(mode, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElements", failure);
            throw failure;
        }
    }

    public static void glDrawElements(int mode, java.nio.ShortBuffer indices) {
        enter("glDrawElements");
        try {
            GlCoreFunctions.glDrawElements(mode, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElements", failure);
            throw failure;
        }
    }

    public static void glDrawElements(int mode, java.nio.IntBuffer indices) {
        enter("glDrawElements");
        try {
            GlCoreFunctions.glDrawElements(mode, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElements", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstanced(int mode, int type, java.nio.ByteBuffer indices, int instances) {
        enter("glDrawElementsInstanced");
        try {
            GlCoreFunctions.glDrawElementsInstanced(mode, type, indices, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstanced", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstanced(int mode, java.nio.ByteBuffer indices, int instances) {
        enter("glDrawElementsInstanced");
        try {
            GlCoreFunctions.glDrawElementsInstanced(mode, indices, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstanced", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstanced(int mode, java.nio.ShortBuffer indices, int instances) {
        enter("glDrawElementsInstanced");
        try {
            GlCoreFunctions.glDrawElementsInstanced(mode, indices, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstanced", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstanced(int mode, java.nio.IntBuffer indices, int instances) {
        enter("glDrawElementsInstanced");
        try {
            GlCoreFunctions.glDrawElementsInstanced(mode, indices, instances);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstanced", failure);
            throw failure;
        }
    }

    public static void glDrawElementsBaseVertex(int mode, int type, java.nio.ByteBuffer indices, int baseVertex) {
        enter("glDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsBaseVertex(mode, type, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsBaseVertex(int mode, java.nio.ByteBuffer indices, int baseVertex) {
        enter("glDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsBaseVertex(mode, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsBaseVertex(int mode, java.nio.ShortBuffer indices, int baseVertex) {
        enter("glDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsBaseVertex(mode, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsBaseVertex(int mode, java.nio.IntBuffer indices, int baseVertex) {
        enter("glDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsBaseVertex(mode, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, int type, java.nio.ByteBuffer indices, int instances, int baseVertex) {
        enter("glDrawElementsInstancedBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, type, indices, instances, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, java.nio.ByteBuffer indices, int instances, int baseVertex) {
        enter("glDrawElementsInstancedBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, indices, instances, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, java.nio.ShortBuffer indices, int instances, int baseVertex) {
        enter("glDrawElementsInstancedBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, indices, instances, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawElementsInstancedBaseVertex(int mode, java.nio.IntBuffer indices, int instances, int baseVertex) {
        enter("glDrawElementsInstancedBaseVertex");
        try {
            GlCoreFunctions.glDrawElementsInstancedBaseVertex(mode, indices, instances, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawElementsInstancedBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElements(int mode, int start, int end, int count, int type, long indices) {
        enter("glDrawRangeElements");
        try {
            GlCoreFunctions.glDrawRangeElements(mode, start, end, count, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElements", failure);
            throw failure;
        }
    }

    public static void nglDrawRangeElements(int mode, int start, int end, int count, int type, long indices) {
        enter("nglDrawRangeElements");
        try {
            GlCoreFunctions.nglDrawRangeElements(mode, start, end, count, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawRangeElements", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElementsBaseVertex(int mode, int start, int end, int count, int type, long indices, int baseVertex) {
        enter("glDrawRangeElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawRangeElementsBaseVertex(mode, start, end, count, type, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void nglDrawRangeElementsBaseVertex(int mode, int start, int end, int count, int type, long indices, int baseVertex) {
        enter("nglDrawRangeElementsBaseVertex");
        try {
            GlCoreFunctions.nglDrawRangeElementsBaseVertex(mode, start, end, count, type, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDrawRangeElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElements(int mode, int start, int end, int type, java.nio.ByteBuffer indices) {
        enter("glDrawRangeElements");
        try {
            GlCoreFunctions.glDrawRangeElements(mode, start, end, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElements", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElements(int mode, int start, int end, java.nio.ByteBuffer indices) {
        enter("glDrawRangeElements");
        try {
            GlCoreFunctions.glDrawRangeElements(mode, start, end, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElements", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElements(int mode, int start, int end, java.nio.ShortBuffer indices) {
        enter("glDrawRangeElements");
        try {
            GlCoreFunctions.glDrawRangeElements(mode, start, end, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElements", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElements(int mode, int start, int end, java.nio.IntBuffer indices) {
        enter("glDrawRangeElements");
        try {
            GlCoreFunctions.glDrawRangeElements(mode, start, end, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElements", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElementsBaseVertex(int mode, int start, int end, int type, java.nio.ByteBuffer indices, int baseVertex) {
        enter("glDrawRangeElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawRangeElementsBaseVertex(mode, start, end, type, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElementsBaseVertex(int mode, int start, int end, java.nio.ByteBuffer indices, int baseVertex) {
        enter("glDrawRangeElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawRangeElementsBaseVertex(mode, start, end, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElementsBaseVertex(int mode, int start, int end, java.nio.ShortBuffer indices, int baseVertex) {
        enter("glDrawRangeElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawRangeElementsBaseVertex(mode, start, end, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glDrawRangeElementsBaseVertex(int mode, int start, int end, java.nio.IntBuffer indices, int baseVertex) {
        enter("glDrawRangeElementsBaseVertex");
        try {
            GlCoreFunctions.glDrawRangeElementsBaseVertex(mode, start, end, indices, baseVertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDrawRangeElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glMultiDrawArrays(int mode, java.nio.IntBuffer first, java.nio.IntBuffer count) {
        enter("glMultiDrawArrays");
        try {
            GlCoreFunctions.glMultiDrawArrays(mode, first, count);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawArrays", failure);
            throw failure;
        }
    }

    public static void glMultiDrawArrays(int mode, int[] first, int[] count) {
        enter("glMultiDrawArrays");
        try {
            GlCoreFunctions.glMultiDrawArrays(mode, first, count);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawArrays", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawArrays(int mode, long first, long count, int drawcount) {
        enter("nglMultiDrawArrays");
        try {
            GlCoreFunctions.nglMultiDrawArrays(mode, first, count, drawcount);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawArrays", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElements(int mode, java.nio.IntBuffer count, int type, org.lwjgl.PointerBuffer indices) {
        enter("glMultiDrawElements");
        try {
            GlCoreFunctions.glMultiDrawElements(mode, count, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElements", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElements(int mode, int[] count, int type, org.lwjgl.PointerBuffer indices) {
        enter("glMultiDrawElements");
        try {
            GlCoreFunctions.glMultiDrawElements(mode, count, type, indices);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElements", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawElements(int mode, long count, int type, long indices, int drawcount) {
        enter("nglMultiDrawElements");
        try {
            GlCoreFunctions.nglMultiDrawElements(mode, count, type, indices, drawcount);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawElements", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElementsBaseVertex(int mode, java.nio.IntBuffer count, int type, org.lwjgl.PointerBuffer indices, java.nio.IntBuffer basevertex) {
        enter("glMultiDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glMultiDrawElementsBaseVertex(mode, count, type, indices, basevertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glMultiDrawElementsBaseVertex(int mode, int[] count, int type, org.lwjgl.PointerBuffer indices, int[] basevertex) {
        enter("glMultiDrawElementsBaseVertex");
        try {
            GlCoreFunctions.glMultiDrawElementsBaseVertex(mode, count, type, indices, basevertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultiDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void nglMultiDrawElementsBaseVertex(int mode, long count, int type, long indices, int drawcount, long basevertex) {
        enter("nglMultiDrawElementsBaseVertex");
        try {
            GlCoreFunctions.nglMultiDrawElementsBaseVertex(mode, count, type, indices, drawcount, basevertex);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglMultiDrawElementsBaseVertex", failure);
            throw failure;
        }
    }

    public static void glPointParameterf(int pname, float param) {
        enter("glPointParameterf");
        try {
            GlCoreFunctions.glPointParameterf(pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointParameterf", failure);
            throw failure;
        }
    }

    public static void glPointParameteri(int pname, int param) {
        enter("glPointParameteri");
        try {
            GlCoreFunctions.glPointParameteri(pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointParameteri", failure);
            throw failure;
        }
    }

    public static void glPointParameterfv(int pname, java.nio.FloatBuffer params) {
        enter("glPointParameterfv");
        try {
            GlCoreFunctions.glPointParameterfv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointParameterfv", failure);
            throw failure;
        }
    }

    public static void glPointParameterfv(int pname, float[] params) {
        enter("glPointParameterfv");
        try {
            GlCoreFunctions.glPointParameterfv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointParameterfv", failure);
            throw failure;
        }
    }

    public static void nglPointParameterfv(int pname, long params) {
        enter("nglPointParameterfv");
        try {
            GlCoreFunctions.nglPointParameterfv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglPointParameterfv", failure);
            throw failure;
        }
    }

    public static void glPointParameteriv(int pname, java.nio.IntBuffer params) {
        enter("glPointParameteriv");
        try {
            GlCoreFunctions.glPointParameteriv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointParameteriv", failure);
            throw failure;
        }
    }

    public static void glPointParameteriv(int pname, int[] params) {
        enter("glPointParameteriv");
        try {
            GlCoreFunctions.glPointParameteriv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPointParameteriv", failure);
            throw failure;
        }
    }

    public static void nglPointParameteriv(int pname, long params) {
        enter("nglPointParameteriv");
        try {
            GlCoreFunctions.nglPointParameteriv(pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglPointParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetMultisamplefv(int pname, int index, java.nio.FloatBuffer val) {
        enter("glGetMultisamplefv");
        try {
            GlCoreFunctions.glGetMultisamplefv(pname, index, val);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetMultisamplefv", failure);
            throw failure;
        }
    }

    public static void glGetMultisamplefv(int pname, int index, float[] val) {
        enter("glGetMultisamplefv");
        try {
            GlCoreFunctions.glGetMultisamplefv(pname, index, val);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetMultisamplefv", failure);
            throw failure;
        }
    }

    public static void nglGetMultisamplefv(int pname, int index, long val) {
        enter("nglGetMultisamplefv");
        try {
            GlCoreFunctions.nglGetMultisamplefv(pname, index, val);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetMultisamplefv", failure);
            throw failure;
        }
    }

    public static float glGetMultisamplef(int pname, int index) {
        enter("glGetMultisamplef");
        try {
            return GlCoreFunctions.glGetMultisamplef(pname, index);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetMultisamplef", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void nglReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        enter("nglReadPixels");
        try {
            GlCoreFunctions.nglReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglReadPixels", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, java.nio.IntBuffer pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, java.nio.ShortBuffer pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, int[] pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, short[] pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, float[] pixels) {
        enter("glReadPixels");
        try {
            GlCoreFunctions.glReadPixels(x, y, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glReadPixels", failure);
            throw failure;
        }
    }

    public static int glGenQueries() {
        enter("glGenQueries");
        try {
            return GlCoreFunctions.glGenQueries();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenQueries", failure);
            throw failure;
        }
    }

    public static void glGenQueries(java.nio.IntBuffer ids) {
        enter("glGenQueries");
        try {
            GlCoreFunctions.glGenQueries(ids);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenQueries", failure);
            throw failure;
        }
    }

    public static void glGenQueries(int[] ids) {
        enter("glGenQueries");
        try {
            GlCoreFunctions.glGenQueries(ids);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenQueries", failure);
            throw failure;
        }
    }

    public static void nglGenQueries(int n, long ids) {
        enter("nglGenQueries");
        try {
            GlCoreFunctions.nglGenQueries(n, ids);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenQueries", failure);
            throw failure;
        }
    }

    public static void glDeleteQueries(int id) {
        enter("glDeleteQueries");
        try {
            GlCoreFunctions.glDeleteQueries(id);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteQueries", failure);
            throw failure;
        }
    }

    public static void glDeleteQueries(java.nio.IntBuffer ids) {
        enter("glDeleteQueries");
        try {
            GlCoreFunctions.glDeleteQueries(ids);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteQueries", failure);
            throw failure;
        }
    }

    public static void glDeleteQueries(int[] ids) {
        enter("glDeleteQueries");
        try {
            GlCoreFunctions.glDeleteQueries(ids);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteQueries", failure);
            throw failure;
        }
    }

    public static void nglDeleteQueries(int n, long ids) {
        enter("nglDeleteQueries");
        try {
            GlCoreFunctions.nglDeleteQueries(n, ids);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteQueries", failure);
            throw failure;
        }
    }

    public static boolean glIsQuery(int id) {
        enter("glIsQuery");
        try {
            return GlCoreFunctions.glIsQuery(id);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsQuery", failure);
            throw failure;
        }
    }

    public static void glBeginQuery(int target, int id) {
        enter("glBeginQuery");
        try {
            GlCoreFunctions.glBeginQuery(target, id);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBeginQuery", failure);
            throw failure;
        }
    }

    public static void glEndQuery(int target) {
        enter("glEndQuery");
        try {
            GlCoreFunctions.glEndQuery(target);
        } catch (RuntimeException | LinkageError failure) {
            fault("glEndQuery", failure);
            throw failure;
        }
    }

    public static void glQueryCounter(int id, int target) {
        enter("glQueryCounter");
        try {
            GlCoreFunctions.glQueryCounter(id, target);
        } catch (RuntimeException | LinkageError failure) {
            fault("glQueryCounter", failure);
            throw failure;
        }
    }

    public static int glGetQueryi(int target, int pname) {
        enter("glGetQueryi");
        try {
            return GlCoreFunctions.glGetQueryi(target, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryi", failure);
            throw failure;
        }
    }

    public static void glGetQueryiv(int target, int pname, java.nio.IntBuffer params) {
        enter("glGetQueryiv");
        try {
            GlCoreFunctions.glGetQueryiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryiv", failure);
            throw failure;
        }
    }

    public static void glGetQueryiv(int target, int pname, int[] params) {
        enter("glGetQueryiv");
        try {
            GlCoreFunctions.glGetQueryiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryiv", failure);
            throw failure;
        }
    }

    public static void nglGetQueryiv(int target, int pname, long params) {
        enter("nglGetQueryiv");
        try {
            GlCoreFunctions.nglGetQueryiv(target, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetQueryiv", failure);
            throw failure;
        }
    }

    public static int glGetQueryObjecti(int id, int pname) {
        enter("glGetQueryObjecti");
        try {
            return GlCoreFunctions.glGetQueryObjecti(id, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjecti", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectiv(int id, int pname, java.nio.IntBuffer params) {
        enter("glGetQueryObjectiv");
        try {
            GlCoreFunctions.glGetQueryObjectiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectiv", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectiv(int id, int pname, int[] params) {
        enter("glGetQueryObjectiv");
        try {
            GlCoreFunctions.glGetQueryObjectiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectiv", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectiv(int id, int pname, long params) {
        enter("glGetQueryObjectiv");
        try {
            GlCoreFunctions.glGetQueryObjectiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectiv", failure);
            throw failure;
        }
    }

    public static void nglGetQueryObjectiv(int id, int pname, long params) {
        enter("nglGetQueryObjectiv");
        try {
            GlCoreFunctions.nglGetQueryObjectiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetQueryObjectiv", failure);
            throw failure;
        }
    }

    public static int glGetQueryObjectui(int id, int pname) {
        enter("glGetQueryObjectui");
        try {
            return GlCoreFunctions.glGetQueryObjectui(id, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectui", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectuiv(int id, int pname, java.nio.IntBuffer params) {
        enter("glGetQueryObjectuiv");
        try {
            GlCoreFunctions.glGetQueryObjectuiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectuiv", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectuiv(int id, int pname, int[] params) {
        enter("glGetQueryObjectuiv");
        try {
            GlCoreFunctions.glGetQueryObjectuiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectuiv", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectuiv(int id, int pname, long params) {
        enter("glGetQueryObjectuiv");
        try {
            GlCoreFunctions.glGetQueryObjectuiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectuiv", failure);
            throw failure;
        }
    }

    public static void nglGetQueryObjectuiv(int id, int pname, long params) {
        enter("nglGetQueryObjectuiv");
        try {
            GlCoreFunctions.nglGetQueryObjectuiv(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetQueryObjectuiv", failure);
            throw failure;
        }
    }

    public static long glGetQueryObjecti64(int id, int pname) {
        enter("glGetQueryObjecti64");
        try {
            return GlCoreFunctions.glGetQueryObjecti64(id, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjecti64", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjecti64v(int id, int pname, java.nio.LongBuffer params) {
        enter("glGetQueryObjecti64v");
        try {
            GlCoreFunctions.glGetQueryObjecti64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjecti64v", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjecti64v(int id, int pname, long[] params) {
        enter("glGetQueryObjecti64v");
        try {
            GlCoreFunctions.glGetQueryObjecti64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjecti64v", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjecti64v(int id, int pname, long params) {
        enter("glGetQueryObjecti64v");
        try {
            GlCoreFunctions.glGetQueryObjecti64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjecti64v", failure);
            throw failure;
        }
    }

    public static void nglGetQueryObjecti64v(int id, int pname, long params) {
        enter("nglGetQueryObjecti64v");
        try {
            GlCoreFunctions.nglGetQueryObjecti64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetQueryObjecti64v", failure);
            throw failure;
        }
    }

    public static long glGetQueryObjectui64(int id, int pname) {
        enter("glGetQueryObjectui64");
        try {
            return GlCoreFunctions.glGetQueryObjectui64(id, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectui64", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectui64v(int id, int pname, java.nio.LongBuffer params) {
        enter("glGetQueryObjectui64v");
        try {
            GlCoreFunctions.glGetQueryObjectui64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectui64v", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectui64v(int id, int pname, long[] params) {
        enter("glGetQueryObjectui64v");
        try {
            GlCoreFunctions.glGetQueryObjectui64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectui64v", failure);
            throw failure;
        }
    }

    public static void glGetQueryObjectui64v(int id, int pname, long params) {
        enter("glGetQueryObjectui64v");
        try {
            GlCoreFunctions.glGetQueryObjectui64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetQueryObjectui64v", failure);
            throw failure;
        }
    }

    public static void nglGetQueryObjectui64v(int id, int pname, long params) {
        enter("nglGetQueryObjectui64v");
        try {
            GlCoreFunctions.nglGetQueryObjectui64v(id, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetQueryObjectui64v", failure);
            throw failure;
        }
    }

    public static long nglGetString(int name) {
        enter("nglGetString", true);
        try {
            return GlCoreFunctions.nglGetString(name);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetString", failure);
            throw failure;
        }
    }

    public static void glGenVertexArrays(int[] arrays) {
        enter("glGenVertexArrays");
        try {
            GlCoreFunctions.glGenVertexArrays(arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenVertexArrays", failure);
            throw failure;
        }
    }

    public static void glDeleteVertexArrays(int[] arrays) {
        enter("glDeleteVertexArrays");
        try {
            GlCoreFunctions.glDeleteVertexArrays(arrays);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteVertexArrays", failure);
            throw failure;
        }
    }

    public static long glFenceSync(int condition, int flags) {
        enter("glFenceSync");
        try {
            return GlCoreFunctions.glFenceSync(condition, flags);
        } catch (RuntimeException | LinkageError failure) {
            fault("glFenceSync", failure);
            throw failure;
        }
    }

    public static int glClientWaitSync(long sync, int flags, long timeout) {
        enter("glClientWaitSync");
        try {
            return GlCoreFunctions.glClientWaitSync(sync, flags, timeout);
        } catch (RuntimeException | LinkageError failure) {
            fault("glClientWaitSync", failure);
            throw failure;
        }
    }

    public static int nglClientWaitSync(long sync, int flags, long timeout) {
        enter("nglClientWaitSync");
        try {
            return GlCoreFunctions.nglClientWaitSync(sync, flags, timeout);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglClientWaitSync", failure);
            throw failure;
        }
    }

    public static void glWaitSync(long sync, int flags, long timeout) {
        enter("glWaitSync");
        try {
            GlCoreFunctions.glWaitSync(sync, flags, timeout);
        } catch (RuntimeException | LinkageError failure) {
            fault("glWaitSync", failure);
            throw failure;
        }
    }

    public static void nglWaitSync(long sync, int flags, long timeout) {
        enter("nglWaitSync");
        try {
            GlCoreFunctions.nglWaitSync(sync, flags, timeout);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglWaitSync", failure);
            throw failure;
        }
    }

    public static void nglDeleteSync(long sync) {
        enter("nglDeleteSync");
        try {
            GlCoreFunctions.nglDeleteSync(sync);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteSync", failure);
            throw failure;
        }
    }

    public static boolean nglIsSync(long sync) {
        enter("nglIsSync");
        try {
            return GlCoreFunctions.nglIsSync(sync);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglIsSync", failure);
            throw failure;
        }
    }

    public static void glDeleteSync(long sync) {
        enter("glDeleteSync");
        try {
            GlCoreFunctions.glDeleteSync(sync);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteSync", failure);
            throw failure;
        }
    }

    public static boolean glIsSync(long sync) {
        enter("glIsSync");
        try {
            return GlCoreFunctions.glIsSync(sync);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsSync", failure);
            throw failure;
        }
    }

    public static void glGetSynciv(long sync, int pname, java.nio.IntBuffer length, java.nio.IntBuffer values) {
        enter("glGetSynciv");
        try {
            GlCoreFunctions.glGetSynciv(sync, pname, length, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSynciv", failure);
            throw failure;
        }
    }

    public static void glGetSynciv(long sync, int pname, int[] length, int[] values) {
        enter("glGetSynciv");
        try {
            GlCoreFunctions.glGetSynciv(sync, pname, length, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSynciv", failure);
            throw failure;
        }
    }

    public static void nglGetSynciv(long sync, int pname, int bufSize, long length, long values) {
        enter("nglGetSynciv");
        try {
            GlCoreFunctions.nglGetSynciv(sync, pname, bufSize, length, values);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetSynciv", failure);
            throw failure;
        }
    }

    public static int glGetSynci(long sync, int pname, java.nio.IntBuffer length) {
        enter("glGetSynci");
        try {
            return GlCoreFunctions.glGetSynci(sync, pname, length);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSynci", failure);
            throw failure;
        }
    }

    public static void glFlush() {
        enter("glFlush");
        try {
            GlCoreFunctions.glFlush();
        } catch (RuntimeException | LinkageError failure) {
            fault("glFlush", failure);
            throw failure;
        }
    }

    public static void glFinish() {
        enter("glFinish");
        try {
            GlCoreFunctions.glFinish();
        } catch (RuntimeException | LinkageError failure) {
            fault("glFinish", failure);
            throw failure;
        }
    }

    public static String glGetString(int name) {
        enter("glGetString", true);
        try {
            return GlCoreFunctions.glGetString(name);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetString", failure);
            throw failure;
        }
    }

    public static void glStencilFuncSeparate(int face, int function, int reference, int mask) {
        enter("glStencilFuncSeparate");
        try {
            GlCoreFunctions.glStencilFuncSeparate(face, function, reference, mask);
        } catch (RuntimeException | LinkageError failure) {
            fault("glStencilFuncSeparate", failure);
            throw failure;
        }
    }

    public static void glStencilMaskSeparate(int face, int mask) {
        enter("glStencilMaskSeparate");
        try {
            GlCoreFunctions.glStencilMaskSeparate(face, mask);
        } catch (RuntimeException | LinkageError failure) {
            fault("glStencilMaskSeparate", failure);
            throw failure;
        }
    }

    public static void glStencilOpSeparate(int face, int fail, int depthFail, int pass) {
        enter("glStencilOpSeparate");
        try {
            GlCoreFunctions.glStencilOpSeparate(face, fail, depthFail, pass);
        } catch (RuntimeException | LinkageError failure) {
            fault("glStencilOpSeparate", failure);
            throw failure;
        }
    }

    public static int glGenSamplers() {
        enter("glGenSamplers");
        try {
            return GlCoreFunctions.glGenSamplers();
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenSamplers", failure);
            throw failure;
        }
    }

    public static void glGenSamplers(java.nio.IntBuffer names) {
        enter("glGenSamplers");
        try {
            GlCoreFunctions.glGenSamplers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenSamplers", failure);
            throw failure;
        }
    }

    public static void glGenSamplers(int[] names) {
        enter("glGenSamplers");
        try {
            GlCoreFunctions.glGenSamplers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenSamplers", failure);
            throw failure;
        }
    }

    public static void nglGenSamplers(int count, long names) {
        enter("nglGenSamplers");
        try {
            GlCoreFunctions.nglGenSamplers(count, names);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGenSamplers", failure);
            throw failure;
        }
    }

    public static void glDeleteSamplers(int sampler) {
        enter("glDeleteSamplers");
        try {
            GlCoreFunctions.glDeleteSamplers(sampler);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteSamplers", failure);
            throw failure;
        }
    }

    public static void glDeleteSamplers(java.nio.IntBuffer names) {
        enter("glDeleteSamplers");
        try {
            GlCoreFunctions.glDeleteSamplers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteSamplers", failure);
            throw failure;
        }
    }

    public static void glDeleteSamplers(int[] names) {
        enter("glDeleteSamplers");
        try {
            GlCoreFunctions.glDeleteSamplers(names);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDeleteSamplers", failure);
            throw failure;
        }
    }

    public static void nglDeleteSamplers(int count, long names) {
        enter("nglDeleteSamplers");
        try {
            GlCoreFunctions.nglDeleteSamplers(count, names);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglDeleteSamplers", failure);
            throw failure;
        }
    }

    public static boolean glIsSampler(int sampler) {
        enter("glIsSampler");
        try {
            return GlCoreFunctions.glIsSampler(sampler);
        } catch (RuntimeException | LinkageError failure) {
            fault("glIsSampler", failure);
            throw failure;
        }
    }

    public static void glBindSampler(int unit, int sampler) {
        enter("glBindSampler");
        try {
            GlCoreFunctions.glBindSampler(unit, sampler);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindSampler", failure);
            throw failure;
        }
    }

    public static void glSamplerParameteri(int sampler, int pname, int param) {
        enter("glSamplerParameteri");
        try {
            GlCoreFunctions.glSamplerParameteri(sampler, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameteri", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterf(int sampler, int pname, float param) {
        enter("glSamplerParameterf");
        try {
            GlCoreFunctions.glSamplerParameterf(sampler, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterf", failure);
            throw failure;
        }
    }

    public static void glSamplerParameteriv(int sampler, int pname, java.nio.IntBuffer params) {
        enter("glSamplerParameteriv");
        try {
            GlCoreFunctions.glSamplerParameteriv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameteriv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameteriv(int sampler, int pname, int[] params) {
        enter("glSamplerParameteriv");
        try {
            GlCoreFunctions.glSamplerParameteriv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameteriv", failure);
            throw failure;
        }
    }

    public static void nglSamplerParameteriv(int sampler, int pname, long params) {
        enter("nglSamplerParameteriv");
        try {
            GlCoreFunctions.nglSamplerParameteriv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglSamplerParameteriv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterfv(int sampler, int pname, java.nio.FloatBuffer params) {
        enter("glSamplerParameterfv");
        try {
            GlCoreFunctions.glSamplerParameterfv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterfv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterfv(int sampler, int pname, float[] params) {
        enter("glSamplerParameterfv");
        try {
            GlCoreFunctions.glSamplerParameterfv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterfv", failure);
            throw failure;
        }
    }

    public static void nglSamplerParameterfv(int sampler, int pname, long params) {
        enter("nglSamplerParameterfv");
        try {
            GlCoreFunctions.nglSamplerParameterfv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglSamplerParameterfv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterIiv(int sampler, int pname, java.nio.IntBuffer params) {
        enter("glSamplerParameterIiv");
        try {
            GlCoreFunctions.glSamplerParameterIiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterIiv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterIiv(int sampler, int pname, int[] params) {
        enter("glSamplerParameterIiv");
        try {
            GlCoreFunctions.glSamplerParameterIiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterIiv", failure);
            throw failure;
        }
    }

    public static void nglSamplerParameterIiv(int sampler, int pname, long params) {
        enter("nglSamplerParameterIiv");
        try {
            GlCoreFunctions.nglSamplerParameterIiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglSamplerParameterIiv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterIuiv(int sampler, int pname, java.nio.IntBuffer params) {
        enter("glSamplerParameterIuiv");
        try {
            GlCoreFunctions.glSamplerParameterIuiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterIuiv", failure);
            throw failure;
        }
    }

    public static void glSamplerParameterIuiv(int sampler, int pname, int[] params) {
        enter("glSamplerParameterIuiv");
        try {
            GlCoreFunctions.glSamplerParameterIuiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSamplerParameterIuiv", failure);
            throw failure;
        }
    }

    public static void nglSamplerParameterIuiv(int sampler, int pname, long params) {
        enter("nglSamplerParameterIuiv");
        try {
            GlCoreFunctions.nglSamplerParameterIuiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglSamplerParameterIuiv", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameteriv(int sampler, int pname, java.nio.IntBuffer params) {
        enter("glGetSamplerParameteriv");
        try {
            GlCoreFunctions.glGetSamplerParameteriv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameteriv", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameteriv(int sampler, int pname, int[] params) {
        enter("glGetSamplerParameteriv");
        try {
            GlCoreFunctions.glGetSamplerParameteriv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameteriv", failure);
            throw failure;
        }
    }

    public static void nglGetSamplerParameteriv(int sampler, int pname, long params) {
        enter("nglGetSamplerParameteriv");
        try {
            GlCoreFunctions.nglGetSamplerParameteriv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetSamplerParameteriv", failure);
            throw failure;
        }
    }

    public static int glGetSamplerParameteri(int sampler, int pname) {
        enter("glGetSamplerParameteri");
        try {
            return GlCoreFunctions.glGetSamplerParameteri(sampler, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameteri", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameterfv(int sampler, int pname, java.nio.FloatBuffer params) {
        enter("glGetSamplerParameterfv");
        try {
            GlCoreFunctions.glGetSamplerParameterfv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterfv", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameterfv(int sampler, int pname, float[] params) {
        enter("glGetSamplerParameterfv");
        try {
            GlCoreFunctions.glGetSamplerParameterfv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterfv", failure);
            throw failure;
        }
    }

    public static void nglGetSamplerParameterfv(int sampler, int pname, long params) {
        enter("nglGetSamplerParameterfv");
        try {
            GlCoreFunctions.nglGetSamplerParameterfv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetSamplerParameterfv", failure);
            throw failure;
        }
    }

    public static float glGetSamplerParameterf(int sampler, int pname) {
        enter("glGetSamplerParameterf");
        try {
            return GlCoreFunctions.glGetSamplerParameterf(sampler, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterf", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameterIiv(int sampler, int pname, java.nio.IntBuffer params) {
        enter("glGetSamplerParameterIiv");
        try {
            GlCoreFunctions.glGetSamplerParameterIiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterIiv", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameterIiv(int sampler, int pname, int[] params) {
        enter("glGetSamplerParameterIiv");
        try {
            GlCoreFunctions.glGetSamplerParameterIiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterIiv", failure);
            throw failure;
        }
    }

    public static void nglGetSamplerParameterIiv(int sampler, int pname, long params) {
        enter("nglGetSamplerParameterIiv");
        try {
            GlCoreFunctions.nglGetSamplerParameterIiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetSamplerParameterIiv", failure);
            throw failure;
        }
    }

    public static int glGetSamplerParameterIi(int sampler, int pname) {
        enter("glGetSamplerParameterIi");
        try {
            return GlCoreFunctions.glGetSamplerParameterIi(sampler, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterIi", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameterIuiv(int sampler, int pname, java.nio.IntBuffer params) {
        enter("glGetSamplerParameterIuiv");
        try {
            GlCoreFunctions.glGetSamplerParameterIuiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterIuiv", failure);
            throw failure;
        }
    }

    public static void glGetSamplerParameterIuiv(int sampler, int pname, int[] params) {
        enter("glGetSamplerParameterIuiv");
        try {
            GlCoreFunctions.glGetSamplerParameterIuiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterIuiv", failure);
            throw failure;
        }
    }

    public static void nglGetSamplerParameterIuiv(int sampler, int pname, long params) {
        enter("nglGetSamplerParameterIuiv");
        try {
            GlCoreFunctions.nglGetSamplerParameterIuiv(sampler, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglGetSamplerParameterIuiv", failure);
            throw failure;
        }
    }

    public static int glGetSamplerParameterIui(int sampler, int pname) {
        enter("glGetSamplerParameterIui");
        try {
            return GlCoreFunctions.glGetSamplerParameterIui(sampler, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetSamplerParameterIui", failure);
            throw failure;
        }
    }

    public static void glMatrixMode(int mode) {
        enter("glMatrixMode");
        try {
            GlCoreFunctions.glMatrixMode(mode);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMatrixMode", failure);
            throw failure;
        }
    }

    public static void glPushMatrix() {
        enter("glPushMatrix");
        try {
            GlCoreFunctions.glPushMatrix();
        } catch (RuntimeException | LinkageError failure) {
            fault("glPushMatrix", failure);
            throw failure;
        }
    }

    public static void glPopMatrix() {
        enter("glPopMatrix");
        try {
            GlCoreFunctions.glPopMatrix();
        } catch (RuntimeException | LinkageError failure) {
            fault("glPopMatrix", failure);
            throw failure;
        }
    }

    public static void glLoadIdentity() {
        enter("glLoadIdentity");
        try {
            GlCoreFunctions.glLoadIdentity();
        } catch (RuntimeException | LinkageError failure) {
            fault("glLoadIdentity", failure);
            throw failure;
        }
    }

    public static void glOrtho(double left, double right, double bottom, double top, double zNear, double zFar) {
        enter("glOrtho");
        try {
            GlCoreFunctions.glOrtho(left, right, bottom, top, zNear, zFar);
        } catch (RuntimeException | LinkageError failure) {
            fault("glOrtho", failure);
            throw failure;
        }
    }

    public static void glTranslatef(float x, float y, float z) {
        enter("glTranslatef");
        try {
            GlCoreFunctions.glTranslatef(x, y, z);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTranslatef", failure);
            throw failure;
        }
    }

    public static void glTranslated(double x, double y, double z) {
        enter("glTranslated");
        try {
            GlCoreFunctions.glTranslated(x, y, z);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTranslated", failure);
            throw failure;
        }
    }

    public static void glScalef(float x, float y, float z) {
        enter("glScalef");
        try {
            GlCoreFunctions.glScalef(x, y, z);
        } catch (RuntimeException | LinkageError failure) {
            fault("glScalef", failure);
            throw failure;
        }
    }

    public static void glScaled(double x, double y, double z) {
        enter("glScaled");
        try {
            GlCoreFunctions.glScaled(x, y, z);
        } catch (RuntimeException | LinkageError failure) {
            fault("glScaled", failure);
            throw failure;
        }
    }

    public static void glRotatef(float angle, float x, float y, float z) {
        enter("glRotatef");
        try {
            GlCoreFunctions.glRotatef(angle, x, y, z);
        } catch (RuntimeException | LinkageError failure) {
            fault("glRotatef", failure);
            throw failure;
        }
    }

    public static void glRotated(double angle, double x, double y, double z) {
        enter("glRotated");
        try {
            GlCoreFunctions.glRotated(angle, x, y, z);
        } catch (RuntimeException | LinkageError failure) {
            fault("glRotated", failure);
            throw failure;
        }
    }

    public static void glMultMatrixf(java.nio.FloatBuffer matrix) {
        enter("glMultMatrixf");
        try {
            GlCoreFunctions.glMultMatrixf(matrix);
        } catch (RuntimeException | LinkageError failure) {
            fault("glMultMatrixf", failure);
            throw failure;
        }
    }

    public static void glLoadMatrixf(java.nio.FloatBuffer matrix) {
        enter("glLoadMatrixf");
        try {
            GlCoreFunctions.glLoadMatrixf(matrix);
        } catch (RuntimeException | LinkageError failure) {
            fault("glLoadMatrixf", failure);
            throw failure;
        }
    }

    public static void glPushDebugGroup(int source, int id, CharSequence message) {
        enter("glPushDebugGroup");
        try {
            GlCoreFunctions.glPushDebugGroup(source, id, message);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPushDebugGroup", failure);
            throw failure;
        }
    }

    public static void glPushDebugGroup(int source, int id, java.nio.ByteBuffer message) {
        enter("glPushDebugGroup");
        try {
            GlCoreFunctions.glPushDebugGroup(source, id, message);
        } catch (RuntimeException | LinkageError failure) {
            fault("glPushDebugGroup", failure);
            throw failure;
        }
    }

    public static void glPopDebugGroup() {
        enter("glPopDebugGroup");
        try {
            GlCoreFunctions.glPopDebugGroup();
        } catch (RuntimeException | LinkageError failure) {
            fault("glPopDebugGroup", failure);
            throw failure;
        }
    }

    /** LWJGL's unsupported-debug-output result. Safe during bootstrap, before a renderer exists. */
    public static org.lwjgl.system.Callback setupDebugMessageCallback(java.io.PrintStream stream) {
        if (stream != null) stream.println("[VulkanForge] OpenGL driver debug output unavailable; no callback installed.");
        return null;
    }

    public static void glDebugMessageControl(int source, int type, int severity, int[] ids, boolean enable) {
        enter("glDebugMessageControl");
        try {
            VRenderSystem.getCompatState().debug().output.control(source, type, severity, ids, enable, false);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDebugMessageControl", failure);
            throw failure;
        }
    }

    public static void glDebugMessageControlARB(int source, int type, int severity, int[] ids, boolean enable) {
        enter("glDebugMessageControlARB");
        try {
            VRenderSystem.getCompatState().debug().output.control(source, type, severity, ids, enable, true);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDebugMessageControlARB", failure);
            throw failure;
        }
    }

    public static void glDebugMessageEnableAMD(int category, int severity, int[] ids, boolean enable) {
        enter("glDebugMessageEnableAMD");
        try {
            VRenderSystem.getCompatState().debug().output.amd(category, severity, ids, enable);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDebugMessageEnableAMD", failure);
            throw failure;
        }
    }

    public static void glDebugMessageCallback(org.lwjgl.opengl.GLDebugMessageCallbackI callback, long userParam) {
        enter("glDebugMessageCallback");
        try {
            GlCoreFunctions.glDebugMessageCallback(callback, userParam);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDebugMessageCallback", failure);
            throw failure;
        }
    }

    public static void glDebugMessageCallbackARB(org.lwjgl.opengl.GLDebugMessageARBCallbackI callback, long userParam) {
        enter("glDebugMessageCallbackARB");
        try {
            GlCoreFunctions.glDebugMessageCallbackARB(callback, userParam);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDebugMessageCallbackARB", failure);
            throw failure;
        }
    }

    public static void glDebugMessageCallbackAMD(org.lwjgl.opengl.GLDebugMessageAMDCallbackI callback, long userParam) {
        enter("glDebugMessageCallbackAMD");
        try {
            GlCoreFunctions.glDebugMessageCallbackAMD(callback, userParam);
        } catch (RuntimeException | LinkageError failure) {
            fault("glDebugMessageCallbackAMD", failure);
            throw failure;
        }
    }

    public static void glObjectLabel(int identifier, int name, CharSequence label) {
        enter("glObjectLabel");
        try {
            GlCoreFunctions.glObjectLabel(identifier, name, label);
        } catch (RuntimeException | LinkageError failure) {
            fault("glObjectLabel", failure);
            throw failure;
        }
    }

    public static void nglObjectLabel(int identifier, int name, int length, long label) {
        enter("nglObjectLabel");
        try {
            GlCoreFunctions.nglObjectLabel(identifier, name, length, label);
        } catch (RuntimeException | LinkageError failure) {
            fault("nglObjectLabel", failure);
            throw failure;
        }
    }

    public static void glTexStorage2D(int target, int levels, int internalformat, int width, int height) {
        enter("glTexStorage2D");
        try {
            GlCoreFunctions.glTexStorage2D(target, levels, internalformat, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTexStorage2D", failure);
            throw failure;
        }
    }

    public static void glTextureStorage2D(int texture, int levels, int internalformat, int width, int height) {
        enter("glTextureStorage2D");
        try {
            GlCoreFunctions.glTextureStorage2D(texture, levels, internalformat, width, height);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTextureStorage2D", failure);
            throw failure;
        }
    }

    public static int glCreateTextures(int target) {
        enter("glCreateTextures");
        try {
            return GlCoreFunctions.glCreateTextures(target);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCreateTextures", failure);
            throw failure;
        }
    }

    public static void glTextureParameteri(int texture, int pname, int param) {
        enter("glTextureParameteri");
        try {
            GlCoreFunctions.glTextureParameteri(texture, pname, param);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTextureParameteri", failure);
            throw failure;
        }
    }

    public static void glTextureParameteriv(int texture, int pname, java.nio.IntBuffer params) {
        enter("glTextureParameteriv");
        try {
            GlCoreFunctions.glTextureParameteriv(texture, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTextureParameteriv", failure);
            throw failure;
        }
    }

    public static void glTextureSubImage2D(int texture, int level, int xoffset, int yoffset, int width, int height, int format, int type, long pixels) {
        enter("glTextureSubImage2D");
        try {
            GlCoreFunctions.glTextureSubImage2D(texture, level, xoffset, yoffset, width, height, format, type, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glTextureSubImage2D", failure);
            throw failure;
        }
    }

    public static void glGenerateTextureMipmap(int texture) {
        enter("glGenerateTextureMipmap");
        try {
            GlCoreFunctions.glGenerateTextureMipmap(texture);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGenerateTextureMipmap", failure);
            throw failure;
        }
    }

    public static void glGetTextureImage(int texture, int level, int format, int type, int bufSize, long pixels) {
        enter("glGetTextureImage");
        try {
            GlCoreFunctions.glGetTextureImage(texture, level, format, type, bufSize, pixels);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureImage", failure);
            throw failure;
        }
    }

    public static int glGetTextureLevelParameteri(int texture, int level, int pname) {
        enter("glGetTextureLevelParameteri");
        try {
            return GlCoreFunctions.glGetTextureLevelParameteri(texture, level, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureLevelParameteri", failure);
            throw failure;
        }
    }

    public static int glGetTextureParameteri(int texture, int pname) {
        enter("glGetTextureParameteri");
        try {
            return GlCoreFunctions.glGetTextureParameteri(texture, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetTextureParameteri", failure);
            throw failure;
        }
    }

    public static void glBindTextureUnit(int unit, int texture) {
        enter("glBindTextureUnit");
        try {
            GlCoreFunctions.glBindTextureUnit(unit, texture);
        } catch (RuntimeException | LinkageError failure) {
            fault("glBindTextureUnit", failure);
            throw failure;
        }
    }

    public static int glGetInternalformati(int target, int internalformat, int pname) {
        enter("glGetInternalformati");
        try {
            return GlCoreFunctions.glGetInternalformati(target, internalformat, pname);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInternalformati", failure);
            throw failure;
        }
    }

    public static void glGetInternalformativ(int target, int internalformat, int pname, java.nio.IntBuffer params) {
        enter("glGetInternalformativ");
        try {
            GlCoreFunctions.glGetInternalformativ(target, internalformat, pname, params);
        } catch (RuntimeException | LinkageError failure) {
            fault("glGetInternalformativ", failure);
            throw failure;
        }
    }

    public static void glShaderBinary(java.nio.IntBuffer shaders, int binaryformat, java.nio.ByteBuffer binary) {
        enter("glShaderBinary");
        try {
            GlCoreFunctions.glShaderBinary(shaders, binaryformat, binary);
        } catch (RuntimeException | LinkageError failure) {
            fault("glShaderBinary", failure);
            throw failure;
        }
    }

    public static void glSpecializeShader(int shader, CharSequence pEntryPoint, java.nio.IntBuffer pConstantIndex, java.nio.IntBuffer pConstantValue) {
        enter("glSpecializeShader");
        try {
            GlCoreFunctions.glSpecializeShader(shader, pEntryPoint, pConstantIndex, pConstantValue);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSpecializeShader", failure);
            throw failure;
        }
    }

    public static void glSpecializeShaderARB(int shader, CharSequence pEntryPoint, java.nio.IntBuffer pConstantIndex, java.nio.IntBuffer pConstantValue) {
        enter("glSpecializeShaderARB");
        try {
            GlCoreFunctions.glSpecializeShaderARB(shader, pEntryPoint, pConstantIndex, pConstantValue);
        } catch (RuntimeException | LinkageError failure) {
            fault("glSpecializeShaderARB", failure);
            throw failure;
        }
    }

    public static void glInvalidateFramebuffer(int target, java.nio.IntBuffer attachments) {
        enter("glInvalidateFramebuffer");
        try {
            GlCoreFunctions.glInvalidateFramebuffer(target, attachments);
        } catch (RuntimeException | LinkageError failure) {
            fault("glInvalidateFramebuffer", failure);
            throw failure;
        }
    }

    public static void glInvalidateBufferSubData(int buffer, long offset, long length) {
        enter("glInvalidateBufferSubData");
        try {
            GlCoreFunctions.glInvalidateBufferSubData(buffer, offset, length);
        } catch (RuntimeException | LinkageError failure) {
            fault("glInvalidateBufferSubData", failure);
            throw failure;
        }
    }

    public static void glCopyImageSubData(int srcName, int srcTarget, int srcLevel, int srcX, int srcY, int srcZ, int dstName, int dstTarget, int dstLevel, int dstX, int dstY, int dstZ, int srcWidth, int srcHeight, int srcDepth) {
        enter("glCopyImageSubData");
        try {
            GlCoreFunctions.glCopyImageSubData(srcName, srcTarget, srcLevel, srcX, srcY, srcZ, dstName, dstTarget, dstLevel, dstX, dstY, dstZ, srcWidth, srcHeight, srcDepth);
        } catch (RuntimeException | LinkageError failure) {
            fault("glCopyImageSubData", failure);
            throw failure;
        }
    }

    public static void glTextureBarrier() {
        enter("glTextureBarrier");
        try {
            GlCoreFunctions.glTextureBarrier();
        } catch (RuntimeException | LinkageError failure) {
            fault("glTextureBarrier", failure);
            throw failure;
        }
    }

    public static void glTextureBarrierNV() {
        enter("glTextureBarrierNV");
        try {
            GlCoreFunctions.glTextureBarrierNV();
        } catch (RuntimeException | LinkageError failure) {
            fault("glTextureBarrierNV", failure);
            throw failure;
        }
    }

    // END generated core functions

    // Window setup can read the immutable GL profile. Limits and bindings need the renderer.
    private static boolean isContextMetadata(int pname) {
        return switch (pname) {
            case org.lwjgl.opengl.GL30.GL_MAJOR_VERSION, org.lwjgl.opengl.GL30.GL_MINOR_VERSION,
                 org.lwjgl.opengl.GL30.GL_NUM_EXTENSIONS, org.lwjgl.opengl.GL30.GL_CONTEXT_FLAGS,
                 org.lwjgl.opengl.GL32.GL_CONTEXT_PROFILE_MASK -> true;
            default -> false;
        };
    }

    /**
     * Guard for every audited service entry point. New audited services must surface failures instead of
     * returning invented GL success, so a rejected call throws.
     */
    private static void enter(String function) {
        enter(function, false);
    }

    private static void enter(String function, boolean metadata) {
        if (COUNTERS) counters(function).entered.incrementAndGet();
        if (!canDispatch(function, metadata)) {
            throw new IllegalStateException("GL redirect rejected " + function + ": render thread or Renderer not ready");
        }
    }

    /** Records a failed delegate; the caller rethrows it. A real compile/link false status is not a fault. */
    private static void fault(String function, Throwable failure) {
        recordFault(function, failure);
    }

    private static boolean canDispatch(String function, boolean metadata) {
        if (!RenderSystem.isOnRenderThread()) {
            if (COUNTERS) counters(function).wrongThread.incrementAndGet();
            reportRejection(function, "wrong-thread");
            var provider = GlCompatRuntime.provider();
            if (provider != null) {
                provider.diagnostics().wrongThreadCall();
                provider.diagnostics().recordThreadError(GlCompatErrors.GL_INVALID_OPERATION);
            }
            // Do not mutate the render-thread-owned compatibility state from this thread.
            return false;
        }
        if (metadata) return true;
        if (Renderer.getInstance() == null) {
            if (COUNTERS) counters(function).rendererNotReady.incrementAndGet();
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

    private static void recordFault(String function, Throwable exception) {
        if (COUNTERS) counters(function).faults.incrementAndGet();
        if (REPORTED_REASONS.add(function + ":fault")) {
            LOGGER.error("VULKANMOD_GL_REDIRECT dispatch failed in {}", function, exception);
        }
        VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
    }

    private static Counters counters(String function) {
        return switch (function) {
            case "glBindFramebuffer" -> BIND;
            case "glCheckFramebufferStatus" -> STATUS;
            case "glScissor" -> SCISSOR;
            default -> SERVICE_COUNTERS.get(function);
        };
    }

    /**
     * Internal diagnostics only, all zero unless -D{@value #COUNTERS_FLAG}=true. A delegated return is not evidence of
     * semantic or visual success. Counters are sampled individually, not transactionally; delegatedReturned is derived
     * (entered minus rejections and faults), so in-flight calls count as returned.
     */
    static Snapshot diagnostics(String function) {
        Counters counters = counters(function);
        if (counters == null) throw new IllegalArgumentException("Unknown GL dispatch function: " + function);
        long entered = counters.entered.get();
        long wrongThread = counters.wrongThread.get();
        long rendererNotReady = counters.rendererNotReady.get();
        long faults = counters.faults.get();
        return new Snapshot(entered, entered - wrongThread - rendererNotReady - faults, wrongThread, rendererNotReady, faults);
    }

    record Snapshot(long entered, long delegatedReturned, long wrongThread, long rendererNotReady, long faults) {
    }

    private static final class Counters {
        final AtomicLong entered = new AtomicLong();
        final AtomicLong wrongThread = new AtomicLong();
        final AtomicLong rendererNotReady = new AtomicLong();
        final AtomicLong faults = new AtomicLong();
    }
}
