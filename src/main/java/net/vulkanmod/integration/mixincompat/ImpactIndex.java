package net.vulkanmod.integration.mixincompat;

import com.google.gson.*;
import com.y271727uy.computatio.api.multisetindex.*;
import java.util.*;

/** Shared by the build-time verifier and GAME. Computatio narrows candidates, strings decide equality. */
final class ImpactIndex {
    static final String RESOURCE = "vulkanmod_mixin_impact.json";
    record Site(String mixin, String owner, String method, String injector, String point, String target,
                int ordinal, String shift, int by, String slice) {}
    private record Key(String owner, String method, String point, String target) {
        FeatureMultiset features() {
            var features = new FeatureMultiset();
            features.add(owner.hashCode(), 1);
            if (!method.isEmpty()) features.add(31 * method.hashCode() + 1, 1);
            if (!point.isEmpty()) features.add(31 * point.hashCode() + 2, 1);
            if (!target.isEmpty()) features.add(31 * target.hashCode() + 3, 1);
            return features;
        }
    }
    private final MultisetIndex<Key> index;
    int indexedKeys() { return index.indexedSize(); }

    static ImpactIndex read(JsonObject data, JsonObject rules) {
        if (data.get("schema_version").getAsInt() != 1) throw new IllegalArgumentException("Unknown impact schema");
        return new ImpactIndex(List.of(new Gson().fromJson(data.get("sites"), Site[].class)), rules);
    }

    ImpactIndex(Collection<Site> sites, JsonObject rules) {
        Set<Key> keys = new LinkedHashSet<>();
        for (var s : sites) {
            String owner = s.owner.replace('.', '/');
            keys.add(new Key(owner, "", "", ""));
            if (s.method.isEmpty()) continue;
            String method = normalize(owner, s.method);
            // Only a declaration without a descriptor is allowed to match arbitrary overloads.
            if (!method.contains("(")) add(keys, owner, method + "#", s.point, s.target);
            // A bare third-party selector can refer to any indexed overload.
            add(keys, owner, method, s.point, s.target);
            if (method.contains("(")) add(keys, owner, bare(method), s.point, s.target);
        }
        for (String group : List.of("anchor_mappings", "redirect_mappings", "member_mappings",
                "structure_mappings", "parameter_mappings", "generated_mixins")) {
            if (!rules.has(group)) continue;
            for (var item : rules.getAsJsonArray(group)) {
                var rule = item.getAsJsonObject();
                String owner = rule.get("target_class").getAsString().replace('.', '/');
                keys.add(new Key(owner, "", "", ""));
                if (rule.has("methods")) {
                    for (var method : rule.getAsJsonArray("methods"))
                        addName(keys, owner, bare(normalize(owner, method.getAsString())));
                } else if (group.equals("parameter_mappings") && "inject".equals(rule.get("kind").getAsString())) {
                    for (String field : List.of("from", "to"))
                        addName(keys, owner, bare(rule.get(field).getAsString()));
                } else add(keys, owner, "*", "*", "");
            }
        }
        index = MultisetIndex.build(keys, Key::features);
    }

    private static String normalize(String owner, String method) {
        String prefix = "L" + owner + ";";
        return method.startsWith(prefix) ? method.substring(prefix.length()) : method;
    }

    private static String bare(String selector) {
        int split = selector.indexOf('(');
        return split < 0 ? selector : selector.substring(0, split);
    }

    private static void addName(Set<Key> keys, String owner, String name) {
        add(keys, owner, name, "*", "");
        add(keys, owner, name + "#", "*", "");
    }

    private static void add(Set<Key> keys, String owner, String selector, String point, String target) {
        String method = selector.contains("*") ? "*" : selector;
        keys.add(new Key(owner, method, "", ""));
        keys.add(new Key(owner, method, point, target));
    }

    private boolean contains(Key key) {
        return index.findAny(key.features(), key::equals) != null;
    }

    boolean owner(String owner) {
        return contains(new Key(owner.replace('.', '/'), "", "", ""));
    }

    boolean method(String name, String selector) { return point(name, selector, "", ""); }

    boolean point(String name, String selector, String kind, String target) {
        String owner = name.replace('.', '/');
        String method = normalize(owner, selector);
        if (contains(new Key(owner, "*", "*", ""))) return true;
        if (method.contains("*")) return owner(owner);
        if (matches(owner, method, kind, target)) return true;
        return method.contains("(") && matches(owner, bare(method) + "#", kind, target);
    }

    private boolean matches(String owner, String method, String kind, String target) {
        if (kind.isEmpty()) return contains(new Key(owner, method, "", ""));
        return contains(new Key(owner, method, "*", "")) ||
                contains(new Key(owner, method, kind, target)) ||
                !target.isEmpty() && contains(new Key(owner, method, kind, ""));
    }
}
