package net.vulkanmod.integration.mixinrepair;

import net.vulkanmod.integration.mixinrepair.analysis.*;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.injection.struct.InjectionPointData;
import org.spongepowered.asm.util.Annotations;
import java.util.*;
import java.util.function.Supplier;
import static org.objectweb.asm.Opcodes.*;

final class InstanceofRepair {
    private static final String REDIRECT = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
    private static final String EXPRESSION = "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";

    static boolean prepare(MethodNode handler, AnnotationNode node) {
        boolean redirect = REDIRECT.equals(node.desc);
        if (!redirect && !EXPRESSION.equals(node.desc) || (handler.access & ACC_PRIVATE) == 0 ||
                !handler.desc.endsWith(")Z") || handler.visibleParameterAnnotations != null ||
                handler.invisibleParameterAnnotations != null || Annotations.getValue(node, "slice") != null ||
                Annotations.getValue(node, "target") != null ||
                Annotations.getValue(node, "method", true).size() != 1) return false;
        AnnotationNode at = point(node);
        if (at == null || !"INVOKE".equals(Annotations.getValue(at, "value")) ||
                Annotations.getValue(at, "ordinal", -1) > 0 ||
                !Annotations.getValue(at, "target", "").endsWith(")Z")) return false;
        for (String key : List.of("shift", "args", "desc", "opcode", "slice", "by"))
            if (Annotations.getValue(at, key) != null) return false;
        if (redirect) {
            boolean check = false;
            for (var insn : handler.instructions) if (insn.getOpcode() == INSTANCEOF) check = true;
            if (!check) return false;
        }
        var slice = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Slice;");
        if (!redirect) slice.visit("id", "vulkanmod_type_check");
        slice.visitAnnotation("from", "Lorg/spongepowered/asm/mixin/injection/At;")
                .visit("value", "VULKANMOD:VM_INSTANCEOF");
        Annotations.setValue(node, "slice", redirect ? slice : new ArrayList<>(List.of(slice)));
        return true;
    }

    private static AnnotationNode point(AnnotationNode node) {
        if (REDIRECT.equals(node.desc)) return Annotations.getValue(node, "at");
        List<AnnotationNode> points = Annotations.getValue(node, "at", true);
        return points.size() == 1 ? points.get(0) : null;
    }

    static void resolve(InjectionPointData data, ClassNode owner, DynamicPatches manual, Supplier<ClassNode> baseline) {
        var node = data.getParent();
        if ((!REDIRECT.equals(node.desc) && !EXPRESSION.equals(node.desc)) || (owner.access & ACC_INTERFACE) != 0) return;
        var at = point(node);
        var context = data.getMixin();
        var mapper = context.getReferenceMapper();
        List<String> methods = Annotations.getValue(node, "method", true);
        if (methods.size() != 1 || at == null) return;
        String selector = methods.get(0);
        String call = Annotations.getValue(at, "target", "");
        if (mapper != null && Annotations.getValue(node, "remap", Boolean.TRUE)) {
            selector = mapper.remap(context.getClassRef(), selector);
            if (Annotations.getValue(at, "remap", Boolean.TRUE)) call = mapper.remap(context.getClassRef(), call);
        }
        String prefix = "L" + owner.name + ";";
        if (selector.startsWith(prefix)) selector = selector.substring(prefix.length());
        var match = manual == null ? InstanceofPatch.find(baseline.get(), owner, selector, call) :
                manual.instanceOf(owner, selector, call);
        if (match == null) return;
        var handler = data.getMethod();
        boolean redirect = REDIRECT.equals(node.desc);
        if (redirect && !match.equivalent(handler)) return;
        String name = "vulkanmod$instanceof$" + owner.methods.size();
        if (owner.methods.stream().anyMatch(m -> name.equals(m.name))) return;
        // MixinExtras 0.4.1 needs a typed expression. Keep the actual type check intact.
        var bridge = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, name, "(Z)Z", null, null);
        identity(bridge);
        owner.methods.add(bridge);
        match.method().instructions.insert(match.check(), new MethodInsnNode(INVOKESTATIC, owner.name, name, "(Z)Z", false));
        if (redirect) identity(handler);
        Annotations.setValue(at, "target", prefix + name + "(Z)Z");
        Annotations.setValue(at, "remap", false);
    }

    private static void identity(MethodNode m) {
        m.desc = "(Z)Z";
        m.signature = null;
        m.parameters = null;
        m.localVariables = null;
        m.visibleLocalVariableAnnotations = m.invisibleLocalVariableAnnotations = null;
        m.instructions = new InsnList();
        int slot = (m.access & ACC_STATIC) == 0 ? 1 : 0;
        m.instructions.add(new VarInsnNode(ILOAD, slot));
        m.instructions.add(new InsnNode(IRETURN));
        m.maxLocals = slot + 1;
        m.maxStack = 1;
    }
}
