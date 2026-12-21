package net.vulkanmod.integration.mixinrepair.analysis;

import org.objectweb.asm.tree.ClassNode;

import java.util.*;
import java.util.function.Function;
import static org.objectweb.asm.Opcodes.*;

/** Resolve declarations without loading classes. A missing edge or competing defaults cannot prove a match. */
public final class Hierarchy {
    public record Declaration(String owner, int access) {}
    private final Function<String, ClassNode> lookup;
    private final Map<String, ClassNode> interfaces = new LinkedHashMap<>();
    private final Set<String> visiting = new HashSet<>();

    public Hierarchy(Function<String, ClassNode> lookup) { this.lookup = lookup; }

    private static Declaration direct(ClassNode node, String name, String desc) {
        if (desc.startsWith("(")) {
            for (var m : node.methods) if (name.equals(m.name) && desc.equals(m.desc))
                return new Declaration(node.name, m.access);
        } else {
            for (var f : node.fields) if (name.equals(f.name) && desc.equals(f.desc))
                return new Declaration(node.name, f.access);
        }
        return null;
    }

    private boolean collect(String name) {
        if (interfaces.containsKey(name)) return true;
        if (!visiting.add(name)) return false;
        var node = lookup.apply(name);
        if (node == null) return false;
        for (String parent : node.interfaces) if (!collect(parent)) return false;
        visiting.remove(name);
        interfaces.put(name, node);
        return true;
    }

    private void discardParents(String name, Map<String, Declaration> candidates, Set<String> seen) {
        if (!seen.add(name)) return;
        for (String parent : interfaces.get(name).interfaces) {
            candidates.remove(parent);
            discardParents(parent, candidates, seen);
        }
    }

    public Declaration resolve(ClassNode owner, String name, String desc) {
        interfaces.clear();
        visiting.clear();
        boolean method = desc.startsWith("(");
        var seen = new HashSet<String>();
        var roots = new LinkedHashSet<String>();
        for (var node = owner; node != null;) {
            if (!seen.add(node.name)) return null;
            var member = direct(node, name, desc);
            if (member != null) return member;
            roots.addAll(node.interfaces);
            if (!method) {
                for (String root : roots) if (!collect(root)) return null;
                var hits = interfaces.values().stream().map(i -> direct(i, name, desc)).filter(Objects::nonNull).toList();
                if (!hits.isEmpty()) return hits.size() == 1 ? hits.get(0) : null;
            }
            if (node.superName == null || "java/lang/Object".equals(node.superName) && !method) break;
            node = lookup.apply(node.superName);
            if (node == null) return null;
        }
        if (!method) return null;
        for (String root : roots) if (!collect(root)) return null;
        var candidates = new LinkedHashMap<String, Declaration>();
        for (var i : interfaces.values()) {
            var declaration = direct(i, name, desc);
            if (declaration != null && (declaration.access & (ACC_STATIC | ACC_PRIVATE)) == 0)
                candidates.put(i.name, declaration);
        }
        var traversed = new HashSet<String>();
        for (var key : List.copyOf(candidates.keySet())) discardParents(key, candidates, traversed);
        if (candidates.size() == 1) return candidates.values().iterator().next();
        var defaults = candidates.values().stream().filter(d -> (d.access & ACC_ABSTRACT) == 0).toList();
        return defaults.size() == 1 ? defaults.get(0) : null;
    }
}
