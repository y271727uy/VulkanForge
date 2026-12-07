var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
var Opcodes = Java.type('org.objectweb.asm.Opcodes');
var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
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

var AUDITED_SIGNATURES = Object.create(null);
[
    ["org/lwjgl/opengl/GL30", "glBindFramebuffer", "(II)V"],
    ["org/lwjgl/opengl/GL30", "glCheckFramebufferStatus", "(I)I"],
    ["org/lwjgl/opengl/GL30C", "glBindFramebuffer", "(II)V"],
    ["org/lwjgl/opengl/GL30C", "glCheckFramebufferStatus", "(I)I"],
    ["org/lwjgl/opengl/GL11", "glScissor", "(IIII)V"],
    ["org/lwjgl/opengl/GL11", "glEnable", "(I)V"],
    ["org/lwjgl/opengl/GL11", "glDisable", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glEnable", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glDisable", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glLogicOp", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glCreateShader", "(I)I"],
    ["org/lwjgl/opengl/GL43", "glCreateShader", "(I)I"],
    ["org/lwjgl/opengl/GL20C", "nglShaderSource", "(IIJJ)V"],
    ["org/lwjgl/opengl/GL20", "glCompileShader", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glGetShaderi", "(II)I"],
    ["org/lwjgl/opengl/GL20", "glGetShaderInfoLog", "(II)Ljava/lang/String;"],
    ["com/mojang/blaze3d/platform/GlStateManager", "glDeleteShader", "(I)V"],
    ["com/mojang/blaze3d/platform/GlStateManager", "glAttachShader", "(II)V"],
    ["org/lwjgl/opengl/GL20", "glCreateProgram", "()I"],
    ["org/lwjgl/opengl/GL20", "glLinkProgram", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glGetProgrami", "(II)I"],
    ["org/lwjgl/opengl/GL20", "glGetProgramInfoLog", "(II)Ljava/lang/String;"],
    ["org/lwjgl/opengl/GL20", "glUseProgram", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glDeleteProgram", "(I)V"],
    ["org/lwjgl/opengl/GL20", "glGetUniformLocation", "(ILjava/lang/CharSequence;)I"],
    ["org/lwjgl/opengl/GL20", "glUniform1f", "(IF)V"],
    ["org/lwjgl/opengl/GL20", "glUniform2f", "(IFF)V"],
    ["org/lwjgl/opengl/GL20", "glUniform3f", "(IFFF)V"],
    ["org/lwjgl/opengl/GL20", "glUniform4f", "(IFFFF)V"],
    ["org/lwjgl/opengl/GL20", "glUniform1i", "(II)V"],
    ["org/lwjgl/opengl/GL20", "glUniform2i", "(III)V"],
    ["org/lwjgl/opengl/GL20", "glUniform3i", "(IIII)V"],
    ["org/lwjgl/opengl/GL20", "glUniform4i", "(IIIII)V"],
    ["org/lwjgl/opengl/GL20", "glUniformMatrix2fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL20", "glUniformMatrix4fv", "(IZLjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL11", "glReadPixels", "(IIIIIILjava/nio/FloatBuffer;)V"],
    ["org/lwjgl/opengl/GL11", "glGetIntegerv", "(ILjava/nio/IntBuffer;)V"]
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
            !!REDIRECT_MAPPINGS[mappingKey(owner, name, descriptor)]);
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
    ASMAPI.log('INFO', 'VULKANMOD_GL_REDIRECT class={} reason={} direct={} ldc={} indy={} unmapped={} unsupported_constant={} details={} profile={}',
            stats.className, reason, stats.direct, stats.ldc, stats.indy, stats.unmapped, stats.unsupported_constant, stats.details,
            REDIRECT_TARGETS[stats.className.replace(/\//g, '.')] || 'none');
}

/** Returns the redirected Handle for a covered GL handle, otherwise null (recording misses/opaque constants). */
function planHandle(value, stats, method, kind) {
    if (value instanceof Handle) {
        var owner = String(value.getOwner());
        var name = String(value.getName());
        var descriptor = String(value.getDesc());
        var mapped = REDIRECT_MAPPINGS[mappingKey(owner, name, descriptor)];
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
    var stats = {className: className, direct: 0, ldc: 0, indy: 0, unmapped: 0, unsupported_constant: 0, details: 0, missing: []};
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
                var mapped = REDIRECT_MAPPINGS[mappingKey(owner, name, descriptor)];
                if (mapped && call.getOpcode() === Opcodes.INVOKESTATIC && !call.itf) {
                    stats.direct++;
                    edits.push(directEdit(call, mapped));
                } else if (isRedirectSite(owner, name, descriptor)) {
                    detail(stats, 'unmapped', 'direct', method, owner + '.' + name, descriptor);
                }
            } else if (serviceOwned) {
                continue;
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

function ldcEdit(call, replacement) {
    return function () { call.cst = replacement; };
}

function indyEdit(call, index, replacement) {
    return function () { call.bsmArgs[index] = replacement; };
}
