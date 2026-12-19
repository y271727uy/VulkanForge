package net.vulkanmod.integration.mixincompat.analysis;

import net.vulkanmod.integration.mixincompat.analysis.MethodCallAnalyzer.Site;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ports the INVOKE/RETURN paths of DynamicInjectorOrdinalPatch, inherited calls and
 * ReplacedMethodCalls from Sinytra Adapter (MIT). Renamed calls require human review.
 */
public final class DynamicPatches {
    public enum Kind { ORDINAL, INHERITED, REPLACEMENT, AMBIGUOUS, MISSING }
    public record Change(Kind kind, String method, String target, int ordinal, String replacement,
                         int newOrdinal, int oldCount, int newCount, int opcode) {}

    private final ClassLookup clean;
    private final ClassLookup dirty;
    private final Map<String, List<Change>> cache = new ConcurrentHashMap<>();

    public DynamicPatches(Path clean, Path dirty) {
        this.clean = new ClassLookup(clean);
        this.dirty = new ClassLookup(dirty);
    }

    public boolean hasPair(String owner) {
        String name = owner.replace('.', '/');
        return clean.find(name) != null && dirty.find(name) != null;
    }

    public InstanceofPatch instanceOf(ClassNode target, String method, String call) {
        var a = clean.find(target.name);
        var saved = InstanceofPatch.find(a, dirty.find(target.name), method, call);
        var live = InstanceofPatch.find(a, target, method, call);
        return saved != null && saved.agrees(live) ? live : null;
    }

    public LocalVariablePatch local(String owner, String method, String descriptor, boolean ordinal, int value) {
        String name = owner.replace('.', '/');
        return LocalVariablePatch.compare(clean.find(name), dirty.find(name), method, descriptor, ordinal, value);
    }

    public MethodUpgrader.Wrapped wrapped(String owner, String method, org.objectweb.asm.Type type, int index, int ordinal) {
        String name = owner.replace('.', '/');
        return MethodUpgrader.wrapped(clean.find(name), dirty.find(name), method, type, index, ordinal);
    }

    public MethodUpgrader.Upgrade upgrade(ClassNode target, String method, String call, String handler, int index, boolean all) {
        var a = clean.find(target.name);
        var saved = MethodUpgrader.upgrade(a, dirty.find(target.name), method, call, handler, index, all);
        return saved != null && saved.equals(MethodUpgrader.upgrade(a, target, method, call, handler, index, all)) ? saved : null;
    }

    public CaptureLayout capture(ClassNode target, String method, String call) {
        var sites = captures(target, method, call, -1);
        return sites != null && sites.size() == 1 ? sites.get(0) : null;
    }

    public List<CaptureLayout> captures(ClassNode target, String method, String call, int ordinal) {
        return captures(target, method, call, ordinal, CaptureLayout.Slice.FULL);
    }

    public List<CaptureLayout> captures(ClassNode target, String method, String call, int ordinal,
                                        CaptureLayout.Slice slice) {
        var a = clean.find(target.name);
        if (a == null) return null;
        var saved = CaptureLayout.compareAll(a, dirty.find(target.name), method, call, ordinal, slice);
        if (saved == null) return null;
        var actual = CaptureLayout.compareAll(a, target, method, call, ordinal, slice);
        if (actual == null || saved.size() != actual.size()) return null;
        for (int i = 0; i < actual.size(); i++)
            if (!saved.get(i).after().agrees(actual.get(i).after())) return null;
        return actual;
    }

    public int slicedOrdinal(ClassNode target, String method, String call, int ordinal, CaptureLayout.Slice slice) {
        var baseline = clean.find(target.name);
        int saved = slicedOrdinal(baseline, dirty.find(target.name), method, call, ordinal, slice);
        return saved >= 0 && saved == slicedOrdinal(baseline, target, method, call, ordinal, slice) ? saved : -1;
    }

    // Mixin numbers occurrences inside the slice. Use the full method for context
    // and stack provenance, then translate the match back to a relative ordinal.
    public static int slicedOrdinal(ClassNode baseline, ClassNode target, String method, String call, int ordinal,
                                    CaptureLayout.Slice slice) {
        var a = MethodContext.resolve(baseline, method);
        var b = MethodContext.resolve(target, method);
        if (ordinal < 0 || a == null || b == null || !baseline.name.equals(target.name) ||
                !a.desc.equals(b.desc) || ((a.access ^ b.access) & Opcodes.ACC_STATIC) != 0) return -1;
        var original = slice.resolve(a);
        var merged = slice.resolve(b);
        if (original == null || merged == null || original.first() < 0 || merged.first() < 0 ||
                original.last() < original.first() || merged.last() < merged.first()) return -1;
        var before = new MethodContext.Index(a);
        var after = new MethodContext.Index(b);
        var left = before.group(call).stream().filter(s -> s.position() >= original.first() &&
                s.position() <= original.last()).toList();
        var right = after.group(call).stream().filter(s -> s.position() >= merged.first() &&
                s.position() <= merged.last()).toList();
        if (ordinal >= left.size() || left.size() == right.size()) return -1;
        var source = left.get(ordinal);
        if (before.candidates(source).stream().filter(left::contains).count() != 1) return -1;
        var hits = after.candidates(source).stream().filter(right::contains).toList();
        if (hits.size() != 1) return -1;
        var oldFrames = MethodCallAnalyzer.frames(baseline.name, a);
        var newFrames = MethodCallAnalyzer.frames(target.name, b);
        if (oldFrames == null || newFrames == null || !MethodCallAnalyzer.sameInputs(source,
                oldFrames[source.position()], newFrames[hits.get(0).position()])) return -1;
        return right.indexOf(hits.get(0));
    }

    public List<Change> changes(String owner, String method) {
        String internal = owner.replace('.', '/');
        return cache.computeIfAbsent(internal + "#" + method, ignored ->
                compare(clean.find(internal), dirty.find(internal), method, dirty));
    }

    public static List<Change> compare(ClassNode baseline, ClassNode target, String method) {
        return compare(baseline, target, method, new ClassLookup());
    }

    private static List<Change> compare(ClassNode baseline, ClassNode target, String method, ClassLookup hierarchy) {
        if (baseline == null || target == null || !baseline.name.equals(target.name)) return List.of();
        var a = MethodContext.resolve(baseline, method);
        var b = MethodContext.resolve(target, method);
        if (a == null || b == null || !a.desc.equals(b.desc) ||
                ((a.access ^ b.access) & Opcodes.ACC_STATIC) != 0) return List.of();
        return analyze(new MethodContext(baseline.name, a, b, hierarchy));
    }

    public List<Change> inspect(String owner) {
        String internal = owner.replace('.', '/');
        var a = clean.find(internal);
        var b = dirty.find(internal);
        if (a == null || b == null) throw new IllegalArgumentException("Class missing from snapshot pair: " + owner);
        var result = new ArrayList<Change>();
        for (var method : a.methods) {
            String selector = method.name + method.desc;
            if (MethodContext.resolve(b, selector) == null) {
                result.add(new Change(Kind.MISSING, selector, "", -1, "", -1, 1, 0, -1));
            } else result.addAll(changes(internal, selector));
        }
        return result;
    }

    private static List<Change> analyze(MethodContext pair) {
        if (pair.original().instructions.size() == 0 ||
                MethodCallAnalyzer.sameAnchors(pair.original(), pair.transformed())) return List.of();
        var before = new MethodContext.Index(pair.original());
        var after = new MethodContext.Index(pair.transformed());
        if (before.sites.stream().noneMatch(s -> before.group(s.target()).size() != after.group(s.target()).size()))
            return List.of();
        var originalFrames = MethodCallAnalyzer.frames(pair.owner(), pair.original());
        var modifiedFrames = MethodCallAnalyzer.frames(pair.owner(), pair.transformed());
        var changes = new ArrayList<Change>();
        String selector = pair.original().name + pair.original().desc;
        for (var original : before.sites) {
            var group = before.group(original.target());
            var remaining = after.group(original.target());
            if (group.size() == remaining.size()) continue;
            boolean gone = remaining.isEmpty();
            var candidates = after.candidates(original).stream()
                    .filter(site -> gone || site.target().equals(original.target())).toList();
            boolean uniqueSource = before.candidates(original).stream()
                    .filter(site -> gone || site.target().equals(original.target())).count() == 1;
            if (candidates.isEmpty() && !original.target().isEmpty()) {
                Site neighbor = replacementBetweenCalls(original, before, after);
                if (neighbor != null) {
                    changes.add(new Change(Kind.REPLACEMENT, selector, original.target(), original.ordinal(),
                            neighbor.target(), neighbor.ordinal(), group.size(), after.group(neighbor.target()).size(), original.opcode()));
                    continue;
                }
            }
            if (!uniqueSource || candidates.size() != 1) {
                changes.add(new Change(candidates.isEmpty() ? Kind.MISSING : Kind.AMBIGUOUS, selector,
                        original.target(), original.ordinal(), "", -1, group.size(), remaining.size(), original.opcode()));
                continue;
            }
            Site found = candidates.get(0);
            boolean inputsMatch = originalFrames != null && modifiedFrames != null &&
                    MethodCallAnalyzer.sameInputs(original, originalFrames[original.position()], modifiedFrames[found.position()]);
            Kind kind;
            if (!gone) {
                if (original.ordinal() == found.ordinal()) continue;
                kind = inputsMatch ? Kind.ORDINAL : Kind.AMBIGUOUS;
            } else if (inputsMatch && group.size() == 1 && after.group(found.target()).size() == 1 &&
                    before.group(found.target()).isEmpty() && inherited(original, found, pair.hierarchy())) {
                kind = Kind.INHERITED;
            } else {
                kind = Kind.REPLACEMENT;
            }
            changes.add(new Change(kind, selector, original.target(), original.ordinal(), found.target(),
                    found.ordinal(), group.size(), after.group(found.target()).size(), original.opcode()));
        }
        return List.copyOf(changes);
    }

    // ReplacedMethodCalls fallback: only a single new call between two unchanged, unique
    // neighbors. Even a different descriptor/opcode is useful in a report, never for auto-apply.
    private static Site replacementBetweenCalls(Site site, MethodContext.Index before, MethodContext.Index after) {
        int i = before.sites.indexOf(site);
        if (i <= 0 || i + 1 >= before.sites.size()) return null;
        String left = before.sites.get(i - 1).target();
        String right = before.sites.get(i + 1).target();
        if (left.isEmpty() || right.isEmpty() || before.group(left).size() != 1 ||
                before.group(right).size() != 1 || after.group(left).size() != 1 || after.group(right).size() != 1)
            return null;
        int j = after.sites.indexOf(after.group(left).get(0));
        if (j + 2 >= after.sites.size() || !after.sites.get(j + 2).target().equals(right)) return null;
        var candidate = after.sites.get(j + 1);
        return !candidate.target().isEmpty() && before.group(candidate.target()).isEmpty() &&
                after.group(candidate.target()).size() == 1 ? candidate : null;
    }

    private static boolean inherited(Site source, Site destination, ClassLookup hierarchy) {
        if (source.opcode() != Opcodes.INVOKEVIRTUAL && source.opcode() != Opcodes.INVOKEINTERFACE) return false;
        var a = MethodQualifier.parse(source.target());
        var b = MethodQualifier.parse(destination.target());
        if (a == null || b == null || !a.name().equals(b.name()) || !a.descriptor().equals(b.descriptor()) ||
                a.owner().equals(b.owner())) return false;
        var search = new Hierarchy(hierarchy::find);
        var left = search.resolve(hierarchy.find(a.owner()), a.name(), a.descriptor());
        var right = search.resolve(hierarchy.find(b.owner()), b.name(), b.descriptor());
        return left != null && left.equals(right) && (left.access() & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0;
    }
}
