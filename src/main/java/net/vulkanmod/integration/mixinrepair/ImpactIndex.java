package net.vulkanmod.integration.mixinrepair;

import com.google.gson.*;
import com.y271727uy.computatio.api.multisetindex.*;
import java.util.*;
import java.util.function.BiPredicate;
import org.apache.logging.log4j.LogManager;

/**
 * Shared by the build-time verifier and GAME. Computatio narrows candidates, strings decide equality.
 * Built on first query: plugin decisions about our own mixins are only final after every onLoad.
 */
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
    private final Collection<Site> sites;
    private final JsonObject rules;
    /** (dotted target, dotted mixin), as Mixin asks the plugin. Rejected pairs add no sites; rule groups stay. */
    private final BiPredicate<String, String> enabled;
    /**
     * Scope for converting third-party @Redirect into @WrapOperation. VulkanMod's own whole-method sites
     * (@Overwrite, @WrapMethod: point "*") do not count: Mixin merges overwrites before any injector runs, so a
     * redirect inside them sees the final body either way, and the conversion only adds boxing to every call.
     * Wildcards from explicit compatibility rules still count.
     */
    private final boolean redirectScope;
    private volatile ImpactIndex redirects;
    private volatile MultisetIndex<Key> index;
    /** "owner name(desc)" and "owner name#" of enabled @Overwrite sites. Written before index is published. */
    private volatile Set<String> overwrites = Set.of();
    /** Owners of {@link #overwrites}, so callers can skip selector work for every other class. */
    private volatile Set<String> overwrittenOwners = Set.of();
    /** Every indexed owner. Each key's owner also has its owner-only key, so this answers {@link #owner} exactly. */
    private volatile Set<String> owners = Set.of();
    int indexedKeys() { return index().indexedSize(); }

    static ImpactIndex read(JsonObject data, JsonObject rules) { return read(data, rules, (owner, mixin) -> true); }

    static ImpactIndex read(JsonObject data, JsonObject rules, BiPredicate<String, String> enabled) {
        if (data.get("schema_version").getAsInt() != 1) throw new IllegalArgumentException("Unknown impact schema");
        return new ImpactIndex(List.of(new Gson().fromJson(data.get("sites"), Site[].class)), rules, enabled);
    }

    ImpactIndex(Collection<Site> sites, JsonObject rules) { this(sites, rules, (owner, mixin) -> true); }

    ImpactIndex(Collection<Site> sites, JsonObject rules, BiPredicate<String, String> enabled) {
        this(sites, rules, enabled, false);
    }

    private ImpactIndex(Collection<Site> sites, JsonObject rules, BiPredicate<String, String> enabled, boolean redirectScope) {
        this.sites = sites;
        this.rules = rules;
        this.enabled = enabled;
        this.redirectScope = redirectScope;
    }

    /** The same sites and rules, without VulkanMod's whole-method wildcards; see {@link #redirectScope}. */
    ImpactIndex redirectScope() {
        if (redirectScope) return this;
        var view = redirects;
        if (view == null) redirects = view = new ImpactIndex(sites, rules, enabled, true);
        return view;
    }

    private MultisetIndex<Key> index() {
        var built = index;
        if (built != null) return built;
        synchronized (this) {
            if (index == null) index = build();
            return index;
        }
    }

    private MultisetIndex<Key> build() {
        Set<Key> keys = new LinkedHashSet<>();
        Set<String> overwritten = new HashSet<>(), overwrittenBy = new HashSet<>(), indexed = new HashSet<>();
        Map<String, Boolean> decisions = new HashMap<>();
        Set<String> mixins = new HashSet<>(), kept = new HashSet<>();
        for (var s : sites) {
            String mixin = s.mixin.replace('/', '.'), target = s.owner.replace('/', '.');
            mixins.add(mixin);
            if (!decisions.computeIfAbsent(target + " " + mixin, k -> enabled.test(target, mixin))) continue;
            kept.add(mixin);
            String owner = s.owner.replace('.', '/');
            keys.add(new Key(owner, "", "", ""));
            indexed.add(owner);
            if (s.method.isEmpty()) continue;
            String method = normalize(owner, s.method);
            if ("Overwrite".equals(s.injector)) {
                overwrittenBy.add(owner);
                overwritten.add(owner + " " + bare(method) + "#");
                if (method.contains("(")) overwritten.add(owner + " " + method);
            }
            String point = redirectScope && "*".equals(s.point) ? "" : s.point;
            // Only a declaration without a descriptor is allowed to match arbitrary overloads.
            if (!method.contains("(")) add(keys, owner, method + "#", point, s.target);
            // A bare third-party selector can refer to any indexed overload.
            add(keys, owner, method, point, s.target);
            if (method.contains("(")) add(keys, owner, bare(method), point, s.target);
        }
        for (String group : List.of("anchor_mappings", "redirect_mappings", "member_mappings",
                "structure_mappings", "parameter_mappings", "generated_mixins")) {
            if (!rules.has(group)) continue;
            for (var item : rules.getAsJsonArray(group)) {
                var rule = item.getAsJsonObject();
                String owner = rule.get("target_class").getAsString().replace('.', '/');
                keys.add(new Key(owner, "", "", ""));
                indexed.add(owner);
                if (rule.has("methods")) {
                    for (var method : rule.getAsJsonArray("methods"))
                        addName(keys, owner, bare(normalize(owner, method.getAsString())));
                } else if (group.equals("parameter_mappings") && "inject".equals(rule.get("kind").getAsString())) {
                    for (String field : List.of("from", "to"))
                        addName(keys, owner, bare(rule.get(field).getAsString()));
                } else add(keys, owner, "*", "*", "");
            }
        }
        overwrites = Set.copyOf(overwritten);
        overwrittenOwners = Set.copyOf(overwrittenBy);
        owners = Set.copyOf(indexed);
        if (!redirectScope && decisions.containsValue(false)) LogManager.getLogger("VulkanModMixinCompat").info(
                "VULKANMOD_MIXIN_IMPACT enabledMixins={}/{} keys={}", kept.size(), mixins.size(), keys.size());
        return MultisetIndex.build(keys, Key::features);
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
        return index().findAny(key.features(), key::equals) != null;
    }

    boolean owner(String owner) {
        index();
        return owners.contains(owner.replace('.', '/'));
    }

    boolean method(String name, String selector) { return point(name, selector, "", ""); }

    boolean point(String name, String selector, String kind, String target) {
        String owner = name.replace('.', '/');
        if (!owner(owner)) return false;
        String method = normalize(owner, selector);
        if (contains(new Key(owner, "*", "*", ""))) return true;
        if (method.contains("*")) return true;
        if (matches(owner, method, kind, target)) return true;
        return method.contains("(") && matches(owner, bare(method) + "#", kind, target);
    }

    /** Whether an enabled VulkanMod mixin overwrites any method of this class. */
    boolean overwrites(String name) {
        index();
        return overwrittenOwners.contains(name.replace('.', '/'));
    }

    /**
     * Whether an enabled VulkanMod mixin overwrites the method a third-party selector names. A selector with a
     * descriptor must match it exactly; a bare name matches any overwritten overload.
     */
    boolean overwritten(String name, String selector) {
        index();
        String owner = name.replace('.', '/');
        String method = normalize(owner, selector);
        if (method.isEmpty() || method.contains("*")) return false;
        var set = overwrites;
        return method.contains("(") ? set.contains(owner + " " + method) : set.contains(owner + " " + method + "#");
    }

    private boolean matches(String owner, String method, String kind, String target) {
        if (kind.isEmpty()) return contains(new Key(owner, method, "", ""));
        return contains(new Key(owner, method, "*", "")) ||
                contains(new Key(owner, method, kind, target)) ||
                !target.isEmpty() && contains(new Key(owner, method, kind, ""));
    }
}
