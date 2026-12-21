package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.ExtensionAnnotationAdjust;
import com.bawnorton.mixinsquared.ext.ExtensionRegistrar;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches.Change;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import net.vulkanmod.integration.mixinrepair.analysis.MethodUpgrader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.injection.InjectionPoint;
import org.spongepowered.asm.mixin.injection.points.BeforeInvoke;
import org.spongepowered.asm.mixin.injection.points.BeforeReturn;
import org.spongepowered.asm.mixin.injection.points.MethodHead;
import org.spongepowered.asm.util.Annotations;
import net.vulkanmod.integration.mixinrepair.analysis.LocalVariablePatch;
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
import java.util.WeakHashMap;

/**
 * One snapshot per transformation, not per class name. PREINJECT sees merged methods,
 * but no injector has written its callbacks yet. postApply is observation only.
 */
public final class LiveSnapshots implements IExtension {
    static final String LOCAL = "VULKANMOD:VM_LOCAL";
    static final String INVOKE = "VULKANMOD:VM_INVOKE";
    static final String RETURN = "VULKANMOD:VM_RETURN";
    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");
    // A failed transformation need not reach postApply. Values must not retain the live ClassNode.
    private static final Map<ClassNode, Snapshot> ACTIVE = Collections.synchronizedMap(new WeakHashMap<>());
    private final Path dump;
    private final DynamicPatches manual;

    private final RedirectMappings redirects;

    private final MemberMappings members;
    /** Filled by StaticMixinAdjuster. Other targets only serialize if MemberMappings asks for a baseline. */
    private final java.util.Set<String> demand;

    private LiveSnapshots(Path dump, DynamicPatches manual, RedirectMappings redirects, MemberMappings members,
                          java.util.Set<String> demand) {
        this.demand = demand;
        this.members = members;
        this.redirects = redirects;
        this.manual = manual;
        this.dump = dump;
    }

    static void install(DynamicPatches pair, RedirectMappings redirects, MemberMappings members,
                        java.util.Set<String> demand) {

        InjectionPoint.register(OverwriteGuard.Merged.class, "VULKANMOD");
        InjectionPoint.register(CaptureHead.class, "VULKANMOD");
        InjectionPoint.register(ExtraHead.class, "VULKANMOD");
        InjectionPoint.register(TypeCheckHead.class, "VULKANMOD");
        InjectionPoint.register(UpgradeHead.class, "VULKANMOD");
        InjectionPoint.register(RedirectHead.class, "VULKANMOD");
        if (pair != null) {
            ExtensionRegistrar.register(new LiveSnapshots(null, pair, redirects, members, demand));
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
        InjectionPoint.register(LocalHead.class, "VULKANMOD");
        InjectionPoint.register(Invoke.class, "VULKANMOD");
        InjectionPoint.register(Return.class, "VULKANMOD");
        ExtensionRegistrar.register(new LiveSnapshots(directory, null, redirects, members, demand));
        LOG.info("VULKANMOD_MIXIN_SNAPSHOT mode=automatic export={}", directory);
    }

    @Override public boolean checkActive(MixinEnvironment environment) { return true; }

    @Override public void preApply(ITargetClassContext context) {
        var target = context.getClassNode();
        if (!members.impact.owner(target.name)) return;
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

    private static final class Snapshot {
        private final List<Runnable> restore = new java.util.ArrayList<>();
        // Taken before the first change to the target. Never needed in manual replay mode.
        private byte[] original;
        private final Path directory;
        private final Map<String, List<Change>> changes = new HashMap<>();
        private ClassNode baseline;

        private final DynamicPatches manual;

        private final RedirectMappings redirects;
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

    @InjectionPoint.AtCode(value = "VM_CAPTURE", namespace = "VULKANMOD")
    public static final class CaptureHead extends MethodHead {
        public CaptureHead(InjectionPointData data) {
            super(data);
            var target = activeTarget(data);
            if (target == null) return;
            var snapshot = ACTIVE.get(target);
            if (snapshot == null) return;
            try {
                if (CaptureRepair.apply(data, target, snapshot.manual, () -> snapshot.baseline(target))) {
                    LOG.info("VULKANMOD_MIXIN_REPAIR capture owner={} mixin={} handler={}",
                            target.name, data.getMixin().getClassRef(), data.getMethod().name);
                    CompatReport.event(target, data, "REPAIR capture");
                }
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT capture analysis failed class={}", target.name, e);
                CompatReport.event(target, data, "ERROR capture " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_INSTANCEOF", namespace = "VULKANMOD")
    public static final class TypeCheckHead extends MethodHead {
        public TypeCheckHead(InjectionPointData data) {
            super(data);
            var target = activeTarget(data);
            if (target == null) return;
            var snapshot = ACTIVE.get(target);
            if (snapshot == null) return;
            try {
                InstanceofRepair.resolve(data, target, snapshot.manual, () -> snapshot.baseline(target));
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT instanceof analysis failed class={}", target.name, e);
                CompatReport.event(target, data, "ERROR instanceof " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_EXTRA", namespace = "VULKANMOD")
    public static final class ExtraHead extends MethodHead {
        public ExtraHead(InjectionPointData data) {
            super(data);
            var target = activeTarget(data);
            if (target == null) return;
            var snapshot = ACTIVE.get(target);
            if (snapshot == null) return;
            try {
                ExtraInjectors.resolve(data, target, snapshot.manual, () -> snapshot.baseline(target));
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT extra injector analysis failed class={}", target.name, e);
                CompatReport.event(target, data, "ERROR extra " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_REDIRECT", namespace = "VULKANMOD")
    public static final class RedirectHead extends MethodHead {
        public RedirectHead(InjectionPointData data) {
            super(data);
            var owner = activeTarget(data);
            if (owner != null && "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;"
                    .equals(data.getParent().desc)) RedirectWrapper.rewrite(owner, data.getMethod(), data.getParent(),
                            ACTIVE.get(owner).redirects, data.get("vmMethod", ""),
                            data.get("vmKind", ""), data.get("vmCall", ""), data.get("vmOpcode", -1));
        }
    }

    @InjectionPoint.AtCode(value = "VM_UPGRADE", namespace = "VULKANMOD")
    public static final class UpgradeHead extends MethodHead {
        public UpgradeHead(InjectionPointData data) {
            super(data);
            var target = activeTarget(data);
            if (target == null) return;
            var snapshot = ACTIVE.get(target);
            if (snapshot == null) return;
            String method = data.get("vmMethod", "");
            String call = data.get("vmCall", "");
            var handler = data.getMethod();
            var parent = data.getParent();
            boolean wrap = parent.desc.endsWith("/WrapOperation;");
            boolean all = wrap || parent.desc.endsWith("/ModifyArgs;");
            List<AnnotationNode> points = wrap ? Annotations.getValue(parent, "at", true) :
                    List.of(Annotations.<AnnotationNode>getValue(parent, "at"));
            if (points.size() != 1) return;
            AnnotationNode at = points.get(0);
            int index = Annotations.getValue(parent, "index", -1);
            try {
                if (call.isEmpty()) {
                    int ordinal = Annotations.getValue(parent, "ordinal", -1);
                    var plan = StaticMixinAdjuster.consistent(method, m -> MethodUpgrader.wrapped(
                            snapshot.baseline(target), target, m, data.getMethodReturnType(), index, ordinal));
                    if (plan == null) return;
                    // InjectionInfo already selected ModifyVariable. Target its only direct load.
                    Annotations.setValue(at, "value", "LOAD");
                } else {
                    var plan = StaticMixinAdjuster.consistent(method, m -> snapshot.manual == null ?
                            MethodUpgrader.upgrade(snapshot.baseline(target), target, m, call, handler.desc, index, all) :
                            snapshot.manual.upgrade(target, m, call, handler.desc, index, all));
                    if (plan == null) return;
                    if (all) {
                        if (!InvocationUpgrade.install(target, handler, plan, call, wrap)) return;
                    } else if (!plan.forward().isEmpty()) {
                        var slots = new java.util.ArrayList<Integer>();
                        int slot = (handler.access & org.objectweb.asm.Opcodes.ACC_STATIC) == 0 ? 1 : 0;
                        for (var type : plan.arguments()) {
                            slots.add(slot);
                            slot += type.getSize();
                        }
                        if (!ParameterBridge.install(target, handler, plan.arguments(),
                                plan.forward().stream().map(slots::get).toList())) return;
                    }
                    if (!all) Annotations.setValue(parent, "index", plan.index());
                    Annotations.setValue(at, "value", "INVOKE");
                    Annotations.setValue(at, "target", plan.target());
                    Annotations.setValue(at, "remap", false);
                    Annotations.setValue(at, "args", List.of());
                }
                LOG.info("VULKANMOD_MIXIN_REPAIR upgrade owner={} method={} handler={}", target.name, method, handler.name);
                CompatReport.event(target, data, "REPAIR upgrade method=" + method + (call.isEmpty() ? "" : " call=" + call));
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT upgrade failed class={} method={}", target.name, method, e);
                CompatReport.event(target, data, "ERROR upgrade method=" + method + " " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_LOCAL", namespace = "VULKANMOD")
    public static final class LocalHead extends MethodHead {
        public LocalHead(InjectionPointData data) {
            super(data);
            var target = activeTarget(data);
            if (target == null) return;
            var snapshot = ACTIVE.get(target);
            var parent = data.getParent();
            if (snapshot == null || parent == null ||
                    !"Lorg/spongepowered/asm/mixin/injection/ModifyVariable;".equals(parent.desc)) return;
            String method = data.get("vmMethod", "");
            try {
                int ordinal = Annotations.getValue(parent, "ordinal", -1);
                int index = Annotations.getValue(parent, "index", -1);
                if ((ordinal >= 0) == (index >= 0)) return;
                String key = ordinal >= 0 ? "ordinal" : "index";
                var change = StaticMixinAdjuster.consistent(method, m -> LocalVariablePatch.compare(
                        snapshot.baseline(target), target, m, data.getMethodReturnType().getDescriptor(),
                        ordinal >= 0, Math.max(ordinal, index)));
                if (change == null) return;
                Annotations.setValue(parent, key, change.after());
                LOG.info("VULKANMOD_MIXIN_REPAIR mode=live owner={} method={} mixin={} {}={}",
                        target.name, method, data.getMixin().getClassRef(), key, change);
                CompatReport.event(target, data, "REPAIR local method=" + method + " " + key + "=" + change);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT local analysis failed class={} method={}", target.name, method, e);
                CompatReport.event(target, data, "ERROR local method=" + method + " " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_INVOKE", namespace = "VULKANMOD")
    public static final class Invoke extends BeforeInvoke {
        public Invoke(InjectionPointData data) { super(resolve(data, "INVOKE")); }
    }

    @InjectionPoint.AtCode(value = "VM_RETURN", namespace = "VULKANMOD")
    public static final class Return extends BeforeReturn {
        public Return(InjectionPointData data) { super(resolve(data, "RETURN")); }
    }

    // MixinTargetContext is in a non-exported package on Forge. The merged handler's identity
    // distinguishes nested or concurrent transformations even when the binary names are equal.
    private static ClassNode activeTarget(InjectionPointData data) {
        String owner = data.getMixin().getTargetClassRef();
        var handler = data.getMethod();
        synchronized (ACTIVE) {
            for (var node : ACTIVE.keySet()) {
                if (owner.equals(node.name) && node.methods.contains(handler)) return node;
            }
        }
        return null;
    }

    private static InjectionPointData resolve(InjectionPointData data, String type) {
        var target = activeTarget(data);
        if (target == null) return data;
        var snapshot = ACTIVE.get(target);
        if (snapshot == null) return data;
        String method = data.get("vmMethod", "");
        String call = data.get("vmCall", "");
        try {
            if (method.contains(",")) {
                var kind = StaticMixinAdjuster.Handler.valueOf(data.get("vmHandler", ""));
                Integer next = StaticMixinAdjuster.consistent(method, m -> StaticMixinAdjuster.movedOrdinal(
                        snapshot.compare(target, m), call, data.getOrdinal(), kind, data.getMethod()));
                if (next == null) return data;
                return new InjectionPointData(data.getContext(), type, List.of(), data.get("target", ""),
                        data.getSlice(), next, data.getOpcode(), data.getId());
            }
            for (var change : snapshot.compare(target, method)) {
                if (!change.target().equals(call) || change.ordinal() != Math.max(0, data.getOrdinal())) continue;
                var handler = StaticMixinAdjuster.Handler.valueOf(data.get("vmHandler", ""));
                if (!handler.accepts(data.getMethod(), change)) return data;
                String selector = data.get("target", "");
                int ordinal = data.getOrdinal();
                if (change.kind() == DynamicPatches.Kind.ORDINAL && ordinal >= 0) {
                    ordinal = change.newOrdinal();
                } else if (change.kind() == DynamicPatches.Kind.INHERITED) {
                    selector = change.replacement();
                } else {
                    LOG.debug("VULKANMOD_MIXIN_CANDIDATE owner={} change={}", target.name, change);
                    CompatReport.event(target, data, "CANDIDATE method=" + method + " change=" + change);
                    return data;
                }
                LOG.info("VULKANMOD_MIXIN_REPAIR mode=live owner={} mixin={} change={}",
                        target.name, data.getMixin().getClassRef(), change);
                CompatReport.event(target, data, "REPAIR point method=" + method + " change=" + change);
                return new InjectionPointData(data.getContext(), type, List.of(), selector, data.getSlice(),
                        ordinal, data.getOpcode(), data.getId());
            }
        } catch (RuntimeException e) {
            LOG.warn("VULKANMOD_MIXIN_SNAPSHOT analysis failed class={} method={}", target.name, method, e);
            CompatReport.event(target, data, "ERROR point method=" + method + " " + e);
        }
        return data;
    }
}
