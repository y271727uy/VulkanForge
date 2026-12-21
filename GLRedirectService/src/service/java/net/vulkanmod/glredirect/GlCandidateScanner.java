package net.vulkanmod.glredirect;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Finds every class in a mod file that references GL, without loading or executing anything, and decides there and
 * then whether the call-site contract can rewrite it. Only classes that will really change become transformer
 * targets: ModLauncher re-parses and re-writes every targeted class with COMPUTE_FRAMES whether or not a transformer
 * touches it, which costs time and can fail on classes whose optional dependencies are absent.
 * Mixin classes whose bytes reference GL mark their targets as excluded: Mixin applies after ModLauncher transformers,
 * so rewriting a GL call that a mixin uses as an injection point would make that mixin fail to apply.
 */
public final class GlCandidateScanner {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String MIXIN_PSEUDO_TARGETS = "targets";

    /** A class with GL sites the compatibility layer does not cover yet; it stays untouched. */
    public record Incomplete(String className, int unmapped, int unsupported, List<String> missing) {
    }

    /**
     * @param candidates     dotted classes the GL contract rewrites completely (not excluded, not mixins)
     * @param mixinExcluded  dotted target class name -> mixin class that references GL
     * @param excluded       dotted class names that reference GL but fall under an exclusion -> exclusion id
     * @param typeCandidates ordinary classes selected independently by type or member rules (decided later: the
     *                       migration resolves members across mod files)
     * @param incomplete     GL classes left untouched, with their missing signatures
     */
    public record Result(Set<String> candidates, Map<String, String> mixinExcluded, Map<String, String> excluded, int classes,
                         Set<String> typeCandidates, List<Incomplete> incomplete) {
    }

    private final GlRedirectRules rules;
    private final GlCallRewriter rewriter;
    private final List<String> gsmSelectors;
    private final List<String> typeMarkers;

    public GlCandidateScanner(GlRedirectRules rules) {
        this(rules, List.of());
    }

    /** @param typeMarkers constant-pool substrings that make a class a type-migration candidate */
    GlCandidateScanner(GlRedirectRules rules, Collection<String> typeMarkers) {
        this.rules = rules;
        this.rewriter = new GlCallRewriter(rules);
        this.gsmSelectors = List.copyOf(rules.glStateManagerNames());
        this.typeMarkers = List.copyOf(typeMarkers);
    }

    private final class Collector {
        final Set<String> candidates = new LinkedHashSet<>();
        final Map<String, String> mixinExcluded = new LinkedHashMap<>();
        final Map<String, String> excluded = new LinkedHashMap<>();
        final Set<String> typeCandidates = new LinkedHashSet<>();
        final List<Incomplete> incomplete = new ArrayList<>();
        int classes;

        void add(byte[] bytes) {
            classes++;
            scanClass(bytes, this);
        }

        Result result() {
            return new Result(candidates, mixinExcluded, excluded, classes, typeCandidates, List.copyOf(incomplete));
        }
    }

    public Result scan(Path root) throws IOException {
        Collector collector = new Collector();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(path -> path.toString().endsWith(".class")).toList();
        }
        for (Path file : files) {
            String relative = root.relativize(file).toString().replace('\\', '/');
            // Multi-release overlays and module descriptors are not ordinary loadable classes for this purpose.
            if (relative.startsWith("META-INF/") || relative.endsWith("module-info.class")) continue;
            collector.add(Files.readAllBytes(file));
        }
        return collector.result();
    }

    /**
     * Same result as {@link #scan(Path)} on the root of a SecureJar that wraps exactly this jar file with this path
     * filter (FML gives every mod jar one, normally {@code (root, p) -> true}; it is applied per entry exactly as the
     * union file system does, so a directory it rejects hides everything below it),
     * but read straight from the zip index: walking the union file system reads every entry's attributes from its
     * local header, which made this scan the slowest part of launch. Returns null when an entry name is one the union
     * file system would normalise (absolute, empty or dot segments, backslashes); the caller then uses {@link #scan(Path)}.
     */
    public Result scanJar(Path jarFile, BiPredicate<String, String> pathFilter) throws IOException {
        PathFilterCheck visible = new PathFilterCheck(jarFile, pathFilter);
        Collector collector = new Collector();
        try (ZipFile zip = new ZipFile(jarFile.toFile())) {
            List<? extends ZipEntry> entries = zip.stream().toList();
            for (ZipEntry entry : entries) {
                if (!isPlainEntryName(entry.getName())) return null;
            }
            for (ZipEntry entry : entries) {
                if (!isScannedEntry(entry, visible)) continue;
                try (var in = zip.getInputStream(entry)) {
                    collector.add(in.readAllBytes());
                }
            }
        }
        return collector.result();
    }

    /**
     * The same scan for a jar nested in another jar (jar-in-jar), from the nested jar's bytes: the union file system
     * over such a jar is the slowest path there is. Returns null when the stream is not a plain, duplicate-free zip,
     * and the caller falls back to {@link #scan(Path)}.
     */
    public Result scanNestedJar(Path jarFile, BiPredicate<String, String> pathFilter) throws IOException {
        PathFilterCheck visible = new PathFilterCheck(jarFile, pathFilter);
        Collector collector = new Collector();
        Set<String> names = new HashSet<>();
        try (InputStream raw = Files.newInputStream(jarFile); ZipInputStream zip = new ZipInputStream(raw)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (!isPlainEntryName(entry.getName()) || !names.add(entry.getName())) return null;
                if (isScannedEntry(entry, visible)) collector.add(zip.readAllBytes());
            }
        } catch (java.util.zip.ZipException e) {
            return null;
        }
        return collector.result();
    }

    private static boolean isScannedEntry(ZipEntry entry, PathFilterCheck visible) {
        String relative = entry.getName();
        if (entry.isDirectory() || !relative.endsWith(".class")) return false;
        if (relative.startsWith("META-INF/") || relative.endsWith("module-info.class")) return false;
        return visible.test(relative);
    }

    /** Class names (internal form) a SecureJar over this jar file would serve, from the zip index alone. */
    static List<String> listJarClasses(Path jarFile, BiPredicate<String, String> pathFilter) throws IOException {
        PathFilterCheck visible = new PathFilterCheck(jarFile, pathFilter);
        List<String> classes = new ArrayList<>();
        try (ZipFile zip = new ZipFile(jarFile.toFile())) {
            for (ZipEntry entry : zip.stream().toList()) {
                String name = entry.getName();
                if (!entry.isDirectory() && name.endsWith(".class") && isPlainEntryName(name) && visible.test(name)) {
                    classes.add(name.substring(0, name.length() - ".class".length()));
                }
            }
        }
        return classes;
    }

    /** Mirrors UnionFileSystem.testFilter for a jar base path: entry without leading '/', directories with trailing '/'. */
    static final class PathFilterCheck {
        private final BiPredicate<String, String> filter;
        private final String base;
        private final Map<String, Boolean> dirs = new java.util.HashMap<>();

        PathFilterCheck(Path basePath, BiPredicate<String, String> filter) {
            this.filter = filter;
            String b = basePath.toString().replace('\\', '/');
            this.base = b.length() > 1 && b.startsWith("/") ? b.substring(1) : b;
        }

        boolean test(String file) {
            if (filter == null) return true;
            for (int slash = file.indexOf('/'); slash > 0; slash = file.indexOf('/', slash + 1)) {
                String dir = file.substring(0, slash + 1);
                if (!dirs.computeIfAbsent(dir, d -> filter.test(d, base))) return false;
            }
            return filter.test(file, base);
        }
    }

    static boolean isPlainEntryName(String name) {
        if (name.isEmpty() || name.charAt(0) == '/' || name.indexOf('\\') >= 0 || name.contains("//")) return false;
        for (String segment : name.split("/")) {
            if (segment.equals(".") || segment.equals("..")) return false;
        }
        return true;
    }

    /** Classifies one class file into GL candidates (rewritable only), incomplete classes and exclusions; for tests. */
    public void scanClass(byte[] bytes, Set<String> candidates, Map<String, String> mixinExcluded, Map<String, String> excluded) {
        Collector collector = new Collector();
        scanClass(bytes, collector);
        candidates.addAll(collector.candidates);
        collector.mixinExcluded.forEach(mixinExcluded::putIfAbsent);
        excluded.putAll(collector.excluded);
    }

    private void scanClass(byte[] bytes, Collector out) {
        int hits = constantHits(bytes);
        boolean gl = (hits & GL) != 0;
        boolean migrate = (hits & TYPE) != 0;
        if (!gl && !migrate) return;
        ClassNode node = new ClassNode();
        // A GL class is decided here, so it needs its code; a type candidate only its header.
        new ClassReader(bytes).accept(node, gl ? ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES
                : ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        String dotted = node.name.replace('/', '.');
        AnnotationNode mixin = mixinAnnotation(node);
        if (mixin != null) {
            if (gl) for (String target : mixinTargets(mixin)) out.mixinExcluded.putIfAbsent(target, dotted);
            return;
        }
        GlRedirectRules.Exclusion exclusion = rules.exclusionFor(dotted);
        if (exclusion != null) {
            out.excluded.put(dotted, exclusion.id());
            return;
        }
        if (migrate) out.typeCandidates.add(dotted);
        if (!gl) return;
        GlCallRewriter.Result result = rewriter.rewrite(node);
        switch (result.outcome()) {
            case REWRITTEN -> out.candidates.add(dotted);
            case INCOMPLETE -> out.incomplete.add(new Incomplete(dotted, result.unmapped(), result.unsupported(), result.missing()));
            case NO_GL -> {
            }
        }
    }

    private static final int GL = 1;
    private static final int TYPE = 2;

    /** Constant-pool text prefilter: GL owners, or GlStateManager together with a mapped method name. */
    boolean referencesGl(byte[] bytes) {
        return (constantHits(bytes) & GL) != 0;
    }

    /**
     * Class/UTF8 constants for ASCII names are byte-identical in modified UTF-8, so ISO-8859-1 is lossless here.
     * Searching the whole file this way is measured 4-5x faster than walking the constant pool by hand: the copy is
     * cheap and {@link String#contains} on Latin-1 text is a vectorised intrinsic.
     */
    private int constantHits(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        int hits = 0;
        if (text.contains(GlRedirectRules.GL_PREFIX)) hits |= GL;
        else if (text.contains(GlRedirectRules.GL_STATE_MANAGER)) {
            for (String name : gsmSelectors) {
                if (text.contains(name)) {
                    hits |= GL;
                    break;
                }
            }
        }
        for (String marker : typeMarkers) {
            if (text.contains(marker)) {
                hits |= TYPE;
                break;
            }
        }
        return hits;
    }

    static AnnotationNode mixinAnnotation(ClassNode node) {
        for (List<AnnotationNode> annotations : List.of(
                node.invisibleAnnotations == null ? List.<AnnotationNode>of() : node.invisibleAnnotations,
                node.visibleAnnotations == null ? List.<AnnotationNode>of() : node.visibleAnnotations)) {
            for (AnnotationNode annotation : annotations) {
                if (MIXIN.equals(annotation.desc)) return annotation;
            }
        }
        return null;
    }

    private static List<String> mixinTargets(AnnotationNode mixin) {
        List<String> targets = new ArrayList<>();
        if (mixin.values == null) return targets;
        for (int i = 0; i + 1 < mixin.values.size(); i += 2) {
            Object name = mixin.values.get(i);
            Object value = mixin.values.get(i + 1);
            if (!(value instanceof List<?> items)) continue;
            for (Object item : items) {
                if ("value".equals(name) && item instanceof Type type) {
                    targets.add(type.getClassName());
                } else if (MIXIN_PSEUDO_TARGETS.equals(name) && item instanceof String target) {
                    targets.add(target.replace('/', '.'));
                }
            }
        }
        return targets;
    }
}
