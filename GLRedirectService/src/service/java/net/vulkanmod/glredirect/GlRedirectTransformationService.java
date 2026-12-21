package net.vulkanmod.glredirect;

import net.vulkanmod.glredirect.earlydisplay.EarlyLoadingAnimation;
import cpw.mods.jarhandling.SecureJar;
import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.niofs.union.UnionFileSystem;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Automatic GL call-site redirection for every installed mod. Unlike a Forge JS coremod, whose targets must be
 * named up front, this service scans all mod files once FML has discovered them (transformers() runs after scan
 * completion) and targets each class that references GL. Whether a class is actually rewritten is decided by the
 * shared contract in {@link GlCallRewriter}: all of its GL sites must be covered.
 */
public final class GlRedirectTransformationService implements ITransformationService {
    public static final String DISABLED_FLAG = "vulkanmod.glRedirect.disabled";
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
                : new GlCandidateScanner(rules, migration::candidate);
        Set<String> typeCandidates = new LinkedHashSet<>();
        Set<String> candidates = new LinkedHashSet<>();
        Map<String, String> mixinExcluded = new LinkedHashMap<>();
        Map<String, Integer> excludedById = new LinkedHashMap<>();
        int files = 0;
        int classes = 0;
        int zipIndexed = 0;
        // Files are scanned in parallel (each scan only reads its own jar); results are merged below in mod-list
        // order, so candidates, mixin exclusions and log lines come out exactly as with a sequential scan.
        List<Scanned> scannedFiles = modList.getModFiles().parallelStream().map(info -> scanFile(scanner, rules, info)).toList();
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
            if (scanned.zipIndexed()) zipIndexed++;
            classes += result.classes();
            // Own classes are never targets, but own mixins still protect their GL injection points.
            if (!ids.contains(OWN_MOD) && blacklisted == null) {
                candidates.addAll(result.candidates());
                typeCandidates.addAll(result.typeCandidates());
            }
            result.mixinExcluded().forEach(mixinExcluded::putIfAbsent);
            result.excluded().values().forEach(id -> excludedById.merge(id, 1, Integer::sum));
            if (!result.candidates().isEmpty() && !ids.contains(OWN_MOD) && blacklisted == null) {
                LOGGER.debug("VULKANMOD_GL_REDIRECT_SCAN mods={} candidates={}", ids, result.candidates().size());
            }
        }
        for (Map.Entry<String, String> entry : mixinExcluded.entrySet()) {
            if (candidates.remove(entry.getKey())) {
                LOGGER.info("VULKANMOD_GL_REDIRECT_SCAN mixin-excluded class={} mixin={}", entry.getKey(), entry.getValue());
            }
        }
        LOGGER.info("VULKANMOD_GL_REDIRECT_SCAN files={} zip_indexed={} classes={} candidates={} mixin_excluded={} excluded={} mappings={} ms={}",
                files, zipIndexed, classes, candidates.size(), mixinExcluded.size(), excludedById, rules.mappingCount(),
                (System.nanoTime() - start) / 1_000_000);
        GlRedirectStats.scanned(candidates.size());
        typeCandidates.removeAll(mixinExcluded.keySet());
        LOGGER.info("VULKANMOD_TYPE_MIGRATION candidates={}", typeCandidates.size());
        if (candidates.isEmpty() && typeCandidates.isEmpty()) return List.of();
        return List.of(new GlRedirectTransformer(rules, candidates, migration, typeCandidates));
    }

    private record Scanned(Set<String> ids, GlRedirectRules.Exclusion blacklisted, GlCandidateScanner.Result result,
                           boolean zipIndexed, Exception error) {
    }

    /** @return null for skipped mods (minecraft, forge) */
    private static Scanned scanFile(GlCandidateScanner scanner, GlRedirectRules rules, ModFileInfo info) {
        Set<String> ids = new LinkedHashSet<>();
        for (IModInfo mod : info.getMods()) ids.add(mod.getModId());
        if (ids.stream().anyMatch(SKIPPED_MODS::contains)) return null;
        GlRedirectRules.Exclusion blacklisted = rules.exclusionForMods(ids);
        try {
            SecureJar jar = info.getFile().getSecureJar();
            Path plainJar = plainJarFile(info.getFile().getFilePath(), jar);
            GlCandidateScanner.Result result = plainJar != null
                    ? scanner.scanJar(plainJar, ((UnionFileSystem) jar.getRootPath().getFileSystem()).getFilesystemFilter())
                    : null;
            boolean zipIndexed = result != null;
            if (result == null) result = scanner.scan(jar.getRootPath());
            return new Scanned(ids, blacklisted, result, zipIndexed, null);
        } catch (Exception e) {
            return new Scanned(ids, blacklisted, null, false, e);
        }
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
