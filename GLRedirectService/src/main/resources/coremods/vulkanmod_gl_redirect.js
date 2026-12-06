var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
var Opcodes = Java.type('org.objectweb.asm.Opcodes');
var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');

var DISPATCH = 'net/vulkanmod/compat/opengl/GlCallsiteDispatch';

function initializeCoreMod() {
    if (!ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.enabled')) {
        return {};
    }

    var targets = ASMAPI.loadData('coremods/vulkanmod_gl_redirect_targets.json');
    if (targets.length === 0) {
        return {};
    }

    return {
        'redirect_framebuffer_calls': {
            'target': {
                'type': 'CLASS',
                'names': function () { return targets; }
            },
            'transformer': redirectFramebufferCalls
        }
    };
}

function redirectFramebufferCalls(node) {
    // The renderer Mixin plugin publishes the final cold-switch result. Until then leave calls alone.
    if (!ASMAPI.getSystemPropertyFlag('vulkanmod.glRedirect.vulkanBackend')) {
        return node;
    }

    var redirected = 0;
    for (var i = 0; i < node.methods.size(); i++) {
        var instructions = node.methods.get(i).instructions;
        for (var call = instructions.getFirst(); call !== null; call = call.getNext()) {
            if (!(call instanceof MethodInsnNode) || call.getOpcode() !== Opcodes.INVOKESTATIC || call.itf) {
                continue;
            }
            if (call.owner !== 'org/lwjgl/opengl/GL30' && call.owner !== 'org/lwjgl/opengl/GL30C') {
                continue;
            }
            if ((call.name === 'glBindFramebuffer' && call.desc === '(II)V') ||
                    (call.name === 'glCheckFramebufferStatus' && call.desc === '(I)I')) {
                call.owner = DISPATCH;
                redirected++;
            }
        }
    }
    if (redirected > 0) {
        ASMAPI.log('INFO', 'VULKANMOD_GL_REDIRECT redirected {} call(s) in {}', redirected, node.name);
    }
    return node;
}
