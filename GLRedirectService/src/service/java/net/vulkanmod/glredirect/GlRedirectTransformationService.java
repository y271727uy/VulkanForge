package net.vulkanmod.glredirect;

import net.vulkanmod.glredirect.earlydisplay.EarlyLoadingAnimation;
import cpw.mods.jarhandling.SecureJar;
import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.niofs.union.UnionFileSystem;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Automatic GL call-site redirection for every installed mod. Unlike a Forge JS coremod, whose targets must be
 * named up front, this service scans all mod files once FML has discovered them (transformers() runs after scan
 * completion) and targets each class that references GL. Whether a class is actually rewritten is decided by the
 * shared contract in {@link GlCallRewriter}: all of its GL sites must be covered.
 */
public final class GlRedirectTransformationService implements ITransformationService {
    public static final String DISABLED_FLAG = "vulkanmod.glRedirect.disabled";
    /** Set to false to rescan every mod file on every launch. */
    public static final String SCAN_CACHE_FLAG = "vulkanmod.glRedirect.scanCache";
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirect");
    private static final Set<String> SKIPPED_MODS = Set.of("minecraft", "forge");
    private static final String OWN_MOD = "vulkanmod";

    @Override
    public String name() {
        return "vulkanmod_gl_redirect";
    }

    @Override
    public void initialize(IEnvironment environment) {
    }

    @Override
    public void onLoad(IEnvironment env, Set<String> otherServices) {
        // Runs right after Forge opens its early window and before that window paints, so a configured animation
        // replaces the anvil from the first frame. Kept apart so a missing early-display class cannot fail the service.
        try {
            EarlyLoadingAnimation.start();
        } catch (Throwable t) {
            LOGGER.warn("Early loading animation unavailable", t);
        }
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List<ITransformer> transformers() {
        if (Boolean.getBoolean(DISABLED_FLAG)) {
            LOGGER.info("VULKANMOD_GL_REDIRECT_SCAN disabled");
            return List.of();
        }
        long start = System.nanoTime();
        GlRedirectRules rules;
        try {
            rules = GlRedirectRules.loadBundled();
        } catch (Exception e) {
            LOGGER.error("VULKANMOD_GL_REDIRECT_SCAN configuration rejected", e);
            return List.of();
        }
        LoadingModList modList = LoadingModList.get();
        if (modList == null) {
            LOGGER.error("VULKANMOD_GL_REDIRECT_SCAN no mod list available; nothing will be redirected");
            return List.of();
        }
        MigrationRules migration = null;
        if (Boolean.parseBoolean(System.getProperty("vulkanmod.mixinCompat.auto", "true"))) {
            try {
                migration = MigrationRules.bundled(modList.getModFiles().stream()
                        .map(info -> info.getFile().getSecureJar().getRootPath()).toList());
            } catch (Exception e) {
                LOGGER.error("VULKANMOD_TYPE_MIGRATION configuration rejected", e);
            }
        }
        GlCandidateScanner scanner = migration == null ? new GlCandidateScanner(rules)
                : new GlCandidateScanner(rules, migration.markers());
        GlScanCache cache = null;
        if (Boolean.parseBoolean(System.getProperty(SCAN_CACHE_FLAG, "true"))) {
            try {
                cache = GlScanCache.open(FMLPaths.GAMEDIR.get().resolve(".cache").resolve("vulkanmod").resolve("glredirect-scan.bin"),
                        migration == null ? Set.of() : migration.markers());
            } catch (RuntimeException e) {
                LOGGER.warn("VULKANMOD_GL_REDIRECT_SCAN cache unavailable", e);
            }
        }
        GlScanCache scanCache = cache;
        Set<String> typeCandidates = new LinkedHashSet<>();
        Map<String, Integer> typeSources = new LinkedHashMap<>();
        Set<String> candidates = new LinkedHashSet<>();
        List<GlCandidateScanner.Incomplete> incomplete = new ArrayList<>();
        Map<String, String> mixinExcluded = new LinkedHashMap<>();
        Map<String, Integer> excludedById = new LinkedHashMap<>();
        Map<String, Integer> sources = new TreeMap<>();
        int files = 0;
        int classes = 0;
        // Files are scanned in parallel (each scan only reads its own jar); results are merged below in mod-list
        // order, so candidates, mixin exclusions and log lines come out exactly as with a sequential scan.
        List<ModFileInfo> modFiles = modList.getModFiles();
        List<Scanned> scannedFiles = java.util.stream.IntStream.range(0, modFiles.size()).parallel()
                .mapToObj(i -> scanFile(scanner, rules, scanCache, modFiles.get(i), i)).toList();
        for (Scanned scanned : scannedFiles) {
            if (scanned == null) continue;
            Set<String> ids = scanned.ids();
            GlRedirectRules.Exclusion blacklisted = scanned.blacklisted();
            if (blacklisted != null) {
                // Blacklisted mods are never conversion candidates. Their files are still read for mixin annotations
                // only, so their own GL injection points elsewhere stay protected; no class of theirs is targeted.
                LOGGER.info("VULKANMOD_GL_REDIRECT_SCAN blacklisted mods={} exclusion={}", ids, blacklisted.id());
                excludedById.merge(blacklisted.id(), 1, Integer::sum);
            }
            if (scanned.error() != null) {
                // One unreadable file must not cost every other mod its redirection.
                LOGGER.error("VULKANMOD_GL_REDIRECT_SCAN failed for mods={}", ids, scanned.error());
                continue;
            }
            GlCandidateScanner.Result result = scanned.result();
            files++;
            sources.merge(scanned.source(), 1, Integer::sum);
            classes += result.classes();
            // Own classes are never targets, but own mixins still protect their GL injection points.
            if (!ids.contains(OWN_MOD) && blacklisted == null) {
                candidates.addAll(result.candidates());
                incomplete.addAll(result.incomplete());
                for (String type : result.typeCandidates()) {
                    if (typeCandidates.add(type)) typeSources.put(type, scanned.position());
                }
                if (!result.candidates().isEmpty()) {
                    LOGGER.debug("VULKANMOD_GL_REDIRECT_SCAN mods={} candidates={}", ids, result.candidates().size());
                }
            }
            result.mixinExcluded().forEach(mixinExcluded::putIfAbsent);
            result.excluded().values().forEach(id -> excludedById.merge(id, 1, Integer::sum));
        }
        for (Map.Entry<String, String> entry : mixinExcluded.entrySet()) {
            if (candidates.remove(entry.getKey())) {
                LOGGER.info("VULKANMOD_GL_REDIRECT_SCAN mixin-excluded class={} mixin={}", entry.getKey(), entry.getValue());
            }
        }
        int reported = 0;
        for (GlCandidateScanner.Incomplete entry : incomplete) {
            if (mixinExcluded.containsKey(entry.className())) continue;
            reported++;
            GlRedirectStats.incomplete(entry.unmapped());
            LOGGER.info("VULKANMOD_GL_REDIRECT class={} reason=incomplete unmapped={} unsupported_constant={} source=scan",
                    entry.className(), entry.unmapped(), entry.unsupported());
            // The compatibility backlog: implementing these signatures lets this class convert automatically.
            LOGGER.info("VULKANMOD_GL_REDIRECT_MISSING class={} signatures={}", entry.className(), entry.missing());
        }
        if (scanCache != null) {
            try {
                scanCache.save();
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("VULKANMOD_GL_REDIRECT_SCAN cache not saved", e);
            }
        }
        LOGGER.info("VULKANMOD_GL_REDIRECT_SCAN files={} sources={} classes={} candidates={} incomplete={} mixin_excluded={} excluded={} mappings={} ms={}",
                files, sources, classes, candidates.size(), reported, mixinExcluded.size(), excludedById, rules.mappingCount(),
                (System.nanoTime() - start) / 1_000_000);
        GlRedirectStats.scanned(candidates.size());
        typeCandidates.removeAll(mixinExcluded.keySet());
        Set<String> typeTargets = migration == null || typeCandidates.isEmpty() ? Set.of()
                : migrationTargets(migration, scannedFiles, typeCandidates, typeSources);
        LOGGER.info("VULKANMOD_TYPE_MIGRATION candidates={} targets={}", typeCandidates.size(), typeTargets.size());
        if (candidates.isEmpty() && typeTargets.isEmpty()) return List.of();
        return List.of(new GlRedirectTransformer(rules, candidates, migration, typeTargets));
    }

    /**
     * Type candidates only mention a migrated name; the ones whose migration really changes something become targets.
     * Deciding needs member headers from every mod, so the scan's file list first becomes a class index.
     */
    private static Set<String> migrationTargets(MigrationRules migration, List<Scanned> scannedFiles, Set<String> typeCandidates,
                                                Map<String, Integer> typeSources) {
        Map<Integer, List<String>> classes = new java.util.concurrent.ConcurrentHashMap<>();
        scannedFiles.parallelStream().filter(s -> s != null && s.error() == null).forEach(scanned -> {
            try {
                classes.put(scanned.position(), scanned.plainJar() != null
                        ? GlCandidateScanner.listJarClasses(scanned.plainJar(), scanned.filter())
                        : walkClasses(scanned.root()));
            } catch (IOException | RuntimeException e) {
                // Left unindexed: lookups probe this root directly, as before.
            }
        });
        migration.index(classes);
        Set<String> targets = new LinkedHashSet<>();
        for (String type : typeCandidates) {
            Path root = migration.roots().get(typeSources.get(type));
            try {
                var node = new org.objectweb.asm.tree.ClassNode();
                new org.objectweb.asm.ClassReader(Files.readAllBytes(root.resolve(type.replace('.', '/') + ".class"))).accept(node, 0);
                if (ClassMigration.rewrite(migration, node) != node) targets.add(type);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("VULKANMOD_TYPE_MIGRATION skipped class={}", type, e);
            }
        }
        return targets;
    }

    private static List<String> walkClasses(Path root) throws IOException {
        try (var walk = Files.walk(root)) {
            return walk.map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .filter(name -> name.endsWith(".class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()))
                    .toList();
        }
    }

    /**
     * @param source   how the result was obtained: cache, zip, nested or walk
     * @param position index in the mod-file list (and in the migration rules' roots)
     */
    private record Scanned(Set<String> ids, GlRedirectRules.Exclusion blacklisted, GlCandidateScanner.Result result,
                           String source, Exception error, int position, Path root, Path plainJar,
                           java.util.function.BiPredicate<String, String> filter) {
    }

    /** @return null for skipped mods (minecraft, forge) */
    private static Scanned scanFile(GlCandidateScanner scanner, GlRedirectRules rules, GlScanCache cache, ModFileInfo info, int position) {
        Set<String> ids = new LinkedHashSet<>();
        for (IModInfo mod : info.getMods()) ids.add(mod.getModId());
        if (ids.stream().anyMatch(SKIPPED_MODS::contains)) return null;
        GlRedirectRules.Exclusion blacklisted = rules.exclusionForMods(ids);
        Path root = null;
        Path plainJar = null;
        java.util.function.BiPredicate<String, String> filter = null;
        try {
            SecureJar jar = info.getFile().getSecureJar();
            root = jar.getRootPath();
            Path filePath = info.getFile().getFilePath();
            plainJar = plainJarFile(filePath, jar);
            Path nestedJar = plainJar == null ? nestedJarFile(filePath, jar) : null;
            if (plainJar != null || nestedJar != null) filter = ((UnionFileSystem) root.getFileSystem()).getFilesystemFilter();
            GlScanCache.Key key = cache == null ? null : cacheKey(plainJar, nestedJar);
            GlCandidateScanner.Result result = key == null ? null : cache.get(key);
            String source = "cache";
            if (result == null && plainJar != null) {
                result = scanner.scanJar(plainJar, filter);
                source = "zip";
            }
            if (result == null && nestedJar != null) {
                result = scanner.scanNestedJar(nestedJar, filter);
                source = "nested";
            }
            if (result != null && key != null && !source.equals("cache")) cache.put(key, result);
            if (result == null) {
                result = scanner.scan(root);
                source = "walk";
            }
            return new Scanned(ids, blacklisted, result, source, null, position, root, plainJar, filter);
        } catch (Exception e) {
            return new Scanned(ids, blacklisted, null, "error", e, position, root, plainJar, filter);
        }
    }

    /** Identity of a file's bytes: size and modification time on disk, size and CRC inside another jar. */
    private static GlScanCache.Key cacheKey(Path plainJar, Path nestedJar) {
        try {
            if (plainJar != null) {
                return new GlScanCache.Key(plainJar.toAbsolutePath().toString(), Files.size(plainJar),
                        Files.getLastModifiedTime(plainJar).toMillis());
            }
            if (nestedJar != null && Files.getAttribute(nestedJar, "zip:crc") instanceof Long crc) {
                return new GlScanCache.Key(nestedJar.toUri().toString(), Files.size(nestedJar), crc);
            }
        } catch (IOException | RuntimeException e) {
            // no stable identity: scan without the cache
        }
        return null;
    }

    /** A jar stored inside another jar (jar-in-jar): its own SecureJar is exactly that nested file. */
    private static Path nestedJarFile(Path filePath, SecureJar jar) {
        if (filePath == null || filePath.getFileSystem() == FileSystems.getDefault()) return null;
        if (!(jar.getRootPath().getFileSystem() instanceof UnionFileSystem union)) return null;
        Path primary = union.getPrimaryPath();
        if (primary == null || !primary.equals(filePath) || !Files.isRegularFile(filePath)) return null;
        return filePath;
    }

    /**
     * The jar file itself when the SecureJar is exactly that one plain jar on disk (every mods-folder jar); null otherwise
     * (directories in dev, jar-in-jar), which keeps the union file system walk. A path filter is fine: scanJar applies it.
     */
    private static Path plainJarFile(Path filePath, SecureJar jar) throws IOException {
        if (filePath == null || filePath.getFileSystem() != FileSystems.getDefault() || !Files.isRegularFile(filePath)) return null;
        if (!(jar.getRootPath().getFileSystem() instanceof UnionFileSystem union)) return null;
        Path primary = union.getPrimaryPath();
        if (primary == null || primary.getFileSystem() != FileSystems.getDefault()) return null;
        return Files.isSameFile(primary, filePath) ? filePath : null;
    }
}
