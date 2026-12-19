package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.adjuster.MixinAnnotationAdjusterRegistrar;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import net.vulkanmod.integration.mixincompat.analysis.DynamicPatches;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

public final class MixinCompat {
    private static volatile GeneratedMixins generated;

    public static List<String> companions(org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin plugin) {
        var registry = generated;
        return registry == null ? List.of() : registry.register(plugin);
    }

    private MixinCompat() {}

    public static void register() {
        register(MixinCompat::sources);
    }

    static void register(Supplier<List<MixinExclusions.Source>> sources) {
        register(sources, read("vulkanmod_mixin_compat.json"));
    }

    static void register(Supplier<List<MixinExclusions.Source>> sources, JsonObject rules) {
        register(sources, rules, read(ImpactIndex.RESOURCE));
    }

    static void register(Supplier<List<MixinExclusions.Source>> sources, JsonObject rules, JsonObject data) {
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
        var impact = ImpactIndex.read(data, rules);
        generated = live ? new GeneratedMixins(rules, exclusions, sources, impact) : null;
        if (live || dynamic != null) LiveSnapshots.install(dynamic, new RedirectMappings(rules),
                new MemberMappings(rules, exclusions, sources, impact));
        MixinAnnotationAdjusterRegistrar.register(new StaticMixinAdjuster(rules, exclusions, sources, dynamic, live, impact));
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
        try (var stream = MixinCompat.class.getResourceAsStream("/" + name)) {
            if (stream == null) throw new IllegalStateException("Missing " + name);
            var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            if (json.get("schema_version").getAsInt() != 1) throw new IllegalArgumentException("Unsupported " + name);
            return json;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + name, e);
        }
    }
}
