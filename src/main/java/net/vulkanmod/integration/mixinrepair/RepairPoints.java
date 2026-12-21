package net.vulkanmod.integration.mixinrepair;

import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.injection.InjectionPoint;
import org.spongepowered.asm.mixin.injection.points.BeforeInvoke;
import org.spongepowered.asm.mixin.injection.points.BeforeReturn;
import org.spongepowered.asm.mixin.injection.points.MethodHead;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;

import java.util.List;

/**
 * Every VULKANMOD injection point. The adjuster (and MemberMappings) only mark an injector; the repair itself
 * waits until Mixin resolves the point, because only then is the merged target, with VulkanMod's changes, known.
 * Each point finds the live transformation through {@link LiveSnapshots#active} and hands it to its repair class.
 * Mixin instantiates these classes reflectively, so they and this holder stay public.
 */
public final class RepairPoints {
    static final String LOCAL = "VULKANMOD:VM_LOCAL";
    static final String INVOKE = "VULKANMOD:VM_INVOKE";
    static final String RETURN = "VULKANMOD:VM_RETURN";
    private static final String NAMESPACE = "VULKANMOD";
    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");

    private RepairPoints() {}

    /** @param live automatic mode; VM_LOCAL, VM_INVOKE and VM_RETURN are only produced there. */
    static void register(boolean live) {
        InjectionPoint.register(OverwriteGuard.Merged.class, NAMESPACE);
        InjectionPoint.register(CaptureHead.class, NAMESPACE);
        InjectionPoint.register(ExtraHead.class, NAMESPACE);
        InjectionPoint.register(TypeCheckHead.class, NAMESPACE);
        InjectionPoint.register(UpgradeHead.class, NAMESPACE);
        InjectionPoint.register(RedirectHead.class, NAMESPACE);
        if (!live) return;
        InjectionPoint.register(LocalHead.class, NAMESPACE);
        InjectionPoint.register(Invoke.class, NAMESPACE);
        InjectionPoint.register(Return.class, NAMESPACE);
    }

    @InjectionPoint.AtCode(value = "VM_CAPTURE", namespace = NAMESPACE)
    public static final class CaptureHead extends MethodHead {
        public CaptureHead(InjectionPointData data) {
            super(data);
            var active = LiveSnapshots.active(data);
            if (active == null) return;
            var target = active.target();
            try {
                if (CaptureRepair.apply(data, target, active.manual(), active::baseline)) {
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

    @InjectionPoint.AtCode(value = "VM_INSTANCEOF", namespace = NAMESPACE)
    public static final class TypeCheckHead extends MethodHead {
        public TypeCheckHead(InjectionPointData data) {
            super(data);
            var active = LiveSnapshots.active(data);
            if (active == null) return;
            try {
                InstanceofRepair.resolve(data, active.target(), active.manual(), active::baseline);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT instanceof analysis failed class={}", active.target().name, e);
                CompatReport.event(active.target(), data, "ERROR instanceof " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_EXTRA", namespace = NAMESPACE)
    public static final class ExtraHead extends MethodHead {
        public ExtraHead(InjectionPointData data) {
            super(data);
            var active = LiveSnapshots.active(data);
            if (active == null) return;
            try {
                ExtraInjectors.resolve(data, active.target(), active.manual(), active::baseline);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT extra injector analysis failed class={}", active.target().name, e);
                CompatReport.event(active.target(), data, "ERROR extra " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_REDIRECT", namespace = NAMESPACE)
    public static final class RedirectHead extends MethodHead {
        public RedirectHead(InjectionPointData data) {
            super(data);
            var active = LiveSnapshots.active(data);
            if (active != null && "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;"
                    .equals(data.getParent().desc)) RedirectWrapper.rewrite(active.target(), data.getMethod(),
                            data.getParent(), active.redirects(), data.get("vmMethod", ""),
                            data.get("vmKind", ""), data.get("vmCall", ""), data.get("vmOpcode", -1));
        }
    }

    @InjectionPoint.AtCode(value = "VM_UPGRADE", namespace = NAMESPACE)
    public static final class UpgradeHead extends MethodHead {
        public UpgradeHead(InjectionPointData data) {
            super(data);
            var active = LiveSnapshots.active(data);
            if (active == null) return;
            String method = data.get("vmMethod", "");
            try {
                InvocationUpgrade.resolve(data, active.target(), active.manual(), active::baseline);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT upgrade failed class={} method={}", active.target().name, method, e);
                CompatReport.event(active.target(), data, "ERROR upgrade method=" + method + " " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_LOCAL", namespace = NAMESPACE)
    public static final class LocalHead extends MethodHead {
        public LocalHead(InjectionPointData data) {
            super(data);
            var active = LiveSnapshots.active(data);
            if (active == null) return;
            String method = data.get("vmMethod", "");
            try {
                LocalRepair.resolve(data, active.target(), active::baseline);
            } catch (RuntimeException e) {
                LOG.warn("VULKANMOD_MIXIN_SNAPSHOT local analysis failed class={} method={}", active.target().name, method, e);
                CompatReport.event(active.target(), data, "ERROR local method=" + method + " " + e);
            }
        }
    }

    @InjectionPoint.AtCode(value = "VM_INVOKE", namespace = NAMESPACE)
    public static final class Invoke extends BeforeInvoke {
        public Invoke(InjectionPointData data) { super(moved(data, "INVOKE")); }
    }

    @InjectionPoint.AtCode(value = "VM_RETURN", namespace = NAMESPACE)
    public static final class Return extends BeforeReturn {
        public Return(InjectionPointData data) { super(moved(data, "RETURN")); }
    }

    /** VM_INVOKE / VM_RETURN: the original point, with its ordinal or owner moved to where VulkanMod put the call. */
    private static InjectionPointData moved(InjectionPointData data, String type) {
        var active = LiveSnapshots.active(data);
        if (active == null) return data;
        var target = active.target();
        String method = data.get("vmMethod", "");
        String call = data.get("vmCall", "");
        try {
            if (method.contains(",")) {
                var kind = ChangeMatch.Handler.valueOf(data.get("vmHandler", ""));
                Integer next = ChangeMatch.consistent(method, m -> ChangeMatch.movedOrdinal(
                        active.compare(m), call, data.getOrdinal(), kind, data.getMethod()));
                if (next == null) return data;
                return new InjectionPointData(data.getContext(), type, List.of(), data.get("target", ""),
                        data.getSlice(), next, data.getOpcode(), data.getId());
            }
            for (var change : active.compare(method)) {
                if (!change.target().equals(call) || change.ordinal() != Math.max(0, data.getOrdinal())) continue;
                var handler = ChangeMatch.Handler.valueOf(data.get("vmHandler", ""));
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
