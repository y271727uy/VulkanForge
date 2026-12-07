var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
var Opcodes = Java.type('org.objectweb.asm.Opcodes');
var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
var Handle = Java.type('org.objectweb.asm.Handle');
var AsmType = Java.type('org.objectweb.asm.Type');
var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');
var InvokeDynamicInsnNode = Java.type('org.objectweb.asm.tree.InvokeDynamicInsnNode');

var DISPATCH = 'net/vulkanmod/integration/opengl/GlCallsiteDispatch';
var REDIRECT_MAPPINGS = Object.create(null);
var REDIRECT_TARGETS = Object.create(null);
var REDIRECT_DETAILS = Object.create(null);
var DETAIL_LIMIT = 16;
// Built-in per-mod class profiles. A CLASS target only fires when that class is actually loaded, so a profile
// for an absent mod costs nothing: redirection is on-demand without probing which mods are installed.
var PROFILES_FILE = 'coremods/vulkanmod_gl_redirect_profiles.json';
// Optional, never shipped in the release jar; only isolated runtime probes provide it for their fixtures.
var EXTRA_PROFILES_FILE = 'coremods/vulkanmod_gl_redirect_profiles.extra.json';
var EXCLUDED_TARGET_PREFIXES = ['java.', 'javax.', 'jdk.', 'sun.', 'com.sun.', 'org.lwjgl.',
    'net.minecraft.', 'net.minecraftforge.', 'net.vulkanmod.', 'org.spongepowered.', 'cpw.mods.', 'com.mojang.'];
// Published by the ModLauncher GL redirect service (separate jar). When present it rewrites GL call sites in every
// mod automatically, so this script keeps only its non-GL special rules.
var SERVICE_FLAG = 'vulkanmod.glRedirect.service';
var MISSING_LIMIT = 32;

function validTarget(name) {
    if (typeof name !== 'string' || !/^[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)+$/.test(name)) return false;
    for (var i = 0; i < EXCLUDED_TARGET_PREFIXES.length; i++) {
        if (name.indexOf(EXCLUDED_TARGET_PREFIXES[i]) === 0) return false;
    }
    return true;
}

function mappingKey(owner, name, descriptor) {
    return owner + '#' + name + '#' + descriptor;
}

// A GL function means the same thing whichever LWJGL version class it is called through (GL11, GL33C, GL45C...),
// so one family mapping covers every GLxx/GLxxC owner. Extension classes (ARB*, EXT*, ...) are not members.
var GL_FAMILY = 'org/lwjgl/opengl/GL*';
var GL_FAMILY_MEMBER = /^org\/lwjgl\/opengl\/GL[1-4][0-9]C?$/;

function lookupMapping(owner, name, descriptor) {
    if (owner === GL_FAMILY) return undefined; // the family token is a table key, never a real call owner
    var mapped = REDIRECT_MAPPINGS[mappingKey(owner, name, descriptor)];
    if (!mapped && GL_FAMILY_MEMBER.test(owner)) mapped = REDIRECT_MAPPINGS[mappingKey(GL_FAMILY, name, descriptor)];
    return mapped;
}

var AUDITED_SIGNATURES = Object.create(null);
[
    ["org/lwjgl/opengl/GL*", "glEnable", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDisable", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glLogicOp", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glBindFramebuffer", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glCheckFramebufferStatus", "(I)I"],
    ["org/lwjgl/opengl/GL*", "glScissor", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glCreateShader", "(I)I"],
    ["org/lwjgl/opengl/GL*", "nglShaderSource", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glCompileShader", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetShaderInfoLog", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL", "getCapabilities", "()Lorg/lwjgl/opengl/GLCapabilities;"],
    ["org/lwjgl/opengl/GL*", "glAttachShader", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteShader", "(I)V"],
    ["com/mojang/blaze3d/platform/GlStateManager", "glDeleteShader", "(I)V"],
    ["com/mojang/blaze3d/platform/GlStateManager", "glAttachShader", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glCreateProgram", "()I"],
    ["org/lwjgl/opengl/GL*", "glLinkProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgrami", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetProgramInfoLog", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glUseProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformLocation", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "glUniform1f", "(IF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2f", "(IFF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3f", "(IFFF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4f", "(IFFFF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1i", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2i", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3i", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4i", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glReadPixels", "(IIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetIntegerv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glViewport", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glLineWidth", "(F)V"],
    ["org/lwjgl/opengl/GL*", "glIsEnabled", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glClear", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glGetError", "()I"],
    ["org/lwjgl/opengl/GL*", "glClearColor", "(FFFF)V"],
    ["org/lwjgl/opengl/GL*", "glClearDepth", "(D)V"],
    ["org/lwjgl/opengl/GL*", "glClearStencil", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDepthMask", "(Z)V"],
    ["org/lwjgl/opengl/GL*", "glDepthFunc", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glColorMask", "(ZZZZ)V"],
    ["org/lwjgl/opengl/GL*", "glCullFace", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glFrontFace", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glPolygonOffset", "(FF)V"],
    ["org/lwjgl/opengl/GL*", "glBlendFunc", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glBlendFuncSeparate", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glBlendEquation", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glBlendEquationSeparate", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glStencilFunc", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glStencilMask", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glStencilOp", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger", "(I)I"],
    ["org/lwjgl/opengl/GL*", "glHint", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glActiveTexture", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glBindTexture", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glGenTextures", "()I"],
    ["org/lwjgl/opengl/GL*", "glDeleteTextures", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteTextures", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glPixelStorei", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameteri", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterf", "(IIF)V"],
    ["org/lwjgl/opengl/GL*", "glGenerateMipmap", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameteri", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameteri", "(III)I"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glCopyTexSubImage2D", "(IIIIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glGenBuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glBindBuffer", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(IJI)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteBuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteBuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glUnmapBuffer", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/ByteBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/FloatBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/IntBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[FI)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[II)V"],
    ["org/lwjgl/opengl/GL*", "nglBufferData", "(IJJI)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[F)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[I)V"],
    ["org/lwjgl/opengl/GL*", "nglBufferSubData", "(IJJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetBufferSubData", "(IJJJ)V"],
    ["org/lwjgl/opengl/GL*", "glBindBufferBase", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glBindBufferRange", "(IIIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glCreateBuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glGetUniformBlockIndex", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "glUniformBlockBinding", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glShaderStorageBlockBinding", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glMapBuffer", "(II)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "glMapBuffer", "(IIJLjava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "glGenFramebuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glDeleteFramebuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glFramebufferTexture2D", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "glFramebufferRenderbuffer", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glBlitFramebuffer", "(IIIIIIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glGenRenderbuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glBindRenderbuffer", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glRenderbufferStorage", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteRenderbuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glGenVertexArrays", "()I"],
    ["org/lwjgl/opengl/GL*", "glGenVertexArrays", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGenVertexArrays", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glBindVertexArray", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glIsVertexArray", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glDeleteVertexArrays", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteVertexArrays", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteVertexArrays", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribPointer", "(IIIZIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribPointer", "(IIIZIJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribIPointer", "(IIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribIPointer", "(IIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glEnableVertexAttribArray", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDisableVertexAttribArray", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribDivisor", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glGetAttribLocation", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "glBindAttribLocation", "(IILjava/lang/CharSequence;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawArrays", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glDrawArraysInstanced", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElements", "(IIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglDrawElements", "(IIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstanced", "(IIIJI)V"],
    ["org/lwjgl/opengl/GL*", "nglDrawElementsInstanced", "(IIIJI)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsBaseVertex", "(IIIJI)V"],
    ["org/lwjgl/opengl/GL*", "nglDrawElementsBaseVertex", "(IIIJI)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstancedBaseVertex", "(IIIJII)V"],
    ["org/lwjgl/opengl/GL*", "nglDrawElementsInstancedBaseVertex", "(IIIJII)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribPointer", "(IIIZILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribIPointer", "(IIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribPointer", "(IIIZILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribIPointer", "(IIIILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribPointer", "(IIIZILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribIPointer", "(IIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribPointer", "(IIIZILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElements", "(IILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElements", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElements", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElements", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstanced", "(IILjava/nio/ByteBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstanced", "(ILjava/nio/ByteBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstanced", "(ILjava/nio/ShortBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstanced", "(ILjava/nio/IntBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsBaseVertex", "(IILjava/nio/ByteBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsBaseVertex", "(ILjava/nio/ByteBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsBaseVertex", "(ILjava/nio/ShortBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsBaseVertex", "(ILjava/nio/IntBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstancedBaseVertex", "(IILjava/nio/ByteBuffer;II)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstancedBaseVertex", "(ILjava/nio/ByteBuffer;II)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstancedBaseVertex", "(ILjava/nio/ShortBuffer;II)V"],
    ["org/lwjgl/opengl/GL*", "glDrawElementsInstancedBaseVertex", "(ILjava/nio/IntBuffer;II)V"],
    ["org/lwjgl/opengl/GL*", "glFenceSync", "(II)J"],
    ["org/lwjgl/opengl/GL*", "glClientWaitSync", "(JIJ)I"],
    ["org/lwjgl/opengl/GL*", "nglClientWaitSync", "(JIJ)I"],
    ["org/lwjgl/opengl/GL*", "glWaitSync", "(JIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglWaitSync", "(JIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteSync", "(J)V"],
    ["org/lwjgl/opengl/GL*", "nglIsSync", "(J)Z"],
    ["org/lwjgl/opengl/GL*", "glDeleteSync", "(J)V"],
    ["org/lwjgl/opengl/GL*", "glIsSync", "(J)Z"],
    ["org/lwjgl/opengl/GL*", "glGetSynciv", "(JILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetSynciv", "(JI[I[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetSynciv", "(JIIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetSynci", "(JILjava/nio/IntBuffer;)I"],
    ["org/lwjgl/opengl/GL*", "glFlush", "()V"],
    ["org/lwjgl/opengl/GL*", "glFinish", "()V"],
    ["org/lwjgl/opengl/GL*", "glGetString", "(I)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetShaderInfoLog", "(I)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetProgramInfoLog", "(I)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glStencilFuncSeparate", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glStencilMaskSeparate", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glStencilOpSeparate", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glBindSampler", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glMatrixMode", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glPushMatrix", "()V"],
    ["org/lwjgl/opengl/GL*", "glPopMatrix", "()V"],
    ["org/lwjgl/opengl/GL*", "glLoadIdentity", "()V"],
    ["org/lwjgl/opengl/GL*", "glOrtho", "(DDDDDD)V"],
    ["org/lwjgl/opengl/GL*", "glTranslatef", "(FFF)V"],
    ["org/lwjgl/opengl/GL*", "glTranslated", "(DDD)V"],
    ["org/lwjgl/opengl/GL*", "glScalef", "(FFF)V"],
    ["org/lwjgl/opengl/GL*", "glScaled", "(DDD)V"],
    ["org/lwjgl/opengl/GL*", "glRotatef", "(FFFF)V"],
    ["org/lwjgl/opengl/GL*", "glRotated", "(DDDD)V"],
    ["org/lwjgl/opengl/GL*", "glMultMatrixf", "(Ljava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glLoadMatrixf", "(Ljava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glPushDebugGroup", "(IILjava/lang/CharSequence;)V"],
    ["org/lwjgl/opengl/GL*", "glPushDebugGroup", "(IILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glPopDebugGroup", "()V"],
    ["org/lwjgl/opengl/GL*", "glDebugMessageCallback", "(Lorg/lwjgl/opengl/GLDebugMessageCallbackI;J)V"]
].forEach(function (signature) { AUDITED_SIGNATURES[mappingKey(signature[0], signature[1], signature[2])] = true; });

function loadMappings(data) {
    if (!data || Object.keys(data).length !== 2 || data.schema_version !== 1 || !Array.isArray(data.mappings) ||
            data.mappings.length === 0 || data.mappings.length > Object.keys(AUDITED_SIGNATURES).length) {
        throw new Error('invalid mapping schema');
    }
    var result = Object.create(null);
    var fields = ['source_owner', 'name', 'descriptor', 'target_owner', 'target_name'];
    for (var i = 0; i < data.mappings.length; i++) {
        var entry = data.mappings[i];
        if (!entry || Object.keys(entry).length !== fields.length) throw new Error('invalid mapping fields');
        for (var j = 0; j < fields.length; j++) {
            if (typeof entry[fields[j]] !== 'string') throw new Error('invalid mapping field ' + fields[j]);
        }
        var approved = AUDITED_SIGNATURES[mappingKey(entry.source_owner, entry.name, entry.descriptor)];
        if (!approved || entry.target_owner !== DISPATCH || entry.target_name !== entry.name) {
            throw new Error('mapping outside audited static dispatch whitelist');
        }
        var key = mappingKey(entry.source_owner, entry.name, entry.descriptor);
        if (result[key]) throw new Error('duplicate mapping ' + key);
        result[key] = entry;
    }
    return result;
}

var PROFILE_ID = /^[a-z0-9_.-]+$/;

/** Adds one validated profile document into result (binary class name -> profile id). */
function loadProfiles(data, result, seenIds, source) {
    if (!data || Object.keys(data).length !== 2 || data.schema_version !== 1 || !Array.isArray(data.profiles) ||
            data.profiles.length === 0) throw new Error('invalid profile schema in ' + source);
    for (var i = 0; i < data.profiles.length; i++) {
        var profile = data.profiles[i];
        if (!profile || Object.keys(profile).length !== 2 || typeof profile.id !== 'string' || !PROFILE_ID.test(profile.id) ||
                !Array.isArray(profile.classes) || profile.classes.length === 0) {
            throw new Error('invalid profile entry in ' + source);
        }
        if (seenIds[profile.id]) throw new Error('duplicate profile ' + profile.id);
        seenIds[profile.id] = true;
        for (var j = 0; j < profile.classes.length; j++) {
            var name = profile.classes[j];
            if (!validTarget(name) || result[name]) throw new Error('invalid or duplicate target ' + name + ' in profile ' + profile.id);
            result[name] = profile.id;
        }
    }
}

function loadExtraProfiles() {
    try {
        return ASMAPI.loadData(EXTRA_PROFILES_FILE);
    } catch (absent) {
        // Release jars never contain the extra file; absence is the normal case.
        return null;
    }
}

function initializeCoreMod() {
    REDIRECT_MAPPINGS = Object.create(null);
    REDIRECT_TARGETS = Object.create(null);
    REDIRECT_DETAILS = Object.create(null);
    // Enabled by default: whether calls are actually rewritten is decided per class at transform time from the
    // backend flags the Mixin plugin publishes (Vulkan client only). This is purely a manual kill switch.
    if (ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.disabled')) {
        ASMAPI.log('INFO', 'VULKANMOD_GL_REDIRECT disabled');
        return {};
    }
    try {
        var checkedTargets = Object.create(null);
        var seenIds = Object.create(null);
        loadProfiles(ASMAPI.loadData(PROFILES_FILE), checkedTargets, seenIds, PROFILES_FILE);
        var extra = loadExtraProfiles();
        if (extra !== null && extra !== undefined) loadProfiles(extra, checkedTargets, seenIds, EXTRA_PROFILES_FILE);
        var checkedMappings = loadMappings(ASMAPI.loadData('coremods/vulkanmod_gl_redirect_mappings.json'));
        var targets = Object.keys(checkedTargets);
        REDIRECT_TARGETS = checkedTargets;
        REDIRECT_MAPPINGS = checkedMappings;
        ASMAPI.log('INFO', 'VULKANMOD_GL_REDIRECT registered profiles={} targets={} mappings={}',
                Object.keys(seenIds).join(','), targets.length, Object.keys(checkedMappings).length);
        return {
            'redirect_gl_calls': {
                'target': { 'type': 'CLASS', 'names': function () { return targets; } },
                'transformer': redirectGlCalls
            }
        };
    } catch (failure) {
        ASMAPI.log('ERROR', 'VULKANMOD_GL_REDIRECT configuration rejected: {}', String(failure));
        return {};
    }
}

function isGlOwner(owner) {
    return String(owner).indexOf('org/lwjgl/opengl/') === 0;
}

/** GlStateManager is already Vulkan-backed; only its mapped signatures are GL redirect sites. */
function isRedirectSite(owner, name, descriptor) {
    return isGlOwner(owner) || (String(owner) === 'com/mojang/blaze3d/platform/GlStateManager' &&
            !!lookupMapping(owner, name, descriptor));
}

function detail(stats, kind, carrier, method, call, descriptor) {
    stats[kind]++;
    if (stats.missing.length < MISSING_LIMIT && stats.missing.indexOf(call + descriptor) < 0) stats.missing.push(call + descriptor);
    if (!ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.diagnostics')) return;
    var state = REDIRECT_DETAILS[stats.className];
    if (!state) state = REDIRECT_DETAILS[stats.className] = {count: 0, seen: Object.create(null)};
    var key = JSON.stringify([kind, call, descriptor]);
    if (state.seen[key] || state.count >= DETAIL_LIMIT) return;
    state.seen[key] = true;
    state.count++;
    stats.details++;
    ASMAPI.log('WARN', 'VULKANMOD_GL_REDIRECT_DETAIL class={} kind={} carrier={} method={} call={} descriptor={}',
            stats.className, kind, carrier, method, call, descriptor);
}

function summary(stats, reason) {
    ASMAPI.log('INFO', 'VULKANMOD_GL_REDIRECT class={} reason={} direct={} ldc={} indy={} unmapped={} unsupported_constant={} details={} profile={} capabilities={}',
            stats.className, reason, stats.direct, stats.ldc, stats.indy, stats.unmapped, stats.unsupported_constant, stats.details,
            REDIRECT_TARGETS[stats.className.replace(/\//g, '.')] || 'none', stats.capabilities);
}

/** Returns the redirected Handle for a covered GL handle, otherwise null (recording misses/opaque constants). */
function planHandle(value, stats, method, kind) {
    if (value instanceof Handle) {
        var owner = String(value.getOwner());
        var name = String(value.getName());
        var descriptor = String(value.getDesc());
        var mapped = lookupMapping(owner, name, descriptor);
        if (mapped && value.getTag() === Opcodes.H_INVOKESTATIC && !value.isInterface()) {
            stats[kind]++;
            return new Handle(Opcodes.H_INVOKESTATIC, mapped.target_owner, mapped.target_name, descriptor, false);
        }
        if (isRedirectSite(owner, name, descriptor)) detail(stats, 'unmapped', kind, method, owner + '.' + name, descriptor);
    } else if (value instanceof AsmType) {
        // Normal class/method type constants (including lambda signatures) are not GL calls.
    } else if (value !== null && Object.prototype.toString.call(value) === '[object java.lang.Long]') {
        // Nashorn exposes classfile long constants as boxed host objects, unlike the other numeric constants.
        // Inspect only the standard tag: no reflection, numeric coercion or wrapper-class loading.
    } else if (value !== null && typeof value === 'object') {
        // Includes ConstantDynamic and unknown future constants. Never resolve, recurse into, or load their classes;
        // because they could hide GL handles, they keep the class from being proven complete.
        detail(stats, 'unsupported_constant', kind, method, '[opaque ' + kind + ']', '');
    }
    return null;
}

var GUIDEME_CONFIG_GETTERS = {
    isIgnoreTranslatedGuides: true,
    isHideMissingRecipeErrors: true,
    isAdaptiveScalingEnabled: true,
    isFullWidthLayout: true,
    isShowDebugGuiOverlays: true
};

// The receiver already occupies the stack; static bridge prepends that receiver to its descriptor.
// This special rule never applies outside these original GuideME getters.
function redirectGuideMeConfig(call, className, methodNode) {
    if (className !== 'guideme/internal/GuideMEClient' || String(methodNode.desc) !== '()Z' ||
            !GUIDEME_CONFIG_GETTERS[String(methodNode.name)] || call.getOpcode() !== Opcodes.INVOKEVIRTUAL || call.itf ||
            String(call.owner) !== 'net/minecraftforge/common/ForgeConfigSpec$BooleanValue' ||
            String(call.name) !== 'get' || String(call.desc) !== '()Ljava/lang/Object;') return false;
    call.setOpcode(Opcodes.INVOKESTATIC);
    call.owner = 'net/vulkanmod/integration/guideme/GuideMeConfigBridge';
    call.name = 'read';
    call.desc = '(Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;)Ljava/lang/Object;';
    call.itf = false;
    return true;
}

function redirectGlCalls(node) {
    var className = String(node.name);
    var stats = {className: className, direct: 0, ldc: 0, indy: 0, unmapped: 0, unsupported_constant: 0, details: 0, missing: [], capabilities: 0};
    var reason = null;
    if (!REDIRECT_TARGETS[className.replace(/\//g, '.')]) reason = 'not-allowlisted';
    else if (!ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.resolved')) reason = 'backend-unresolved';
    else if (!ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.client')) reason = 'non-client';
    else if (!ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.vulkanBackend')) reason = 'backend-opengl';
    else if (ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.nativeBridge') &&
            (className.indexOf('icyllis/modernui/') === 0 || className.indexOf('icyllis/arc3d/') === 0)) reason = 'native-bridge-excluded';
    if (reason !== null) {
        summary(stats, reason);
        return node;
    }
    var serviceOwned = ASMAPI.getSystemPropertyFlag(SERVICE_FLAG);
    var configReads = 0;
    // GL edits are only planned here. They are applied all-or-nothing: a class with any uncovered GL site keeps its
    // original bytecode, because its remaining calls would otherwise reach a native GL context that does not exist.
    var edits = [];
    for (var i = 0; i < node.methods.size(); i++) {
        var methodNode = node.methods.get(i);
        var method = String(methodNode.name) + String(methodNode.desc);
        for (var call = methodNode.instructions.getFirst(); call !== null; call = call.getNext()) {
            if (call instanceof MethodInsnNode) {
                if (redirectGuideMeConfig(call, className, methodNode)) {
                    configReads++;
                    continue;
                }
                if (serviceOwned) continue;
                var owner = String(call.owner);
                var name = String(call.name);
                var descriptor = String(call.desc);
                var mapped = lookupMapping(owner, name, descriptor);
                if (mapped && call.getOpcode() === Opcodes.INVOKESTATIC && !call.itf) {
                    stats.direct++;
                    edits.push(directEdit(call, mapped));
                } else if (isRedirectSite(owner, name, descriptor)) {
                    detail(stats, 'unmapped', 'direct', method, owner + '.' + name, descriptor);
                }
            } else if (serviceOwned) {
                continue;
            } else if (call instanceof FieldInsnNode) {
                var fieldOwner = String(call.owner);
                if (call.getOpcode() === Opcodes.GETFIELD && fieldOwner === 'org/lwjgl/opengl/GLCapabilities' &&
                        String(call.desc) === 'Z') {
                    // caps.FLAG -> pop caps, ask the compatibility layer: the flag must describe what will run.
                    stats.capabilities++;
                    edits.push(capabilityEdit(methodNode.instructions, call));
                } else if (isGlOwner(fieldOwner)) {
                    // function addresses, writes, other GL fields: never assumed.
                    detail(stats, 'unmapped', 'field', method, fieldOwner + '.' + String(call.name), ':' + String(call.desc));
                }
            } else if (call instanceof LdcInsnNode) {
                var replacement = planHandle(call.cst, stats, method, 'ldc');
                // Never reassign untouched constants: host numeric unboxing/reboxing can change their JVM type.
                if (replacement !== null) edits.push(ldcEdit(call, replacement));
            } else if (call instanceof InvokeDynamicInsnNode) {
                // The bootstrap method is not a user GL invocation. Only direct Handle arguments are rewritten.
                for (var j = 0; j < call.bsmArgs.length; j++) {
                    var rewritten = planHandle(call.bsmArgs[j], stats, method, 'indy');
                    if (rewritten !== null) edits.push(indyEdit(call, j, rewritten));
                }
            }
        }
    }
    if (configReads > 0) ASMAPI.log('INFO', 'VULKANMOD_GUIDEME_CONFIG_REDIRECT class={} reads={}', className, configReads);
    if (serviceOwned) {
        summary(stats, 'service-owned');
        return node;
    }
    if (stats.unmapped > 0 || stats.unsupported_constant > 0) {
        stats.direct = 0;
        stats.ldc = 0;
        stats.indy = 0;
        stats.capabilities = 0;
        summary(stats, 'incomplete');
        // The compatibility backlog: implementing these signatures lets this class convert.
        ASMAPI.log('INFO', 'VULKANMOD_GL_REDIRECT_MISSING class={} signatures={}', className, stats.missing.join(','));
        return node;
    }
    for (var k = 0; k < edits.length; k++) edits[k]();
    summary(stats, edits.length > 0 ? 'processed' : 'no-gl');
    return node;
}

function directEdit(call, mapped) {
    return function () {
        call.owner = mapped.target_owner;
        call.name = mapped.target_name;
    };
}

function capabilityEdit(instructions, field) {
    return function () {
        instructions.insertBefore(field, new InsnNode(Opcodes.POP));
        instructions.insertBefore(field, new LdcInsnNode(String(field.name)));
        instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, DISPATCH, 'capability', '(Ljava/lang/String;)Z', false));
    };
}

function ldcEdit(call, replacement) {
    return function () { call.cst = replacement; };
}

function indyEdit(call, index, replacement) {
    return function () { call.bsmArgs[index] = replacement; };
}
