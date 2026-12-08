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
var REDIRECT_MAPPINGS = {keys: [], entries: []};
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
    var index = REDIRECT_MAPPINGS.keys.indexOf(mappingKey(owner, name, descriptor));
    if (index < 0 && GL_FAMILY_MEMBER.test(owner)) index = REDIRECT_MAPPINGS.keys.indexOf(mappingKey(GL_FAMILY, name, descriptor));
    return index < 0 ? undefined : REDIRECT_MAPPINGS.entries[index];
}

// Arrays avoid Nashorn large dynamic-property lookup/enumeration instability.
var AUDITED_KEYS = [];
var AUDITED_SIGNATURES = Object.create(null);
[
    ["org/lwjgl/opengl/GL*", "glEnable", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDisable", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glLogicOp", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glBindFramebuffer", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glCheckFramebufferStatus", "(I)I"],
    ["org/lwjgl/opengl/GL*", "glScissor", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glCreateShader", "(I)I"],
    ["org/lwjgl/opengl/GL*", "glCompileShader", "(I)V"],
    ["org/lwjgl/opengl/GL", "getCapabilities", "()Lorg/lwjgl/opengl/GLCapabilities;"],
    ["org/lwjgl/opengl/GL*", "glAttachShader", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteShader", "(I)V"],
    ["com/mojang/blaze3d/platform/GlStateManager", "glDeleteShader", "(I)V"],
    ["com/mojang/blaze3d/platform/GlStateManager", "glAttachShader", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glCreateProgram", "()I"],
    ["org/lwjgl/opengl/GL*", "glLinkProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glUseProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glReadPixels", "(IIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1f", "(IF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2f", "(IFF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3f", "(IFFF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4f", "(IFFFF)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1i", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2i", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3i", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4i", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform1fv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform2fv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform3fv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform4fv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform1iv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform2iv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform3iv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform4iv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix2fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix3fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix3fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix4fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetUniformfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformf", "(II)F"],
    ["org/lwjgl/opengl/GL*", "nglGetUniformiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glUniform1fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix3fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix2x3fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2x3fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix3x2fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix3x2fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix2x4fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2x4fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix4x2fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4x2fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix3x4fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix3x4fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniformMatrix4x3fv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4x3fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2x3fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix3x2fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix2x4fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4x2fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix3x4fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniformMatrix4x3fv", "(IZ[F)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1ui", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2ui", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3ui", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4ui", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform1uiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform1uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform2uiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform3uiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglUniform4uiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetUniformuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformui", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glUniform1uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniform2uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniform3uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glUniform4uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglShaderSource", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glShaderSource", "(ILorg/lwjgl/PointerBuffer;Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glShaderSource", "(I[Ljava/lang/CharSequence;)V"],
    ["org/lwjgl/opengl/GL*", "glShaderSource", "(ILjava/lang/CharSequence;)V"],
    ["org/lwjgl/opengl/GL*", "glValidateProgram", "(I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetShaderInfoLog", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderInfoLog", "(ILjava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderInfoLog", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetShaderInfoLog", "(I)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "nglGetProgramInfoLog", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgramInfoLog", "(ILjava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgramInfoLog", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetProgramInfoLog", "(I)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "nglGetUniformLocation", "(IJ)I"],
    ["org/lwjgl/opengl/GL*", "glGetUniformLocation", "(ILjava/nio/ByteBuffer;)I"],
    ["org/lwjgl/opengl/GL*", "glGetUniformLocation", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "nglGetActiveUniform", "(IIIJJJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniform", "(IILjava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniform", "(IIILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniform", "(IILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "nglBindAttribLocation", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glBindAttribLocation", "(IILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBindAttribLocation", "(IILjava/lang/CharSequence;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetActiveAttrib", "(IIIJJJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveAttrib", "(IILjava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveAttrib", "(IIILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetActiveAttrib", "(IILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "nglGetAttribLocation", "(IJ)I"],
    ["org/lwjgl/opengl/GL*", "glGetAttribLocation", "(ILjava/nio/ByteBuffer;)I"],
    ["org/lwjgl/opengl/GL*", "glGetAttribLocation", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "glShaderSource", "(ILorg/lwjgl/PointerBuffer;[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderInfoLog", "(I[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgramInfoLog", "(I[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniform", "(II[I[I[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveAttrib", "(II[I[I[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformIndices", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "nglGetUniformIndices", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformIndices", "(ILorg/lwjgl/PointerBuffer;Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformIndices", "(I[Ljava/lang/CharSequence;Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetActiveUniformsiv", "(IIJIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformsiv", "(ILjava/nio/IntBuffer;ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformsi", "(III)I"],
    ["org/lwjgl/opengl/GL*", "nglGetActiveUniformName", "(IIIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformName", "(IILjava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformName", "(III)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformName", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "nglGetUniformBlockIndex", "(IJ)I"],
    ["org/lwjgl/opengl/GL*", "glGetUniformBlockIndex", "(ILjava/nio/ByteBuffer;)I"],
    ["org/lwjgl/opengl/GL*", "glGetUniformBlockIndex", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "nglGetActiveUniformBlockiv", "(IIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlockiv", "(IIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlocki", "(III)I"],
    ["org/lwjgl/opengl/GL*", "nglGetActiveUniformBlockName", "(IIIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlockName", "(IILjava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlockName", "(III)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlockName", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glUniformBlockBinding", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glGetUniformIndices", "(ILorg/lwjgl/PointerBuffer;[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformsiv", "(I[II[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformName", "(II[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlockiv", "(III[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetActiveUniformBlockName", "(II[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "nglGetShaderiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgrami", "(II)I"],
    ["org/lwjgl/opengl/GL*", "nglGetProgramiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgramiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetProgramiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetAttachedShaders", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetAttachedShaders", "(ILjava/nio/IntBuffer;Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetAttachedShaders", "(I[I[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetShaderSource", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderSource", "(ILjava/nio/IntBuffer;Ljava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderSource", "(I[ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetShaderSource", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glGetShaderSource", "(I)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "glIsShader", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glIsProgram", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glDetachShader", "(II)V"],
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
    ["org/lwjgl/opengl/GL*", "glHint", "(II)V"],
    ["org/lwjgl/opengl/GL*", "nglGetBooleanv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBooleanv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBoolean", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "nglGetFloatv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetFloatv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetFloat", "(I)F"],
    ["org/lwjgl/opengl/GL*", "nglGetIntegerv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetIntegerv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger", "(I)I"],
    ["org/lwjgl/opengl/GL*", "nglGetDoublev", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetDoublev", "(ILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetDouble", "(I)D"],
    ["org/lwjgl/opengl/GL*", "glGetFloatv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetIntegerv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetDoublev", "(I[D)V"],
    ["org/lwjgl/opengl/GL*", "nglGetStringi", "(II)J"],
    ["org/lwjgl/opengl/GL*", "glGetStringi", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL*", "nglGetBooleani_v", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBooleani_v", "(IILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBooleani", "(II)Z"],
    ["org/lwjgl/opengl/GL*", "nglGetIntegeri_v", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetIntegeri_v", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetIntegeri", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetIntegeri_v", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetInteger64v", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger64v", "(ILjava/nio/LongBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger64", "(I)J"],
    ["org/lwjgl/opengl/GL*", "nglGetInteger64i_v", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger64i_v", "(IILjava/nio/LongBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger64i", "(II)J"],
    ["org/lwjgl/opengl/GL*", "glGetInteger64v", "(I[J)V"],
    ["org/lwjgl/opengl/GL*", "glGetInteger64i_v", "(II[J)V"],
    ["org/lwjgl/opengl/GL*", "glBlendColor", "(FFFF)V"],
    ["org/lwjgl/opengl/GL*", "glDepthRange", "(DD)V"],
    ["org/lwjgl/opengl/GL*", "glPolygonMode", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glPointSize", "(F)V"],
    ["org/lwjgl/opengl/GL*", "glSampleCoverage", "(FZ)V"],
    ["org/lwjgl/opengl/GL*", "glSampleMaski", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glProvokingVertex", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glPrimitiveRestartIndex", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glClampColor", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glActiveTexture", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glBindTexture", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glGenTextures", "()I"],
    ["org/lwjgl/opengl/GL*", "nglGenTextures", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glGenTextures", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGenTextures", "([I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteTextures", "(I)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteTextures", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteTextures", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteTextures", "([I)V"],
    ["org/lwjgl/opengl/GL*", "glIsTexture", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glPixelStorei", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glPixelStoref", "(IF)V"],
    ["org/lwjgl/opengl/GL*", "glGenerateMipmap", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIIILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIIILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIII[S)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIII[S)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIII[I)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIII[I)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIII[F)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIII[F)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage2D", "(IIIIIIII[D)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage2D", "(IIIIIIII[D)V"],
    ["org/lwjgl/opengl/GL*", "nglTexImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglTexSubImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glCopyTexSubImage2D", "(IIIIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexImage2D", "(IIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexSubImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglCompressedTexImage2D", "(IIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglCompressedTexSubImage2D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexImage2D", "(IIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexSubImage2D", "(IIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIIILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIIILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIIILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIIILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIII[S)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIII[S)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIII[I)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIII[I)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIII[F)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIII[F)V"],
    ["org/lwjgl/opengl/GL*", "glTexImage3D", "(IIIIIIIII[D)V"],
    ["org/lwjgl/opengl/GL*", "glTexSubImage3D", "(IIIIIIIIII[D)V"],
    ["org/lwjgl/opengl/GL*", "nglTexImage3D", "(IIIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglTexSubImage3D", "(IIIIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glCopyTexSubImage3D", "(IIIIIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexImage3D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexSubImage3D", "(IIIIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglCompressedTexImage3D", "(IIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglCompressedTexSubImage3D", "(IIIIIIIIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexImage3D", "(IIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glCompressedTexSubImage3D", "(IIIIIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glCopyTexImage2D", "(IIIIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glReadPixels", "(IIIIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIIILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIII[S)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIII[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIII[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexImage", "(IIII[D)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexImage", "(IIIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetCompressedTexImage", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglGetCompressedTexImage", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetCompressedTexImage", "(IILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameteri", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterf", "(IIF)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameteriv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameteriv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglTexParameteriv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameteriv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameteriv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexParameteriv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameteri", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glTexParameterIiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterIiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglTexParameterIiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterIiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterIiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexParameterIiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterIi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glTexParameterIi", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterIuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterIuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglTexParameterIuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterIuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterIuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexParameterIuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterIui", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glTexParameterIui", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glTexParameterfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "nglTexParameterfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexParameterfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexParameterf", "(II)F"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameteriv", "(IIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameteriv", "(III[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexLevelParameteriv", "(IIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameteri", "(III)I"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameterfv", "(IIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameterfv", "(III[F)V"],
    ["org/lwjgl/opengl/GL*", "nglGetTexLevelParameterfv", "(IIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetTexLevelParameterf", "(III)F"],
    ["org/lwjgl/opengl/GL*", "glGenBuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glGenBuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGenBuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglGenBuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glBindBuffer", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glIsBuffer", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glDeleteBuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteBuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteBuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteBuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(IJI)V"],
    ["org/lwjgl/opengl/GL*", "nglBufferData", "(IJJI)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/ByteBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/ShortBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/IntBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/LongBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/FloatBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(ILjava/nio/DoubleBuffer;I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[SI)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[II)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[JI)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[FI)V"],
    ["org/lwjgl/opengl/GL*", "glBufferData", "(I[DI)V"],
    ["org/lwjgl/opengl/GL*", "nglBufferSubData", "(IJJJ)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/LongBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJLjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[S)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[I)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[J)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[F)V"],
    ["org/lwjgl/opengl/GL*", "glBufferSubData", "(IJ[D)V"],
    ["org/lwjgl/opengl/GL*", "nglGetBufferSubData", "(IJJJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/LongBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJLjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[S)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[J)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferSubData", "(IJ[D)V"],
    ["org/lwjgl/opengl/GL*", "glBindBufferBase", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glBindBufferRange", "(IIIJJ)V"],
    ["org/lwjgl/opengl/GL*", "glCreateBuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glShaderStorageBlockBinding", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glMapBuffer", "(II)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "glMapBuffer", "(IILjava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "glMapBuffer", "(IIJLjava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "nglMapBuffer", "(II)J"],
    ["org/lwjgl/opengl/GL*", "glMapBufferRange", "(IJJI)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "glMapBufferRange", "(IJJILjava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;"],
    ["org/lwjgl/opengl/GL*", "nglMapBufferRange", "(IJJI)J"],
    ["org/lwjgl/opengl/GL*", "glFlushMappedBufferRange", "(IJJ)V"],
    ["org/lwjgl/opengl/GL*", "glUnmapBuffer", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glCopyBufferSubData", "(IIJJJ)V"],
    ["org/lwjgl/opengl/GL*", "nglGetBufferParameteriv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferParameteriv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferParameteriv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferParameteri", "(II)I"],
    ["org/lwjgl/opengl/GL*", "nglGetBufferParameteri64v", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferParameteri64v", "(IILjava/nio/LongBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferParameteri64v", "(II[J)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferParameteri64", "(II)J"],
    ["org/lwjgl/opengl/GL*", "nglGetBufferPointerv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferPointerv", "(IILorg/lwjgl/PointerBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetBufferPointer", "(II)J"],
    ["org/lwjgl/opengl/GL*", "glGenFramebuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glGenFramebuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGenFramebuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglGenFramebuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteFramebuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteFramebuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteFramebuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteFramebuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glIsFramebuffer", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glGenRenderbuffers", "()I"],
    ["org/lwjgl/opengl/GL*", "glGenRenderbuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGenRenderbuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglGenRenderbuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteRenderbuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteRenderbuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteRenderbuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteRenderbuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glIsRenderbuffer", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glFramebufferTexture2D", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "glFramebufferTexture3D", "(IIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glFramebufferTextureLayer", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "glFramebufferTexture", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glFramebufferRenderbuffer", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glBlitFramebuffer", "(IIIIIIIIII)V"],
    ["org/lwjgl/opengl/GL*", "glBindRenderbuffer", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glRenderbufferStorage", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glRenderbufferStorageMultisample", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglClearBufferiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglClearBufferuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "nglClearBufferfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glClearBufferfi", "(IIFI)V"],
    ["org/lwjgl/opengl/GL*", "glDrawBuffers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDrawBuffers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "glDrawBuffers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "nglDrawBuffers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glDrawBuffer", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glReadBuffer", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glColorMaski", "(IZZZZ)V"],
    ["org/lwjgl/opengl/GL*", "glEnablei", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glDisablei", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glIsEnabledi", "(II)Z"],
    ["org/lwjgl/opengl/GL*", "glGetFramebufferAttachmentParameteri", "(III)I"],
    ["org/lwjgl/opengl/GL*", "glGetFramebufferAttachmentParameteriv", "(IIILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetFramebufferAttachmentParameteriv", "(III[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetFramebufferAttachmentParameteriv", "(IIIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetRenderbufferParameteri", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetRenderbufferParameteriv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetRenderbufferParameteriv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetRenderbufferParameteriv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glBindFragDataLocation", "(IILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetFragDataLocation", "(ILjava/nio/ByteBuffer;)I"],
    ["org/lwjgl/opengl/GL*", "glBindFragDataLocation", "(IILjava/lang/CharSequence;)V"],
    ["org/lwjgl/opengl/GL*", "glGetFragDataLocation", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL*", "nglBindFragDataLocation", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "nglGetFragDataLocation", "(IJ)I"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1f", "(IF)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1s", "(IS)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1d", "(ID)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2f", "(IFF)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2s", "(ISS)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2d", "(IDD)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3f", "(IFFF)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3s", "(ISSS)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3d", "(IDDD)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4f", "(IFFFF)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4s", "(ISSSS)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4d", "(IDDDD)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nub", "(IBBBB)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib1fv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib1sv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1sv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib1dv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1dv", "(ILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib2fv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib2sv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2sv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib2dv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2dv", "(ILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib3fv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib3sv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3sv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib3dv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3dv", "(ILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4fv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4fv", "(ILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4sv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4sv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4dv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4dv", "(ILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4iv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4bv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4bv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4ubv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4ubv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4usv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4usv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4uiv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4Nbv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nbv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4Nsv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nsv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4Niv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Niv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4Nubv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nubv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4Nusv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nusv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttrib4Nuiv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nuiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetVertexAttribiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "nglGetVertexAttribfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetVertexAttribdv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribdv", "(IILjava/nio/DoubleBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetVertexAttribPointerv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribPointerv", "(IILorg/lwjgl/PointerBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribPointer", "(II)J"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1sv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib1dv", "(I[D)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2sv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib2dv", "(I[D)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3sv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib3dv", "(I[D)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4fv", "(I[F)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4sv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4dv", "(I[D)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4usv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nsv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Niv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nusv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttrib4Nuiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribdv", "(II[D)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI1i", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI2i", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI3i", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4i", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI1ui", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI2ui", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI3ui", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4ui", "(IIIII)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI1iv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI1iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI2iv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI2iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI3iv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI3iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI4iv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4iv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI1uiv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI1uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI2uiv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI2uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI3uiv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI3uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI4uiv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4uiv", "(ILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI4bv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4bv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI4sv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4sv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI4ubv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4ubv", "(ILjava/nio/ByteBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribI4usv", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4usv", "(ILjava/nio/ShortBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglGetVertexAttribIiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribIiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribIi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "nglGetVertexAttribIuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribIuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribIui", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI1iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI2iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI3iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4iv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI1uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI2uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI3uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4uiv", "(I[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4sv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribI4usv", "(I[S)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribIiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "glGetVertexAttribIuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP1ui", "(IIZI)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP2ui", "(IIZI)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP3ui", "(IIZI)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP4ui", "(IIZI)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribP1uiv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP1uiv", "(IIZLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribP2uiv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP2uiv", "(IIZLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribP3uiv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP3uiv", "(IIZLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "nglVertexAttribP4uiv", "(IIZJ)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP4uiv", "(IIZLjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP1uiv", "(IIZ[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP2uiv", "(IIZ[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP3uiv", "(IIZ[I)V"],
    ["org/lwjgl/opengl/GL*", "glVertexAttribP4uiv", "(IIZ[I)V"],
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
    ["org/lwjgl/opengl/GL*", "glVertexBindingDivisor", "(II)V"],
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
    ["org/lwjgl/opengl/GL*", "glStencilFuncSeparate", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glStencilMaskSeparate", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glStencilOpSeparate", "(IIII)V"],
    ["org/lwjgl/opengl/GL*", "glGenSamplers", "()I"],
    ["org/lwjgl/opengl/GL*", "glGenSamplers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGenSamplers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglGenSamplers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteSamplers", "(I)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteSamplers", "(Ljava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glDeleteSamplers", "([I)V"],
    ["org/lwjgl/opengl/GL*", "nglDeleteSamplers", "(IJ)V"],
    ["org/lwjgl/opengl/GL*", "glIsSampler", "(I)Z"],
    ["org/lwjgl/opengl/GL*", "glBindSampler", "(II)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameteri", "(III)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterf", "(IIF)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameteriv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameteriv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglSamplerParameteriv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "nglSamplerParameterfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterIiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterIiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglSamplerParameterIiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterIuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glSamplerParameterIuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglSamplerParameterIuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameteriv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameteriv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetSamplerParameteriv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameteri", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterfv", "(IILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterfv", "(II[F)V"],
    ["org/lwjgl/opengl/GL*", "nglGetSamplerParameterfv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterf", "(II)F"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterIiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterIiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetSamplerParameterIiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterIi", "(II)I"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterIuiv", "(IILjava/nio/IntBuffer;)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterIuiv", "(II[I)V"],
    ["org/lwjgl/opengl/GL*", "nglGetSamplerParameterIuiv", "(IIJ)V"],
    ["org/lwjgl/opengl/GL*", "glGetSamplerParameterIui", "(II)I"],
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
].forEach(function (signature) { AUDITED_KEYS.push(mappingKey(signature[0], signature[1], signature[2])); });

function loadMappings(data) {
    if (!data || Object.keys(data).length !== 2 || data.schema_version !== 1 || !Array.isArray(data.mappings) ||
            data.mappings.length === 0 || data.mappings.length > AUDITED_KEYS.length) {
        // Per-entry whitelist and duplicate rejection below imply the same upper bound without relying on
        // Nashorn's intermittent Object.keys count for the large generated lookup object.
        throw new Error('invalid mapping schema keys=' + (data ? Object.keys(data).length : 'null') +
                ' version=' + (data ? data.schema_version : 'null') +
                ' array=' + (data ? Array.isArray(data.mappings) : false) +
                ' mappings=' + (data && data.mappings ? data.mappings.length : 'null') +
                ' audited=' + AUDITED_KEYS.length);
    }
    var result = {keys: [], entries: []};
    var fields = ['source_owner', 'name', 'descriptor', 'target_owner', 'target_name'];
    for (var i = 0; i < data.mappings.length; i++) {
        var entry = data.mappings[i];
        if (!entry || Object.keys(entry).length !== fields.length) throw new Error('invalid mapping fields');
        for (var j = 0; j < fields.length; j++) {
            if (typeof entry[fields[j]] !== 'string') throw new Error('invalid mapping field ' + fields[j]);
        }
        var approved = AUDITED_KEYS.indexOf(mappingKey(entry.source_owner, entry.name, entry.descriptor)) >= 0;
        if (!approved || entry.target_owner !== DISPATCH || entry.target_name !== entry.name) {
            throw new Error('mapping outside audited static dispatch whitelist');
        }
        var key = mappingKey(entry.source_owner, entry.name, entry.descriptor);
        if (result.keys.indexOf(key) >= 0) throw new Error('duplicate mapping ' + key);
        result.keys.push(key);
        result.entries.push(entry);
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
    REDIRECT_MAPPINGS = {keys: [], entries: []};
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
