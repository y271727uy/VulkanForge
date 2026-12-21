package net.vulkanmod.integration.mixinrepair;

import net.vulkanmod.integration.mixinrepair.analysis.MethodQualifier;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Validate every replacement before changing either the annotation or handler. */
record RedirectSites(List<AbstractInsnNode> calls, List<AbstractInsnNode> allocations) {
    static RedirectSites find(MethodNode handler, String kind, String target, int opcode) {
        var calls = new ArrayList<AbstractInsnNode>();
        var allocations = new ArrayList<AbstractInsnNode>();
        var key = MethodQualifier.parse(target);
        Type result = Type.getReturnType(handler.desc);
        if ("NEW".equals(kind)) {
            // A type-only NEW could select other overloads. Require the factory descriptor.
            if (result.getSort() != Type.OBJECT || !target.equals(handler.desc)) return null;
            if (!constructors(handler, result.getInternalName(), calls, allocations)) return null;
        } else for (var n : handler.instructions) {
            String desc;
            if ("INVOKE".equals(kind) && key != null && n instanceof MethodInsnNode m &&
                    m.owner.equals(key.owner()) && m.name.equals(key.name()) && m.desc.equals(key.descriptor())) {
                if (!Set.of(INVOKESTATIC, INVOKEVIRTUAL, INVOKEINTERFACE).contains(m.getOpcode())) return null;
                desc = m.getOpcode() == INVOKESTATIC ? m.desc : "(L" + m.owner + ";" + m.desc.substring(1);
            } else if ("FIELD".equals(kind) && n instanceof FieldInsnNode f &&
                    target.equals("L" + f.owner + ";" + f.name + ":" + f.desc)) {
                String receiver = "L" + f.owner + ";";
                desc = switch (f.getOpcode()) {
                    case GETSTATIC -> "()" + f.desc;
                    case PUTSTATIC -> "(" + f.desc + ")V";
                    case GETFIELD -> "(" + receiver + ")" + f.desc;
                    case PUTFIELD -> "(" + receiver + f.desc + ")V";
                    default -> throw new IllegalStateException();
                };
            } else continue;
            if (opcode > 0 && opcode != n.getOpcode() || !handler.desc.equals(desc)) continue;
            if (!calls.isEmpty() && calls.get(0).getOpcode() != n.getOpcode()) return null;
            calls.add(n);
        }
        return calls.isEmpty() ? null : new RedirectSites(calls, allocations);
    }

    private static boolean constructors(MethodNode handler, String owner, List<AbstractInsnNode> calls,
                                        List<AbstractInsnNode> allocations) {
        Frame<SourceValue>[] frames;
        try {
            frames = new Analyzer<>(new SourceInterpreter()).analyze("java/lang/Object", handler);
        } catch (AnalyzerException | RuntimeException e) {
            return false;
        }
        String init = Type.getMethodDescriptor(Type.VOID_TYPE, Type.getArgumentTypes(handler.desc));
        for (var n : handler.instructions) {
            if (!(n instanceof MethodInsnNode m) || m.getOpcode() != INVOKESPECIAL ||
                    !m.name.equals("<init>") || !m.owner.equals(owner) || !m.desc.equals(init)) continue;
            var frame = frames[handler.instructions.indexOf(n)];
            if (frame == null) return false;
            int receiver = frame.getStackSize() - Type.getArgumentTypes(init).length - 1;
            if (receiver < 1) return false;
            var sources = frame.getStack(receiver).insns;
            if (sources.size() != 1) return false;
            var dup = sources.iterator().next();
            if (dup.getOpcode() != DUP || !(dup.getPrevious() instanceof TypeInsnNode create) ||
                    create.getOpcode() != NEW || !owner.equals(create.desc) ||
                    !frame.getStack(receiver - 1).insns.equals(Set.of(dup))) return false;
            // Uninitialised references must stay on the stack until <init>. Avoid
            // crossing any branch/handler boundary or spilling them to locals.
            for (var p = dup.getNext(); p != n; p = p.getNext()) {
                if (p == null || p instanceof LabelNode || p instanceof FrameNode || p instanceof JumpInsnNode ||
                        p instanceof TableSwitchInsnNode || p instanceof LookupSwitchInsnNode ||
                        p.getOpcode() == ASTORE || p.getOpcode() >= DUP_X1 && p.getOpcode() <= SWAP) return false;
            }
            allocations.add(create);
            allocations.add(dup);
            calls.add(m);
        }
        return true;
    }
}
