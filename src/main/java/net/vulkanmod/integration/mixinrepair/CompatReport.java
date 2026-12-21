package net.vulkanmod.integration.mixinrepair;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.util.Annotations;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;

/**
 * Session report: every third-party injector that overlaps the impact index or meets a compatibility rule,
 * what was done to it, and whether its handler is actually called once the target class is transformed.
 * Written to logs/vulkanmod-mixin-compat.json periodically and at shutdown. Observation only.
 */
final class CompatReport {
    /**
     * VERIFIED: a non-bridge method calls the merged handler. UNMATCHED: merged but never called, e.g. require = 0
     * with no match. NOT_MERGED: the target was transformed without this handler. UNVERIFIED: the target never
     * finished transforming, because it was not loaded or its transformation failed.
     */
    enum Outcome { PENDING, VERIFIED, UNMATCHED, NOT_MERGED, UNVERIFIED }

    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");
    private static final String MERGED = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    private static final int MAX_EVENTS = 16;

    private static final class Entry {
        final String owner, mixin, annotation;
        String handler;
        boolean scoped;
        Outcome outcome = Outcome.PENDING;
        final List<String> events = new ArrayList<>();

        Entry(String owner, String mixin, String handler, String annotation) {
            this.owner = owner;
            this.mixin = mixin;
            this.handler = handler;
            this.annotation = annotation;
        }
    }

    private record Context(String owner, String mixin, String handler, String annotation) {}

    // owner (internal name) -> entries
    private static final Map<String, List<Entry>> ENTRIES = new LinkedHashMap<>();
    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();
    private static final Map<String, String> MODS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Supplier<List<MixinExclusions.Source>> sources;
    private static boolean dirty;
    private static Thread writer;

    private CompatReport() {}

    static synchronized void install(Supplier<List<MixinExclusions.Source>> files) {
        sources = files;
        if (writer != null) return;
        // Load every class flush needs now, so the writer never triggers a class load during a transformation.
        var warm = new ArrayList<Row>();
        warm.add(new Row("a", "b", "c", "d", false, Outcome.PENDING, new ArrayList<>(List.of("x"))));
        warm.add(new Row("a", "", "c", "d", true, Outcome.UNMATCHED, new ArrayList<>()));
        new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
                .toJson(render(warm, true, new EnumMap<>(Outcome.class)));
        writer = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(15_000);
                    flush(false);
                }
            } catch (InterruptedException ignored) {}
        }, "VulkanMod mixin compat report");
        writer.setDaemon(true);
        writer.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> flush(true), "VulkanMod mixin compat report flush"));
    }

    // ---- adjust-time context (StaticMixinAdjuster): events without their own mixin/handler attach here ----

    static void enter(String owner, String mixin, MethodNode handler, AnnotationNode annotation) {
        CURRENT.set(new Context(internal(owner), dotted(mixin), handler.name, simple(annotation.desc)));
    }

    static void exit() { CURRENT.remove(); }

    /** The injector passed ImpactScope: it overlaps a VulkanMod change. */
    static void scoped() {
        var context = CURRENT.get();
        if (context == null) return;
        synchronized (CompatReport.class) {
            entry(context.owner, context.mixin, context.handler, context.annotation).scoped = true;
            dirty = true;
        }
    }

    static void event(String text) {
        var context = CURRENT.get();
        if (context == null) return;
        synchronized (CompatReport.class) {
            add(entry(context.owner, context.mixin, context.handler, context.annotation), text);
        }
    }

    // ---- injection-time events (LiveSnapshots): handler is the merged method, possibly renamed ----

    static void event(ClassNode target, InjectionPointData data, String text) {
        event(target.name, data, text);
    }

    static void event(String owner, InjectionPointData data, String text) {
        String parent = data.getParent() == null ? "" : simple(data.getParent().desc);
        synchronized (CompatReport.class) {
            add(entry(owner.replace('.', '/'), dotted(data.getMixin().getClassRef()), data.getMethod().name, parent), text);
        }
    }

    private static void add(Entry entry, String text) {
        if (entry.events.size() < MAX_EVENTS) entry.events.add(text);
        else if (entry.events.size() == MAX_EVENTS) entry.events.add("...");
        dirty = true;
    }

    /** Merged handlers keep their declared name as a suffix: handler$zza000$name, wrapOperation$zzb000$name. */
    private static boolean sameHandler(String recorded, String name) {
        return recorded.equals(name) || name.endsWith("$" + recorded) || recorded.endsWith("$" + name);
    }

    private static Entry entry(String owner, String mixin, String handler, String annotation) {
        var list = ENTRIES.computeIfAbsent(owner, k -> new ArrayList<>());
        for (var e : list) {
            if (!e.mixin.equals(mixin) || !sameHandler(e.handler, handler)) continue;
            // Prefer the merged (longer, unique) name once it is known.
            if (handler.length() > e.handler.length()) e.handler = handler;
            return e;
        }
        var e = new Entry(owner, mixin, handler, annotation);
        list.add(e);
        return e;
    }

    // ---- verification (LiveSnapshots.export: after every extension's postApply, incl. MixinExtras late injectors) ----

    static void verify(ClassNode target) {
        synchronized (CompatReport.class) {
            var list = ENTRIES.get(target.name);
            if (list == null) return;
            Map<String, List<MethodNode>> callers = null;
            for (var e : list) {
                if (e.outcome != Outcome.PENDING || e.mixin.isEmpty()) continue;
                if (callers == null) callers = callers(target);
                e.outcome = outcome(target, e, callers);
                dirty = true;
            }
        }
    }

    private static Outcome outcome(ClassNode target, Entry e, Map<String, List<MethodNode>> callers) {
        var handlers = new ArrayList<MethodNode>();
        for (var m : target.methods) {
            if (!sameHandler(e.handler, m.name)) continue;
            // MixinTargetContext attaches @MixinMerged(mixin = dotted class name) as a visible annotation.
            var merged = m.visibleAnnotations == null ? null : Annotations.get(m.visibleAnnotations, MERGED);
            if (merged != null && e.mixin.equals(Annotations.getValue(merged, "mixin"))) handlers.add(m);
        }
        if (handlers.isEmpty()) return Outcome.NOT_MERGED;
        // Walk through our own synthetic bridges: a call from a bridge only counts if the bridge is called.
        var frontier = new ArrayDeque<MethodNode>(handlers);
        var seen = new HashSet<MethodNode>(handlers);
        while (!frontier.isEmpty()) {
            var callee = frontier.poll();
            var list = callers.get(callee.name + callee.desc);
            if (list == null) continue;
            for (var caller : list) {
                if (caller == callee) continue;
                if (!caller.name.contains("vulkanmod$")) return Outcome.VERIFIED;
                if (seen.add(caller)) frontier.add(caller);
            }
        }
        return Outcome.UNMATCHED;
    }

    /**
     * "name+desc" of every method of the target -> the target's methods that call it, directly or through a method
     * handle. Built once per verified class. Runs under the lock, so plain loops only (no lambdas: see flush).
     */
    private static Map<String, List<MethodNode>> callers(ClassNode target) {
        Map<String, List<MethodNode>> index = new HashMap<>();
        for (var caller : target.methods) {
            for (var insn : caller.instructions) {
                if (insn instanceof MethodInsnNode m) {
                    if (m.owner.equals(target.name)) link(index, m.name + m.desc, caller);
                } else if (insn instanceof InvokeDynamicInsnNode indy) {
                    for (Object arg : indy.bsmArgs)
                        if (arg instanceof Handle h && h.getOwner().equals(target.name))
                            link(index, h.getName() + h.getDesc(), caller);
                }
            }
        }
        return index;
    }

    private static void link(Map<String, List<MethodNode>> index, String callee, MethodNode caller) {
        var list = index.get(callee);
        if (list == null) index.put(callee, list = new ArrayList<>());
        if (list.isEmpty() || list.get(list.size() - 1) != caller) list.add(caller);
    }

    // ---- output ----

    /** Immutable copy of an entry, taken under the lock. Everything after the copy runs without the lock. */
    private record Row(String owner, String mixin, String handler, String annotation, boolean scoped,
                       Outcome outcome, List<String> events) {}

    /**
     * Lock discipline: callers of event/verify may hold Mixin's transformer lock, and any class load waits for it.
     * So nothing that can load a class (lambdas, sorting, file IO, mod lookup, Gson) may run while holding the
     * CompatReport lock. Under the lock only plain copying into preloaded types happens.
     */
    static void flush(boolean last) {
        List<Row> rows;
        synchronized (CompatReport.class) {
            if (!dirty && !last) return;
            dirty = false;
            rows = new ArrayList<>();
            for (var list : ENTRIES.values())
                for (var e : list)
                    rows.add(new Row(e.owner, e.mixin, e.handler, e.annotation, e.scoped, e.outcome, new ArrayList<>(e.events)));
        }
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);
        var json = render(rows, last, counts);
        Path path = path();
        try {
            Files.createDirectories(path.getParent());
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temp, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json),
                    StandardCharsets.UTF_8);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            if (last) LOG.warn("VULKANMOD_MIXIN_REPORT cannot write {}", path, e);
            return;
        }
        if (last) LOG.info("VULKANMOD_MIXIN_REPORT path={} outcomes={}", path, counts);
    }

    private static JsonObject render(List<Row> rows, boolean last, Map<Outcome, Integer> counts) {
        // Problems first: UNMATCHED, NOT_MERGED, then anything with events, then the rest.
        rows.sort(Comparator.comparingInt((Row e) -> rank(e, last)).thenComparing(Row::owner)
                .thenComparing(Row::mixin).thenComparing(Row::handler));
        var entries = new JsonArray();
        int repaired = 0, candidates = 0, errors = 0;
        for (var e : rows) {
            var outcome = last && e.outcome() == Outcome.PENDING && !e.mixin().isEmpty() ? Outcome.UNVERIFIED : e.outcome();
            if (!e.mixin().isEmpty()) counts.merge(outcome, 1, Integer::sum);
            var row = new JsonObject();
            row.addProperty("outcome", e.mixin().isEmpty() ? "-" : outcome.name());
            row.addProperty("owner", e.owner().replace('/', '.'));
            row.addProperty("mod", e.mixin().isEmpty() ? "" : mod(e.mixin()));
            row.addProperty("mixin", e.mixin());
            row.addProperty("handler", e.handler());
            row.addProperty("annotation", e.annotation());
            row.addProperty("overlapsVulkanMod", e.scoped());
            var events = new JsonArray();
            for (var text : e.events()) {
                events.add(text);
                if (text.startsWith("REPAIR") || text.startsWith("ADJUST")) repaired++;
                else if (text.startsWith("CANDIDATE")) candidates++;
                else if (text.startsWith("ERROR")) errors++;
            }
            row.add("events", events);
            entries.add(row);
        }
        var summary = new JsonObject();
        counts.forEach((k, v) -> summary.addProperty(k.name(), v));
        summary.addProperty("repairs", repaired);
        summary.addProperty("unhandledChanges", candidates);
        summary.addProperty("errors", errors);
        var json = new JsonObject();
        json.addProperty("schema_version", 1);
        json.addProperty("written", Instant.now().toString());
        json.addProperty("final", last);
        json.add("summary", summary);
        json.add("entries", entries);
        return json;
    }

    private static int rank(Row e, boolean last) {
        if (e.outcome() == Outcome.UNMATCHED) return 0;
        if (e.outcome() == Outcome.NOT_MERGED) return 1;
        return e.events().isEmpty() ? 4 : (e.outcome() == Outcome.PENDING && !last ? 3 : 2);
    }

    private static String mod(String mixin) {
        var known = MODS.get(mixin);
        if (known != null) return known;
        if (mixin.startsWith("net.vulkanmod.")) return "vulkanmod";
        var files = sources == null ? null : sources.get();
        if (files == null) return "?"; // Mod list not published yet; retry on the next write.
        String found = "?";
        String path = mixin.replace('.', '/') + ".class";
        for (var file : files) {
            try {
                if (Files.exists(file.root().resolve(path))) {
                    found = String.join(",", file.ids());
                    break;
                }
            } catch (RuntimeException ignored) {}
        }
        MODS.put(mixin, found);
        return found;
    }

    private static Path path() {
        try {
            return net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("vulkanmod-mixin-compat.json");
        } catch (Throwable t) {
            return Path.of("logs", "vulkanmod-mixin-compat.json");
        }
    }

    private static String internal(String name) { return name.replace('.', '/'); }

    private static String dotted(String name) { return name.replace('/', '.'); }

    private static String simple(String desc) {
        int slash = desc.lastIndexOf('/');
        return slash < 0 ? desc : desc.substring(slash + 1, desc.length() - (desc.endsWith(";") ? 1 : 0));
    }
}
