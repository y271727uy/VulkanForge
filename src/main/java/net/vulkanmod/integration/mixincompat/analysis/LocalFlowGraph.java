package net.vulkanmod.integration.mixincompat.analysis;

import org.objectweb.asm.tree.*;

import java.util.*;

import static org.objectweb.asm.Opcodes.*;

/** Compare branch destinations by executable block, never by LabelNode identity. */
final class LocalFlowGraph {
    private record Edge(int from, int opcode, Integer key, int to) {}
    private record Handler(int start, int end, int handler, String type, List<ThrowSite> sites) {}
    private record ThrowSite(int block, AbstractInsnNode instruction) {}

    // Pure local loads, conversions and arithmetic can change when a slot is added.
    // Keep the protected operations that can transfer control to a handler.
    private ThrowSite throwing(AbstractInsnNode n) {
        int op = n.getOpcode();
        if (n instanceof MethodInsnNode || n instanceof FieldInsnNode || n instanceof TypeInsnNode ||
                n instanceof InvokeDynamicInsnNode || n instanceof LdcInsnNode ldc && !(ldc.cst instanceof Number) ||
                op >= IALOAD && op <= SALOAD || op >= IASTORE && op <= SASTORE ||
                op == IDIV || op == LDIV || op == IREM || op == LREM || op == NEWARRAY ||
                op == MULTIANEWARRAY || op == ARRAYLENGTH || op == ATHROW ||
                op == MONITORENTER || op == MONITOREXIT) return new ThrowSite(block(n), n);
        return null;
    }

    private final Map<AbstractInsnNode, Integer> blocks = new IdentityHashMap<>();
    private final List<Edge> edges = new ArrayList<>();
    private final List<Handler> handlers = new ArrayList<>();
    private final List<AbstractInsnNode> branches = new ArrayList<>();

    static AbstractInsnNode executable(AbstractInsnNode n) {
        while (n != null && n.getOpcode() < 0) n = n.getNext();
        return n;
    }

    int block(AbstractInsnNode n) {
        return blocks.get(executable(n));
    }

    boolean matches(LocalFlowGraph other) {
        if (!edges.equals(other.edges) || handlers.size() != other.handlers.size()) return false;
        for (int i = 0; i < handlers.size(); i++) {
            var a = handlers.get(i);
            var b = other.handlers.get(i);
            if (a.start != b.start || a.end != b.end || a.handler != b.handler ||
                    !Objects.equals(a.type, b.type) || a.sites.size() != b.sites.size()) return false;
            for (int j = 0; j < a.sites.size(); j++) {
                var x = a.sites.get(j);
                var y = b.sites.get(j);
                if (x.block != y.block || !InsnComparator.instructionsEqual(x.instruction, y.instruction))
                    return false;
            }
        }
        return true;
    }

    private static List<LabelNode> destinations(AbstractInsnNode n) {
        if (n instanceof JumpInsnNode jump) return List.of(jump.label);
        if (n instanceof TableSwitchInsnNode table) return table.labels;
        if (n instanceof LookupSwitchInsnNode lookup) return lookup.labels;
        return List.of();
    }

    private static LabelNode fallback(AbstractInsnNode n) {
        if (n instanceof TableSwitchInsnNode table) return table.dflt;
        if (n instanceof LookupSwitchInsnNode lookup) return lookup.dflt;
        return null;
    }

    LocalFlowGraph(MethodNode method) {
        var starts = new HashSet<AbstractInsnNode>();
        for (var trap : method.tryCatchBlocks) {
            starts.add(executable(trap.start));
            starts.add(executable(trap.end));
            starts.add(executable(trap.handler));
        }
        for (var n : method.instructions) {
            var labels = destinations(n);
            var dflt = fallback(n);
            if (labels.isEmpty() && dflt == null) continue;
            branches.add(n);
            starts.add(executable(n.getNext()));
            for (var label : labels) starts.add(executable(label));
            if (dflt != null) starts.add(executable(dflt));
        }
        int id = 0;
        for (var n : method.instructions) {
            if (n.getOpcode() < 0) continue;
            if (starts.contains(n)) id++;
            blocks.put(n, id);
        }
        blocks.put(null, id + 1); // exclusive end at code_length
        for (var n : method.instructions) {
            int op = n.getOpcode();
            if (op == ATHROW || op >= IRETURN && op <= RETURN)
                edges.add(new Edge(block(n), op, null, -1));
            var labels = destinations(n);
            var dflt = fallback(n);
            if (dflt != null) edges.add(new Edge(block(n), op, null, block(dflt)));
            for (int i = 0; i < labels.size(); i++) {
                int key = n instanceof TableSwitchInsnNode t ? t.min + i :
                        n instanceof LookupSwitchInsnNode l ? l.keys.get(i) : 0;
                edges.add(new Edge(block(n), op, key, block(labels.get(i))));
            }
        }
        // JVM handler order matters, including catch-all entries generated for finally.
        for (var trap : method.tryCatchBlocks) {
            var ops = new ArrayList<ThrowSite>();
            for (var n = trap.start.getNext(); n != null && n != trap.end; n = n.getNext()) {
                var site = throwing(n);
                if (site != null) ops.add(site);
            }
            handlers.add(new Handler(block(trap.start), block(trap.end), block(trap.handler), trap.type, ops));
        }
    }

    // A switch arm can begin with an empty stack. Extend the initializer back to
    // the dispatch instead of treating the last arm as the entire expression.
    int requiredStart(MethodNode method, int start, int end) {
        int required = start;
        for (var n : branches) {
            int from = method.instructions.indexOf(n);
            if (from >= start && from < end) continue;
            for (var target : destinations(n)) {
                int to = method.instructions.indexOf(executable(target));
                if (to > start && to <= end) required = Math.min(required, from < start ? from : -1);
            }
            if (fallback(n) != null) {
                int to = method.instructions.indexOf(executable(fallback(n)));
                if (to > start && to <= end) required = Math.min(required, from < start ? from : -1);
            }
        }
        return required;
    }

    static boolean sameTargets(List<AbstractInsnNode> a, List<AbstractInsnNode> b, int i) {
        var left = destinations(a.get(i));
        var right = destinations(b.get(i));
        if (left.size() != right.size()) return false;
        for (int j = 0; j < left.size(); j++)
            if (a.indexOf(executable(left.get(j))) != b.indexOf(executable(right.get(j)))) return false;
        var dflt = fallback(a.get(i));
        return dflt == null || a.indexOf(executable(dflt)) == b.indexOf(executable(fallback(b.get(i))));
    }

    static boolean forward(MethodNode method, AbstractInsnNode n, int end) {
        int from = method.instructions.indexOf(n);
        for (var label : destinations(n)) {
            int to = method.instructions.indexOf(executable(label));
            if (to <= from || to > end) return false;
        }
        if (fallback(n) == null) return true;
        int to = method.instructions.indexOf(executable(fallback(n)));
        return to > from && to <= end;
    }
}
