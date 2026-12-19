package net.vulkanmod.integration.mixincompat.analysis;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.BasicInterpreter;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.util.*;

import static org.objectweb.asm.Opcodes.*;
import static net.vulkanmod.integration.mixincompat.analysis.LocalFlowGraph.executable;

/** Follow single-definition locals across branches without loading game classes. */
final class LocalFlow {
    private record Use(int block, int depth, AbstractInsnNode next) {}
    private record Definition(int slot, int rank, int block, int afterBlock,
                              List<AbstractInsnNode> expression, List<Use> uses) {
        int selector(boolean ordinal) { return ordinal ? rank : slot; }

        boolean sameValue(Definition other) {
            if (block != other.block || afterBlock != other.afterBlock ||
                    expression.size() != other.expression.size()) return false;
            for (int i = 0; i < expression.size(); i++) {
                var a = expression.get(i);
                var b = other.expression.get(i);
                if (!InsnComparator.instructionsEqual(a, b)) return false;
                if (!LocalFlowGraph.sameTargets(expression, other.expression, i)) return false;
            }
            return true;
        }

        boolean sameUses(Definition other) {
            if (uses.size() != other.uses.size()) return false;
            for (int i = 0; i < uses.size(); i++) {
                var a = uses.get(i);
                var b = other.uses.get(i);
                if (a.block != b.block || a.depth != b.depth) return false;
                // x * x has two adjacent loads. The second one moves with the first.
                if (a.next instanceof VarInsnNode x && x.var == slot) {
                    if (!(b.next instanceof VarInsnNode y) || y.var != other.slot || y.getOpcode() != x.getOpcode())
                        return false;
                } else if (b.next instanceof VarInsnNode y && y.var == other.slot ||
                        !InsnComparator.instructionsEqual(a.next, b.next)) return false;
            }
            return true;
        }
    }

    private final MethodNode method;
    private final Frame<SourceValue>[] frames;
    private final Frame<BasicValue>[] types;
    private final LocalFlowGraph graph;
    private final List<Definition> definitions = new ArrayList<>();
    private final int args;

    private LocalFlow(String owner, MethodNode method) throws AnalyzerException {
        this.method = method;
        graph = new LocalFlowGraph(method);
        frames = MethodCallAnalyzer.frames(owner, method);
        // SourceInterpreter unions source sets, so an uninitialized predecessor can be
        // invisible. BasicInterpreter also requires a defined value on every incoming edge.
        types = new Analyzer<>(new BasicInterpreter()).analyze(owner, method);
        args = (Type.getArgumentsAndReturnSizes(method.desc) >> 2) - ((method.access & ACC_STATIC) != 0 ? 1 : 0);
    }

    static LocalVariablePatch compare(String owner, MethodNode a, MethodNode b, Type type, boolean ordinal, int value) {
        if (!(type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY ||
                Set.of(Type.INT_TYPE, Type.FLOAT_TYPE, Type.DOUBLE_TYPE, Type.LONG_TYPE).contains(type)) ||
                a.localVariables == null || b.localVariables == null || a.localVariables.isEmpty() ||
                b.localVariables.isEmpty()) return null;
        if (ordinal && a.localVariables.stream().filter(v -> v.desc.equals(type.getDescriptor())).count() <= 1 &&
                b.localVariables.stream().filter(v -> v.desc.equals(type.getDescriptor())).count() <= 1) return null;
        LocalFlow left, right;
        try {
            left = new LocalFlow(owner, a);
            right = new LocalFlow(owner, b);
        } catch (AnalyzerException e) {
            return null;
        }
        if (!left.graph.matches(right.graph) || !left.index(type) || !right.index(type)) return null;
        // A discriminator is shared by every occurrence. A reused slot can only move
        // if its complete ordered set of lifetimes moves together, without extra hits.
        var selected = left.select(ordinal, value);
        if (selected.isEmpty()) return null;
        var mapped = new ArrayList<Definition>();
        for (var source : selected) {
            if (source.uses.isEmpty() || source.expression.isEmpty() ||
                    left.definitions.stream().filter(source::sameValue).count() != 1) return null;
            var matches = right.definitions.stream().filter(source::sameValue).toList();
            if (matches.size() != 1 || !source.sameUses(matches.get(0))) return null;
            mapped.add(matches.get(0));
        }
        int next = mapped.get(0).selector(ordinal);
        if (next == value || !mapped.equals(right.select(ordinal, next))) return null;
        return new LocalVariablePatch(value, next);
    }

    private List<Definition> select(boolean ordinal, int value) {
        return definitions.stream().filter(d -> d.selector(ordinal) == value).toList();
    }

    private Frame<SourceValue> frame(AbstractInsnNode node) {
        return frames[method.instructions.indexOf(node)];
    }

    private boolean index(Type type) {
        if (frames == null) return false;
        var stores = new LinkedHashMap<LocalVariableNode, VarInsnNode>();
        var loads = new HashMap<LocalVariableNode, List<VarInsnNode>>();
        var table = new HashMap<Integer, List<LocalVariableNode>>();
        for (var local : method.localVariables) {
            int start = position(local.start), end = position(local.end);
            if (start < 0 || start >= end) return false;
            var ranges = table.computeIfAbsent(local.index, k -> new ArrayList<>());
            for (var prior : ranges)
                if (start < position(prior.end) && position(prior.start) < end) return false;
            ranges.add(local);
        }
        for (var node : method.instructions) {
            if (node.getOpcode() < 0) continue;
            if (frame(node) == null || node.getOpcode() == JSR || node.getOpcode() == RET) return false;
            if (node instanceof IincInsnNode inc && (inc.var < args || type.equals(Type.INT_TYPE))) return false;
            if (!(node instanceof VarInsnNode var)) continue;
            if (var.var < args && var.getOpcode() >= ISTORE) return false;
            boolean store = var.getOpcode() == type.getOpcode(ISTORE);
            if (!store && var.getOpcode() != type.getOpcode(ILOAD)) continue;
            if (var.var < args) continue;
            // STORE selects the value after writing, LOAD selects the value before reading.
            var point = store ? executable(node.getNext()) : node;
            if (point == null) return false;
            var local = active(table.get(var.var), position(point));
            if (local == null) return false;
            if (!local.desc.equals(type.getDescriptor())) {
                // ALOAD and ASTORE cover every reference. Do not count unrelated objects.
                if ((type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY) &&
                        (local.desc.startsWith("L") || local.desc.startsWith("["))) continue;
                return false;
            }
            if (store) {
                if (stores.put(local, var) != null) return false;
            } else loads.computeIfAbsent(local, k -> new ArrayList<>()).add(var);
        }
        if (!stores.keySet().containsAll(loads.keySet())) return false;
        for (var entry : stores.entrySet()) {
            var local = entry.getKey();
            var store = entry.getValue();
            int rank = rank(table, stores, local, executable(store.getNext()));
            if (rank < 0) return false;
            var uses = new ArrayList<Use>();
            for (var load : loads.getOrDefault(local, List.of())) {
                if (rank(table, stores, local, load) != rank) return false;
                var next = executable(load.getNext());
                if (next == null) return false;
                uses.add(new Use(graph.block(load), frame(load).getStackSize(), next));
            }
            definitions.add(new Definition(store.var, rank, graph.block(store), graph.block(store.getNext()),
                    expression(store), uses));
        }
        return true;
    }

    static List<CaptureLayout> captures(ClassNode clean, ClassNode dirty, String selector, String call, int ordinal,
                                        CaptureLayout.Slice slice) {
        if (ordinal < -1 || clean == null || dirty == null || !clean.name.equals(dirty.name)) return null;
        var a = MethodContext.resolve(clean, selector);
        var b = MethodContext.resolve(dirty, selector);
        if (a == null || b == null || !a.desc.equals(b.desc) || ((a.access ^ b.access) & ACC_STATIC) != 0)
            return null;
        try {
            var left = new LocalFlow(clean.name, a);
            var right = new LocalFlow(dirty.name, b);
            if (!left.graph.matches(right.graph)) return null;
            var oldSites = left.sites(call, slice.resolve(a));
            var newSites = right.sites(call, slice.resolve(b));
            if (oldSites.isEmpty() || oldSites.size() != newSites.size() || ordinal >= oldSites.size()) return null;
            var layouts = new ArrayList<CaptureLayout>();
            for (int i = 0; i < oldSites.size(); i++) {
                if (ordinal >= 0 && ordinal != i) continue;
                if (oldSites.get(i).getOpcode() != newSites.get(i).getOpcode()) return null;
                var before = left.at(oldSites.get(i));
                var after = right.at(newSites.get(i));
                if (before == null || after == null || before.block() != after.block()) return null;
                layouts.add(new CaptureLayout(a.desc, (a.access & ACC_STATIC) != 0, before, after));
            }
            return layouts;
        } catch (AnalyzerException e) {
            return null;
        }
    }

    private List<AbstractInsnNode> sites(String call, CaptureLayout.Bounds bounds) {
        if (bounds == null || bounds.first() < 0 || bounds.last() < bounds.first() ||
                bounds.last() >= method.instructions.size()) return List.of();
        var sites = new ArrayList<AbstractInsnNode>();
        for (var n : method.instructions) {
            if (call.isEmpty() ? n.getOpcode() >= IRETURN && n.getOpcode() <= RETURN :
                    n instanceof MethodInsnNode m && MethodQualifier.of(m).toString().equals(call)) {
                if (position(n) >= bounds.first() && position(n) <= bounds.last()) sites.add(n);
            }
            if (n instanceof VarInsnNode v && v.var < args && v.getOpcode() >= ISTORE ||
                    n instanceof IincInsnNode inc && inc.var < args) return List.of();
        }
        return sites;
    }

    private CaptureLayout.Point at(AbstractInsnNode anchor) {
        if (frames == null || method.localVariables == null || method.localVariables.isEmpty() ||
                frame(anchor) == null) return null;
        int pos = position(anchor);
        var active = new TreeMap<Integer, LocalVariableNode>();
        for (var local : method.localVariables)
            if (position(local.start) <= pos && pos < position(local.end) && active.put(local.index, local) != null)
                return null;
        var locals = new ArrayList<CaptureLayout.Local>();
        var interpreter = new BasicInterpreter();
        int slot = 0;
        for (var local : active.values()) {
            if (local.index != slot || slot >= method.maxLocals) return null;
            Type type = Type.getType(local.desc);
            var actual = types[pos].getLocal(slot);
            if (!interpreter.newValue(type).equals(actual)) return null;
            List<AbstractInsnNode> expression = List.of();
            int block = -1;
            if (slot >= args) {
                var sources = frame(anchor).getLocal(slot).insns;
                if (sources.size() != 1 || !(sources.iterator().next() instanceof VarInsnNode store) ||
                        store.getOpcode() != type.getOpcode(ISTORE) || store.var != slot ||
                        position(store) >= pos || !reaches(store, anchor)) return null;
                expression = expression(store);
                block = graph.block(store);
            }
            locals.add(new CaptureLayout.Local(slot, type, block, expression));
            slot += type.getSize();
        }
        for (; slot < method.maxLocals; slot++)
            if (types[pos].getLocal(slot) != BasicValue.UNINITIALIZED_VALUE) return null;
        return new CaptureLayout.Point(graph.block(anchor), args, List.copyOf(locals));
    }

    private int position(AbstractInsnNode node) {
        return method.instructions.indexOf(node);
    }

    private LocalVariableNode active(List<LocalVariableNode> ranges, int position) {
        if (ranges != null) for (var range : ranges)
            if (position(range.start) <= position && position < position(range.end)) return range;
        return null;
    }

    private boolean reaches(VarInsnNode store, AbstractInsnNode at) {
        var sources = frame(at).getLocal(store.var).insns;
        var value = types[method.instructions.indexOf(at)].getLocal(store.var);
        return value != BasicValue.UNINITIALIZED_VALUE && sources.size() == 1 && sources.contains(store);
    }

    // Every lower slot of the same type must be live and initialized at every discriminator.
    private int rank(Map<Integer, List<LocalVariableNode>> table, Map<LocalVariableNode, VarInsnNode> stores,
                     LocalVariableNode selected, AbstractInsnNode at) {
        int rank = 0;
        for (var entry : table.entrySet()) {
            int slot = entry.getKey();
            if (slot > selected.index) continue;
            var local = active(entry.getValue(), position(at));
            if (local == null) {
                // A dead slot can still be visible to Mixin's local reconstruction.
                if (entry.getValue().stream().anyMatch(v -> v.desc.equals(selected.desc) &&
                        position(v.start) <= position(at))) return -1;
                continue;
            }
            if (!local.desc.equals(selected.desc)) continue;
            if (slot >= args && (!stores.containsKey(local) || !reaches(stores.get(local), at))) return -1;
            if (slot < selected.index) rank++;
        }
        return rank;
    }

    // Compare the complete stack expression, including both arms of a ternary. External
    // entries into its interior and back edges would invalidate this bounded slice.
    private List<AbstractInsnNode> expression(VarInsnNode store) {
        if (frame(store).getStackSize() != 1) return List.of();
        var code = new ArrayList<AbstractInsnNode>();
        int end = position(store);
        int required = end;
        boolean member = false;
        for (var n = store.getPrevious(); n != null; n = n.getPrevious()) {
            if (n.getOpcode() < 0) continue;
            if (n instanceof VarInsnNode var && (var.var >= args || var.getOpcode() >= ISTORE) ||
                    n instanceof IincInsnNode || code.size() >= 128) return List.of();
            code.add(n);
            member |= n instanceof FieldInsnNode || n instanceof MethodInsnNode;
            if (!LocalFlowGraph.forward(method, n, end)) return List.of();
            if (position(n) <= required && frame(n).getStackSize() == 0) {
                required = graph.requiredStart(method, position(n), end);
                if (required < 0) return List.of();
                if (required == position(n)) break;
            }
        }
        if (!member || position(code.get(code.size() - 1)) != required) return List.of();
        Collections.reverse(code);
        return code;
    }
}
