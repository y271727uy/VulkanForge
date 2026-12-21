package net.vulkanmod.integration.mixinrepair.analysis;

import com.y271727uy.computatio.api.multisetindex.FeatureMultiset;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;

import java.util.List;

/** Adapter-style ordered context. Counts accelerate lookup but never decide equivalence. */
record InstructionMatcher(List<AbstractInsnNode> before, List<AbstractInsnNode> after) {
    FeatureMultiset features() {
        var counts = new FeatureMultiset();
        for (var insn : before) counts.add(1 + insn.getOpcode(), 1);
        for (var insn : after) counts.add(257 + insn.getOpcode(), 1);
        return counts;
    }

    boolean matches(InstructionMatcher other) {
        return !(before.isEmpty() && after.isEmpty()) &&
                equal(before, other.before) && equal(after, other.after);
    }

    private static boolean equal(List<AbstractInsnNode> a, List<AbstractInsnNode> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            var insn = a.get(i);
            // A matching jump opcode does not establish equal destinations.
            if (insn instanceof JumpInsnNode || insn instanceof TableSwitchInsnNode ||
                    insn instanceof LookupSwitchInsnNode || !InsnComparator.instructionsEqual(insn, b.get(i))) return false;
        }
        return true;
    }
}
