package net.vulkanmod.integration.mixinrepair;

import net.vulkanmod.integration.mixinrepair.analysis.CaptureLayout;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.InjectionPoint;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.util.Annotations;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class CaptureSlices {
    static final String HOOK = "vulkanmod_capture_layout";
    private static final Set<String> BUILTINS = Set.of("HEAD", "TAIL", "RETURN", "INVOKE", "FIELD", "CONSTANT");

    static CaptureLayout.Slice resolve(InjectionPointData data, AnnotationNode original, AnnotationNode at) {
        String id = Annotations.getValue(at, "slice", "");
        List<AnnotationNode> slices = Annotations.getValue(original, "slice", true);
        for (var slice : slices) {
            if (!id.equals(Annotations.getValue(slice, "id", ""))) continue;
            AnnotationNode from = Annotations.getValue(slice, "from");
            AnnotationNode to = Annotations.getValue(slice, "to");
            return method -> new CaptureLayout.Bounds(
                    boundary(data, method, from, 0), boundary(data, method, to, method.instructions.size() - 1));
        }
        return id.isEmpty() ? CaptureLayout.Slice.FULL : null;
    }

    // Match Mixin's inclusive range and FIRST/LAST/ONE semantics. Never run
    // third-party injection points a second time against the clean snapshot.
    private static int boundary(InjectionPointData data, MethodNode method, AnnotationNode at, int fallback) {
        if (at == null) return fallback;
        String value = Annotations.getValue(at, "value", "");
        if (!BUILTINS.contains(value.split(":", 2)[0]) || Annotations.getValue(at, "shift") != null ||
                Annotations.getValue(at, "desc") != null) return -1;
        var point = InjectionPoint.parse(data.getContext(), at);
        var hits = new ArrayList<AbstractInsnNode>();
        if (point == null || !point.find(method.desc, method.instructions, hits) || hits.isEmpty() ||
                point.getSelector() == InjectionPoint.Selector.ONE && hits.size() != 1) return -1;
        int index = point.getSelector() == InjectionPoint.Selector.FIRST ? 0 : hits.size() - 1;
        return method.instructions.indexOf(hits.get(index));
    }
}
