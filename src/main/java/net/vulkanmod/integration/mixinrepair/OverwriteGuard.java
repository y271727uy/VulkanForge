package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.tools.AdjustableAnnotationNode;
import com.bawnorton.mixinsquared.adjuster.tools.type.MethodListAnnotationNode;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.InjectionPoint;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.mixin.injection.IInjectionPointContext;
import org.spongepowered.asm.util.Annotations;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Third-party injectors into methods that VulkanMod overwrites.
 * <p>
 * Mixin refuses any injection point inside a method that a mixin of higher or equal priority merged (an
 * {@code @Overwrite} is a merge), unless the point's {@code checkPriority} allows it. Only HEAD, RETURN and TAIL
 * allow it. The check runs before Mixin looks for the anchor, and it ignores {@code require}. So an INVOKE into an
 * overwritten method crashes the game whether or not the overwritten body still contains the call.
 * <p>
 * This does not special-case any mod. Every mid-method {@code @At} of an injector whose selector names an
 * overwritten method is replaced by {@link Merged}, which builds the original point (shift included) and lets
 * Mixin search the overwritten body like any other method:
 * <ul>
 *   <li>The anchor survived the overwrite: the injector applies, as if VulkanMod's priority were lower.</li>
 *   <li>The anchor is gone: nothing matches, and Mixin's own {@code require}/{@code expect} decide. With
 *       {@code require=0} the injector is skipped; otherwise Mixin reports a normal injection failure.</li>
 * </ul>
 * Either way the report records the rewrite and, when the anchor is gone, why.
 * <p>
 * {@code At.Shift} is applied by Mixin's own {@code Shift} wrapper, which does not forward {@code checkPriority}.
 * Hence the shift travels in the arguments and is applied inside {@link Merged}.
 */
final class OverwriteGuard {
    static final String POINT = "VULKANMOD:VM_MERGED";
    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");
    /** Points whose checkPriority already allows merged targets, plus our own. */
    private static final Set<String> ALLOWED = Set.of("HEAD", "RETURN", "TAIL", LiveSnapshots.RETURN, POINT);
    private static final String SHIFT = "Lorg/spongepowered/asm/mixin/injection/At$Shift;";

    private OverwriteGuard() {}

    static AdjustableAnnotationNode apply(ImpactIndex impact, List<String> classes, String mixin, MethodNode handler,
                                          AdjustableAnnotationNode annotation) {
        if (impact == null || annotation == null || classes.stream().noneMatch(impact::overwrites)) return annotation;
        var clone = new AnnotationNode(annotation.desc);
        annotation.accept(clone);
        AnnotationNode injector = clone;
        if (CaptureRepair.WRAPPER.equals(clone.desc) || clone.desc.endsWith("/FactoryRedirectWrapper;")) {
            injector = Annotations.getValue(clone, "original");
            if (injector == null) return annotation;
        }
        if (!injector.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") &&
                !injector.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) return annotation;

        String hit = overwritten(impact, classes, annotation, injector);
        if (hit == null) return annotation;

        int wrapped = 0;
        var points = new ArrayList<String>();
        for (var at : points(injector)) {
            String value = Annotations.getValue(at, "value", "");
            if (value.isEmpty() || ALLOWED.contains(value)) continue;
            points.add(value + describe(at));
            wrap(at, value);
            wrapped++;
        }
        if (wrapped == 0) return annotation;

        LOG.info("VULKANMOD_MIXIN_MERGED mixin={} handler={} method={} points={}", mixin, handler.name, hit, points);
        CompatReport.event("MERGED method=" + hit + " points=" + points);
        var result = AdjustableAnnotationNode.fromNode(clone);
        if (result instanceof MethodListAnnotationNode list && annotation instanceof MethodListAnnotationNode source)
            list.setRemapper(source.getRemapper());
        return result;
    }

    /** "owner selector" of the first selector naming an overwritten method, raw or through the refmap. */
    private static String overwritten(ImpactIndex impact, List<String> classes, AdjustableAnnotationNode annotation,
                                      AnnotationNode injector) {
        Set<String> selectors = new LinkedHashSet<>(Annotations.getValue(injector, "method", true));
        if (selectors.isEmpty()) return null;
        if (injector == annotation || injector.desc.equals(annotation.desc)) selectors.addAll(mapped(annotation));
        for (String owner : classes)
            for (String selector : selectors)
                if (impact.overwritten(owner, selector)) return owner.replace('/', '.') + "::" + selector;
        return null;
    }

    /** The refmap-resolved selectors, computed on a copy: applyRefmap mutates the node it runs on. */
    private static List<String> mapped(AdjustableAnnotationNode annotation) {
        if (!(annotation instanceof MethodListAnnotationNode list) || list.getRemapper() == null ||
                !annotation.<Boolean>get("remap").orElse(true)) return List.of();
        var clone = new AnnotationNode(annotation.desc);
        annotation.accept(clone);
        if (!(AdjustableAnnotationNode.fromNode(clone) instanceof MethodListAnnotationNode copy)) return List.of();
        copy.setRemapper(list.getRemapper());
        copy.applyRefmap();
        return copy.getMethod();
    }

    @SuppressWarnings("unchecked")
    private static List<AnnotationNode> points(AnnotationNode injector) {
        Object at = Annotations.getValue(injector, "at");
        if (at instanceof AnnotationNode single) return List.of(single);
        if (at instanceof List<?> list) return (List<AnnotationNode>) list;
        return List.of();
    }

    private static String describe(AnnotationNode at) {
        String target = Annotations.getValue(at, "target", "");
        return target.isEmpty() ? "" : " " + target;
    }

    private static void wrap(AnnotationNode at, String value) {
        At.Shift shift = Annotations.getValue(at, "shift", At.Shift.class, At.Shift.NONE);
        int by = Annotations.getValue(at, "by", 0);
        List<String> original = Annotations.getValue(at, "args", true);
        var args = new ArrayList<String>();
        args.add("vmPoint=" + value);
        args.add("vmShift=" + shift.name());
        args.add("vmBy=" + by);
        for (int i = 0; i < original.size(); i++) args.add("vmArg" + i + "=" + original.get(i));
        Annotations.setValue(at, "value", POINT);
        Annotations.setValue(at, "args", args);
        Annotations.setValue(at, "shift", new String[] {SHIFT, At.Shift.NONE.name()});
        Annotations.setValue(at, "by", 0);
    }

    /** The original injection point, without Mixin's priority veto. Target, ordinal, opcode, slice and id pass through. */
    @InjectionPoint.AtCode(value = "VM_MERGED", namespace = "VULKANMOD")
    public static final class Merged extends InjectionPoint {
        private final InjectionPoint input;
        private final InjectionPointData data;
        private final String original;

        public Merged(InjectionPointData data) {
            super(data);
            this.data = data;
            this.original = data.get("vmPoint", "");
            var args = new ArrayList<String>();
            for (int i = 0; ; i++) {
                String arg = data.get("vmArg" + i, (String) null);
                if (arg == null) break;
                args.add(arg);
            }
            this.input = InjectionPoint.parse(data.getContext(), original,
                    At.Shift.valueOf(data.get("vmShift", At.Shift.NONE.name())), data.get("vmBy", 0), args,
                    data.get("target", ""), data.getSlice(), data.getOrdinal(), data.getOpcode(), data.getId());
        }

        @Override
        public boolean checkPriority(int targetPriority, int mixinPriority) {
            return true;
        }

        @Override
        public RestrictTargetLevel getTargetRestriction(IInjectionPointContext context) {
            return input.getTargetRestriction(context);
        }

        @Override
        public boolean find(String desc, InsnList insns, Collection<AbstractInsnNode> nodes) {
            int before = nodes.size();
            boolean found = input.find(desc, insns, nodes);
            if (!found || nodes.size() == before) {
                String target = data.get("target", "");
                CompatReport.event(data.getMixin().getTargetClassRef(), data, "MERGED anchor-missing point=" +
                        original + (target.isEmpty() ? "" : " " + target) +
                        " reason=method overwritten by VulkanMod and the overwrite does not contain this anchor");
            }
            return found;
        }

        @Override
        public String toString() {
            return "InjectionPoint(VM_MERGED)[" + input + "]";
        }
    }
}
