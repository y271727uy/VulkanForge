package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.adjuster.tools.*;
import net.vulkanmod.integration.mixincompat.analysis.DynamicPatches;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.objectweb.asm.Opcodes.*;

final class AdapterTest {
    private static final String OWNER = "com.mojang.blaze3d.platform.Window";
    private static final String TARGET = "Lexample/Pipeline;draw(II)V";
    private static final String NEW = "Lnet/vulkanmod/Test;draw(II)V";
    private static final String OP = "Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;";
    private static final String INJECTION = "Lorg/spongepowered/asm/mixin/injection/";
    private static final String WRAP = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
    private static final String CALLBACK = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    private static final MixinExclusions EXCLUSIONS = new MixinExclusions(
            MixinCompat.read("glredirect/vulkanmod_gl_redirect_exclusions.json"));

    static void run() throws Exception {
        var config = MixinCompat.read("vulkanmod_mixin_compat.json");
        var rule = config.getAsJsonArray("anchor_mappings").get(0).getAsJsonObject();
        rule.remove("bridge");
        rule.addProperty("invoke", TARGET);
        rule.addProperty("replace_invoke", NEW);
        rule.addProperty("invoke_opcode", "INVOKESTATIC");
        rule.addProperty("replacement_opcode", "INVOKESTATIC");
        var engine = new StaticMixinAdjuster(config, EXCLUSIONS, List::of);
        var arg = new AdjustableModifyArgNode(fixture("ModifyArg", "updateVsync", TARGET, -1));
        check(adjust(engine, arg, "(I)I") == arg, "ambiguous implicit argument");
        arg.setIndex(1);
        var result = (AdjustableModifyArgNode) adjust(engine, arg, "(I)I");
        check(result.getAt().getTarget().equals(NEW) && result.getIndex() == 1 &&
                arg.getAt().getTarget().equals(TARGET), "modify selected argument");
        check(adjust(engine, arg, "(II)I") != arg, "full argument list");
        check(adjust(engine, arg, "(F)F") == arg, "wrong argument type");
        arg.setIndex(2);
        check(adjust(engine, arg, "(I)I") == arg, "out of bounds index");

        var wrap = new AdjustableWrapOperationNode(fixture("WrapOperation", "updateVsync", TARGET, -1));
        var wrapped = (AdjustableWrapOperationNode) adjust(engine, wrap, "(II" + OP + ")V");
        check(wrapped.getAt().get(0).getTarget().equals(NEW) &&
                wrap.getAt().get(0).getTarget().equals(TARGET), "wrap static");
        check(adjust(engine, wrap, "(II)V") == wrap, "missing operation");
        check(adjust(engine, wrap, "(II" + OP + ")I") == wrap, "wrong wrapper return type");
        rule.addProperty("invoke_opcode", "INVOKEVIRTUAL");
        rule.addProperty("replacement_opcode", "INVOKEVIRTUAL");
        var instance = new StaticMixinAdjuster(config, EXCLUSIONS, List::of);
        check(adjust(instance, wrap, "(Lexample/Pipeline;II" + OP + ")V") == wrap, "changed receiver");
        rule.addProperty("invoke", "Lnet/vulkanmod/Test;old(II)V");
        var virtual = new StaticMixinAdjuster(config, EXCLUSIONS, List::of);
        var old = new AdjustableWrapOperationNode(fixture("WrapOperation", "updateVsync", "Lnet/vulkanmod/Test;old(II)V", -1));
        check(adjust(virtual, old, "(Lnet/vulkanmod/Test;II" + OP + ")V") != old, "virtual receiver");
        rule.addProperty("replacement_opcode", "INVOKESTATIC");
        try {
            new StaticMixinAdjuster(config, EXCLUSIONS, List::of);
            throw new AssertionError("opcode mismatch");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("opcodes"), "opcode validation");
        }
        var clean = Path.of("build/mixin-compat-tests/clean");
        var dirty = Path.of("build/mixin-compat-tests/dirty");
        snapshot(clean, false);
        snapshot(dirty, true);
        var analysis = new DynamicPatches(clean, dirty);
        var runtime = new StaticMixinAdjuster(MixinCompat.read("vulkanmod_mixin_compat.json"), EXCLUSIONS, List::of, analysis);
        String paint = "Lexample/GL;paint(I)V";
        var movingArg = new AdjustableModifyArgNode(fixture("ModifyArg", "render()V", paint, 0));
        check(((AdjustableModifyArgNode) adjust(runtime, movingArg, "(I)I")).getAt().getOrdinal() == 1 &&
                movingArg.getAt().getOrdinal() == 0, "modify ordinal");
        var movingWrap = new AdjustableWrapOperationNode(fixture("WrapOperation", "render()V", paint, 0));
        check(((AdjustableWrapOperationNode) adjust(runtime, movingWrap, "(I" + OP + ")V"))
                .getAt().get(0).getOrdinal() == 1, "wrap ordinal");
        check(adjust(runtime, movingWrap, "(Lexample/GL;I" + OP + ")V") == movingWrap, "unexpected receiver");
        var all = new AdjustableModifyArgNode(fixture("ModifyArg", "render()V", paint, -1));
        check(adjust(runtime, all, "(I)I") == all, "keep all calls");
        var uncertain = new AdjustableWrapOperationNode(fixture("WrapOperation", "ambiguous", paint, 0));
        check(adjust(runtime, uncertain, "(I" + OP + ")V") == uncertain, "ambiguous wrapper");
        var inject = new AdjustableInjectNode(fixture("Inject", "render()V", paint, 0));
        var moved = (AdjustableInjectNode) adjust(runtime, inject, CALLBACK);
        check(moved.getAt().get(0).getOrdinal() == 1 && inject.getAt().get(0).getOrdinal() == 0, "invoke ordinal");
        check(runtime.adjust(List.of(OWNER), "net.irisshaders.blocked.Mixin",
                new MethodNode(0, "test", CALLBACK, null, null), inject) == inject, "dynamic exclusion");
        var returns = new AdjustableInjectNode(fixture("Inject", "finish", "", 0));
        check(((AdjustableInjectNode) adjust(runtime, returns, CALLBACK)).getAt().get(0).getOrdinal() == 1, "return ordinal");
        var inherited = new AdjustableInjectNode(fixture("Inject", "inherited", "Lexample/Base;render()V", -1));
        check(((AdjustableInjectNode) adjust(runtime, inherited, CALLBACK)).getAt().get(0).getTarget()
                .equals("Lexample/Child;render()V"), "inherited call");
        var ambiguous = new AdjustableInjectNode(fixture("Inject", "ambiguous", paint, 0));
        check(adjust(runtime, ambiguous, CALLBACK) == ambiguous, "ambiguous ordinal");
        var changed = new AdjustableInjectNode(fixture("Inject", "replaced", paint, 0));
        check(adjust(runtime, changed, CALLBACK) == changed, "review-only replacement");
        check(analysis.changes(OWNER, "replaced").get(0).kind() == DynamicPatches.Kind.REPLACEMENT, "candidate");
        check(analysis.changes(OWNER, "neighbors").get(0).replacement().equals("Lexample/GL;changed()V"),
                "replacement bounded by calls");
        check(analysis.changes(OWNER, "producer").get(0).kind() == DynamicPatches.Kind.AMBIGUOUS,
                "changed producer outside instruction window");
        check(analysis.changes(OWNER, "ambiguous").get(0).kind() == DynamicPatches.Kind.AMBIGUOUS, "multiple matches");
        check(analysis.changes(OWNER, "overload").isEmpty(), "overload ambiguity");
        System.out.println("VERIFIED ModifyArg, WrapOperation, Computatio and Adapter snapshot comparison");
    }

    private static AdjustableAnnotationNode adjust(StaticMixinAdjuster engine, AdjustableAnnotationNode node, String desc) {
        return engine.adjust(List.of(OWNER), "example.Mixin", new MethodNode(0, "test", desc, null, null), node);
    }

    private static AnnotationNode fixture(String type, String method, String call, int ordinal) {
        var a = new AnnotationNode(type.equals("WrapOperation") ? WRAP : INJECTION + type + ";");
        a.visitArray("method").visit(null, method);
        var at = type.equals("ModifyArg") ? a.visitAnnotation("at", INJECTION + "At;")
                : a.visitArray("at").visitAnnotation(null, INJECTION + "At;");
        at.visit("value", call.isEmpty() ? "RETURN" : "INVOKE");
        if (!call.isEmpty()) at.visit("target", call);
        if (ordinal >= 0) at.visit("ordinal", ordinal);
        return a;
    }

    private static void snapshot(Path root, boolean dirty) throws Exception {
        String owner = OWNER.replace('.', '/');
        var out = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        out.visit(V17, ACC_PUBLIC, owner, null, "java/lang/Object", null);
        for (String name : List.of("render", "ambiguous", "replaced", "overload")) {
            method(out, name + "()V", mv -> {
                if (dirty && !name.equals("replaced")) call(mv, name.equals("ambiguous") ? 1 : 2, "paint");
                call(mv, 1, dirty && name.equals("replaced") ? "draw" : "paint");
            });
        }
        method(out, "overload(I)V", mv -> {});
        method(out, "neighbors()V", mv -> {
            mv.visitMethodInsn(INVOKESTATIC, "example/GL", "begin", "()V", false);
            if (dirty) mv.visitMethodInsn(INVOKESTATIC, "example/GL", "changed", "()V", false);
            else {
                mv.visitInsn(ICONST_1);
                mv.visitMethodInsn(INVOKESTATIC, "example/GL", "paint", "(I)V", false);
            }
            mv.visitMethodInsn(INVOKESTATIC, "example/GL", "end", "()V", false);
        });
        method(out, "producer()V", mv -> {
            if (dirty) call(mv, 3, "paint");
            mv.visitLdcInsn(dirty ? 5 : 4);
            for (int i = 0; i < 5; i++) mv.visitInsn(NOP);
            mv.visitMethodInsn(INVOKESTATIC, "example/GL", "paint", "(I)V", false);
        });
        method(out, "inherited()V", mv -> {
            mv.visitInsn(ACONST_NULL);
            mv.visitMethodInsn(INVOKEVIRTUAL, dirty ? "example/Child" : "example/Base", "render", "()V", false);
        });
        method(out, "finish()V", mv -> {
            if (dirty) {
                var next = new org.objectweb.asm.Label();
                mv.visitInsn(ICONST_0);
                mv.visitJumpInsn(IFEQ, next);
                mv.visitInsn(ICONST_2);
                mv.visitInsn(POP);
                mv.visitInsn(RETURN);
                mv.visitLabel(next);
            }
            for (int i = 0; i < 5; i++) mv.visitInsn(NOP);
            mv.visitInsn(ICONST_1);
            mv.visitInsn(POP);
        });
        write(root, owner, out);
        var child = new ClassWriter(0);
        child.visit(V17, ACC_PUBLIC, "example/Child", null, "example/Base", null);
        write(root, "example/Child", child);
        var base = new ClassWriter(0);
        base.visit(V17, ACC_PUBLIC, "example/Base", null, "java/lang/Object", null);
        method(base, "render()V", mv -> {});
        write(root, "example/Base", base);
    }

    private static void call(MethodVisitor mv, int value, String name) {
        for (int i = 0; i < 5; i++) mv.visitInsn(NOP);
        mv.visitLdcInsn(value);
        mv.visitMethodInsn(INVOKESTATIC, "example/GL", name, "(I)V", false);
        for (int i = 0; i < 5; i++) mv.visitInsn(NOP);
    }

    private static void method(ClassWriter out, String selector, Consumer<MethodVisitor> body) {
        int split = selector.indexOf('(');
        var mv = out.visitMethod(ACC_PUBLIC, selector.substring(0, split), selector.substring(split), null, null);
        mv.visitCode();
        body.accept(mv);
        mv.visitInsn(RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    private static void write(Path root, String name, ClassWriter out) throws Exception {
        var path = root.resolve(name + ".class");
        Files.createDirectories(path.getParent());
        out.visitEnd();
        Files.write(path, out.toByteArray());
    }

    private static void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
    }
}
