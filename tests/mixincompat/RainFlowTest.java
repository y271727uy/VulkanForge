package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.adjuster.tools.AdjustableModifyVariableNode;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import net.vulkanmod.integration.mixinrepair.analysis.LocalVariablePatch;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;

import static org.objectweb.asm.Opcodes.*;

/** Read the actual development dependencies. No game classes are defined or distributed here. */
final class RainFlowTest {
    private static final String OWNER = "net/minecraft/client/renderer/LevelRenderer";
    private static final String MIXIN = "com/y271727uy/farmerstales/mixin/minecraft/client/LevelRendererHeavyRainMixin";

    private static ClassNode read(byte[] bytes) {
        var node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES);
        return node;
    }

    private static MethodNode rain(ClassNode owner) {
        return owner.methods.stream().filter(m -> m.name.equals("tickRain")).findFirst().orElseThrow();
    }

    private static ClassNode shifted(byte[] bytes) {
        var node = read(bytes);
        var m = rain(node);
        for (var insn : m.instructions) {
            if (insn instanceof VarInsnNode var && var.var >= 2) var.var++;
            if (insn instanceof IincInsnNode increment && increment.var >= 2) increment.var++;
        }
        for (var local : m.localVariables) if (local.index >= 2) local.index++;
        var start = new LabelNode();
        var end = new LabelNode();
        var init = new InsnList();
        init.add(new InsnNode(FCONST_0));
        init.add(new VarInsnNode(FSTORE, 2));
        init.add(start);
        m.instructions.insert(init);
        m.instructions.add(end);
        m.localVariables.add(new LocalVariableNode("extra", "F", null, start, end, 2));
        m.maxLocals++;
        return node;
    }

    private static void expect(ClassNode a, ClassNode b, boolean ordinal, int from, int to) {
        var change = LocalVariablePatch.compare(a, b, "tickRain", "F", ordinal, from);
        if (to < 0 ? change != null : !new LocalVariablePatch(from, to).equals(change))
            throw new AssertionError("tickRain expected " + from + " -> " + to + ", got " + change);
    }

    private static void write(Path root, ClassNode node) throws Exception {
        var writer = new ClassWriter(0);
        node.accept(writer);
        var file = root.resolve(OWNER + ".class");
        Files.createDirectories(file.getParent());
        Files.write(file, writer.toByteArray());
    }

    static void run(Path farmers) throws Exception {
        byte[] bytes;
        try (var input = RainFlowTest.class.getClassLoader().getResourceAsStream(OWNER + ".class")) {
            if (input == null) throw new AssertionError("Missing mapped Forge LevelRenderer");
            bytes = input.readAllBytes();
        }
        ClassNode mixin;
        try (var jar = new ZipFile(farmers.toFile())) {
            mixin = read(jar.getInputStream(jar.getEntry(MIXIN + ".class")).readAllBytes());
        }
        var handler = mixin.methods.stream().filter(m -> m.name.equals("farmerstales$rainSplashDensity"))
                .findFirst().orElseThrow();
        var annotation = new AdjustableModifyVariableNode(handler.visibleAnnotations.stream()
                .filter(a -> a.desc.endsWith("/ModifyVariable;")).findFirst().orElseThrow());
        if (!"STORE".equals(annotation.getAt().getValue()) || annotation.getOrdinal() != 0 ||
                !handler.desc.equals("(F)F")) throw new AssertionError("FarmersTales sample changed");
        var clean = read(bytes);
        var dirty = shifted(bytes);
        expect(clean, clean, true, 0, -1);
        expect(clean, dirty, true, 0, 1);
        expect(clean, dirty, false, 2, 3);
        expect(dirty, clean, true, 1, 0);

        Path root = Path.of("build/mixin-compat-tests/rain");
        write(root.resolve("clean"), clean);
        write(root.resolve("dirty"), dirty);
        var pair = new DynamicPatches(root.resolve("clean"), root.resolve("dirty"));
        var engine = new StaticMixinAdjuster(MixinCompat.read("vulkanmod_mixin_compat.json"),
                new MixinExclusions(MixinCompat.read("glredirect/vulkanmod_gl_redirect_exclusions.json")),
                List::of, pair);
        var result = (AdjustableModifyVariableNode) engine.adjust(List.of(OWNER), MIXIN, handler, annotation);
        if (result.getOrdinal() != 1 || annotation.getOrdinal() != 0 || result.getAt().getOrdinal() != -1)
            throw new AssertionError("FarmersTales variable ordinal vs @At.ordinal");

        var altered = shifted(bytes);
        var code = rain(altered).instructions;
        for (var n : code) if (n.getOpcode() == FDIV) {
            code.set(n, new InsnNode(FMUL));
            break;
        }
        expect(clean, altered, true, 0, -1);
        // Changing just the second arm must not match even when the final FDIV is identical.
        var divisor = shifted(bytes);
        for (var n : rain(divisor).instructions) if (n.getOpcode() == FCONST_2) {
            rain(divisor).instructions.set(n, new InsnNode(FCONST_1));
            break;
        }
        expect(clean, divisor, true, 0, -1);

        // Preserve the loop and the number of FLOADs, but make one read use the extra slot.
        var redirected = shifted(bytes);
        for (var n : rain(redirected).instructions) if (n.getOpcode() == FLOAD) {
            ((VarInsnNode) n).var = 2;
            break;
        }
        expect(clean, redirected, true, 0, -1);

        // A path bypasses the extra store. Its LVT entry alone cannot establish ordinal 1.
        var partial = shifted(bytes);
        var partialCode = rain(partial).instructions;
        var bypass = new LabelNode();
        partialCode.insert(partialCode.getFirst().getNext(), bypass);
        partialCode.insert(new JumpInsnNode(IFEQ, bypass));
        partialCode.insert(new InsnNode(ICONST_0));
        expect(clean, partial, true, 0, -1);

        var split = shifted(bytes);
        var m = rain(split);
        for (var n : m.instructions) if (n.getOpcode() == FLOAD) {
            var branch = new InsnList();
            var join = new LabelNode();
            branch.add(new InsnNode(ICONST_0));
            branch.add(new JumpInsnNode(IFEQ, join));
            branch.add(new InsnNode(FCONST_1));
            branch.add(new VarInsnNode(FSTORE, 3));
            branch.add(join);
            m.instructions.insertBefore(n, branch);
            break;
        }
        expect(clean, split, true, 0, -1);
        System.out.println("VERIFIED FarmersTales tickRain STORE ordinal 0 -> 1, slot 2 -> 3, ambiguous writes skipped");
    }
}
