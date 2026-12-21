package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.tools.AdjustableAnnotationNode;
import net.vulkanmod.integration.mixinrepair.analysis.CaptureLayout;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import net.vulkanmod.integration.mixinrepair.analysis.MethodQualifier;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.util.Annotations;

import java.util.*;
import java.util.function.Supplier;

import static org.objectweb.asm.Opcodes.*;

final class CaptureRepair {
    static final String WRAPPER = "Lcom/llamalad7/mixinextras/sugar/impl/SugarWrapper;";
    private static final String LOCAL = "Lcom/llamalad7/mixinextras/sugar/Local;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";

    // Parse the full-method slice before SugarWrapper strips its parameter annotations.
    static AdjustableAnnotationNode prepare(AdjustableAnnotationNode node, MethodNode handler, boolean sugar) {
        AnnotationNode original = sugar ? Annotations.getValue(node, "original") : node;
        if (original == null || !INJECT.equals(original.desc) ||
                Annotations.getValue(original, "target") != null) return node;
        List<AnnotationNode> slices = Annotations.getValue(node, "slice", true);
        for (var slice : slices)
            if (CaptureSlices.HOOK.equals(Annotations.getValue(slice, "id"))) return node;
        if (sugar) {
            List<AnnotationNode> params = Annotations.getValue(node, "sugars");
            if (params == null || params.stream().noneMatch(a -> LOCAL.equals(a.desc))) return node;
        } else if ((handler.access & ACC_PRIVATE) == 0 || handler.visibleParameterAnnotations != null ||
                handler.invisibleParameterAnnotations != null) return node;
        List<String> methods = Annotations.getValue(original, "method", true);
        List<AnnotationNode> ats = Annotations.getValue(original, "at", true);
        if (methods.isEmpty() || ats.isEmpty()) return node;
        boolean plainCallback = !sugar && Annotations.getValue(original, "locals") == null;
        for (var at : ats) {
            if (plainCallback && Annotations.getValue(at, "ordinal", -1) < 0) return node;
            String kind = Annotations.getValue(at, "value", "");
            if (!(kind.equals("INVOKE") || kind.equals("RETURN"))) return node;
            for (String key : List.of("shift", "by", "args", "desc", "opcode"))
                if (Annotations.getValue(at, key) != null) return node;
        }
        var copy = node.copy();
        var slice = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;");
        slice.visit("id", CaptureSlices.HOOK);
        var head = slice.visitAnnotation("from", "Lorg/spongepowered/asm/mixin/injection/At;");
        head.visit("value", "VULKANMOD:VM_CAPTURE");
        var extended = new ArrayList<>(Annotations.<AnnotationNode>getValue(copy, "slice", true));
        extended.add(slice);
        copy.set("slice", extended);
        return copy;
    }

    static boolean apply(InjectionPointData data, ClassNode target, DynamicPatches manual, Supplier<ClassNode> clean) {
        var parent = data.getParent();
        boolean sugar = WRAPPER.equals(parent.desc);
        AnnotationNode original = sugar ? Annotations.getValue(parent, "original") : parent;
        if (!INJECT.equals(original.desc)) return false;
        var context = data.getMixin();
        List<String> methods = Annotations.getValue(original, "method", true);
        List<AnnotationNode> ats = Annotations.getValue(original, "at", true);
        var mapper = context.getReferenceMapper();
        boolean remap = mapper != null && Annotations.getValue(original, "remap", Boolean.TRUE);
        var handler = data.getMethod();
        List<AnnotationNode> params = sugar ? Annotations.getValue(parent, "sugars") : List.of();
        var types = Type.getArgumentTypes(handler.desc);
        if (sugar && (params == null || params.size() != types.length)) return false;
        var signatures = CaptureSignatures.parse(Annotations.getValue(parent, "signature", ""), types);
        if (signatures == null) return false;
        int plain = types.length;
        for (int i = 0; i < params.size(); i++) {
            if ("Ljava/lang/Deprecated;".equals(params.get(i).desc)) {
                if (plain != types.length) return false;
            } else plain = Math.min(plain, i);
        }
        String[] locals = Annotations.getValue(original, "locals");
        boolean nativeCapture = locals != null && locals[1].startsWith("CAPTURE_");
        if (locals != null && !nativeCapture) return false;
        // One merged handler serves the entire @At array. Do not touch the wrapper
        // until every occurrence agrees on both its ABI and all local selectors.
        Plan agreed = null;
        var ordinals = new LinkedHashMap<AnnotationNode, Integer>();
        for (var at : ats) {
            var slice = CaptureSlices.resolve(data, original, at);
            if (slice == null) return false;
            String call = Annotations.getValue(at, "target", "");
            if (remap && !call.isEmpty() && Annotations.getValue(at, "remap", Boolean.TRUE))
                call = mapper.remap(context.getClassRef(), call);
            if ("INVOKE".equals(Annotations.getValue(at, "value")) ? MethodQualifier.parse(call) == null : !call.isEmpty())
                return false;
            int ordinal = Annotations.getValue(at, "ordinal", -1);
            for (String selector : methods) {
                String method = remap ? mapper.remap(context.getClassRef(), selector) : selector;
                String prefix = "L" + target.name + ";";
                if (method.startsWith(prefix)) method = method.substring(prefix.length());
                if (!sugar && !nativeCapture) {
                    int next = manual == null ? DynamicPatches.slicedOrdinal(clean.get(), target, method, call, ordinal, slice)
                            : manual.slicedOrdinal(target, method, call, ordinal, slice);
                    if (next < 0 || next == ordinal) return false;
                    Integer previous = ordinals.putIfAbsent(at, next);
                    if (previous != null && previous != next) return false;
                    continue;
                }
                var layouts = manual == null ? CaptureLayout.compareAll(clean.get(), target, method, call, ordinal, slice)
                        : manual.captures(target, method, call, ordinal, slice);
                if (layouts == null || layouts.isEmpty()) return false;
                for (var layout : layouts) {
                    var next = plan(layout, types, signatures, params, plain, nativeCapture);
                    if (next == null || agreed != null && !agreed.equals(next)) return false;
                    agreed = next;
                }
            }
        }
        if (!ordinals.isEmpty()) {
            ordinals.forEach((point, next) -> Annotations.setValue(point, "ordinal", next));
            return true;
        }
        if (agreed == null) return false;
        boolean bridge = !agreed.forward.isEmpty();
        if (bridge && !bridge(target, handler, agreed, plain, params, parent, signatures)) return false;
        if (sugar && !bridge && !agreed.edits.isEmpty())
            Annotations.setValue(parent, "signature", "(" + String.join("", signatures) + ")V");
        for (var edit : agreed.edits) Annotations.setValue(params.get(edit.param), edit.key, edit.value);
        return bridge || !agreed.edits.isEmpty();
    }

    private record Edit(int param, String key, int value) {}
    private record Plan(List<Edit> edits, List<Type> arguments, List<Integer> forward, boolean isStatic) {}

    // MixinExtras owns reference allocation and writeback. Only the discriminator
    // sees the underlying type, never replace a reference parameter with its value.
    private static Type localType(Type type, String signature) {
        String path = "Lcom/llamalad7/mixinextras/sugar/ref/Local";
        String desc = type.getDescriptor();
        if (!desc.startsWith(path)) return type;
        return switch (desc.substring(path.length())) {
            case "BooleanRef;" -> Type.BOOLEAN_TYPE;
            case "ByteRef;" -> Type.BYTE_TYPE;
            case "CharRef;" -> Type.CHAR_TYPE;
            case "ShortRef;" -> Type.SHORT_TYPE;
            case "IntRef;" -> Type.INT_TYPE;
            case "FloatRef;" -> Type.FLOAT_TYPE;
            case "LongRef;" -> Type.LONG_TYPE;
            case "DoubleRef;" -> Type.DOUBLE_TYPE;
            case "Ref;" -> {
                String start = path + "Ref<";
                if (!signature.startsWith(start) || !signature.endsWith(">;")) yield null;
                yield Type.getType(signature.substring(start.length(), signature.length() - 2));
            }
            default -> null;
        };
    }

    private static Plan plan(CaptureLayout layout, Type[] types, List<String> signatures,
                             List<AnnotationNode> params, int plain, boolean nativeCapture) {
        var edits = new ArrayList<Edit>();
        for (int i = plain; i < params.size(); i++) {
            var param = params.get(i);
            if ("Lcom/llamalad7/mixinextras/sugar/Share;".equals(param.desc)) continue;
            if (!LOCAL.equals(param.desc) || Annotations.getValue(param, "print", Boolean.FALSE) ||
                    Annotations.getValue(param, "name") != null) return null;
            if (Annotations.getValue(param, "argsOnly", Boolean.FALSE)) continue;
            Type type = localType(types[i], signatures.get(i));
            if (type == null) return null;
            int index = Annotations.getValue(param, "index", -1);
            int ordinal = Annotations.getValue(param, "ordinal", -1);
            var matches = layout.before().matching(type);
            if (index < -1 || ordinal < -1 || index >= 0 && ordinal >= 0 || ordinal >= matches.size()) return null;
            var old = index >= 0 ? matches.stream().filter(l -> l.slot() == index).findFirst().orElse(null)
                    : ordinal >= 0 ? matches.get(ordinal) : matches.size() == 1 ? matches.get(0) : null;
            if (old == null) return null;
            if (old.slot() < layout.before().args()) {
                if (ordinal < 0 && index < 0 && layout.after().matching(type).size() != 1)
                    edits.add(new Edit(i, "index", old.slot()));
                continue;
            }
            var local = layout.map(old);
            if (local == null) return null;
            var candidates = layout.after().matching(type);
            if (ordinal >= 0) {
                int next = candidates.indexOf(local);
                if (next != ordinal) edits.add(new Edit(i, "ordinal", next));
            } else if (index >= 0 ? local.slot() != index : candidates.size() > 1)
                edits.add(new Edit(i, "index", local.slot()));
        }
        var direct = new Plan(edits, List.of(), List.of(), layout.isStatic());
        if (!nativeCapture) return direct;
        Type[] args = Type.getArgumentTypes(layout.descriptor());
        int prefix = args.length + 1;
        var before = layout.before().captured();
        var after = layout.after().captured();
        if (plain <= prefix || plain - prefix > before.size() ||
                !Arrays.equals(args, Arrays.copyOf(types, args.length))) return null;
        String ci = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo" +
                (layout.descriptor().endsWith(")V") ? ";" : "Returnable;");
        if (!types[args.length].getDescriptor().equals(ci)) return null;
        int limit = 0;
        var slots = new ArrayList<Integer>();
        int base = layout.isStatic() ? 0 : 1;
        for (int i = 0; i < prefix; i++) {
            slots.add(base);
            base += types[i].getSize();
        }
        boolean changed = false;
        for (int i = prefix; i < plain; i++) {
            var old = before.get(i - prefix);
            if (!old.type().equals(types[i])) return null;
            var local = layout.map(old);
            if (local == null) return null;
            slots.add(local.slot() + 1);
            limit = Math.max(limit, after.indexOf(local) + 1);
            changed |= old.slot() != local.slot();
        }
        if (!changed) return direct;
        var arguments = new ArrayList<>(Arrays.asList(types).subList(0, prefix));
        for (var local : after.subList(0, limit)) {
            arguments.add(local.type());
            base += local.type().getSize();
        }
        for (int i = plain; i < types.length; i++) {
            arguments.add(types[i]);
            slots.add(base);
            base += types[i].getSize();
        }
        return new Plan(edits, arguments, slots, layout.isStatic());
    }

    private static boolean bridge(ClassNode owner, MethodNode handler, Plan plan, int plain,
                                  List<AnnotationNode> sugars, AnnotationNode wrapper, List<String> signatures) {
        if ((owner.access & ACC_INTERFACE) != 0 || plan.isStatic != ((handler.access & ACC_STATIC) != 0) ||
                (handler.access & ACC_PRIVATE) == 0 || !handler.desc.endsWith(")V")) return false;
        Type[] params = Type.getArgumentTypes(handler.desc);
        if (!ParameterBridge.install(owner, handler, plan.arguments, plan.forward)) return false;
        if (!sugars.isEmpty()) {
            // Keep the same sugar nodes so pending edits apply to their new positions.
            int newPlain = plan.arguments.size() - (params.length - plain);
            var updated = new ArrayList<AnnotationNode>();
            var signature = new StringBuilder("(");
            for (int i = 0; i < newPlain; i++) {
                updated.add(new AnnotationNode("Ljava/lang/Deprecated;"));
                signature.append(plan.arguments.get(i).getDescriptor());
            }
            updated.addAll(sugars.subList(plain, sugars.size()));
            signatures.subList(plain, signatures.size()).forEach(signature::append);
            Annotations.setValue(wrapper, "signature", signature.append(")V").toString());
            Annotations.setValue(wrapper, "sugars", updated);
        }
        return true;
    }
}
