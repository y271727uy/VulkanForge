package net.vulkanmod.integration.mixinrepair;

import com.google.gson.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.Type;
import java.nio.file.*;
import java.util.*;
import net.vulkanmod.integration.mixinrepair.ImpactIndex.Site;

/** Build tool only. Reads actual class annotations without loading the game or optional mods. */
public final class ImpactScanner {
    private final Set<Site> sites = new LinkedHashSet<>();
    private final Map<String,String> members = new HashMap<>();
    private final Set<String> classes = new TreeSet<>();
    private final Set<String> owners = new TreeSet<>();
    private JsonObject refmap;

    public static void main(String[] args) throws Exception {
        new ImpactScanner().run(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]), Path.of(args[3]), Path.of(args[4]));
    }

    private void run(Path compiled, Path resources, Path refs, Path mappings, Path output) throws Exception {
        refmap = JsonParser.parseString(Files.readString(refs)).getAsJsonObject().getAsJsonObject("mappings");
        for (String line : Files.readAllLines(mappings)) {
            String[] row = line.trim().split("\\s+");
            if (row.length == 4) members.put(row[0] + "." + row[1] + row[2], row[3] + row[2]);
        }
        for (String file : List.of("vulkanmod.mixins.json", "vulkanmod.common.mixins.json")) {
            var config = JsonParser.parseString(Files.readString(resources.resolve(file))).getAsJsonObject();
            for (String side : List.of("mixins", "client")) if (config.has(side))
                for (var entry : config.getAsJsonArray(side))
                    classes.add((config.get("package").getAsString() + "." + entry.getAsString()).replace('.', '/'));
        }
        for (String name : classes) {
            var node = new ClassNode();
            new ClassReader(Files.readAllBytes(compiled.resolve(name + ".class"))).accept(node,
                    ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (!name.equals(node.name)) throw new IllegalStateException(name);
            var mixin = node.invisibleAnnotations.stream().filter(a -> a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;"))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Missing @Mixin " + name));
            var targets = new TreeSet<String>();
            for (var t : list(mixin, "value")) targets.add(((Type)t).getInternalName());
            for (var t : list(mixin, "targets")) targets.add(t.toString().replace('.', '/'));
            if (targets.isEmpty()) throw new IllegalStateException("Missing target " + name);
            for (String owner : targets) scan(node, owner);
        }
        var data = new JsonObject();
        data.addProperty("schema_version", 1);
        data.addProperty("mixins", classes.size());
        data.addProperty("owners", owners.size());
        data.add("sites", new Gson().toJsonTree(sites));
        var index = ImpactIndex.read(data, new JsonObject());
        for (var s : sites) if (!index.owner(s.owner()) || !s.method().isEmpty() &&
                !index.point(s.owner(), s.method(), s.point(), s.target()))
            throw new IllegalStateException("Unreachable impact " + s);
        Files.createDirectories(output.getParent());
        Files.writeString(output, new GsonBuilder().disableHtmlEscaping().create().toJson(data));
        System.out.printf("VERIFIED Computatio impact index: %d mixins, %d targets, %d rows including aliases, %d indexed keys%n",
                classes.size(), owners.size(), sites.size(), index.indexedKeys());
    }

    private static Object value(AnnotationNode a, String key, Object fallback) {
        if (a != null && a.values != null) for (int i = 0; i < a.values.size(); i += 2)
            if (key.equals(a.values.get(i))) return a.values.get(i+1);
        return fallback;
    }

    private static List<?> list(AnnotationNode a, String key) {
        var v = value(a, key, List.of());
        return v instanceof List<?> l ? l : List.of(v);
    }

    private String mapped(String mixin, String selector) {
        var refs = refmap.getAsJsonObject(mixin);
        return refs != null && refs.has(selector) ? refs.get(selector).getAsString() : selector;
    }

    private void scan(ClassNode node, String owner) {
        owners.add(owner);
        sites.add(new Site(node.name, owner, "", "Mixin", "", "", -1, "NONE", 0, ""));
        for (var m : node.methods) if (m.visibleAnnotations != null) for (var a : m.visibleAnnotations) {
            String injector = a.desc.substring(a.desc.lastIndexOf('/') + 1, a.desc.length()-1);
            if (a.desc.equals("Lorg/spongepowered/asm/mixin/Overwrite;")) {
                String method = m.name + m.desc;
                site(node.name, owner, method, injector, null, false);
                site(node.name, owner, members.getOrDefault(node.name + "." + method, method), injector, null, false);
                continue;
            }
            if (!a.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") &&
                    !a.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) continue;
            var selectors = list(a, "method");
            if (selectors.isEmpty()) throw new IllegalStateException("Unsupported selector " + node.name + "." + m.name);
            for (Object raw : selectors) for (boolean remap : new boolean[]{false, true}) {
                String method = remap ? mapped(node.name, raw.toString()) : raw.toString();
                var points = list(a, "at");
                if (points.isEmpty()) site(node.name, owner, method, injector, null, remap);
                for (Object at : points) site(node.name, owner, method, injector, (AnnotationNode)at, remap);
            }
        }
    }

    private void site(String mixin, String owner, String method, String injector, AnnotationNode at, boolean remap) {
        String target = (String)value(at, "target", "");
        if (remap) target = mapped(mixin, target);
        sites.add(new Site(mixin, owner, method, injector, (String)value(at, "value", "*"), target,
                (int)value(at, "ordinal", -1), ((String[])value(at, "shift", new String[]{"", "NONE"}))[1],
                (int)value(at, "by", 0), (String)value(at, "slice", "")));
    }
}
