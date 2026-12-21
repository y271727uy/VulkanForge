package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.MixinAnnotationAdjusterRegistrar;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

public final class MixinCompat {
    private static volatile GeneratedMixins generated;

    public static List<String> companions(org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin plugin) {
        var registry = generated;
        return registry == null ? List.of() : registry.register(plugin);
    }

    private MixinCompat() {}

    /**
     * @param plugin decides for the mixins of {@value #PLUGIN_CONFIG} only; the common config has no plugin.
     *               Queried lazily, after every onLoad, so plugin state set later in onLoad is honoured.
     */
    public static void register(BiPredicate<String, String> plugin) {
        Set<String> gated = configMixins(PLUGIN_CONFIG);
        register(MixinCompat::sources, read("vulkanmod_mixin_compat.json"), read(ImpactIndex.RESOURCE),
                (target, mixin) -> !gated.contains(mixin) || plugin.test(target, mixin));
    }

    private static final String PLUGIN_CONFIG = "vulkanmod.mixins.json";

    static void register(Supplier<List<MixinExclusions.Source>> sources) {
        register(sources, read("vulkanmod_mixin_compat.json"));
    }

    static void register(Supplier<List<MixinExclusions.Source>> sources, JsonObject rules) {
        register(sources, rules, read(ImpactIndex.RESOURCE));
    }

    static void register(Supplier<List<MixinExclusions.Source>> sources, JsonObject rules, JsonObject data) {
        register(sources, rules, data, (target, mixin) -> true);
    }

    static void register(Supplier<List<MixinExclusions.Source>> sources, JsonObject rules, JsonObject data,
                         BiPredicate<String, String> enabled) {
        var exclusions = new MixinExclusions(read("glredirect/vulkanmod_gl_redirect_exclusions.json"));
        String clean = System.getProperty("vulkanmod.mixinCompat.clean");
        String dirty = System.getProperty("vulkanmod.mixinCompat.dirty");
        DynamicPatches dynamic = null;
        if (clean != null || dirty != null) {
            if (clean == null || dirty == null || clean.isBlank() || dirty.isBlank())
                throw new IllegalArgumentException("Set both vulkanmod.mixinCompat.clean and vulkanmod.mixinCompat.dirty");
            dynamic = new DynamicPatches(Path.of(clean), Path.of(dirty));
        }
        boolean live = dynamic == null && Boolean.parseBoolean(System.getProperty("vulkanmod.mixinCompat.auto", "true"));
        var impact = ImpactIndex.read(data, rules, enabled);
        generated = live ? new GeneratedMixins(rules, exclusions, sources) : null;
        Set<String> demand = java.util.concurrent.ConcurrentHashMap.newKeySet();
        if (live || dynamic != null) CompatReport.install(sources);
        if (live || dynamic != null) LiveSnapshots.install(dynamic, new RedirectMappings(rules),
                new MemberMappings(rules, exclusions, sources, impact), impact, demand);
        MixinAnnotationAdjusterRegistrar.register(
                new StaticMixinAdjuster(rules, exclusions, sources, dynamic, live, impact, demand));
    }

    // Resolve lazily: onLoad can precede publication of the Forge loading list.
    private static List<MixinExclusions.Source> sources() {
        var list = FMLLoader.getLoadingModList();
        if (list == null) list = LoadingModList.get();
        if (list == null) return null;
        return list.getModFiles().stream().map(file -> {
            var ids = file.getMods().stream().map(mod -> mod.getModId()).toList();
            Path root = file.getFile().getSecureJar().getRootPath();
            return new MixinExclusions.Source(ids, root);
        }).toList();
    }

    static JsonObject read(String name) {
        var json = parse(name);
        if (json.get("schema_version").getAsInt() != 1) throw new IllegalArgumentException("Unsupported " + name);
        return json;
    }

    private static JsonObject parse(String name) {
        try (var stream = MixinCompat.class.getResourceAsStream("/" + name)) {
            if (stream == null) throw new IllegalStateException("Missing " + name);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + name, e);
        }
    }

    /** Same lists ImpactScanner reads, as dotted class names. */
    private static Set<String> configMixins(String name) {
        var config = parse(name);
        String prefix = config.get("package").getAsString() + ".";
        Set<String> mixins = new HashSet<>();
        for (String side : List.of("mixins", "client")) if (config.has(side))
            for (var entry : config.getAsJsonArray(side)) mixins.add(prefix + entry.getAsString());
        return mixins;
    }
}
