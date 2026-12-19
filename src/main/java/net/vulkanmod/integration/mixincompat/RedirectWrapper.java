package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.adjuster.tools.*;
import org.objectweb.asm.Type;
import org.spongepowered.asm.util.Annotations;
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
        String selectors = String.join(",", mapped.getMethod());

        var slice = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;");
        slice.visit("id", "vulkanmod_redirect");
        var head = slice.visitAnnotation("from", "Lorg/spongepowered/asm/mixin/injection/At;");
        head.visit("value", "VULKANMOD:VM_REDIRECT");
        head.visit("args", new ArrayList<>(List.of("vmMethod=" + selectors, "vmCall=" + target, "vmKind=" + at.getValue(), "vmOpcode=" + opcode)));
        wrapper.set("slice", new ArrayList<>(List.of(slice)));
        return wrapper;
    }

    // Mixin's MethodMapper needs the original descriptor during conform.
    static void rewrite(ClassNode owner, MethodNode handler, AnnotationNode parent, RedirectMappings rules,
                        String selectors, String kind, String target, int opcode) {
        var sites = RedirectSites.find(handler, kind, target, opcode);
        if (sites == null) throw new IllegalStateException("Redirect changed during merge " + target);
        var args = new ArrayList<>(List.of(Type.getArgumentTypes(handler.desc)));
        Type result = Type.getReturnType(handler.desc);
        int operation = (Type.getArgumentsAndReturnSizes(handler.desc) >> 2) -
                ((handler.access & ACC_STATIC) == 0 ? 0 : 1);

        var plan = "INVOKE".equals(kind) ? rules.match(owner, selectors, target, sites) : null;
        List<AnnotationNode> points = Annotations.getValue(parent, "at", true);
        if (plan != null && (points.size() != 1 ||
                Annotations.getValue(points.get(0), "ordinal", -1) > 0 ||
                (owner.access & ACC_INTERFACE) != 0 ||
                owner.methods.stream().anyMatch(m -> m.name.equals(handler.name + "$vulkanmod$redirect"))))
            plan = null;
        var extra = plan == null ? List.<Type>of() : plan.next().args();
        int shift = 1 + extra.stream().mapToInt(Type::getSize).sum();
        if (operation + shift > 255 || shift > 254) {
            plan = null;
            extra = List.of();
            shift = 1;
        }
        int scratch = handler.maxLocals + shift;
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
                frame.local.add(entry++, OP.getInternalName());
                for (var type : extra) frame.local.add(entry++, frameType(type));
            }
            if (n instanceof VarInsnNode v && v.var >= operation) v.var += shift;
            if (n instanceof IincInsnNode inc && inc.var >= operation) inc.var += shift;
        }
        if (handler.localVariables != null)
            for (var v : handler.localVariables) if (v.index >= operation) v.index += shift;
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
            handler.instructions.insertBefore(call, invoke(args, result, operation, slots, plan));
            handler.instructions.remove(call);
        }
        args.add(OP);
        args.addAll(extra);
        handler.desc = Type.getMethodDescriptor(result, args.toArray(Type[]::new));
        handler.signature = null;
        handler.parameters = null;
        handler.maxLocals = scratch;
        handler.maxStack += 10;
        if (plan != null) {
            RedirectBridge.install(owner, handler, plan);
            if (plan.bridge() != null) {
                Annotations.setValue(parent, "method", new ArrayList<>(List.of(plan.bridge())));
                Annotations.setValue(parent, "remap", false);
            }
            var at = points.get(0);
            Annotations.setValue(at, "target", plan.next().call().toString());
            Annotations.setValue(at, "remap", false);
            if (opcode > 0) Annotations.setValue(at, "opcode", plan.next().opcode());
        }
    }

    private static Object frameType(Type type) {
        return switch (type.getSort()) {
            case Type.OBJECT, Type.ARRAY -> type.getInternalName();
            case Type.FLOAT -> FLOAT;
            case Type.LONG -> LONG;
            case Type.DOUBLE -> DOUBLE;
            default -> INTEGER;
        };
    }

    private static InsnList invoke(List<Type> args, Type result, int operation, int[] slots, RedirectMappings.Plan plan) {
        var code = new MethodNode();
        var gen = new GeneratorAdapter(code, ACC_STATIC, "spill", "()V");
        for (int i = args.size() - 1; i >= 0; i--)
            code.visitVarInsn(args.get(i).getOpcode(ISTORE), slots[i]);
        code.visitVarInsn(ALOAD, operation);
        var actual = plan == null ? args : plan.next().args();
        gen.push(actual.size());
        gen.newArray(OBJECT);
        int saved = operation + 1;
        for (int i = 0; i < actual.size(); i++) {
            gen.dup();
            gen.push(i);
            int source = plan == null ? i : plan.outbound().get(i).index();
            if (source < 0) code.visitVarInsn(actual.get(i).getOpcode(ILOAD), saved);
            else {
                code.visitVarInsn(args.get(source).getOpcode(ILOAD), slots[source]);
                if (plan != null) plan.outbound().get(i).conversion().emit(gen);
            }
            saved += actual.get(i).getSize();
            gen.valueOf(actual.get(i));
            gen.arrayStore(OBJECT);
        }
        gen.invokeInterface(OP, CALL);
        if (result == Type.VOID_TYPE) gen.pop();
        else {
            gen.unbox(plan == null ? result : plan.next().result());
            if (plan != null) plan.toOld().emit(gen);
        }
        return code.instructions;
    }
}
