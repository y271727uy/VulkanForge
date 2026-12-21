package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Conservative equivalents of Adapter's MethodUpgrader and DynamicModifyVarAtReturnPatch (MIT). */
public final class MethodUpgrader {
    public record Upgrade(String target, int index, List<Type> arguments, List<Integer> forward, boolean instance) {}
    public record Wrapped(String target, int index) {}

    // Only one overload may occur in each version. Match arguments by exact type and producer.
    private static MethodInsnNode unique(MethodNode method, MethodQualifier call) {
        MethodInsnNode found = null;
        for (var n : method.instructions) if (n instanceof MethodInsnNode m &&
                m.name.equals(call.name()) && m.owner.equals(call.owner())) {
            if (found != null) return null;
            found = m;
        }
        return found;
    }

    public static Upgrade upgrade(ClassNode clean, ClassNode dirty, String selector, String target,
                                  String handler, int index, boolean all) {
        var a = MethodContext.resolve(clean, selector);
        var b = MethodContext.resolve(dirty, selector);
        var call = MethodQualifier.parse(target);
        if (a == null || b == null || call == null || !clean.name.equals(dirty.name) ||
                !a.desc.equals(b.desc) || ((a.access ^ b.access) & ACC_STATIC) != 0) return null;
        var old = unique(a, call);
        var next = unique(b, call);
        if (old == null || next == null || !old.desc.equals(call.descriptor()) || old.desc.equals(next.desc)
                || old.getOpcode() != next.getOpcode() || old.itf != next.itf ||
                !Set.of(INVOKESTATIC, INVOKEVIRTUAL, INVOKEINTERFACE).contains(old.getOpcode()) ||
                !Type.getReturnType(old.desc).equals(Type.getReturnType(next.desc))) return null;
        Type result = Type.getReturnType(handler);
        var before = List.of(Type.getArgumentTypes(old.desc));
        var after = List.of(Type.getArgumentTypes(next.desc));
        boolean single = !all && handler.equals(Type.getMethodDescriptor(result, result));
        if (!all && !single && !before.equals(List.of(Type.getArgumentTypes(handler)))) return null;
        if (!all && index == -1 && Collections.frequency(before, result) == 1) index = before.indexOf(result);
        if (!all && (index < 0 || index >= before.size() || !before.get(index).equals(result))) return null;
        var left = MethodCallAnalyzer.frames(clean.name, a);
        var right = MethodCallAnalyzer.frames(dirty.name, b);
        if (left == null || right == null) return null;
        var x = left[a.instructions.indexOf(old)];
        var y = right[b.instructions.indexOf(next)];
        int offset = old.getOpcode() == INVOKESTATIC ? 0 : 1;
        if (x == null || y == null || x.getStackSize() != before.size() + offset ||
                y.getStackSize() != after.size() + offset) return null;
        if (offset != 0) {
            var first = x.getStack(0).insns;
            var second = y.getStack(0).insns;
            if (first.size() != 1 || second.size() != 1 ||
                    !(first.iterator().next() instanceof VarInsnNode receiver) || receiver.getOpcode() != ALOAD ||
                    !InsnComparator.instructionsEqual(receiver, second.iterator().next()) ||
                    !x.getLocal(receiver.var).insns.isEmpty() || !y.getLocal(receiver.var).insns.isEmpty()) return null;
        }
        var forward = new ArrayList<Integer>();
        int mapped = -1;
        for (int i = 0; i < before.size(); i++) {
            if (single && i != index) continue;
            var sources = x.getStack(offset + i).insns;
            if (sources.size() != 1) return null;
            var src = sources.iterator().next();
            if (!(src instanceof VarInsnNode || src instanceof LdcInsnNode || src instanceof IntInsnNode ||
                    src instanceof InsnNode && src.getOpcode() >= ICONST_M1 && src.getOpcode() <= DCONST_1)) return null;
            if (src instanceof VarInsnNode v && v.var >= (Type.getArgumentsAndReturnSizes(a.desc) >> 2)
                    - ((a.access & ACC_STATIC) == 0 ? 0 : 1)) return null;
            for (int k = 0; k < before.size(); k++) {
                if (k == i || !before.get(k).equals(before.get(i))) continue;
                for (var other : x.getStack(offset + k).insns)
                    if (InsnComparator.instructionsEqual(src, other)) return null;
            }
            int found = -1;
            for (int j = 0; j < after.size(); j++) {
                var candidates = y.getStack(offset + j).insns;
                if (before.get(i).equals(after.get(j)) && candidates.size() == 1 &&
                        InsnComparator.instructionsEqual(src, candidates.iterator().next())) {
                    if (found >= 0) return null;
                    found = j;
                }
            }
            if (found < 0 || forward.contains(found)) return null;
            if (i == index) mapped = found;
            if (!single) forward.add(found);
        }
        return new Upgrade(MethodQualifier.of(next).toString(), mapped, after, List.copyOf(forward), offset != 0);
    }

    private static AbstractInsnNode previous(AbstractInsnNode n) {
        do n = n.getPrevious(); while (n != null && n.getOpcode() < 0);
        return n;
    }

    public static Wrapped wrapped(ClassNode clean, ClassNode dirty, String selector, Type type, int index, int ordinal) {
        var layout = CaptureLayout.compare(clean, dirty, selector, "");
        if (layout == null || !Type.getReturnType(layout.descriptor()).equals(type)) return null;
        var locals = layout.before().matching(type);
        if (ordinal >= locals.size()) return null;
        if (ordinal >= 0) index = locals.get(ordinal).slot();
        if (index < 0 && locals.size() == 1 && layout.after().matching(type).size() == 1)
            index = locals.get(0).slot();
        CaptureLayout.Local source = null;
        for (var local : locals) if (local.slot() == index) source = local;
        var mapped = source == null ? null : layout.map(source);
        if (mapped == null || mapped.slot() != index) return null;
        var current = layout.after().matching(type);
        if (ordinal >= 0 && (ordinal >= current.size() || current.get(ordinal).slot() != index)) return null;
        var a = MethodContext.resolve(clean, selector);
        var b = MethodContext.resolve(dirty, selector);
        int load = type.getOpcode(ILOAD), ret = type.getOpcode(IRETURN);
        for (var n : a.instructions) if (n.getOpcode() == ret &&
                (!(previous(n) instanceof VarInsnNode v) || v.getOpcode() != load || v.var != index)) return null;
        MethodInsnNode call = null;
        int reads = 0;
        for (var n : b.instructions) {
            if (n instanceof VarInsnNode v && v.getOpcode() == load && v.var == index) reads++;
            if (n.getOpcode() == ret && previous(n) instanceof MethodInsnNode m) call = m;
        }
        if (reads != 1 || call == null || call.getOpcode() != INVOKESTATIC ||
                unique(b, MethodQualifier.of(call)) != call || !Type.getReturnType(call.desc).equals(type) ||
                !(previous(call) instanceof VarInsnNode v) || v.getOpcode() != load || v.var != index) return null;
        var args = Type.getArgumentTypes(call.desc);
        if (args.length == 0 || !args[args.length - 1].equals(type)) return null;
        var frames = MethodCallAnalyzer.frames(dirty.name, b);
        if (frames == null) return null;
        var frame = frames[b.instructions.indexOf(call)];
        if (frame == null || frame.getStackSize() != args.length ||
                !frame.getStack(args.length - 1).insns.equals(Set.of(v))) return null;
        return new Wrapped(MethodQualifier.of(call).toString(), args.length - 1);
    }
}
