package net.vulkanmod.integration.mixincompat.analysis;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Adapted from Sinytra Adapter MethodCallAnalyzer (MIT). Ignore debug-only node positions. */
final class MethodCallAnalyzer {
    private static final int RANGE = 5;
    record Site(String target, int opcode, int ordinal, int position, InstructionMatcher context) {}

    // Most render methods are unchanged at PREINJECT. Avoid both indexes and frame analysis
    // when neither call nor return ordinals could have changed.
    static boolean sameAnchors(MethodNode first, MethodNode second) {
        var left = nextAnchor(first.instructions.getFirst());
        var right = nextAnchor(second.instructions.getFirst());
        while (left != null && right != null) {
            if (!InsnComparator.instructionsEqual(left, right)) return false;
            left = nextAnchor(left.getNext());
            right = nextAnchor(right.getNext());
        }
        return left == null && right == null;
    }

    private static AbstractInsnNode nextAnchor(AbstractInsnNode node) {
        while (node != null && !(node instanceof MethodInsnNode) &&
                (node.getOpcode() < Opcodes.IRETURN || node.getOpcode() > Opcodes.RETURN)) node = node.getNext();
        return node;
    }

    static List<Site> analyze(MethodNode method) {
        var counts = new HashMap<String, Integer>();
        var sites = new ArrayList<Site>();
        for (var insn : method.instructions) {
            String target;
            if (insn instanceof MethodInsnNode call) {
                target = MethodQualifier.of(call).toString();
            } else if (insn.getOpcode() >= Opcodes.IRETURN && insn.getOpcode() <= Opcodes.RETURN) {
                target = "";
            } else continue;
            int ordinal = counts.merge(target, 1, Integer::sum) - 1;
            var context = new InstructionMatcher(window(insn, false), target.isEmpty() ? List.of() : window(insn, true));
            sites.add(new Site(target, insn.getOpcode(), ordinal, method.instructions.indexOf(insn), context));
        }
        return List.copyOf(sites);
    }

    // Use the completed frames, not the first interpreter visit, so values merged across paths
    // are not mistaken for a unique producer. SourceInterpreter never resolves game classes.
    static Frame<SourceValue>[] frames(String owner, MethodNode method) {
        try {
            return new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
        } catch (AnalyzerException e) {
            return null;
        }
    }

    static boolean sameInputs(Site site, Frame<SourceValue> before, Frame<SourceValue> after) {
        if (before == null || after == null || before.getStackSize() != after.getStackSize()) return false;
        int count;
        if (site.target().isEmpty()) {
            count = site.opcode() == Opcodes.RETURN ? 0 : 1;
        } else {
            var call = MethodQualifier.parse(site.target());
            if (call == null) return false;
            count = Type.getArgumentTypes(call.descriptor()).length + (site.opcode() == Opcodes.INVOKESTATIC ? 0 : 1);
        }
        if (count > before.getStackSize()) return false;
        for (int i = before.getStackSize() - count; i < before.getStackSize(); i++) {
            var a = before.getStack(i).insns;
            var b = after.getStack(i).insns;
            if (a.size() != 1 || b.size() != 1 ||
                    !InsnComparator.instructionsEqual(a.iterator().next(), b.iterator().next())) return false;
        }
        return true;
    }

    private static List<AbstractInsnNode> window(AbstractInsnNode anchor, boolean forward) {
        var result = new ArrayList<AbstractInsnNode>(RANGE);
        for (var node = forward ? anchor.getNext() : anchor.getPrevious(); node != null && result.size() < RANGE;
             node = forward ? node.getNext() : node.getPrevious()) {
            if (node.getOpcode() < 0) continue;
            result.add(node);
            if (node instanceof MethodInsnNode || node.getOpcode() == Opcodes.ATHROW ||
                    (node.getOpcode() >= Opcodes.IRETURN && node.getOpcode() <= Opcodes.RETURN)) break;
        }
        return List.copyOf(result);
    }
}
