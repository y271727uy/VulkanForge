package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import static org.objectweb.asm.Opcodes.*;

/** Conservative variant of Adapter's DynamicLVTPatch. Never use debug names as variable identity. */
public record LocalVariablePatch(int before, int after) {
    private record Local(int slot, int ordinal, AbstractInsnNode producer, AbstractInsnNode consumer) {}

    public static LocalVariablePatch compare(ClassNode clean, ClassNode dirty, String selector, String descriptor,
                                             boolean ordinal, int value) {
        if (clean == null || dirty == null || !clean.name.equals(dirty.name)) return null;
        var a = MethodContext.resolve(clean, selector);
        var b = MethodContext.resolve(dirty, selector);
        if (a == null || b == null || !a.desc.equals(b.desc) || ((a.access ^ b.access) & ACC_STATIC) != 0)
            return null;
        Type type = Type.getType(descriptor);
        if (type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY || hasControlFlow(a) || hasControlFlow(b))
            return LocalFlow.compare(clean.name, a, b, type, ordinal, value);
        var before = locals(a, type);
        var after = locals(b, type);
        Local source = null;
        for (var local : before.values()) {
            if ((ordinal ? local.ordinal : local.slot) != value) continue;
            if (source != null) return null;
            source = local;
        }
        if (source == null || !unique(a, source.producer) || !unique(b, source.producer)) return null;
        for (var local : after.values()) {
            if (!InsnComparator.instructionsEqual(source.producer, local.producer) ||
                    !InsnComparator.instructionsEqual(source.consumer, local.consumer)) continue;
            int next = ordinal ? local.ordinal : local.slot;
            return next == value ? null : new LocalVariablePatch(value, next);
        }
        return null;
    }

    private static boolean hasControlFlow(MethodNode method) {
        if (!method.tryCatchBlocks.isEmpty()) return true;
        var slots = new HashSet<Integer>();
        if (method.localVariables != null)
            for (var local : method.localVariables) if (!slots.add(local.index)) return true;
        for (var n : method.instructions)
            if (n instanceof JumpInsnNode || n instanceof TableSwitchInsnNode || n instanceof LookupSwitchInsnNode)
                return true;
        return false;
    }

    private static boolean unique(MethodNode method, AbstractInsnNode producer) {
        int count = 0;
        for (var insn : method.instructions)
            if (InsnComparator.instructionsEqual(producer, insn)) count++;
        return count == 1;
    }

    private static AbstractInsnNode previous(AbstractInsnNode node) {
        do node = node.getPrevious(); while (node != null && node.getOpcode() < 0);
        return node;
    }

    // Only zero-input sources or reads from the unchanged receiver are identifiable
    // by the member reference alone. A matching call with different arguments is unsafe.
    private static boolean source(AbstractInsnNode insn, String descriptor, boolean instance) {
        if (insn instanceof MethodInsnNode call) {
            if (!call.desc.equals("()" + descriptor)) return false;
            if (call.getOpcode() == INVOKESTATIC) return true;
            if (call.getOpcode() != INVOKEVIRTUAL && call.getOpcode() != INVOKEINTERFACE) return false;
        } else if (insn instanceof FieldInsnNode field) {
            if (!field.desc.equals(descriptor)) return false;
            if (field.getOpcode() == GETSTATIC) return true;
            if (field.getOpcode() != GETFIELD) return false;
        } else return false;
        return instance && previous(insn) instanceof VarInsnNode receiver &&
                receiver.getOpcode() == ALOAD && receiver.var == 0;
    }

    // Restrict the proof to straight-line code with complete, non-reused slots. This also
    // avoids guessing Mixin's zombie-local lifetimes at frame boundaries.
    private static Map<Integer, Local> locals(MethodNode method, Type type) {
        if (method.localVariables == null || method.localVariables.isEmpty() ||
                !method.tryCatchBlocks.isEmpty()) return Map.of();
        int args = (method.access & ACC_STATIC) == 0 ? 1 : 0;
        for (var arg : Type.getArgumentTypes(method.desc)) args += arg.getSize();
        var table = new HashMap<Integer, LocalVariableNode>();
        for (var local : method.localVariables)
            if (table.put(local.index, local) != null) return Map.of();
        var stores = new HashMap<Integer, VarInsnNode>();
        var loads = new HashMap<Integer, VarInsnNode>();
        for (var insn : method.instructions) {
            if (insn instanceof JumpInsnNode || insn instanceof LookupSwitchInsnNode ||
                    insn instanceof TableSwitchInsnNode || insn instanceof IincInsnNode) return Map.of();
            if (!(insn instanceof VarInsnNode var)) continue;
            if (!table.containsKey(var.var)) return Map.of();
            if (var.var < args) {
                if (var.getOpcode() >= ISTORE) return Map.of();
                continue;
            }
            if (var.getOpcode() >= ISTORE && var.getOpcode() <= ASTORE) {
                if (stores.put(var.var, var) != null) return Map.of();
            } else if (loads.put(var.var, var) != null) return Map.of();
        }
        var result = new HashMap<Integer, Local>();
        int ordinal = 0;
        for (int slot = 0; slot < method.maxLocals;) {
            var local = table.get(slot);
            if (local == null) return Map.of();
            int index = slot;
            slot += Type.getType(local.desc).getSize();
            if (!local.desc.equals(type.getDescriptor())) continue;
            int rank = ordinal++;
            if (index < args) continue;
            var store = stores.get(index);
            var load = loads.get(index);
            if (store == null || load == null || store.getOpcode() != type.getOpcode(ISTORE) ||
                    load.getOpcode() != type.getOpcode(ILOAD)) return Map.of();
            int write = method.instructions.indexOf(store);
            int read = method.instructions.indexOf(load);
            if (write >= read || method.instructions.indexOf(local.start) > read ||
                    method.instructions.indexOf(local.end) <= read) return Map.of();
            // Each earlier same-type slot must exist at both the STORE and LOAD discriminator.
            for (var prior : table.values()) {
                if (prior.index >= index || !prior.desc.equals(local.desc)) continue;
                if (method.instructions.indexOf(prior.start) > write ||
                        method.instructions.indexOf(prior.end) <= read) return Map.of();
            }
            var prev = previous(store);
            var next = load.getNext();
            while (next != null && next.getOpcode() < 0) next = next.getNext();
            if (source(prev, local.desc, (method.access & ACC_STATIC) == 0) &&
                    (next instanceof MethodInsnNode consumer && consumer.desc.startsWith("(" + local.desc + ")") ||
                    next != null && next.getOpcode() == type.getOpcode(IRETURN)))
                result.put(index, new Local(index, rank, prev, next));
        }
        return result;
    }
}
