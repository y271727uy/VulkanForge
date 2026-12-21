package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.ExtensionAnnotationAdjust;
import com.bawnorton.mixinsquared.ext.ExtensionRegistrar;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches.Change;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * One snapshot per transformation, not per class name. PREINJECT sees merged methods,
 * but no injector has written its callbacks yet. postApply is observation only.
 */
public final class LiveSnapshots implements IExtension {
    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");
    // A failed transformation need not reach postApply. Values must not retain the live ClassNode.
    private static final Map<ClassNode, Snapshot> ACTIVE = Collections.synchronizedMap(new WeakHashMap<>());
    private final Path dump;
    private final DynamicPatches manual;

    private final RedirectMappings redirects;

    private final MemberMappings members;
    private final ImpactIndex impact;
    /** Filled by StaticMixinAdjuster. Other targets only serialize if MemberMappings asks for a baseline. */
    private final Set<String> demand;

    private LiveSnapshots(Path dump, DynamicPatches manual, RedirectMappings redirects, MemberMappings members,
                          ImpactIndex impact, Set<String> demand) {
        this.demand = demand;
        this.impact = impact;
        this.members = members;
        this.redirects = redirects;
        this.manual = manual;
        this.dump = dump;
    }

    static void install(DynamicPatches pair, RedirectMappings redirects, MemberMappings members, ImpactIndex impact,
                        Set<String> demand) {
        RepairPoints.register(pair == null);
        if (pair != null) {
            ExtensionRegistrar.register(new LiveSnapshots(null, pair, redirects, members, impact, demand));
            return;
        }
        String root = System.getProperty("vulkanmod.mixinCompat.dumpDir");
        Path directory = null;
        if (root != null && !root.isBlank()) {
            try {
                directory = Files.createTempDirectory(Files.createDirectories(Path.of(root)), "session-");
            } catch (IOException | RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT cannot enable export", e);
            }
        }
        ExtensionRegistrar.register(new LiveSnapshots(directory, null, redirects, members, impact, demand));
        LOG.info("VULKANMOD_MIXIN_SNAPSHOT mode=automatic export={}", directory);
    }

    @Override public boolean checkActive(MixinEnvironment environment) { return true; }

    @Override public void preApply(ITargetClassContext context) {
        var target = context.getClassNode();
        if (!impact.owner(target.name)) return;
        var snapshot = new Snapshot(dump, manual, redirects);
        try {
            if (demand.contains(target.name) || !adjusterFirst()) snapshot.capture(target);
        } catch (RuntimeException e) {
            LOG.warn("VULKANMOD_MIXIN_SNAPSHOT skipped baseline {}", target.name, e);
            return;
        }
        ACTIVE.put(target, snapshot);
        if (manual == null || manual.hasPair(target.name)) members.apply(context, snapshot.restore, () -> {
            try {
                snapshot.capture(target);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT skipped baseline {}", target.name, e);
            }
        });
    }

    private record Order(List<IExtension> active, boolean adjusterFirst) {}
    private volatile Order order;

    /**
     * demand is filled by MixinSquared's ExtensionAnnotationAdjust in its own preApply. MixinSquared moves its
     * extensions to the front in its config plugin's getMixins, and later registrations are appended, so it
     * runs first. Verify instead of relying on that; capture every candidate if it ever stops holding.
     */
    private boolean adjusterFirst() {
        List<IExtension> active;
        try {
            var transformer = (IMixinTransformer) MixinEnvironment.getDefaultEnvironment().getActiveTransformer();
            active = transformer.getExtensions().getActiveExtensions();
        } catch (RuntimeException e) {
            return false;
        }
        var cached = order;
        if (cached != null && cached.active == active) return cached.adjusterFirst;
        int adjuster = -1, self = -1;
        for (int i = 0; i < active.size(); i++) {
            if (adjuster < 0 && active.get(i) instanceof ExtensionAnnotationAdjust) adjuster = i;
            if (active.get(i) == this) self = i;
        }
        boolean first = adjuster >= 0 && adjuster < self;
        if (!first) LOG.warn("VULKANMOD_MIXIN_SNAPSHOT annotation adjuster index={} snapshots index={}, " +
                "capturing every candidate", adjuster, self);
        order = new Order(active, first);
        return first;
    }

    @Override public void postApply(ITargetClassContext context) {
        var target = context.getClassNode();
        var snapshot = ACTIVE.remove(target);
        if (snapshot == null) return;
        snapshot.restore.forEach(Runnable::run);
        if (snapshot.baseline != null) {
            LOG.debug("VULKANMOD_MIXIN_SNAPSHOT class={} analyzedMethods={}", target.name, snapshot.changes.size());
            snapshot.save("post", target);
        }
    }

    /**
     * MixinProcessor calls export for every extension once the target is fully transformed, whether or not class
     * export is enabled. MixinExtras applies its late injectors (WrapOperation, ModifyExpressionValue, ...) and
     * WrapMethod in its own postApply, which may run after ours, so verification has to wait until here.
     */
    @Override public void export(MixinEnvironment environment, String name, boolean force, ClassNode node) {
        try {
            CompatReport.verify(node);
        } catch (RuntimeException e) {
            LOG.warn("VULKANMOD_MIXIN_REPORT verification failed class={}", node.name, e);
        }
    }

    private static byte[] bytes(ClassNode node) {
        var writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    static final class Snapshot {
        private final List<Runnable> restore = new java.util.ArrayList<>();
        // Taken before the first change to the target. Never needed in manual replay mode.
        private byte[] original;
        private final Path directory;
        private final Map<String, List<Change>> changes = new HashMap<>();
        private ClassNode baseline;

        final DynamicPatches manual;
        final RedirectMappings redirects;

        Snapshot(Path directory, DynamicPatches manual, RedirectMappings redirects) {
            this.redirects = redirects;
            this.manual = manual;
            this.directory = directory;
        }

        synchronized void capture(ClassNode target) {
            if (manual == null && original == null) original = bytes(target);
        }

        synchronized ClassNode baseline(ClassNode target) {
            if (baseline == null) {
                if (original == null) throw new IllegalStateException("No baseline captured for " + target.name);
                var node = new ClassNode();
                new ClassReader(original).accept(node, ClassReader.SKIP_FRAMES);
                baseline = node;
                save("clean", target);
                save("dirty", target);
            }
            return baseline;
        }

        synchronized List<Change> compare(ClassNode target, String method) {
            return changes.computeIfAbsent(method, selector -> DynamicPatches.compare(baseline(target), target, selector));
        }

        void save(String phase, ClassNode target) {
            if (directory == null || !target.name.matches("[\\w$/]+") || target.name.startsWith("/")) return;
            try {
                Path path = directory.resolve(phase).resolve(target.name + ".class");
                Files.createDirectories(path.getParent());
                Files.write(path, phase.equals("clean") ? original : bytes(target));
            } catch (IOException | RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT export failed class={} phase={}", target.name, phase, e);
            }
        }
    }

    /** The transformation an injection point belongs to, as RepairPoints sees it. */
    record Active(ClassNode target, Snapshot snapshot) {
        DynamicPatches manual() { return snapshot.manual; }
        RedirectMappings redirects() { return snapshot.redirects; }
        ClassNode baseline() { return snapshot.baseline(target); }
        List<Change> compare(String method) { return snapshot.compare(target, method); }
    }

    /**
     * MixinTargetContext is in a non-exported package on Forge. The merged handler's identity distinguishes nested
     * or concurrent transformations even when the binary names are equal. Null outside a tracked transformation.
     */
    static Active active(InjectionPointData data) {
        String owner = data.getMixin().getTargetClassRef();
        var handler = data.getMethod();
        synchronized (ACTIVE) {
            for (var entry : ACTIVE.entrySet()) {
                var node = entry.getKey();
                if (owner.equals(node.name) && node.methods.contains(handler)) return new Active(node, entry.getValue());
            }
        }
        return null;
    }
}
