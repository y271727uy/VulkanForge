package net.vulkanmod.integration.mixincompat;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Forward selected JVM slots to the unmodified private handler, leaving its frames intact. */
final class ParameterBridge {
    static boolean install(ClassNode owner, MethodNode handler, List<Type> arguments, List<Integer> forward) {
        if ((owner.access & ACC_INTERFACE) != 0 || (handler.access & (ACC_PRIVATE | ACC_NATIVE | ACC_ABSTRACT)) != ACC_PRIVATE)
            return false;
        boolean isStatic = (handler.access & ACC_STATIC) != 0;
        Type result = Type.getReturnType(handler.desc);
        var slots = new HashMap<Integer, Type>();
        int slot = isStatic ? 0 : 1;
        for (Type type : arguments) {
            slots.put(slot, type);
            slot += type.getSize();
        }
        Type[] params = Type.getArgumentTypes(handler.desc);
        if (params.length != forward.size()) return false;
        for (int i = 0; i < params.length; i++) if (!params[i].equals(slots.get(forward.get(i)))) return false;
        String desc = Type.getMethodDescriptor(result, arguments.toArray(Type[]::new));
        String name = handler.name + "$vulkanmod$capture";
        if (owner.methods.stream().anyMatch(m -> m.name.equals(name)) ||
                (Type.getArgumentsAndReturnSizes(desc) >> 2) > 255) return false;

        var body = new MethodNode(handler.access, handler.name, handler.desc, handler.signature, null);
        handler.accept(body);
        body.visibleAnnotations = null;
        var code = new InsnList();
        if (!isStatic) code.add(new VarInsnNode(ALOAD, 0));
        for (int i = 0; i < params.length; i++)
            code.add(new VarInsnNode(params[i].getOpcode(ILOAD), forward.get(i)));
        code.add(new MethodInsnNode(isStatic ? INVOKESTATIC : INVOKESPECIAL,
                owner.name, body.name, body.desc, false));
        code.add(new InsnNode(result.getOpcode(IRETURN)));
        owner.methods.add(body);
        handler.name = name;
        handler.desc = desc;
        handler.signature = null;
        handler.instructions = code;
        handler.tryCatchBlocks = new ArrayList<>();
        handler.localVariables = null;
        handler.visibleLocalVariableAnnotations = handler.invisibleLocalVariableAnnotations = null;
        handler.parameters = null;
        handler.maxLocals = Type.getArgumentsAndReturnSizes(desc) >> 2;
        handler.maxStack = Math.max(result.getSize(), Type.getArgumentsAndReturnSizes(body.desc) >> 2);

        return true;
    }
}
