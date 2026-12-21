package net.vulkanmod.integration.mixinrepair;

import com.google.gson.JsonObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

final class MixinExclusions {
    record Source(List<String> ids, Path root) {}

    private final Set<String> mods = new HashSet<>();
    private final Set<String> prefixes = new HashSet<>();
    private volatile List<Path> excludedRoots;
    /** Jar lookups per mixin class, kept once the mod list is final. Mixin asks about the same class many times. */
    private final Map<String, Boolean> decisions = new ConcurrentHashMap<>();

    MixinExclusions(JsonObject config) {
        for (var item : config.getAsJsonArray("exclusions")) {
            var group = item.getAsJsonObject();
            group.getAsJsonArray("mods").forEach(id -> mods.add(id.getAsString()));
            group.getAsJsonArray("prefixes").forEach(prefix -> prefixes.add(prefix.getAsString()));
        }
    }

    boolean excludes(String mixin, Supplier<List<Source>> sources) {
        if (mixin.startsWith("net.vulkanmod.") || prefixes.stream().anyMatch(mixin::startsWith)) return true;
        if (mods.isEmpty()) return false;
        var roots = excludedRoots;
        if (roots == null) {
            var files = sources.get();
            if (files == null) return true; // Do not cache an incomplete boot-time decision.
            roots = files.stream().filter(file -> file.ids().stream().anyMatch(mods::contains))
                    .map(Source::root).distinct().toList();
            excludedRoots = roots;
        }
        if (roots.isEmpty()) return false;
        var finalRoots = roots;
        return decisions.computeIfAbsent(mixin, name -> inRoots(name, finalRoots));
    }

    /** Query the jar's existing directory index, including shaded classes outside the listed prefixes. */
    private static boolean inRoots(String mixin, List<Path> roots) {
        String path = mixin.replace('.', '/') + ".class";
        for (Path root : roots) {
            if (!Files.notExists(root.resolve(path))) return true;
        }
        return false;
    }
}
