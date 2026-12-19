package net.vulkanmod.integration.mixincompat;

import com.google.gson.JsonObject;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.*;

import java.util.*;
import static org.objectweb.asm.Opcodes.*;

/** Select a subset of an already registered mixin for one declared target. */
final class StructureMappings {
    private record Key(String mixin, String target) {}
    private record Plan(Set<String> remove, Set<String> expose) {}
    private final Map<Key, Plan> plans = new HashMap<>();

    StructureMappings(JsonObject config) {
        if (!config.has("structure_mappings")) return;
        for (var value : config.getAsJsonArray("structure_mappings")) {
            var rule = value.getAsJsonObject();
            var key = new Key(rule.get("mixin").getAsString().replace('/', '.'),
                    rule.get("target_class").getAsString().replace('.', '/'));
            var remove = selectors(rule, "remove_methods");
            remove.addAll(selectors(rule, "remove_fields"));
            var expose = selectors(rule, "make_public");
            if (remove.isEmpty() && expose.isEmpty() || !Collections.disjoint(remove, expose)
                    || plans.putIfAbsent(key, new Plan(remove, expose)) != null)
                throw new IllegalArgumentException("Invalid structure mapping " + key);
        }
    }

    private static Set<String> selectors(JsonObject rule, String name) {
        Set<String> result = new HashSet<>();
        if (rule.has(name)) for (var item : rule.getAsJsonArray(name)) {
            String s = item.getAsString();
            if (s.startsWith("<") || !result.add(s) || (name.equals("remove_fields") && !s.contains(":"))
                    || (name.equals("remove_methods") && !s.contains("(")))
                throw new IllegalArgumentException("Invalid member selector " + s);
        }
        return result;
    }

    boolean matches(String mixin, String target) {
        return plans.containsKey(new Key(mixin, target));
    }

    // Work on a disposable clone. Any unresolved reference invalidates the entire plan.
    boolean apply(String mixin, String target, ClassNode node) {
        var plan = plans.get(new Key(mixin, target));
        var pending = new HashSet<>(plan.remove);
        pending.addAll(plan.expose);
        for (var m : node.methods) if (pending.remove(m.name + m.desc) && plan.expose.contains(m.name + m.desc)) {
            if ((m.access & (ACC_STATIC | ACC_ABSTRACT | ACC_NATIVE)) != 0) return false;
            m.access = (m.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
        }
        for (var f : node.fields) if (pending.remove(f.name + ":" + f.desc) && plan.expose.contains(f.name + ":" + f.desc))
            f.access = (f.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
        if (!pending.isEmpty()) return false;
        node.methods.removeIf(m -> plan.remove.contains(m.name + m.desc));
        node.fields.removeIf(f -> plan.remove.contains(f.name + ":" + f.desc));
        class References extends Remapper {
            boolean dangling;
            @Override public String mapMethodName(String owner, String name, String desc) {
                if (node.name.equals(owner) && plan.remove.contains(name + desc)) dangling = true;
                return name;
            }
            @Override public String mapFieldName(String owner, String name, String desc) {
                if (node.name.equals(owner) && plan.remove.contains(name + ":" + desc)) dangling = true;
                return name;
            }
        }
        var refs = new References();
        node.accept(new ClassRemapper(new ClassNode(), refs));
        return !refs.dangling;
    }
}
