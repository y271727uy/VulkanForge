package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Adapter DynamicSyntheticInstanceofPatch (MIT). Compare both arms, not just one adjacent label. */
public record InstanceofPatch(MethodNode method, TypeInsnNode check, int input, MethodInsnNode getter) {
    private static AbstractInsnNode step(AbstractInsnNode n, boolean forward) {
        do n = forward ? n.getNext() : n.getPrevious(); while (n != null && n.getOpcode() < 0);
        return n;
    }

    private static boolean sameArm(AbstractInsnNode a, AbstractInsnNode b) {
        for (int i = 0; i < 4; i++) {
            a = step(a, true);
            b = step(b, true);
            if (a == null || b == null || a instanceof JumpInsnNode || a instanceof TableSwitchInsnNode ||
                    a instanceof LookupSwitchInsnNode || !InsnComparator.instructionsEqual(a, b)) return false;
            if (a.getOpcode() >= IRETURN && a.getOpcode() <= RETURN || a.getOpcode() == ATHROW) return true;
        }
        return true;
    }

    public static InstanceofPatch find(ClassNode clean, ClassNode dirty, String selector, String target) {
        var a = MethodContext.resolve(clean, selector);
        var b = MethodContext.resolve(dirty, selector);
        if (a == null || b == null || !a.desc.equals(b.desc) || ((a.access ^ b.access) & ACC_STATIC) != 0 ||
                !a.tryCatchBlocks.isEmpty() || !b.tryCatchBlocks.isEmpty()) return null;
        MethodInsnNode original = null;
        for (var n : a.instructions) {
            if (n.getOpcode() == INSTANCEOF) return null;
            if (n instanceof MethodInsnNode m && MethodQualifier.of(m).toString().equals(target)) {
                if (original != null) return null;
                original = m;
            }
        }
        if (original == null || !original.desc.endsWith(")Z") ||
                !(step(original, true) instanceof JumpInsnNode oldJump) ||
                oldJump.getOpcode() != IFNE && oldJump.getOpcode() != IFEQ) return null;
        TypeInsnNode check = null;
        for (var n : b.instructions) {
            if (n instanceof MethodInsnNode m && MethodQualifier.of(m).toString().equals(target)) return null;
            if (n.getOpcode() == INSTANCEOF) {
                if (check != null) return null;
                check = (TypeInsnNode)n;
            }
        }
        if (check == null || !(step(check, true) instanceof JumpInsnNode jump) ||
                oldJump.getOpcode() != jump.getOpcode() || !sameArm(oldJump, jump) ||
                !sameArm(oldJump.label, jump.label)) return null;
        var source = step(original, false);
        if (original.getOpcode() == INVOKESTATIC) {
            if (Type.getArgumentTypes(original.desc).length != 1) return null;
        } else if (original.getOpcode() == INVOKEVIRTUAL || original.getOpcode() == INVOKEINTERFACE) {
            if (Type.getArgumentTypes(original.desc).length == 1 && source instanceof FieldInsnNode f &&
                    f.getOpcode() == GETSTATIC) source = step(f, false);
            else if (Type.getArgumentTypes(original.desc).length != 0) return null;
        } else return null;
        var actual = step(check, false);
        MethodInsnNode getter = null;
        if (actual instanceof MethodInsnNode m && m.desc.startsWith("()") &&
                (m.getOpcode() == INVOKEVIRTUAL || m.getOpcode() == INVOKEINTERFACE)) {
            getter = m;
            actual = step(m, false);
        }
        if (!(source instanceof VarInsnNode v) || v.getOpcode() != ALOAD ||
                !(actual instanceof VarInsnNode w) || !InsnComparator.instructionsEqual(v, w)) return null;
        int args = (Type.getArgumentsAndReturnSizes(a.desc) >> 2) - ((a.access & ACC_STATIC) == 0 ? 0 : 1);
        if (v.var >= args || !unchanged(a, v) || !unchanged(b, w)) return null;
        return new InstanceofPatch(b, check, v.var, getter);
    }

    private static boolean unchanged(MethodNode method, VarInsnNode load) {
        for (var n : method.instructions) {
            if (n instanceof VarInsnNode v && v.var == load.var && v.getOpcode() == ASTORE) return false;
        }
        return true;
    }

    boolean agrees(InstanceofPatch other) {
        return other != null && input == other.input && check.desc.equals(other.check.desc) &&
                (getter == null ? other.getter == null : other.getter != null && InsnComparator.instructionsEqual(getter, other.getter));
    }

    public boolean equivalent(MethodNode handler) {
        var code = new ArrayList<AbstractInsnNode>();
        for (var n : handler.instructions) if (n.getOpcode() >= 0) code.add(n);
        int i = 0;
        return handler.tryCatchBlocks.isEmpty() && code.size() == (getter == null ? 3 : 4) &&
                code.get(i++) instanceof VarInsnNode v && v.getOpcode() == ALOAD &&
                v.var == ((handler.access & ACC_STATIC) == 0 ? 1 : 0) &&
                (getter == null || InsnComparator.instructionsEqual(getter, code.get(i++))) &&
                InsnComparator.instructionsEqual(check, code.get(i++)) && code.get(i).getOpcode() == IRETURN;
    }
}
