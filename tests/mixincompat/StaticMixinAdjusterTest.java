package net.vulkanmod.integration.mixincompat;

import com.bawnorton.mixinsquared.adjuster.tools.AdjustableAtNode;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableInjectNode;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class StaticMixinAdjusterTest {
    private static final List<String> WINDOW = List.of("com.mojang.blaze3d.platform.Window");
    private static final String HANDLER = "(ZLorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    private static final String BRIDGE = "vulkanmod$applySwapInterval";
    private static final String SOURCE = "example.WindowMixin";

    public static void main(String[] args) throws Exception {
        var config = MixinCompat.read("vulkanmod_mixin_compat.json");
        var exclusions = new MixinExclusions(MixinCompat.read("glredirect/vulkanmod_gl_redirect_exclusions.json"));
        var count = new AtomicInteger();
        var engine = new StaticMixinAdjuster(config, exclusions, () -> {
            count.incrementAndGet();
            return List.of();
        });
        var handler = new MethodNode(0, "onSwap", HANDLER, null, null);
        var before = fixture("updateVsync", false);
        before.setRemapper(node -> node.applyRefmap(s -> s.equals("updateVsync")
                ? "Lcom/mojang/blaze3d/platform/Window;m_85409_(Z)V" : s));
        check(engine.adjust(WINDOW, "net.irisshaders.other.Mixin", handler, before) == before, "prefix exclusion");
        check(engine.adjust(WINDOW, "net.vulkanmod.Test", handler, before) == before, "self exclusion");
        check(engine.adjust(List.of("other.Target"), SOURCE, handler, before) == before, "unrelated class");
        check(count.get() == 0, "unnecessary file lookup");

        var out = roundTrip((AdjustableInjectNode) engine.adjust(WINDOW, SOURCE, handler, before));
        check(out.getMethod().equals(List.of(BRIDGE + "(Z)V")), "target method");
        check(out.getAt().get(0).getValue().equals("HEAD") && out.getAt().get(0).getTarget().isEmpty(), "head");
        check(!out.getRemap() && out.getRequire() == 1, "constraints");
        check(before.getMethod().equals(List.of("updateVsync")) &&
                before.getAt().get(0).getValue().equals("INVOKE"), "input mutation");

        var after = fixture("m_85409_(Z)V", true);
        var end = roundTrip((AdjustableInjectNode) engine.adjust(WINDOW, SOURCE, handler, after));
        check(end.getAt().get(0).getValue().equals("RETURN") &&
                end.getAt().get(0).getShift() == At.Shift.NONE, "after and offset reset");
        check(count.get() == 1, "cached source index");

        var mapped = fixture("obfuscated", false);
        mapped.setRemapper(node -> node.applyRefmap(s -> s.replace("obfuscated", "m_85409_")));
        check(engine.adjust(WINDOW, SOURCE, handler, mapped) != mapped, "implicit refmap");
        mapped.setRemap(false);
        check(engine.adjust(WINDOW, SOURCE, handler, mapped) == mapped, "explicit remap=false");
        var unsafe = fixture("updateVsync", false);
        unsafe.setCancellable(true);
        check(engine.adjust(WINDOW, SOURCE, handler, unsafe) == unsafe, "cancellable");
        unsafe.setCancellable(false);
        unsafe.setMethod(List.of("updateVsync", "other"));
        check(engine.adjust(WINDOW, SOURCE, handler, unsafe) == unsafe, "multiple methods");
        check(engine.adjust(List.of(WINDOW.get(0), "other.Target"), SOURCE, handler, before) == before, "multiple classes");
        var shifted = fixture("updateVsync", false);
        var at = shifted.getAt().get(0);
        at.setShift(At.Shift.BEFORE);
        shifted.setAt(List.of(at));
        check(engine.adjust(WINDOW, SOURCE, handler, shifted) == shifted, "negative offset");
        at.setShift(At.Shift.NONE);
        at.setOrdinal(1);
        check(engine.adjust(WINDOW, SOURCE, handler, shifted) == shifted, "unknown ordinal");
        var locals = new MethodNode(0, "onSwap", HANDLER.replace(";)V", ";I)V"), null, null);
        check(engine.adjust(WINDOW, SOURCE, locals, before) == before, "captured local");
        for (String method : List.of("updateVsync(I)V", "other", "Lother/Window;updateVsync(Z)V")) {
            var miss = fixture(method, false);
            check(engine.adjust(WINDOW, SOURCE, handler, miss) == miss, "selector " + method);
        }
        var root = java.nio.file.Path.of(StaticMixinAdjusterTest.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        var byId = new MixinExclusions(MixinCompat.read("glredirect/vulkanmod_gl_redirect_exclusions.json"));
        check(byId.excludes("foreign.Example", () -> null), "unresolved sources");
        check(byId.excludes("integration.mixincompat.StaticMixinAdjusterTest",
                () -> List.of(new MixinExclusions.Source(List.of("other", "oculus"), root.resolve("net/vulkanmod")))),
                "secondary mod id with unrelated package");
        check(!byId.excludes("foreign.Example", List::of), "unknown file");

        var multi = fixture("updateVsync", true);
        var head = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;");
        head.visit("value", "HEAD");
        multi.setAt(List.of(new AdjustableAtNode(head), multi.getAt().get(0)));
        check(engine.adjust(WINDOW, SOURCE, handler, multi) == multi, "cannot move sibling to bridge");
        var direct = config.getAsJsonArray("anchor_mappings").get(0).getAsJsonObject();
        direct.remove("bridge");
        direct.addProperty("replace_invoke", "Lnet/vulkanmod/Test;swap(I)V");
        var simple = new StaticMixinAdjuster(config, exclusions, List::of);
        var edited = roundTrip((AdjustableInjectNode) simple.adjust(WINDOW, SOURCE, handler, multi));
        check(edited.getAt().get(0).getValue().equals("HEAD") &&
                edited.getAt().get(1).getTarget().equals("Lnet/vulkanmod/Test;swap(I)V") &&
                edited.getAt().get(1).getShift() == At.Shift.AFTER &&
                multi.getAt().get(1).getTarget().contains("glfwSwapInterval"), "direct replacement with sibling");
        var duplicate = direct.deepCopy();
        duplicate.addProperty("id", "another-rule");
        config.getAsJsonArray("anchor_mappings").add(duplicate);
        try {
            new StaticMixinAdjuster(config, exclusions, List::of);
            throw new AssertionError("accepted ambiguous rules");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("Ambiguous"), "duplicate selector");
        }
        verifyBridge();
        AdapterTest.run();
        if (args.length > 0) RainFlowTest.run(java.nio.file.Path.of(args[0]));
        System.out.println("VERIFIED static Mixin patches and shared exclusions");
    }

    private static AdjustableInjectNode fixture(String method, boolean after) {
        var node = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Inject;");
        node.visitArray("method").visit(null, method);
        node.visit("require", 1);
        var at = node.visitArray("at").visitAnnotation(null, "Lorg/spongepowered/asm/mixin/injection/At;");
        at.visit("value", "INVOKE");
        at.visit("target", "Lorg/lwjgl/glfw/GLFW;glfwSwapInterval(I)V");
        if (after) at.visitEnum("shift", "Lorg/spongepowered/asm/mixin/injection/At$Shift;", "AFTER");
        return new AdjustableInjectNode(node);
    }

    private static AdjustableInjectNode roundTrip(AdjustableInjectNode input) {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_ABSTRACT, "Fixture", null, "java/lang/Object", null);
        var method = writer.visitMethod(Opcodes.ACC_ABSTRACT, "hook", HANDLER, null, null);
        input.accept(method.visitAnnotation(input.desc, true));
        method.visitEnd();
        writer.visitEnd();
        var node = new ClassNode();
        new ClassReader(writer.toByteArray()).accept(node, 0);
        return new AdjustableInjectNode(node.methods.get(0).visibleAnnotations.get(0));
    }

    private static void verifyBridge() throws Exception {
        var window = new ClassNode();
        try (var input = StaticMixinAdjusterTest.class.getResourceAsStream("/net/vulkanmod/mixin/window/WindowMixin.class")) {
            new ClassReader(input).accept(window, 0);
        }
        for (String name : List.of("vulkanmod$updateVsync", BRIDGE)) {
            var method = window.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
            String call = name.equals(BRIDGE) ? "setVsync" : BRIDGE;
            int calls = 0;
            for (var insn : method.instructions) {
                if (insn instanceof MethodInsnNode invoke && invoke.name.equals(call) && invoke.desc.equals("(Z)V")) calls++;
            }
            check(calls == 1, "bridge call " + call);
        }
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
}
