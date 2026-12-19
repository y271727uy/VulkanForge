package net.vulkanmod.glredirect;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Finds every class in a mod file that references GL, without loading or executing anything. Mixin classes whose
 * bytes reference GL mark their targets as excluded: Mixin applies after ModLauncher transformers, so rewriting a
 * GL call that a mixin uses as an injection point would make that mixin fail to apply.
 */
public final class GlCandidateScanner {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String MIXIN_PSEUDO_TARGETS = "targets";

    /**
     * @param candidates    dotted GL targets (not excluded, not mixins)
     * @param typeCandidates ordinary classes selected independently by type or member rules
     * @param mixinExcluded dotted target class name -> mixin class that references GL
     * @param excluded      dotted class names that reference GL but fall under an exclusion -> exclusion id
     */
    public record Result(Set<String> candidates, Map<String, String> mixinExcluded, Map<String, String> excluded, int classes, Set<String> typeCandidates) {
    }

    private final java.util.function.Predicate<String> typeFilter;
    private final GlRedirectRules rules;
    private final List<String> gsmSelectors;

    public GlCandidateScanner(GlRedirectRules rules) {
        this(rules, text -> false);
    }

    GlCandidateScanner(GlRedirectRules rules, java.util.function.Predicate<String> typeFilter) {
        this.typeFilter = typeFilter;
        this.rules = rules;
        this.gsmSelectors = List.copyOf(rules.glStateManagerNames());
    }

    public Result scan(Path root) throws IOException {
        Set<String> candidates = new LinkedHashSet<>();
        Map<String, String> mixinExcluded = new LinkedHashMap<>();
        Map<String, String> excluded = new LinkedHashMap<>();
        Set<String> typeCandidates = new LinkedHashSet<>();
        int classes = 0;
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(path -> path.toString().endsWith(".class")).toList();
        }
        for (Path file : files) {
            String relative = root.relativize(file).toString().replace('\\', '/');
            // Multi-release overlays and module descriptors are not ordinary loadable classes for this purpose.
            if (relative.startsWith("META-INF/") || relative.endsWith("module-info.class")) continue;
            classes++;
            scanClass(Files.readAllBytes(file), candidates, mixinExcluded, excluded, typeCandidates);
        }
        return new Result(candidates, mixinExcluded, excluded, classes, typeCandidates);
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
        Set<String> candidates = new LinkedHashSet<>();
        Map<String, String> mixinExcluded = new LinkedHashMap<>();
        Map<String, String> excluded = new LinkedHashMap<>();
        Set<String> typeCandidates = new LinkedHashSet<>();
        int classes = 0;
        try (ZipFile zip = new ZipFile(jarFile.toFile())) {
            List<? extends ZipEntry> entries = zip.stream().toList();
            for (ZipEntry entry : entries) {
                if (!isPlainEntryName(entry.getName())) return null;
            }
            for (ZipEntry entry : entries) {
                String relative = entry.getName();
                if (entry.isDirectory() || !relative.endsWith(".class")) continue;
                if (relative.startsWith("META-INF/") || relative.endsWith("module-info.class")) continue;
                if (!visible.test(relative)) continue;
                classes++;
                byte[] bytes;
                try (var in = zip.getInputStream(entry)) {
                    bytes = in.readAllBytes();
                }
                scanClass(bytes, candidates, mixinExcluded, excluded, typeCandidates);
            }
        }
        return new Result(candidates, mixinExcluded, excluded, classes, typeCandidates);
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

    /** Classifies one class file; public for isolated tests. */
    public void scanClass(byte[] bytes, Set<String> candidates, Map<String, String> mixinExcluded, Map<String, String> excluded) {
        scanClass(bytes, candidates, mixinExcluded, excluded, new LinkedHashSet<>());
    }

    private void scanClass(byte[] bytes, Set<String> candidates, Map<String, String> mixinExcluded,
                           Map<String, String> excluded, Set<String> typeCandidates) {
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        boolean gl = referencesGl(text);
        boolean migrate = typeFilter.test(text);
        if (!gl && !migrate) return;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        String dotted = node.name.replace('/', '.');
        AnnotationNode mixin = mixinAnnotation(node);
        if (mixin != null) {
            if (gl) for (String target : mixinTargets(mixin)) mixinExcluded.putIfAbsent(target, dotted);
            return;
        }
        GlRedirectRules.Exclusion exclusion = rules.exclusionFor(dotted);
        if (exclusion != null) {
            excluded.put(dotted, exclusion.id());
            return;
        }
        if (gl) candidates.add(dotted);
        if (migrate) typeCandidates.add(dotted);
    }

    /** Constant-pool text prefilter: GL owners, or GlStateManager together with a mapped method name. */
    boolean referencesGl(byte[] bytes) {
        // Class/UTF8 constants for ASCII names are byte-identical in modified UTF-8, so ISO-8859-1 is lossless here.
        return referencesGl(new String(bytes, StandardCharsets.ISO_8859_1));
    }

    private boolean referencesGl(String text) {
        if (text.contains(GlRedirectRules.GL_PREFIX)) return true;
        if (!text.contains(GlRedirectRules.GL_STATE_MANAGER)) return false;
        for (String name : gsmSelectors) {
            if (text.contains(name)) return true;
        }
        return false;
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
