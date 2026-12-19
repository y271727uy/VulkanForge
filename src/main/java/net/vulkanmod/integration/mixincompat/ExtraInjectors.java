package net.vulkanmod.integration.mixincompat;

import net.vulkanmod.integration.mixincompat.analysis.DynamicPatches;
import net.vulkanmod.integration.mixincompat.analysis.MethodQualifier;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.util.Annotations;

import java.util.*;
import java.util.function.*;
import static org.objectweb.asm.Opcodes.*;

/** Prepare before Mixin selects InjectionInfo, resolve ordinals after target methods have merged. */
final class ExtraInjectors {
    private static final String BASE = "Lcom/llamalad7/mixinextras/injector/";
    private static final String EXPRESSION = BASE + "ModifyExpressionValue;";
    private static final String RETURN = BASE + "ModifyReturnValue;";
    private static final String WRAP = BASE + "wrapmethod/WrapMethod;";
    private static final String VARIABLE = "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;";
    private static final Set<String> POINTS = Set.of(EXPRESSION, RETURN, BASE + "WrapWithCondition;",
            BASE + "v2/WrapWithCondition;");
    private static final Type OP = Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation");
    private static final String HOOK = "vulkanmod_extra_ordinal";

    static boolean prepare(ClassNode owner, MethodNode handler, AnnotationNode node, UnaryOperator<String> mapper,
                           BiFunction<String, String, String> redirect) {
        if (!POINTS.contains(node.desc) && !WRAP.equals(node.desc) && !VARIABLE.equals(node.desc)) return false;
        if (handler.visibleParameterAnnotations != null || handler.invisibleParameterAnnotations != null ||
                Annotations.getValue(node, "target") != null) return false;
        List<String> methods = Annotations.getValue(node, "method", true);
        if (methods.isEmpty()) return false;
        if (!Annotations.getValue(node, "remap", Boolean.TRUE)) mapper = UnaryOperator.identity();
        String prefix = "L" + owner.name + ";";
        var selectors = methods.stream().map(mapper).map(s -> s.startsWith(prefix) ? s.substring(prefix.length()) : s).toList();
        if (WRAP.equals(node.desc)) return wrap(owner, handler, node, selectors, redirect);
        if (VARIABLE.equals(node.desc) && !expression(owner, handler, node, selectors, mapper)) return false;
        List<AnnotationNode> ats = Annotations.getValue(node, "at", true);
        if (ats.isEmpty()) return false;
        for (var at : ats) {
            if (!Annotations.getValue(at, "value", "").equals(RETURN.equals(node.desc) ? "RETURN" : "INVOKE") ||
                    Annotations.getValue(at, "ordinal", -1) < 0) return false;
            for (String key : List.of("shift", "by", "args", "desc", "opcode"))
                if (Annotations.getValue(at, key) != null) return false;
        }
        var slices = new ArrayList<>(Annotations.<AnnotationNode>getValue(node, "slice", true));
        for (var slice : slices) if (HOOK.equals(Annotations.getValue(slice, "id"))) return false;
        var hook = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;");
        hook.visit("id", HOOK);
        hook.visitAnnotation("from", "Lorg/spongepowered/asm/mixin/injection/At;").visit("value", "VULKANMOD:VM_EXTRA");
        slices.add(hook);
        Annotations.setValue(node, "slice", slices);
        return true;
    }

    private static boolean wrap(ClassNode owner, MethodNode handler, AnnotationNode node, List<String> selectors,
                                BiFunction<String, String, String> redirect) {
        var args = Type.getArgumentTypes(handler.desc);
        if (args.length == 0 || !OP.equals(args[args.length - 1])) return false;
        String desc = Type.getMethodDescriptor(Type.getReturnType(handler.desc), Arrays.copyOf(args, args.length - 1));
        var updated = new LinkedHashSet<String>();
        boolean changed = false;
        for (String selector : selectors) {
            int pos = selector.indexOf('(');
            if (pos >= 0 && !selector.substring(pos).equals(desc)) return false;
            String name = pos < 0 ? selector : selector.substring(0, pos);
            String replacement = redirect.apply(name, desc);
            String target = replacement == null ? name : replacement;
            var matches = owner.methods.stream().filter(m -> m.name.equals(target)).toList();
            if (matches.stream().filter(m -> m.desc.equals(desc) &&
                    ((handler.access ^ m.access) & ACC_STATIC) == 0 && (m.access & (ACC_ABSTRACT | ACC_NATIVE)) == 0)
                    .count() != 1 || !updated.add(target + desc)) return false;
            changed |= !target.equals(name) || pos < 0 && matches.size() > 1;
        }
        if (!changed) return false;
        Annotations.setValue(node, "method", new ArrayList<>(updated));
        Annotations.setValue(node, "remap", false);
        return true;
    }

    // Adapter ModifyVarUpgradeToModifyExprVal (MIT), restricted to a proved direct assignment.
    private static boolean expression(ClassNode owner, MethodNode handler, AnnotationNode node,
                                      List<String> selectors, UnaryOperator<String> mapper) {
        AnnotationNode at = Annotations.getValue(node, "at");
        int index = Annotations.getValue(node, "index", -1);
        String[] shift = at == null ? null : Annotations.getValue(at, "shift");
        if (index < 0 || shift == null || Annotations.getValue(at, "ordinal", -1) < -1 || Annotations.getValue(at, "ordinal", -1) > 0) return false;
        boolean returning = "BEFORE".equals(shift[1]) && "RETURN".equals(Annotations.getValue(at, "value")) &&
                Annotations.getValue(at, "by", 0) == 0 && Annotations.getValue(at, "target", "").isEmpty();
        if (!returning && (!"BY".equals(shift[1]) || Annotations.getValue(at, "by", 0) != 2 ||
                !"INVOKE".equals(Annotations.getValue(at, "value")))) return false;
        for (String key : List.of("slice", "name", "ordinal", "argsOnly", "print", "constraints"))
            if (Annotations.getValue(node, key) != null) return false;
        for (String key : List.of("args", "slice", "opcode", "desc"))
            if (Annotations.getValue(at, key) != null) return false;
        String target = Annotations.getValue(at, "target", "");
        var call = MethodQualifier.parse(Annotations.getValue(at, "remap", Boolean.TRUE) ? mapper.apply(target) : target);
        if (!returning && call == null) return false;
        Type type = Type.getReturnType(handler.desc);
        if (!returning && !type.equals(Type.getReturnType(call.descriptor()))) return false;
        if (type == Type.VOID_TYPE || !handler.desc.equals(Type.getMethodDescriptor(type, type))) return false;
        for (String selector : selectors) {
            var methods = owner.methods.stream().filter(m -> selector.equals(m.name) || selector.equals(m.name + m.desc)).toList();
            if (methods.size() != 1) return false;
            var method = methods.get(0);
            if (((method.access ^ handler.access) & ACC_STATIC) != 0) return false;
            if (returning) {
                if (!directReturn(method, index, type)) return false;
                continue;
            }
            int hits = 0;
            for (var n : method.instructions) if (n instanceof MethodInsnNode m && m.owner.equals(call.owner()) &&
                    m.name.equals(call.name()) && m.desc.equals(call.descriptor())) {
                if (++hits > 1 || !(n.getNext() instanceof VarInsnNode v) ||
                        v.getOpcode() != type.getOpcode(ISTORE) || v.var != index) return false;
            }
            if (hits != 1) return false;
        }
        var point = new AnnotationNode(at.desc);
        // The baseline has exactly one site. Never broaden this to every newly inserted call.
        point.visit("ordinal", 0);
        for (String key : List.of("value", "target", "remap", "id")) {
            Object value = Annotations.getValue(at, key);
            if (value != null) point.visit(key, value);
        }
        node.desc = returning ? RETURN : EXPRESSION;
        var values = new AnnotationNode(node.desc);
        for (String key : List.of("method", "require", "expect", "allow", "remap")) {
            Object value = Annotations.getValue(node, key);
            if (value != null) values.visit(key, value);
        }
        values.visit("at", new ArrayList<>(List.of(point)));
        node.values = values.values;
        return true;
    }

    private static boolean directReturn(MethodNode method, int index, Type type) {
        if (!type.equals(Type.getReturnType(method.desc)) || !method.tryCatchBlocks.isEmpty()) return false;
        int returns = 0;
        for (var n : method.instructions) if (n.getOpcode() == type.getOpcode(IRETURN)) {
            if (++returns > 1 || !(n.getPrevious() instanceof VarInsnNode load) ||
                    load.getOpcode() != type.getOpcode(ILOAD) || load.var != index) return false;
        }
        return returns == 1;
    }

    static void resolve(InjectionPointData data, ClassNode owner, DynamicPatches manual, Supplier<ClassNode> clean) {
        var node = data.getParent();
        if (!POINTS.contains(node.desc)) return;
        var context = data.getMixin();
        var mapper = context.getReferenceMapper();
        boolean remap = mapper != null && Annotations.getValue(node, "remap", Boolean.TRUE);
        List<String> methods = Annotations.getValue(node, "method", true);
        List<AnnotationNode> ats = Annotations.getValue(node, "at", true);
        var changes = new LinkedHashMap<AnnotationNode, Integer>();
        for (var at : ats) {
            var slice = CaptureSlices.resolve(data, node, at);
            if (slice == null) return;
            String call = Annotations.getValue(at, "target", "");
            if (remap && !call.isEmpty() && Annotations.getValue(at, "remap", Boolean.TRUE))
                call = mapper.remap(context.getClassRef(), call);
            if (RETURN.equals(node.desc) ? !call.isEmpty() : MethodQualifier.parse(call) == null) return;
            int ordinal = Annotations.getValue(at, "ordinal", -1);
            for (String raw : methods) {
                String method = remap ? mapper.remap(context.getClassRef(), raw) : raw;
                String prefix = "L" + owner.name + ";";
                if (method.startsWith(prefix)) method = method.substring(prefix.length());
                int next = manual == null ? DynamicPatches.slicedOrdinal(clean.get(), owner, method, call, ordinal, slice)
                        : manual.slicedOrdinal(owner, method, call, ordinal, slice);
                if (next < 0) return;
                Integer last = changes.putIfAbsent(at, next);
                if (last != null && last != next) return;
            }
        }
        changes.forEach((at, next) -> Annotations.setValue(at, "ordinal", next));
    }
}
