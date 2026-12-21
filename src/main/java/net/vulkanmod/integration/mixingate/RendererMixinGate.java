package net.vulkanmod.integration.mixingate;

import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFile;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.service.MixinService;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * Under the Vulkan backend Embeddium's renderer and Oculus do not run. Mixins that only make sense while they run are
 * cancelled by structure rather than by mod name:
 * <ol>
 *     <li>Their own mixins (those in mixin packages inside their mod file). Embeddium keeps only
 *     {@link #EMBEDDIUM_KEPT}, the hook that opens its video settings screen, which VulkanMod still uses.</li>
 *     <li>Other mods' mixins into their classes: any Oculus class; Embeddium classes outside {@link #EMBEDDIUM_LIVE}.</li>
 *     <li>Other mods' mixins that depend on a cancelled mixin: a MixinSquared {@code @TargetHandler} on it, or a cast,
 *     instanceof or call through a type only a cancelled mixin supplies (its duck or accessor interface), which would
 *     fail at run time with ClassCastException or AbstractMethodError.</li>
 * </ol>
 * MixinSquared asks per target class at application time, so the type set for rule 3 is built once, up front.
 */
final class RendererMixinGate {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModRendererGate");
    private static final String EMBEDDIUM = "embeddium";
    private static final String OCULUS = "oculus";
    private static final String TARGET_HANDLER = "Lcom/bawnorton/mixinsquared/TargetHandler;";
    /** Embeddium mixin package, relative to its mixin root, still applied under Vulkan. */
    private static final String EMBEDDIUM_KEPT = "features.gui.hooks.settings.";
    /** Embeddium classes in use under Vulkan: its settings screen, option API, events and config. */
    private static final List<String> EMBEDDIUM_LIVE = List.of(
            "me.jellysquid.mods.sodium.client.SodiumClientMod",
            "me.jellysquid.mods.sodium.client.gui.",
            "me.jellysquid.mods.sodium.client.util.",
            "org.embeddedt.embeddium.client.gui.",
            "org.embeddedt.embeddium.gui.",
            "org.embeddedt.embeddium.api.");
    private static final List<String> EMBEDDIUM_API_RENDERER = List.of(
            "org.embeddedt.embeddium.api.render.",
            "org.embeddedt.embeddium.api.model.");

    private record Renderer(String modId, ModFile file, List<String> mixinPackages) {
    }

    private final Predicate<String> cancelledElsewhere;
    private final Map<String, String> verdicts = new ConcurrentHashMap<>();
    private final Map<String, Boolean> owned = new ConcurrentHashMap<>();
    private final Set<String> suppliedTypes = ConcurrentHashMap.newKeySet();
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private volatile boolean ready;
    private Renderer embeddium;
    private Renderer oculus;

    /** @param cancelledElsewhere mixins the name-based rules cancel, for @TargetHandler dependencies on them */
    RendererMixinGate(Predicate<String> cancelledElsewhere) {
        this.cancelledElsewhere = cancelledElsewhere;
    }

    /** Why the mixin is cancelled, or null to keep it. */
    String reason(List<String> targets, String mixin) {
        init();
        String verdict = this.verdicts.get(mixin);
        if (verdict == null) {
            try {
                verdict = compute(targets, mixin);
            } catch (RuntimeException e) {
                LOGGER.warn("VULKANMOD_RENDERER_GATE check failed mixin={}", mixin, e);
                verdict = null;
            }
            verdict = verdict == null ? "" : verdict;
            this.verdicts.put(mixin, verdict);
        }
        return verdict.isEmpty() ? null : verdict;
    }

    /** Logs where these rules and the former name-based ones disagree, once per mixin. */
    void compare(String mixin, boolean legacy, String reason) {
        if (!this.reported.add(mixin)) return;
        if (legacy && reason == null) {
            LOGGER.warn("VULKANMOD_RENDERER_GATE legacy-only mixin={}", mixin);
        } else if (!legacy && reason != null) {
            LOGGER.info("VULKANMOD_RENDERER_GATE new-only mixin={} reason={}", mixin, reason);
        } else if (reason != null) {
            LOGGER.info("VULKANMOD_RENDERER_GATE cancel mixin={} reason={}", mixin, reason);
        }
    }

    private String compute(List<String> targets, String mixin) {
        if (mixin.startsWith("net.vulkanmod.")) return null;
        int own = ownership(mixin);
        if (own == CANCEL_OWN) return pkgOf(this.oculus, mixin).isEmpty() ? "Embeddium mixin" : "Oculus mixin";
        if (own == KEEP_OWN) return null;
        for (String target : targets) {
            if (owns(this.oculus, target)) return "targets Oculus class " + target;
            if (owns(this.embeddium, target) && !embeddiumLive(target)) return "targets Embeddium renderer class " + target;
        }
        return dependency(mixin);
    }

    private static final int NOT_OWN = 0, CANCEL_OWN = 1, KEEP_OWN = 2;

    private int ownership(String mixin) {
        if (!pkgOf(this.oculus, mixin).isEmpty()) return CANCEL_OWN;
        String pkg = pkgOf(this.embeddium, mixin);
        if (pkg.isEmpty()) return NOT_OWN;
        return mixin.startsWith(pkg + EMBEDDIUM_KEPT) ? KEEP_OWN : CANCEL_OWN;
    }

    private static String pkgOf(Renderer renderer, String mixin) {
        if (renderer == null) return "";
        for (String pkg : renderer.mixinPackages()) {
            if (mixin.startsWith(pkg)) return pkg;
        }
        return "";
    }

    private static boolean embeddiumLive(String target) {
        for (String prefix : EMBEDDIUM_API_RENDERER) {
            if (target.startsWith(prefix)) return false;
        }
        for (String prefix : EMBEDDIUM_LIVE) {
            if (target.startsWith(prefix)) return true;
        }
        return false;
    }

    private String dependency(String mixin) {
        ClassNode node;
        try {
            node = MixinService.getService().getBytecodeProvider().getClassNode(mixin);
        } catch (Exception | LinkageError e) {
            return null;
        }
        for (MethodNode method : node.methods) {
            String handler = targetHandler(method.visibleAnnotations);
            if (handler == null) handler = targetHandler(method.invisibleAnnotations);
            if (handler != null && (ownership(handler) == CANCEL_OWN || this.cancelledElsewhere.test(handler))) {
                return "@TargetHandler on cancelled mixin " + handler;
            }
            if (method.instructions == null) continue;
            for (AbstractInsnNode insn : method.instructions) {
                String type = null;
                if (insn instanceof TypeInsnNode t && (t.getOpcode() == Opcodes.CHECKCAST || t.getOpcode() == Opcodes.INSTANCEOF)) {
                    type = t.desc;
                } else if (insn instanceof MethodInsnNode call) {
                    type = call.owner;
                }
                if (type != null && this.suppliedTypes.contains(type)) {
                    return "uses " + type.replace('/', '.') + ", supplied only by a cancelled mixin";
                }
            }
        }
        return null;
    }

    private static String targetHandler(List<AnnotationNode> annotations) {
        if (annotations == null) return null;
        for (AnnotationNode annotation : annotations) {
            if (!TARGET_HANDLER.equals(annotation.desc) || annotation.values == null) continue;
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if ("mixin".equals(annotation.values.get(i)) && annotation.values.get(i + 1) instanceof String name) {
                    return name.replace('/', '.');
                }
            }
        }
        return null;
    }

    private boolean owns(Renderer renderer, String className) {
        if (renderer == null) return false;
        int nested = className.indexOf('$');
        String outer = (nested > 0 ? className.substring(0, nested) : className).replace('/', '.');
        return this.owned.computeIfAbsent(renderer.modId() + '|' + outer,
                key -> exists(renderer.file(), outer.replace('.', '/') + ".class"));
    }

    private static boolean exists(ModFile file, String path) {
        try {
            return Files.exists(file.findResource(path));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void init() {
        if (this.ready) return;
        synchronized (this) {
            if (this.ready) return;
            try {
                this.embeddium = renderer(EMBEDDIUM);
                this.oculus = renderer(OCULUS);
                collectSuppliedTypes(this.embeddium, true);
                collectSuppliedTypes(this.oculus, false);
                LOGGER.info("VULKANMOD_RENDERER_GATE embeddium={} oculus={} suppliedTypes={}",
                        this.embeddium == null ? "absent" : this.embeddium.mixinPackages(),
                        this.oculus == null ? "absent" : this.oculus.mixinPackages(), this.suppliedTypes.size());
            } catch (RuntimeException | LinkageError e) {
                LOGGER.warn("VULKANMOD_RENDERER_GATE setup failed; only name-based rules apply", e);
            }
            this.ready = true;
        }
    }

    private static Renderer renderer(String modId) {
        LoadingModList mods = FMLLoader.getLoadingModList();
        ModFileInfo info = mods == null ? null : mods.getModFileById(modId);
        if (info == null) return null;
        ModFile file = info.getFile();
        List<String> packages = new ArrayList<>();
        for (String config : mixinConfigs(file)) {
            String pkg = mixinPackage(file, config);
            if (pkg == null || pkg.isEmpty()) continue;
            if (!pkg.endsWith(".")) pkg += ".";
            if (!packages.contains(pkg)) packages.add(pkg);
        }
        return new Renderer(modId, file, List.copyOf(packages));
    }

    /**
     * Mixin config files of a mod: the manifest's MixinConfigs, plus registered configs whose file lives in the jar
     * (selected configs leave Mixins.getConfigs(), so the manifest is the main source).
     */
    private static Set<String> mixinConfigs(ModFile file) {
        Set<String> configs = new LinkedHashSet<>();
        try (InputStream in = Files.newInputStream(file.findResource("META-INF/MANIFEST.MF"))) {
            String value = new Manifest(in).getMainAttributes().getValue("MixinConfigs");
            if (value != null) {
                for (String name : value.split(",")) {
                    if (!name.isBlank()) configs.add(name.trim());
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("VULKANMOD_RENDERER_GATE no manifest in {}", file.getFileName(), e);
        }
        for (var config : Mixins.getConfigs()) {
            String name = config.getName();
            if (name != null && exists(file, name)) configs.add(name);
        }
        return configs;
    }

    private static String mixinPackage(ModFile file, String config) {
        try (Reader reader = Files.newBufferedReader(file.findResource(config))) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) return null;
            JsonElement pkg = root.getAsJsonObject().get("package");
            return pkg != null && pkg.isJsonPrimitive() ? pkg.getAsString() : null;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("VULKANMOD_RENDERER_GATE cannot read {} in {}", config, file.getFileName(), e);
            return null;
        }
    }

    /** Mixin class names and the renderer's own interfaces they implement: only a cancelled mixin supplies these. */
    private void collectSuppliedTypes(Renderer renderer, boolean embeddium) {
        if (renderer == null) return;
        for (String pkg : renderer.mixinPackages()) {
            Path dir = renderer.file().findResource(pkg.substring(0, pkg.length() - 1).replace('.', '/'));
            if (!Files.exists(dir)) continue;
            try (Stream<Path> walk = Files.walk(dir)) {
                for (Path path : (Iterable<Path>) walk.filter(p -> p.toString().endsWith(".class"))::iterator) {
                    String relative = dir.relativize(path).toString().replace('\\', '/');
                    String name = pkg + relative.substring(0, relative.length() - ".class".length()).replace('/', '.');
                    if (embeddium && name.startsWith(pkg + EMBEDDIUM_KEPT)) continue;
                    this.suppliedTypes.add(name.replace('.', '/'));
                    for (String itf : new ClassReader(Files.readAllBytes(path)).getInterfaces()) {
                        if (owns(renderer, itf)) this.suppliedTypes.add(itf);
                    }
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("VULKANMOD_RENDERER_GATE cannot scan {} in {}", pkg, renderer.modId(), e);
            }
        }
    }
}
