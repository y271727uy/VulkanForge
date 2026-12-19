package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.adjuster.tools.*;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.*;

import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Adapted from Adapter ModifyRedirectToWrapper (MIT). Preserve evaluated operands, including side effects. */
final class RedirectWrapper {
    private static final Type OP = Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation");
    private static final Type OBJECT = Type.getType(Object.class);
    private static final Method CALL = new Method("call", "([Ljava/lang/Object;)Ljava/lang/Object;");

    static AdjustableAnnotationNode convert(AdjustableRedirectNode node, MethodNode handler) {
        if ((handler.access & ACC_PRIVATE) == 0 || handler.visibleParameterAnnotations != null ||
                handler.invisibleParameterAnnotations != null || handler.visibleLocalVariableAnnotations != null ||
                handler.invisibleLocalVariableAnnotations != null ||
                node.get("slice").isPresent() || node.get("target").isPresent() || node.getMethod().isEmpty() ||
                node.get("constraints").isPresent() || node.get("order").isPresent()) return node;
        var raw = new AnnotationNode(node.desc);
        node.accept(raw);
        var mapped = new AdjustableRedirectNode(raw);
        mapped.setRemapper(node.getRemapper());
        if (node.<Boolean>get("remap").orElse(true)) mapped.applyRefmap();
        var at = node.getAt();
        if (at == null || !Set.of("INVOKE", "FIELD", "NEW").contains(at.getValue()) || at.get("shift").isPresent() ||
                !at.getArgs().isEmpty() || !at.getSlice().isEmpty() || at.get("desc").isPresent()) return node;
        String target = at.<Boolean>get("remap").orElse(true) ? mapped.getAt().getTarget() : at.getTarget();
        int opcode = at.<Integer>get("opcode").orElse(-1);
        if (RedirectSites.find(handler, at.getValue(), target, opcode) == null) return node;
        int operation = (Type.getArgumentsAndReturnSizes(handler.desc) >> 2) -
                ((handler.access & ACC_STATIC) == 0 ? 0 : 1);
        if (operation >= 255 || handler.maxLocals > 65000) return node;

        var wrapper = new AdjustableWrapOperationNode(new AnnotationNode(
                "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;"));
        wrapper.setRemapper(node.getRemapper());
        for (String key : List.of("method", "remap", "require", "expect", "allow"))
            node.get(key).ifPresent(value -> wrapper.set(key, value));
        wrapper.setAt(List.of(at));

        var slice = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;");
        slice.visit("id", "vulkanmod_redirect");
        var head = slice.visitAnnotation("from", "Lorg/spongepowered/asm/mixin/injection/At;");
        head.visit("value", "VULKANMOD:VM_REDIRECT");
        head.visit("args", new ArrayList<>(List.of("vmCall=" + target, "vmKind=" + at.getValue(), "vmOpcode=" + opcode)));
        wrapper.set("slice", new ArrayList<>(List.of(slice)));
        return wrapper;
    }

    // Mixin's MethodMapper needs the original descriptor during conform.
    static void rewrite(MethodNode handler, String kind, String target, int opcode) {
        var sites = RedirectSites.find(handler, kind, target, opcode);
        if (sites == null) throw new IllegalStateException("Redirect changed during merge " + target);
        var args = new ArrayList<>(List.of(Type.getArgumentTypes(handler.desc)));
        Type result = Type.getReturnType(handler.desc);
        int operation = (Type.getArgumentsAndReturnSizes(handler.desc) >> 2) -
                ((handler.access & ACC_STATIC) == 0 ? 0 : 1);

        int scratch = handler.maxLocals + 1;
        int[] slots = new int[args.size()];
        for (int i = 0; i < args.size(); i++) {
            slots[i] = scratch;
            scratch += args.get(i).getSize();
        }
        for (var n : handler.instructions) {
            if (n instanceof FrameNode frame && (frame.type == F_NEW || frame.type == F_FULL)) {
                // Frame entries count wide values once. Pad truncated locals to the JVM slot boundary.
                int entry = 0, slot = 0;
                while (slot < operation) {
                    if (entry == frame.local.size()) frame.local.add(TOP);
                    Object value = frame.local.get(entry++);
                    slot += LONG.equals(value) || DOUBLE.equals(value) ? 2 : 1;
                }
                frame.local.add(entry, OP.getInternalName());
            }
            if (n instanceof VarInsnNode v && v.var >= operation) v.var++;
            if (n instanceof IincInsnNode inc && inc.var >= operation) inc.var++;
        }
        if (handler.localVariables != null)
            for (var v : handler.localVariables) if (v.index >= operation) v.index++;
        if ("NEW".equals(kind)) {
            // Factory redirects must not return null even on a branch bypassing the original.
            for (var n : handler.instructions.toArray()) if (n.getOpcode() == ARETURN) {
                var check = new InsnList();
                check.add(new InsnNode(DUP));
                check.add(new MethodInsnNode(INVOKESTATIC, "java/util/Objects", "requireNonNull",
                        "(Ljava/lang/Object;)Ljava/lang/Object;", false));
                check.add(new InsnNode(POP));
                handler.instructions.insertBefore(n, check);
            }
        }
        for (var n : sites.allocations()) handler.instructions.remove(n);
        for (var call : sites.calls()) {
            handler.instructions.insertBefore(call, invoke(args, result, operation, slots));
            handler.instructions.remove(call);
        }
        args.add(OP);
        handler.desc = Type.getMethodDescriptor(result, args.toArray(Type[]::new));
        handler.signature = null;
        handler.parameters = null;
        handler.maxLocals = scratch;
        handler.maxStack += 8;
    }

    private static InsnList invoke(List<Type> args, Type result, int operation, int[] slots) {
        var code = new MethodNode();
        var gen = new GeneratorAdapter(code, ACC_STATIC, "spill", "()V");
        for (int i = args.size() - 1; i >= 0; i--)
            code.visitVarInsn(args.get(i).getOpcode(ISTORE), slots[i]);
        code.visitVarInsn(ALOAD, operation);
        gen.push(args.size());
        gen.newArray(OBJECT);
        for (int i = 0; i < args.size(); i++) {
            gen.dup();
            gen.push(i);
            code.visitVarInsn(args.get(i).getOpcode(ILOAD), slots[i]);
            gen.valueOf(args.get(i));
            gen.arrayStore(OBJECT);
        }
        gen.invokeInterface(OP, CALL);
        if (result == Type.VOID_TYPE) gen.pop();
        else gen.unbox(result);
        return code.instructions;
    }
}
