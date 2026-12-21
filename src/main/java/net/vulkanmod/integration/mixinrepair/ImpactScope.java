package net.vulkanmod.integration.mixinrepair;

import org.objectweb.asm.tree.AnnotationNode;
import org.spongepowered.asm.util.Annotations;
import java.util.List;
import java.util.function.UnaryOperator;

/** Match selectors before installing compatibility slices. Local layout changes can affect the whole method. */
final class ImpactScope {
    private ImpactScope() {}

    static boolean accepts(ImpactIndex index, String owner, AnnotationNode annotation, UnaryOperator<String> mapper) {
        return accepts(index, owner, annotation, mapper, false);
    }

    /**
     * For converting a redirect: only the call site itself counts. A wrapper, slice or local capture changes
     * nothing about it, and a redirect without an exact INVOKE, FIELD or NEW target is never converted.
     */
    static boolean coversCall(ImpactIndex index, String owner, AnnotationNode annotation, UnaryOperator<String> mapper) {
        return accepts(index, owner, annotation, mapper, true);
    }

    private static boolean accepts(ImpactIndex index, String owner, AnnotationNode annotation,
                                   UnaryOperator<String> mapper, boolean callSite) {
        if (annotation == null) return false;
        AnnotationNode original = CaptureRepair.WRAPPER.equals(annotation.desc) ||
                annotation.desc.endsWith("/FactoryRedirectWrapper;") ? Annotations.getValue(annotation, "original") : null;
        if (original != null) annotation = original;
        if (!annotation.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") &&
                !annotation.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) return false;
        List<String> methods = Annotations.getValue(annotation, "method", true);
        if (methods.isEmpty()) return false;
        boolean remap = Annotations.getValue(annotation, "remap", Boolean.TRUE);
        List<AnnotationNode> points = Annotations.getValue(annotation, "at", true);
        for (String method : methods) {
            String selector = remap ? mapper.apply(method) : method;
            if (!index.method(owner, selector)) continue;
            if (callSite) {
                for (var at : points) {
                    String kind = Annotations.getValue(at, "value", "");
                    String target = Annotations.getValue(at, "target", "");
                    if (!kind.equals("INVOKE") && !kind.equals("FIELD") && !kind.equals("NEW") || target.isEmpty()) continue;
                    if (remap && Annotations.getValue(at, "remap", Boolean.TRUE)) target = mapper.apply(target);
                    if (index.point(owner, selector, kind, target)) return true;
                }
                continue;
            }
            if (original != null || points.isEmpty() || Annotations.getValue(annotation, "locals") != null ||
                    Annotations.getValue(annotation, "slice") != null) return true;
            for (var at : points) {
                String kind = Annotations.getValue(at, "value", "");
                String call = Annotations.getValue(at, "target", "");
                // LOAD, STORE and RETURN can shift even when their original anchor survives.
                if (!kind.equals("INVOKE") && !kind.equals("FIELD") || call.isEmpty()) return true;
                if (remap && Annotations.getValue(at, "remap", Boolean.TRUE)) call = mapper.apply(call);
                if (index.point(owner, selector, kind, call)) return true;
            }
        }
        return false;
    }
}
