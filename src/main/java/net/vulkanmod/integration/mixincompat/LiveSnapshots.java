package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.ext.ExtensionRegistrar;
import net.vulkanmod.integration.mixincompat.analysis.DynamicPatches;
import net.vulkanmod.integration.mixincompat.analysis.DynamicPatches.Change;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import net.vulkanmod.integration.mixincompat.analysis.MethodUpgrader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.injection.InjectionPoint;
import org.spongepowered.asm.mixin.injection.points.BeforeInvoke;
import org.spongepowered.asm.mixin.injection.points.BeforeReturn;
import org.spongepowered.asm.mixin.injection.points.MethodHead;
import org.spongepowered.asm.util.Annotations;
import net.vulkanmod.integration.mixincompat.analysis.LocalVariablePatch;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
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

    private LiveSnapshots(Path dump, DynamicPatches manual, RedirectMappings redirects, MemberMappings members) {
        this.members = members;
        this.redirects = redirects;
        this.manual = manual;
        this.dump = dump;
    }

    static void install(DynamicPatches pair, RedirectMappings redirects, MemberMappings members) {

        InjectionPoint.register(CaptureHead.class, "VULKANMOD");
        InjectionPoint.register(ExtraHead.class, "VULKANMOD");
        InjectionPoint.register(TypeCheckHead.class, "VULKANMOD");
        InjectionPoint.register(UpgradeHead.class, "VULKANMOD");
        InjectionPoint.register(RedirectHead.class, "VULKANMOD");
        if (pair != null) {
            ExtensionRegistrar.register(new LiveSnapshots(null, pair, redirects, members));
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
        ExtensionRegistrar.register(new LiveSnapshots(directory, null, redirects, members));
        LOG.info("VULKANMOD_MIXIN_SNAPSHOT mode=automatic export={}", directory);
    }

    static boolean inScope(String name) {
        String owner = name.replace('/', '.');
        return owner.startsWith("net.minecraft.client.renderer.") || owner.startsWith("com.mojang.blaze3d.");
    }

    @Override public boolean checkActive(MixinEnvironment environment) { return true; }

    @Override public void preApply(ITargetClassContext context) {
        var target = context.getClassNode();
        if (!inScope(target.name)) return;
        try {
            ACTIVE.put(target, new Snapshot(manual == null ? bytes(target) : null, dump, manual, redirects));
        } catch (RuntimeException e) {
            LOG.warn("VULKANMOD_MIXIN_SNAPSHOT skipped baseline {}", target.name, e);
            return;
        }
        if (manual == null || manual.hasPair(target.name)) members.apply(context, ACTIVE.get(target).restore);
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

    @Override public void export(MixinEnvironment environment, String name, boolean force, ClassNode node) {}

    private static byte[] bytes(ClassNode node) {
        var writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static final class Snapshot {
        private final List<Runnable> restore = new java.util.ArrayList<>();
        private final byte[] original;
        private final Path directory;
        private final Map<String, List<Change>> changes = new HashMap<>();
        private ClassNode baseline;

        private final DynamicPatches manual;

        private final RedirectMappings redirects;
        Snapshot(byte[] original, Path directory, DynamicPatches manual, RedirectMappings redirects) {
            this.redirects = redirects;
            this.manual = manual;
            this.original = original;
            this.directory = directory;
        }

        synchronized ClassNode baseline(ClassNode target) {
            if (baseline == null) {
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
                if (CaptureRepair.apply(data, target, snapshot.manual, () -> snapshot.baseline(target)))
                    LOG.info("VULKANMOD_MIXIN_REPAIR capture owner={} mixin={} handler={}",
                            target.name, data.getMixin().getClassRef(), data.getMethod().name);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT capture analysis failed class={}", target.name, e);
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
            if (snapshot != null) InstanceofRepair.resolve(data, target, snapshot.manual, () -> snapshot.baseline(target));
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
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT upgrade failed class={} method={}", target.name, method, e);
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
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT local analysis failed class={} method={}", target.name, method, e);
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
                    return data;
                }
                LOG.info("VULKANMOD_MIXIN_REPAIR mode=live owner={} mixin={} change={}",
                        target.name, data.getMixin().getClassRef(), change);
                return new InjectionPointData(data.getContext(), type, List.of(), selector, data.getSlice(),
                        ordinal, data.getOpcode(), data.getId());
            }
        } catch (RuntimeException e) {
            LOG.warn("VULKANMOD_MIXIN_SNAPSHOT analysis failed class={} method={}", target.name, method, e);
        }
        return data;
    }
}
