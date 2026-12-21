package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.tools.AdjustableAnnotationNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableAtNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableInjectNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableRedirectNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableModifyArgNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableModifyArgsNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableModifyVariableNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableSliceNode;
import org.objectweb.asm.Type;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableWrapOperationNode;
import com.bawnorton.mixinsquared.adjuster.tools.type.AtListAnnotationNode;
import com.bawnorton.mixinsquared.adjuster.tools.type.MethodListAnnotationNode;
import com.bawnorton.mixinsquared.api.MixinAnnotationAdjuster;
import com.google.gson.JsonObject;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import net.vulkanmod.integration.mixinrepair.analysis.MethodQualifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Adapted from Sinytra Adapter's ClassPatchInstance, ModifyInjectionTarget and
 * ModifyInjectionPoint (MIT, see META-INF/licenses/Sinytra-Adapter-MIT.txt).
 * Supports direct call-site substitutions and same-class instance bridges.
 */
final class StaticMixinAdjuster implements MixinAnnotationAdjuster {
    private static final Logger LOG = LogManager.getLogger("VulkanModMixinCompat");
    private static final String CALLBACK = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private final Map<String, Map<Selector, Patch>> targets = new HashMap<>();
    private final MixinExclusions exclusions;
    private final Supplier<List<MixinExclusions.Source>> sources;
    private final DynamicPatches dynamic;
    private final boolean live;
    private final ImpactIndex impact;
    /** Internal names of targets with at least one third-party injector inside the impact scope. */
    private final Set<String> demand;

    private record Selector(String method, String invoke) {}
    private record Patch(String id, String bridge, String replacement, String descriptor, InvocationShape shape) {}

    StaticMixinAdjuster(JsonObject config, MixinExclusions exclusions, Supplier<List<MixinExclusions.Source>> sources) {
        this(config, exclusions, sources, null);
    }

    StaticMixinAdjuster(JsonObject config, MixinExclusions exclusions, Supplier<List<MixinExclusions.Source>> sources,
                        DynamicPatches dynamic) {
        // Standalone offline analysis is bounded by its explicitly supplied snapshot pair.
        this(config, exclusions, sources, dynamic, false, null, null);
    }

    StaticMixinAdjuster(JsonObject config, MixinExclusions exclusions, Supplier<List<MixinExclusions.Source>> sources,
                        DynamicPatches dynamic, boolean live, ImpactIndex impact, Set<String> demand) {
        this.demand = demand;
        this.impact = impact;
        this.live = live;
        this.dynamic = dynamic;
        this.exclusions = exclusions;
        this.sources = sources;
        Set<String> ids = new HashSet<>();
        for (var item : config.getAsJsonArray("anchor_mappings")) {
            var rule = item.getAsJsonObject();
            String id = rule.get("id").getAsString();
            String owner = rule.get("target_class").getAsString();
            String desc = rule.get("descriptor").getAsString();
            String invoke = rule.get("invoke").getAsString();
            String bridge = rule.has("bridge") ? rule.get("bridge").getAsString() : null;
            String replacement = rule.has("replace_invoke") ? rule.get("replace_invoke").getAsString() : null;
            var methods = rule.getAsJsonArray("methods");
            if (id.isBlank() || !ids.add(id) || owner.isBlank() || methods.size() == 0 ||
                    !MethodQualifier.validDescriptor(desc) || MethodQualifier.parse(invoke) == null ||
                    (bridge == null) == (replacement == null) ||
                    (bridge != null && (!bridge.startsWith("vulkanmod$") || !desc.endsWith(")V"))) ||
                    (replacement != null && (!replacement.startsWith("Lnet/vulkanmod/") ||
                            MethodQualifier.parse(replacement) == null))) {
                throw new IllegalArgumentException("Invalid or duplicate Mixin patch " + id);
            }
            var index = targets.computeIfAbsent(owner, ignored -> new HashMap<>());
            InvocationShape shape = null;
            if (rule.has("invoke_opcode") || rule.has("replacement_opcode")) {
                if (bridge != null || !rule.has("invoke_opcode") || !rule.has("replacement_opcode") ||
                        !rule.get("invoke_opcode").getAsString().equals(rule.get("replacement_opcode").getAsString()))
                    throw new IllegalArgumentException("Expected identical direct call opcodes in " + id);
                shape = new InvocationShape(MethodQualifier.parse(invoke), MethodQualifier.parse(replacement),
                        rule.get("invoke_opcode").getAsString());
            }
            var patch = new Patch(id, bridge, replacement, desc, shape);
            for (var method : methods) {
                String name = method.getAsString();
                for (String selector : List.of(name, name + desc)) {
                    if (name.isBlank() || index.putIfAbsent(new Selector(selector, invoke), patch) != null)
                        throw new IllegalArgumentException("Ambiguous Mixin selector in " + id);
                }
            }
        }
    }

    @Override
    public AdjustableAnnotationNode adjust(List<String> classes, String mixin, MethodNode handler,
                                           AdjustableAnnotationNode annotation) {
        if (classes.size() != 1) return guard(classes, mixin, handler, annotation);
        CompatReport.enter(classes.get(0), mixin, handler, annotation);
        try {
            return guard(classes, mixin, handler, adjustSingle(classes, mixin, handler, annotation));
        } finally {
            CompatReport.exit();
        }
    }

    /** Runs on the final annotation, after every other repair, for single- and multi-target mixins alike. */
    private AdjustableAnnotationNode guard(List<String> classes, String mixin, MethodNode handler,
                                           AdjustableAnnotationNode annotation) {
        if (!live && dynamic == null) return annotation; // VULKANMOD points are only registered in these modes.
        try {
            return OverwriteGuard.apply(impact, classes, mixin, handler, annotation);
        } catch (RuntimeException e) {
            LOG.warn("VULKANMOD_MIXIN_MERGED guard failed mixin={} handler={}", mixin, handler.name, e);
            return annotation;
        }
    }

    private AdjustableAnnotationNode adjustSingle(List<String> classes, String mixin, MethodNode handler,
                                                  AdjustableAnnotationNode annotation) {
        boolean factory = annotation.desc.equals("Lcom/llamalad7/mixinextras/wrapper/factory/FactoryRedirectWrapper;");
        boolean sugar = CaptureRepair.WRAPPER.equals(annotation.desc);
        if (classes.size() != 1 || !(factory || sugar || annotation instanceof AdjustableInjectNode ||
                annotation instanceof AdjustableModifyVariableNode || annotation instanceof AdjustableModifyArgsNode ||
                annotation instanceof AdjustableRedirectNode || annotation instanceof AdjustableWrapOperationNode)) return annotation;
        String owner = classes.get(0).replace('/', '.');
        var index = targets.get(owner);
        boolean analyze = (dynamic != null || live) && (impact == null ? dynamic.hasPair(owner) : impact.owner(owner));
        if ((index == null && !analyze) || exclusions.excludes(mixin.replace('/', '.'), sources)) return annotation;

        if (analyze && impact != null) {
            boolean matches = inScope(impact, owner, annotation, false);
            if (!matches) analyze = false;
            // Mixin prepares a mixin before applying it, so this precedes the owner's preApply.
            if (analyze && demand != null) demand.add(owner.replace('.', '/'));
            if (analyze) CompatReport.scoped();
            if (!analyze && index == null) return annotation;
        }

        if (factory) {
            var raw = annotation.<AnnotationNode>get("original").orElse(null);
            if (!analyze || !live && !dynamic.hasPair(owner) || raw == null || !convertRedirect(owner, annotation))
                return annotation;
            var redirect = new AdjustableRedirectNode(raw);
            var converted = RedirectWrapper.convert(redirect, handler);
            return converted == redirect ? annotation : converted;
        }
        if (annotation instanceof AdjustableRedirectNode redirect)
            return analyze && (live || dynamic.hasPair(owner)) && convertRedirect(owner, annotation)
                    ? RedirectWrapper.convert(redirect, handler) : annotation;
        // The refmap callback mutates nested nodes. Never normalize an unmatched third-party annotation in place.
        if (sugar || annotation instanceof AdjustableInjectNode callback &&
                callback.getLocals() != LocalCapture.NO_CAPTURE && callback.getLocals() != LocalCapture.PRINT)
            return analyze ? CaptureRepair.prepare(annotation, handler, sugar) : annotation;
        if (analyze && annotation instanceof AdjustableInjectNode callback &&
                callback.getLocals() == LocalCapture.NO_CAPTURE &&
                (callback.getMethod().size() > 1 || callback.get("slice").isPresent()))
            return CaptureRepair.prepare(annotation, handler, false);
        var input = copy(annotation);
        var inject = (MethodListAnnotationNode) input;
        if (inject.getMethod().isEmpty() || points(input).isEmpty() ||
                input.get("target").isPresent() || input.get("slice").isPresent() ||
                input.get("constant").isPresent()) return annotation;
        var output = copy(annotation);
        var points = points(output);
        // Mixin defaults remap to true, while MixinSquared 0.3.7 getRemap() defaults to false.
        if (input.<Boolean>get("remap").orElse(true)) inject.applyRefmap();
        String prefix = "L" + owner.replace('.', '/') + ";";
        var methods = inject.getMethod().stream().map(m -> m.startsWith(prefix) ? m.substring(prefix.length()) : m).toList();
        if (methods.stream().anyMatch(m -> m.isEmpty() || m.contains(","))) return annotation;
        if (methods.size() > 1 && (!analyze || output instanceof AdjustableInjectNode)) return annotation;
        String method = String.join(",", methods);
        if (output instanceof AdjustableModifyVariableNode variable) {
            if (analyze && "RETURN".equals(variable.getAt().getValue()))
                return wrapped(owner, method, handler, variable, annotation);
            return analyze && variable(owner, method, handler, variable) ? output : annotation;
        }
        var mapped = points(input);
        boolean changed = false;
        for (int i = 0; i < mapped.size(); i++) {
            var at = points.get(i);
            boolean returning = "RETURN".equals(at.getValue());
            if (!returning && !"INVOKE".equals(at.getValue())) continue;
            String call = at.<Boolean>get("remap").orElse(true) ? mapped.get(i).getTarget() : at.getTarget();
            if (methods.size() > 1 && index != null &&
                    methods.stream().anyMatch(m -> index.containsKey(new Selector(m, call)))) return annotation;
            var patch = index == null || returning ? null : index.get(new Selector(method, call));
            if (patch == null) {
                if (analyze && points.size() == 1 && (output instanceof AdjustableModifyArgsNode || output instanceof AdjustableWrapOperationNode) &&
                        !returning &&
                        MethodQualifier.parse(call) != null && simple(handler, at) && at.getOrdinal() <= 0 &&
                        at.getShift() == At.Shift.NONE && (handler.access & Opcodes.ACC_PRIVATE) != 0) {
                    if ((output instanceof AdjustableModifyArgNode || output instanceof AdjustableWrapOperationNode) &&
                            repair(owner, method, call, handler, output, at)) {
                        if (output instanceof AdjustableModifyArgNode arg) arg.setAt(at);
                        else ((AdjustableWrapOperationNode) output).setAt(points);
                    }
                    hook(output, method, call);
                    return output;
                }
                if (output instanceof AdjustableModifyArgsNode && !(output instanceof AdjustableModifyArgNode)) return annotation;
                if (analyze && points.size() == 1 && (returning ? call.isEmpty() : MethodQualifier.parse(call) != null)
                        && repair(owner, method, call, handler, output, at)) {
                    if (output instanceof AdjustableModifyArgNode modify) modify.setAt(at);
                    else ((AtListAnnotationNode) output).setAt(points);
                    return output;
                }
                continue;
            }
            if (!supported(handler, output, at, patch) || (patch.bridge != null && points.size() != 1)) {
                LOG.debug("VULKANMOD_MIXIN_SKIP rule={} mixin={} handler={} reason=unsupported-shape",
                        patch.id, mixin, handler.name);
                CompatReport.event("SKIP rule=" + patch.id + " reason=unsupported-shape");
                continue;
            }
            if (patch.bridge != null) {
                redirectToBridge((AdjustableInjectNode) output, at, patch);
            } else {
                // Keep original (unmapped) siblings and method selectors, including their refmap settings.
                at.setTarget(patch.replacement);
                at.setRemap(false);
                if (output instanceof AdjustableModifyArgNode modify) modify.setAt(at);
                else ((AtListAnnotationNode) output).setAt(points);
            }
            LOG.info("VULKANMOD_MIXIN_ADJUST rule={} mixin={} handler={} from={} to={}",
                    patch.id, mixin, handler.name, call, patch.bridge != null ? patch.bridge : patch.replacement);
            CompatReport.event("ADJUST rule=" + patch.id + " from=" + call + " to=" +
                    (patch.bridge != null ? patch.bridge : patch.replacement));
            changed = true;
        }
        return changed ? output : annotation;
    }

    /**
     * A converted redirect pays for an Object[], boxing and an interface call on every execution of the target
     * call. Convert only where VulkanMod changes that call site or a compatibility rule covers it, not merely
     * because VulkanMod overwrites or wraps the surrounding method.
     */
    private boolean convertRedirect(String owner, AdjustableAnnotationNode annotation) {
        if (impact == null) return true; // Offline replay has no impact data; its snapshot pair bounds the scope.
        boolean convert = inScope(impact.redirectScope(), owner, annotation, true);
        if (!convert) {
            LOG.debug("VULKANMOD_MIXIN_SKIP owner={} reason=redirect-outside-call-scope", owner);
            CompatReport.event("SKIP reason=redirect-outside-call-scope");
        }
        return convert;
    }

    /** ImpactScope on the annotation as written, then once more with its refmap applied. */
    private static boolean inScope(ImpactIndex index, String owner, AdjustableAnnotationNode annotation, boolean call) {
        if (scope(index, owner, annotation, call)) return true;
        if (!(annotation instanceof MethodListAnnotationNode list) || list.getRemapper() == null ||
                !annotation.<Boolean>get("remap").orElse(true)) return false;
        var clone = new AnnotationNode(annotation.desc);
        annotation.accept(clone);
        var mapped = AdjustableAnnotationNode.fromNode(clone);
        if (!(mapped instanceof MethodListAnnotationNode methods)) return false;
        methods.setRemapper(list.getRemapper());
        methods.applyRefmap();
        return scope(index, owner, mapped, call);
    }

    private static boolean scope(ImpactIndex index, String owner, AnnotationNode annotation, boolean call) {
        var identity = java.util.function.UnaryOperator.<String>identity();
        return call ? ImpactScope.coversCall(index, owner, annotation, identity)
                : ImpactScope.accepts(index, owner, annotation, identity);
    }

    private static void hook(AdjustableAnnotationNode node, String method, String call) {
        var head = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;");
        head.visit("value", "VULKANMOD:VM_UPGRADE");
        head.visit("args", new java.util.ArrayList<>(List.of("vmMethod=" + method, "vmCall=" + call)));
        var slice = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;");
        slice.visit("from", head);
        node.set("slice", node instanceof AdjustableWrapOperationNode ? new java.util.ArrayList<>(List.of(slice)) : slice);
    }

    private AdjustableAnnotationNode wrapped(String owner, String method, MethodNode handler,
                                              AdjustableModifyVariableNode node, AdjustableAnnotationNode original) {
        var at = node.getAt();
        Type type = Type.getReturnType(handler.desc);
        int index = node.<Integer>get("index").orElse(-1);
        int ordinal = node.<Integer>get("ordinal").orElse(-1);
        if (!simple(handler, at) || at.getShift() != At.Shift.NONE || at.getOrdinal() > 0 ||
                !at.getTarget().isEmpty() || node.getArgsOnly() || node.getPrint() || !node.getName().isEmpty() ||
                type == Type.VOID_TYPE || !handler.desc.equals(Type.getMethodDescriptor(type, type)) ||
                index < -1 || ordinal < -1 || index >= 0 && ordinal >= 0) return original;
        if (live) {
            hook(node, method, "");
            return node;
        }
        var plan = consistent(method, m -> dynamic.wrapped(owner, m, type, index, ordinal));
        if (plan == null) return original;
        var result = new AdjustableModifyArgNode(new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/ModifyArg;"));
        for (String key : List.of("method", "remap", "require", "expect", "allow", "constraints"))
            node.get(key).ifPresent(value -> result.set(key, value));
        result.setRemapper(node.getRemapper());
        at.setValue("INVOKE");
        at.setTarget(plan.target());
        at.setRemap(false);
        result.setAt(at);
        result.set("index", plan.index());
        return result;
    }

    private boolean variable(String owner, String method, MethodNode handler, AdjustableModifyVariableNode node) {
        var at = node.getAt();
        if (!simple(handler, at) || at.getShift() != At.Shift.NONE || at.getOrdinal() > 0 ||
                !Set.of("LOAD", "STORE").contains(at.getValue()) || !at.getTarget().isEmpty() ||
                node.getArgsOnly() || node.getPrint() || !node.getName().isEmpty()) return false;
        int index = node.<Integer>get("index").orElse(-1);
        int ordinal = node.<Integer>get("ordinal").orElse(-1);
        if ((index >= 0) == (ordinal >= 0) || index < -1 || ordinal < -1) return false;
        Type type = Type.getReturnType(handler.desc);
        if (type == Type.VOID_TYPE || !handler.desc.equals(Type.getMethodDescriptor(type, type))) return false;
        boolean ranked = ordinal >= 0;
        if (live) {
            // Mixin parses slices before constructing its native LOAD/STORE discriminators.
            // A full-method slice keeps the native points (in a non-exported package) intact.
            var head = new AdjustableAtNode(new AnnotationNode(at.desc));
            head.setValue(LiveSnapshots.LOCAL);
            head.setArgs(List.of("vmMethod=" + method));
            var slice = new AdjustableSliceNode(new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;"));
            slice.setFrom(head);
            node.setSlice(slice);
            return true;
        }
        var change = consistent(method, m -> dynamic.local(owner, m, type.getDescriptor(), ranked, ranked ? ordinal : index));
        if (change == null) return false;
        node.set(ranked ? "ordinal" : "index", change.after());
        LOG.info("VULKANMOD_MIXIN_REPAIR mode=manual owner={} method={} local={}", owner, method, change);
        CompatReport.event("REPAIR mode=manual method=" + method + " local=" + change);
        return true;
    }

    private static List<AdjustableAtNode> points(AdjustableAnnotationNode node) {
        if (node instanceof AdjustableModifyVariableNode variable)
            return variable.getAt() == null ? List.of() : List.of(variable.getAt());
        if (node instanceof AdjustableModifyArgsNode modify) {
            var at = modify.getAt();
            return at == null ? List.of() : List.of(at);
        }
        return ((AtListAnnotationNode) node).getAt();
    }

    private static AdjustableAnnotationNode copy(AdjustableAnnotationNode original) {
        var clone = new AnnotationNode(original.desc);
        original.accept(clone);
        AdjustableAnnotationNode copy;
        if (original instanceof AdjustableInjectNode) copy = new AdjustableInjectNode(clone);
        else if (original instanceof AdjustableModifyArgNode) copy = new AdjustableModifyArgNode(clone);
        else if (original instanceof AdjustableModifyArgsNode) copy = new AdjustableModifyArgsNode(clone);
        else if (original instanceof AdjustableModifyVariableNode) copy = new AdjustableModifyVariableNode(clone);
        else copy = new AdjustableWrapOperationNode(clone);
        ((MethodListAnnotationNode) copy).setRemapper(((MethodListAnnotationNode) original).getRemapper());
        return copy;
    }

    private static boolean supported(MethodNode handler, AdjustableAnnotationNode node, AdjustableAtNode at, Patch patch) {
        if (!simple(handler, at) || at.getOrdinal() > 0) return false;
        if (node instanceof AdjustableInjectNode inject) return callback(handler, inject, at, patch.descriptor);
        return patch.shape != null && at.getShift() == At.Shift.NONE && patch.shape.accepts(node, handler);
    }

    private static boolean simple(MethodNode handler, AdjustableAtNode at) {
        return handler.visibleParameterAnnotations == null && handler.invisibleParameterAnnotations == null &&
                at.getOrdinal() >= -1 && at.getBy() == 0 && at.getArgs().isEmpty() &&
                at.getSlice().isEmpty() && at.get("desc").isEmpty() && at.get("opcode").isEmpty();
    }

    private static boolean callback(MethodNode handler, AdjustableInjectNode inject, AdjustableAtNode at, String descriptor) {
        // BEFORE shifts back one instruction. Only NONE and AFTER describe the boundaries of the call.
        var shift = at.getShift();
        return callbackShape(handler, descriptor) && !inject.getCancellable() && inject.getLocals() == LocalCapture.NO_CAPTURE &&
                (shift == At.Shift.NONE || shift == At.Shift.AFTER);
    }

    static boolean callbackShape(MethodNode handler, String descriptor) {
        String suffix = CALLBACK + (descriptor.endsWith(")V") ? ";)V" : "Returnable;)V");
        String fullHandler = descriptor.substring(0, descriptor.indexOf(')')) + suffix;
        return (handler.access & Opcodes.ACC_STATIC) == 0 &&
                (handler.desc.equals(fullHandler) || handler.desc.equals("(" + suffix));
    }

    static <T> T consistent(String selectors, java.util.function.Function<String, T> resolve) {
        T result = null;
        for (String selector : selectors.split(",", -1)) {
            T candidate = resolve.apply(selector);
            if (candidate == null || result != null && !result.equals(candidate)) return null;
            result = candidate;
        }
        return result;
    }

    enum Handler {
        CALLBACK_INJECT, ARGUMENT, STATIC_WRAP, INSTANCE_WRAP;

        boolean accepts(MethodNode handler, DynamicPatches.Change change) {
            if (this == CALLBACK_INJECT)
                return callbackShape(handler, change.method().substring(change.method().indexOf('(')));
            if (change.kind() != DynamicPatches.Kind.ORDINAL) return false;
            return switch (change.opcode()) {
                case Opcodes.INVOKESTATIC -> this != INSTANCE_WRAP;
                case Opcodes.INVOKEVIRTUAL, Opcodes.INVOKEINTERFACE -> this != STATIC_WRAP;
                default -> false;
            };
        }
    }

    private boolean repair(String owner, String method, String call, MethodNode handler, AdjustableAnnotationNode node,
                           AdjustableAtNode at) {
        if (!simple(handler, at) || (call.isEmpty() && at.getOrdinal() < 0)) return false;
        Handler kind;
        if (node instanceof AdjustableInjectNode inject) {
            if (inject.getLocals() != LocalCapture.NO_CAPTURE ||
                    (handler.access & Opcodes.ACC_STATIC) != 0 || at.getShift() == At.Shift.BEFORE ||
                    at.getShift() == At.Shift.BY || (call.isEmpty() && at.getShift() != At.Shift.NONE)) return false;
            kind = Handler.CALLBACK_INJECT;
        } else {
            if (call.isEmpty() || at.getOrdinal() < 0 || at.getShift() != At.Shift.NONE) return false;
            var target = MethodQualifier.parse(call);
            if (new InvocationShape(target, target, "INVOKESTATIC").accepts(node, handler))
                kind = node instanceof AdjustableModifyArgNode ? Handler.ARGUMENT : Handler.STATIC_WRAP;
            else if (node instanceof AdjustableWrapOperationNode &&
                    new InvocationShape(target, target, "INVOKEVIRTUAL").accepts(node, handler))
                kind = Handler.INSTANCE_WRAP;
            else return false;
        }
        if (live) {
            // MixinSquared runs before MAIN. Defer the decision until Mixin resolves injection points.
            at.setValue(call.isEmpty() ? LiveSnapshots.RETURN : LiveSnapshots.INVOKE);
            at.setArgs(List.of("vmMethod=" + method, "vmCall=" + call, "vmHandler=" + kind.name()));
            return true;
        }
        if (method.contains(",")) {
            Integer next = consistent(method, m -> movedOrdinal(dynamic.changes(owner, m), call, at.getOrdinal(), kind, handler));
            if (next == null) return false;
            at.setOrdinal(next);
            return true;
        }
        for (var change : dynamic.changes(owner, method)) {
            if (!change.target().equals(call) || change.ordinal() != Math.max(0, at.getOrdinal())) continue;
            if (!kind.accepts(handler, change)) return false;
            switch (change.kind()) {
                case ORDINAL -> {
                    if (at.getOrdinal() < 0) return false;
                    at.setOrdinal(change.newOrdinal());
                }
                case INHERITED -> {
                    at.setTarget(change.replacement());
                    at.setRemap(false);
                }
                default -> {
                    LOG.debug("VULKANMOD_MIXIN_CANDIDATE owner={} change={}", owner, change);
                    CompatReport.event("CANDIDATE method=" + method + " change=" + change);
                    return false;
                }
            }
            LOG.info("VULKANMOD_MIXIN_REPAIR owner={} handler={} change={}", owner, handler.name, change);
            CompatReport.event("REPAIR mode=manual method=" + method + " change=" + change);
            return true;
        }
        return false;
    }

    static Integer movedOrdinal(List<DynamicPatches.Change> changes, String call, int ordinal, Handler kind,
                                MethodNode handler) {
        for (var change : changes)
            if (change.kind() == DynamicPatches.Kind.ORDINAL && change.target().equals(call) &&
                    change.ordinal() == ordinal && kind.accepts(handler, change)) return change.newOrdinal();
        return null;
    }

    private static void redirectToBridge(AdjustableInjectNode inject, AdjustableAtNode at, Patch patch) {
        // Replace both selectors together. Original INVOKE offsets must not leak onto the bridge.
        var point = new AdjustableAtNode(new AnnotationNode(at.desc));
        point.setValue(at.getShift() == At.Shift.AFTER ? "RETURN" : "HEAD");
        at.get("id").ifPresent(id -> point.set("id", id));
        point.setRemap(false);
        inject.setMethod(List.of(patch.bridge + patch.descriptor));
        inject.setAt(List.of(point));
        inject.setRemap(false);
    }
}
