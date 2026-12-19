package net.vulkanmod.integration.mixincompat;

import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Adapt the new operation to the old redirect body, retaining new values for pass-through operands. */
final class RedirectBridge {
    static void install(ClassNode owner, MethodNode handler, RedirectMappings.Plan plan) {
        boolean isStatic = (handler.access & ACC_STATIC) != 0;
        var body = new MethodNode(handler.access, handler.name + "$vulkanmod$redirect", handler.desc, null, null);
        handler.accept(body);
        body.visibleAnnotations = null;
        body.invisibleAnnotations = null;
        owner.methods.add(body);

        var parameters = new ArrayList<>(plan.next().args());
        parameters.add(Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation"));
        handler.desc = Type.getMethodDescriptor(plan.next().result(), parameters.toArray(Type[]::new));
        handler.instructions = new InsnList();
        handler.tryCatchBlocks = new ArrayList<>();
        handler.localVariables = null;
        var gen = new GeneratorAdapter(handler, handler.access, handler.name, handler.desc);
        if (!isStatic) gen.loadThis();
        for (var source : plan.inbound()) {
            gen.loadArg(source.index());
            source.conversion().emit(gen);
        }
        gen.loadArg(parameters.size() - 1);
        for (int i = 0; i < parameters.size() - 1; i++) gen.loadArg(i);
        handler.visitMethodInsn(isStatic ? INVOKESTATIC : INVOKESPECIAL, owner.name, body.name, body.desc, false);
        plan.toNew().emit(gen);
        gen.returnValue();
        handler.maxLocals = Type.getArgumentsAndReturnSizes(handler.desc) >> 2;
        handler.maxStack = (Type.getArgumentsAndReturnSizes(body.desc) >> 2) + 2;
    }
}
