package net.vulkanmod.integration.mixinrepair;

import com.bawnorton.mixinsquared.MixinSquaredBootstrap;
import net.vulkanmod.integration.mixinrepair.analysis.DynamicPatches;
import net.vulkanmod.integration.mixinrepair.analysis.CaptureLayout;
import net.vulkanmod.integration.mixinrepair.analysis.LocalVariablePatch;
import com.bawnorton.mixinsquared.adjuster.tools.AdjustableModifyVariableNode;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.service.MixinService;
import probe.TestService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class LiveTest extends ClassLoader {
    private static org.spongepowered.asm.mixin.transformer.IMixinTransformer generator;
    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        if (!name.startsWith("org.spongepowered.asm.synthetic.args.")) return super.findClass(name);
        byte[] bytes = generator.transformClassBytes(name, name, null);
        if (bytes == null) throw new ClassNotFoundException(name);
        return defineClass(name, bytes, 0, bytes.length);
    }
    public static int pack(int n, long l) { return n; }
    public static int pack(long l, double d, int n) { return n * 100 + (int) l * 10 + (int) d; }
    private static final String NAME = "com.mojang.blaze3d.probe.RenderProbe";
    private static final StringBuilder EVENTS = new StringBuilder();

    private static final Object ORIGINAL = new Object(), EXTRA = new Object();
    private static final StringBuilder CAPTURES = new StringBuilder();
    public static Object[] originalArray() { return new Object[]{ORIGINAL}; }
    public static Object[] extraArray() { return new Object[]{EXTRA}; }
    public static Object originalObject() { return ORIGINAL; }
    public static Object extraObject() { return EXTRA; }
    public static int previous;
    public static Integer current = 1;
    public static void anchor() {}
    public static boolean isText(Object value) { return value instanceof String; }
    public interface RootApi { default int inheritedDefault() { return 32; } }
    public interface SubApi extends RootApi {}
    public static class Grandparent implements SubApi { protected int inheritedField = 31; }
    public static class Mid extends Grandparent {}
    private static int emitted;
    public static void boundary() {}
    public static int measure(int n) { return n; }
    public static void emit(int n) { emitted += n; }
    private static boolean vsync;
    public static void oldInterval(int n) { vsync = n != 0; }
    public static void newVsync(boolean enabled) { vsync = enabled; }
    public static class Box {
        public long value;
        public static long global;
        public Box(long n) { value = n; }
    }
    private static int finished, checked;
    public static void branchFinished() { finished++; }
    public static int checked(int n) {
        checked++;
        if (n < 0) throw new IllegalArgumentException();
        return n * 3;
    }
    public interface Api {
        int combine(int n, long l);
        int combine(long l, double d, int n);
    }
    public record Modern(int base) {
        public Integer paint(long added, Integer n) { return base + (int) added + n; }
    }
    public record Legacy(Modern modern) {
        public Legacy other() { return new Legacy(new Modern(100)); }
        public int apply(int n) { throw new AssertionError("old target invoked"); }
    }
    public static Legacy legacy(Modern m) { return new Legacy(m); }
    public static Modern modern(Legacy l) { return l.modern(); }

    public static final class Receiver implements Api {
        public int combine(int n, long l) { return n; }
        public int combine(long l, double d, int n) { return n; }
        public int invoke(long n) { return (int) n * 10; }
    }
    private static int effects, recorded;
    public static long increment(long n) { effects++; return n + 1; }
    public static void recordValue(int n) { recorded += n; }
    public static int combine(int n, int m) { return m; }
    public static int combine(int n, long l) { return n; }
    public static int combine(long l, double d, int n) { return n; }
    public static int timesTen(int n) { return n * 10; }
    private static int starts, ends, passes, results;
    private static final StringBuilder STEPS = new StringBuilder();
    public static void step(int i) { STEPS.append(i); }
    public static void sliceStart() { starts++; }
    public static void sliceEnd() { ends++; }
    public static List<Integer> originalList() { return List.of(2); }
    public static List<Integer> extraList() { return List.of(1); }
    public static String[] originalStrings() { return new String[]{"original"}; }
    public static String[] extraStrings() { return new String[]{"extra"}; }
    public static void checkPass(Object value) {
        if (value != (repairMixed ? ORIGINAL : EXTRA) || ++passes != starts)
            throw new AssertionError("slice or local mismatch " + passes + "/" + starts);
    }
    public static void genericResult(List<Integer> original, String[] words, List<Integer> extra, String[] padding) {
        results++;
        if (original.get(0) != (repairMixed ? 9 : 2) || extra.get(0) != (repairMixed ? 1 : 9) ||
                !words[0].equals(repairMixed ? "edited" : "original") ||
                !padding[0].equals(repairMixed ? "extra" : "edited")) throw new AssertionError("generic writeback");
    }
    public static void nextAnchor() {}
    private static final Object CHANGED = new Object();
    private static int mixedCalls;
    private static boolean repairMixed;
    public static Object changed() { return CHANGED; }
    public static void checkShared(int calls) {
        if (calls != mixedCalls) throw new AssertionError("shared counter " + calls);
    }
    public static void recordMixed(Object captured, Object value, int number) {
        Object expected = mixedCalls == 0 ? (repairMixed ? ORIGINAL : EXTRA) : CHANGED;
        if (captured != expected || value != expected || number != (repairMixed ? 2 : 1) + mixedCalls * 10)
            throw new AssertionError("mixed capture " + mixedCalls + " " + number);
        mixedCalls++;
    }
    public static void result(Object original, int number, Object extra, int padding) {
        if (mixedCalls != 2 || original != (repairMixed ? CHANGED : ORIGINAL) ||
                extra != (repairMixed ? EXTRA : CHANGED) || number != (repairMixed ? 22 : 2) ||
                padding != (repairMixed ? 1 : 21)) throw new AssertionError("writeback " + number + " " + padding);
    }
    public static long padding() { return 13L; }
    public static long number() { return 31L; }
    public static void checkWide(long arg, long number) {
        if (arg != 9L) throw new AssertionError("wide argument");
        CAPTURES.append(number == 31L ? 'N' : number == 13L ? 'P' : '?');
    }
    public static void observe(Object value) {}
    public static void captured(Object value) {
        CAPTURES.append(value == ORIGINAL ? 'O' : value == EXTRA ? 'E' : '?');
    }

    private static int completions;
    public static void finished() { completions++; }
    public static float otherLevel() { return 5.0F; }
    public static float rainLevel() { return 4.0F; }
    public static int extra() { return 1; }
    public static int original() { return 2; }
    public static void begin() { EVENTS.append('B'); }
    public static void draw(int value) { EVENTS.append(value); }
    public static void mark() { EVENTS.append('*'); }
    public static void skip() { EVENTS.append('S'); }
    public static void end() { EVENTS.append('E'); }
    public static class Base {
        public void signal() { EVENTS.append('I'); }
    }
    public static final class Child extends Base {}

    private static ClassNode read(Path file) throws Exception {
        var node = new ClassNode();
        new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_FRAMES);
        return node;
    }

    private static MethodNode method(ClassNode node, String name) {
        return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }

    private static void checkFlow(ClassNode clean, Path file, String name,
                                  java.util.function.Consumer<MethodNode> mutate) throws Exception {
        var dirty = read(file);
        if (!new LocalVariablePatch(0, 1).equals(LocalVariablePatch.compare(clean, dirty, name, "F", true, 0)))
            throw new AssertionError("expected migration " + name);
        mutate.accept(method(dirty, name));
        if (LocalVariablePatch.compare(clean, dirty, name, "F", true, 0) != null)
            throw new AssertionError("unsafe migration " + name);
    }

    private static void checkControlFlow(ClassNode clean, Path file) throws Exception {
        checkFlow(clean, file, "dense", m -> {
            for (var n : m.instructions)
                if (n instanceof TableSwitchInsnNode t) java.util.Collections.swap(t.labels, 0, 1);
        });
        checkFlow(clean, file, "sparse", m -> {
            for (var n : m.instructions)
                if (n instanceof LookupSwitchInsnNode s) s.keys.set(1, 201);
        });
        checkFlow(clean, file, "sparse", m -> {
            for (var n : m.instructions)
                if (n instanceof LookupSwitchInsnNode s) s.dflt = s.labels.get(0);
        });
        checkFlow(clean, file, "guarded", m -> java.util.Collections.swap(m.tryCatchBlocks, 0, 1));
        checkFlow(clean, file, "guarded", m -> m.tryCatchBlocks.get(0).type = "java/lang/RuntimeException");
        checkFlow(clean, file, "guarded", m -> m.tryCatchBlocks.remove(0));
        checkFlow(clean, file, "reuse", m -> {
            for (var n : m.instructions)
                if (n instanceof MethodInsnNode call && call.name.equals("otherLevel")) call.name = "extraLevel";
        });
        var dirty = read(file);
        var reused = method(dirty, "reuse");
        if (!new LocalVariablePatch(3, 4).equals(LocalVariablePatch.compare(clean, dirty, "reuse", "F", false, 3)))
            throw new AssertionError("reused index");
        // Move only the second lifetime to a different slot. A single index can no longer select both.
        var second = reused.localVariables.stream().filter(l -> l.name.equals("second")).findFirst().orElseThrow();
        int old = second.index;
        second.index = reused.maxLocals++;
        for (var n = second.start.getPrevious(); n != second.end; n = n.getNext())
            if (n instanceof VarInsnNode v && v.var == old) v.var = second.index;
        if (LocalVariablePatch.compare(clean, dirty, "reuse", "F", false, 3) != null)
            throw new AssertionError("split lifetimes");
        System.out.println("VERIFIED table/lookup switches, exception handlers, finally and reused slots");
    }

    private static void checkCaptures(ClassNode clean, Path file, DynamicPatches pair) throws Exception {
        checkExtraRejections(clean);
        String call = "Lnet/vulkanmod/integration/mixinrepair/LiveTest;anchor()V";
        var dirty = read(file);
        var all = pair.captures(dirty, "repeated", call, -1);
        var selected = pair.captures(dirty, "repeated", call, 1);
        if (all == null || all.size() != 2 || selected == null || selected.size() != 1 ||
                pair.captures(dirty, "repeated", call, 2) != null)
            throw new AssertionError("multi-site cardinality");
        // Prove each half is individually resolvable, but the required slots disagree.
        for (int i = 0; i < 2; i++) {
            String anchor = i == 0 ? call : call.replace("anchor", "nextAnchor");
            var site = pair.capture(dirty, "conflict", anchor);
            if (site == null || site.map(site.before().captured().get(0)).slot() != 3 - i)
                throw new AssertionError("conflicting slots " + i);
        }
        var layout = pair.capture(dirty, "capture", call);
        if (layout == null || layout.map(layout.before().captured().get(0)).slot() != 2)
            throw new AssertionError("expected object in slot 2");
        for (var n : method(dirty, "capture").instructions)
            if (n instanceof MethodInsnNode m && m.name.equals("extraObject")) m.name = "originalObject";
        if (pair.capture(dirty, "capture", call) != null)
            throw new AssertionError("stale snapshot accepted");
        var ambiguous = CaptureLayout.compare(clean, dirty, "capture", call);
        if (ambiguous == null || ambiguous.map(ambiguous.before().captured().get(0)) != null)
            throw new AssertionError("duplicate object producer");
        dirty = read(file);
        var code = method(dirty, "capture").instructions;
        for (var n : code) if (n instanceof MethodInsnNode m && m.name.equals("anchor")) {
            code.insert(n, m.clone(null));
            break;
        }
        if (CaptureLayout.compare(clean, dirty, "capture", call) != null)
            throw new AssertionError("multiple capture anchors");
        dirty = read(file);
        method(dirty, "wide").localVariables.clear();
        if (CaptureLayout.compare(clean, dirty, "wide", "") != null)
            throw new AssertionError("missing capture table");
        System.out.println("VERIFIED capture layout, ambiguous origins, repeated anchors and stale snapshots");
    }

    private static void checkLocals(DynamicPatches pair, Path cleanFile, Path dirtyFile) throws Exception {
        var engine = new StaticMixinAdjuster(MixinCompat.read("vulkanmod_mixin_compat.json"),
                new MixinExclusions(MixinCompat.read("glredirect/vulkanmod_gl_redirect_exclusions.json")),
                List::of, pair);
        for (boolean load : List.of(true, false)) {
            String key = load ? "index" : "ordinal";
            int original = load ? 1 : 0;
            var annotation = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/ModifyVariable;");
            annotation.visitArray("method").visit(null, load ? "load" : "store");
            annotation.visit(key, original);
            annotation.visitAnnotation("at", "Lorg/spongepowered/asm/mixin/injection/At;")
                    .visit("value", load ? "LOAD" : "STORE");
            var input = new AdjustableModifyVariableNode(annotation);
            var handler = new MethodNode(0, "adjust", "(I)I", null, null);
            var result = engine.adjust(List.of(NAME), "probe.mixins.Callbacks", handler, input);
            if (result.<Integer>get(key).orElseThrow() != original + 1 ||
                    input.<Integer>get(key).orElseThrow() != original || result.get("slice").isPresent())
                throw new AssertionError("manual " + key);
            input.setArgsOnly(true);
            if (engine.adjust(List.of(NAME), "probe.mixins.Callbacks", handler, input) != input)
                throw new AssertionError("argsOnly");
        }
        var clean = read(cleanFile);
        checkControlFlow(clean, dirtyFile);
        checkCaptures(clean, dirtyFile, pair);
        var dirty = read(dirtyFile);
        var load = dirty.methods.stream().filter(m -> m.name.equals("load")).findFirst().orElseThrow();
        if (LocalVariablePatch.compare(clean, dirty, "load", "I", false, 1) == null)
            throw new AssertionError("missing baseline repair");
        for (var insn : load.instructions)
            if (insn instanceof MethodInsnNode call && call.name.equals("extra")) call.name = "original";
        if (LocalVariablePatch.compare(clean, dirty, "load", "I", false, 1) != null)
            throw new AssertionError("duplicate producer");
        dirty = read(dirtyFile);
        var store = dirty.methods.stream().filter(m -> m.name.equals("store")).findFirst().orElseThrow();
        store.localVariables.add(store.localVariables.get(0));
        if (LocalVariablePatch.compare(clean, dirty, "store", "I", true, 0) != null)
            throw new AssertionError("reused slot");
        store.localVariables.clear();
        if (LocalVariablePatch.compare(clean, dirty, "store", "I", true, 0) != null)
            throw new AssertionError("stripped LVT");
    }

    private static int rejectedCalls;
    public static void rejected(Object value) {
        if (value != EXTRA) throw new AssertionError("partially migrated conflicting targets");
        rejectedCalls++;
    }

    private static void checkExtraRejections(ClassNode clean) {
        var handler = new MethodNode(2, "adjust", "(I)I", null, null);
        for (String reason : List.of("wrongIndex", "wrongShift", "multiple", "conflictingMethods")) {
            var node = new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/ModifyVariable;");
            node.visit("method", reason.equals("conflictingMethods") ? List.of("assigned", "expr") : List.of("assigned"));
            node.visit("index", reason.equals("wrongIndex") ? 2 : 1);
            var at = node.visitAnnotation("at", "Lorg/spongepowered/asm/mixin/injection/At;");
            at.visit("value", "INVOKE");
            at.visit("target", "Lnet/vulkanmod/integration/mixinrepair/LiveTest;measure(I)I");
            at.visitEnum("shift", "Lorg/spongepowered/asm/mixin/injection/At$Shift;", "BY");
            at.visit("by", reason.equals("wrongShift") ? 1 : 2);
            var copy = new ClassNode();
            clean.accept(copy);
            if (reason.equals("multiple")) {
                var method = copy.methods.stream().filter(m -> m.name.equals("assigned")).findFirst().orElseThrow();
                var duplicate = new org.objectweb.asm.tree.InsnList();
                duplicate.add(new org.objectweb.asm.tree.InsnNode(4));
                duplicate.add(new MethodInsnNode(184, "net/vulkanmod/integration/mixinrepair/LiveTest", "measure", "(I)I", false));
                duplicate.add(new VarInsnNode(54, 1));
                method.instructions.insert(duplicate);
            }
            if (ExtraInjectors.prepare(copy, handler, node, s -> s, (n, d) -> null) || !node.desc.endsWith("/ModifyVariable;"))
                throw new AssertionError("unsafe conversion " + reason);
        }
    }

    private static void verifySignatures() {
        String ref = "Lcom/llamalad7/mixinextras/sugar/ref/LocalRef";
        var types = new org.objectweb.asm.Type[]{org.objectweb.asm.Type.getType(ref + ";")};
        for (var test : List.of(
                new String[]{"<T:Ljava/lang/Number;>", "TT;", "Ljava/lang/Number;"},
                new String[]{"<T::Ljava/util/List<Ljava/lang/String;>;>", "[TT;", "[Ljava/util/List;"},
                new String[]{"", "Lpkg/Outer<Ljava/lang/String;>.Inner<Ljava/lang/Integer;>;", "Lpkg/Outer$Inner;"},
                new String[]{"", "[[I", "[[I"},
                new String[]{"", "+Ljava/lang/Number;", "Ljava/lang/Number;"},
                new String[]{"", "-Ljava/lang/Number;", null},
                new String[]{"", "*", null},
                new String[]{"", "TU;", null})) {
            String signature = test[0] + "(" + ref + "<" + test[1] + ">;)V";
            var actual = CaptureSignatures.parse(signature, types);
            if (test[2] == null ? actual != null : !List.of(ref + "<" + test[2] + ">;").equals(actual))
                throw new AssertionError(signature + " resolved to " + actual);
        }
    }

    private static com.google.gson.JsonObject withWindowRule(com.google.gson.JsonObject fixture) {
        var production = MixinCompat.read("vulkanmod_mixin_compat.json");
        new RedirectMappings(production);
        var window = production.getAsJsonArray("redirect_mappings").get(0).getAsJsonObject();
        window.addProperty("target_class", NAME);
        window.addProperty("invoke", "Lnet/vulkanmod/integration/mixinrepair/LiveTest;oldInterval(I)V");
        window.addProperty("replace_invoke", "Lnet/vulkanmod/integration/mixinrepair/LiveTest;newVsync(Z)V");
        fixture.getAsJsonArray("redirect_mappings").add(window);
        for (String invalid : List.of("missing", "duplicate", "outOfRange")) {
            var bad = fixture.deepCopy();
            var mappings = bad.getAsJsonArray("redirect_mappings");
            switch (invalid) {
                case "missing" -> bad.remove("type_adapters");
                case "duplicate" -> mappings.add(mappings.get(0).deepCopy());
                case "outOfRange" -> mappings.get(0).getAsJsonObject().getAsJsonArray("old_from_new")
                        .set(0, new com.google.gson.JsonPrimitive(10));
            }
            try {
                new RedirectMappings(bad);
                throw new AssertionError("accepted invalid redirect " + invalid);
            } catch (IllegalArgumentException expected) {
                // Reject malformed rules before the first transformation.
            }
        }
        var global = new com.google.gson.JsonObject();
        global.addProperty("Lnet/vulkanmod/integration/mixinrepair/LiveTest$Legacy;",
                "Lnet/vulkanmod/integration/mixinrepair/LiveTest$Modern;");
        fixture.add("global_types", global);
        fixture.add("generated_mixins", com.google.gson.JsonParser.parseString("""
                [{"mixin":"probe.mixins.Parts","target_class":"com.mojang.blaze3d.probe.RenderProbe$Fresh",
                  "target_methods":{"number()I":"renamed()I"},
                  "include_methods":["mappedArg(I)I","addBonus(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"]},
                 {"mixin":"probe.mixins.Parts","target_class":"com.mojang.blaze3d.probe.RenderProbe$Missing",
                  "include_methods":["onlyMain()I"]},
                 {"mixin":"probe.mixins.Parts","target_class":"com.mojang.blaze3d.probe.RenderProbe",
                  "include_methods":["onlyMain()I"]}]
                """));
        fixture.add("structure_mappings", com.google.gson.JsonParser.parseString("""
                [
                  {"mixin":"probe.mixins.Parts","target_class":"com.mojang.blaze3d.probe.RenderProbe","remove_methods":["onlyOther()I"],"make_public":["sharedValue()I"]},
                  {"mixin":"probe.mixins.Parts","target_class":"com.mojang.blaze3d.probe.RenderProbe$Other","remove_methods":["onlyMain()I"]}
                ]
                """));
        fixture.add("parameter_mappings", com.google.gson.JsonParser.parseString("""
                [
                  {"kind":"shadow","target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"originalCall(IJ)I",
                   "to":"updatedCall(JLjava/lang/Integer;II)Ljava/lang/Integer;","arguments":[1,0,{"constant":5},0]},
                  {"kind":"inject","target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"originalHook(IJD)I",
                   "to":"updatedHook(JLjava/lang/String;Ljava/lang/Integer;)I"},
                  {"kind":"inject","target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"beforeExplicit(IIJ)I",
                   "to":"afterExplicit(II)I","arguments":[1,0,{"constant":7}]}
                ]
                """));
        fixture.add("member_mappings", com.google.gson.JsonParser.parseString("""
                [
                  {"target_class":"net.vulkanmod.integration.mixinrepair.LiveTest","from":"previous:I","to":"current:Ljava/lang/Integer;"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"previousLevel:I","to":"currentLevel:I"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"previousQuery()I","to":"currentQuery()I"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"wrapOld(I)I","to":"wrapNew(I)I"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"legacyInherited:I","to":"inheritedField:I"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"legacyDefault()I","to":"inheritedDefault()I"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"oldCount:I","to":"count:Ljava/lang/Integer;"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"oldStaticShadow(I)I","to":"newStaticShadow(I)I"},
                  {"target_class":"com.mojang.blaze3d.probe.RenderProbe","from":"oldAdd(I)I","to":"add(Ljava/lang/Integer;)Ljava/lang/Integer;"}
                ]
                """));
        for (String invalid : List.of("duplicate", "arity", "missingAdapter", "badIndex", "badConversion", "badArity")) {
            var bad = fixture.deepCopy();
            var members = bad.getAsJsonArray("member_mappings");
            var arguments = bad.getAsJsonArray("parameter_mappings").get(0).getAsJsonObject().getAsJsonArray("arguments");
            switch (invalid) {
                case "badIndex" -> arguments.set(0, new com.google.gson.JsonPrimitive(2));
                case "badConversion" -> arguments.set(1, new com.google.gson.JsonPrimitive(1));
                case "badArity" -> arguments.remove(0);
                case "duplicate" -> members.add(members.get(0).deepCopy());
                case "arity" -> members.get(2).getAsJsonObject().addProperty("to", "currentQuery(I)I");
                case "missingAdapter" -> bad.remove("type_adapters");
            }
            try {
                new MemberMappings(bad, null, List::of);
                throw new AssertionError("invalid member mapping " + invalid);
            } catch (IllegalArgumentException expected) {
                // Validation happens at configuration load.
            }
        }
        return fixture;
    }

    private static void verifyStructure() throws Exception {
        var ints = org.objectweb.asm.Type.getArgumentTypes("(II)V");
        var diff = net.vulkanmod.integration.mixinrepair.analysis.EnhancedParamsDiff.match(
                ints, List.of("", ""), ints, List.of("", ""), org.objectweb.asm.Type::equals);
        if (!java.util.Arrays.equals(diff, new int[]{-1, -1})) throw new AssertionError("ambiguous integer arguments");
        var configEmpty = new com.google.gson.JsonObject();
        var plan = new ParameterTransform(new TypeAdapters(configEmpty));
        try {
            var input = new MethodNode(1, "changed", "(II)V", null, null);
            plan.plan(ints, input, ints, null, null, i -> false);
            throw new AssertionError("silently discarded live parameters");
        } catch (IllegalArgumentException expected) {
            // No source names or unique types.
        }
        System.out.println("VERIFIED ambiguous parameter rejection");
        var config = com.google.gson.JsonParser.parseString("""
                {"structure_mappings":[{"mixin":"Parts","target_class":"Target","remove_methods":["onlyOther()I"]}]}
                """).getAsJsonObject();
        try (var in = LiveTest.class.getResourceAsStream("/probe/mixins/Parts.class")) {
            var node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            var kept = node.methods.stream().filter(m -> m.name.equals("onlyMain")).findFirst().orElseThrow();
            kept.instructions.add(new org.objectweb.asm.tree.LdcInsnNode(
                    new org.objectweb.asm.Handle(org.objectweb.asm.Opcodes.H_INVOKEVIRTUAL, node.name, "onlyOther", "()I", false)));
            if (new StructureMappings(config).apply("Parts", "Target", node))
                throw new AssertionError("dangling method handle");
        }
        var graph = new java.util.HashMap<String, ClassNode>();
        for (String name : List.of("Root", "Left", "Right", "Leaf")) {
            var node = new ClassNode();
            node.name = name;
            graph.put(name, node);
        }
        graph.get("Leaf").interfaces.addAll(List.of("Left", "Right"));
        var search = new net.vulkanmod.integration.mixinrepair.analysis.Hierarchy(graph::get);
        for (String name : List.of("Left", "Right")) {
            graph.get(name).interfaces.add("Root");
            graph.get(name).visitMethod(1, "value", "()I", null, null);
        }
        if (search.resolve(graph.get("Leaf"), "value", "()I") != null) throw new AssertionError("competing defaults");
        graph.get("Right").methods.clear();
        if (!search.resolve(graph.get("Leaf"), "value", "()I").owner().equals("Left"))
            throw new AssertionError("unique default");
        graph.get("Root").interfaces.add("Right");
        if (search.resolve(graph.get("Leaf"), "value", "()I") != null) throw new AssertionError("cyclic interfaces");
        System.out.println("VERIFIED structure dependencies, competing defaults and cyclic interfaces");
    }

    public static void main(String[] args) throws Exception {
        if (args[0].equals("auto")) verifyStructure();
        verifySignatures();
        String mode = args[0];
        Path root = Path.of("build/mixin-compat-tests/live");
        Path export = Files.createTempDirectory(Files.createDirectories(root), mode);
        System.setProperty("vulkanmod.mixinCompat.dumpDir", export.toString());
        if (mode.equals("disabled")) System.setProperty("vulkanmod.mixinCompat.auto", "false");
        boolean replay = mode.equals("replay");
        if (replay) {
            Path session = Path.of(Files.readString(root.resolve("session.txt")));
            System.setProperty("vulkanmod.mixinCompat.clean", session.resolve("clean").toString());
            System.setProperty("vulkanmod.mixinCompat.dirty", session.resolve("dirty").toString());
        }
        if (mode.equals("manual")) {
            // An explicit no-change pair must take precedence over the live rewrite.
            System.setProperty("vulkanmod.mixinCompat.clean", root.toString());
            System.setProperty("vulkanmod.mixinCompat.dirty", root.toString());
        }
        MixinBootstrap.init();
        var service = (TestService) MixinService.getService();
        var transformer = service.transformer();
        generator = transformer;
        var phase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
        phase.setAccessible(true);
        phase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        com.llamalad7.mixinextras.MixinExtrasBootstrap.init();
        MixinSquaredBootstrap.init();
        Path classes = Path.of(LiveTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var impact = MixinCompat.read(ImpactIndex.RESOURCE);
        impact.getAsJsonArray("sites").add(new com.google.gson.Gson().toJsonTree(new ImpactIndex.Site(
                "probe/mixins/AnonymousProbe", NAME + "$1", "", "Mixin", "", "", -1, "NONE", 0, "")));
        MixinCompat.register(() -> mode.equals("excluded")
                ? List.of(new MixinExclusions.Source(List.of("oculus"), classes))
                : List.of(), withWindowRule(com.google.gson.JsonParser.parseString("""
                {
                  "schema_version": 1,
                  "anchor_mappings": [],
                  "type_adapters": [
                    "Lnet/vulkanmod/integration/mixinrepair/LiveTest;legacy(Lnet/vulkanmod/integration/mixinrepair/LiveTest$Modern;)Lnet/vulkanmod/integration/mixinrepair/LiveTest$Legacy;",
                    "Lnet/vulkanmod/integration/mixinrepair/LiveTest;modern(Lnet/vulkanmod/integration/mixinrepair/LiveTest$Legacy;)Lnet/vulkanmod/integration/mixinrepair/LiveTest$Modern;"
                  ],
                  "redirect_mappings": [
                    {
                      "target_class": "com.mojang.blaze3d.probe.RenderProbe",
                      "methods": [
                        "cross(Lnet/vulkanmod/integration/mixinrepair/LiveTest$Modern;I)I"
                      ],
                      "invoke": "Lnet/vulkanmod/integration/mixinrepair/LiveTest$Legacy;apply(I)I",
                      "invoke_opcode": "INVOKEVIRTUAL",
                      "replace_invoke": "Lnet/vulkanmod/integration/mixinrepair/LiveTest$Modern;paint(JLjava/lang/Integer;)Ljava/lang/Integer;",
                      "replacement_opcode": "INVOKEVIRTUAL",
                      "old_from_new": [
                        0,
                        2
                      ],
                      "new_from_old": [
                        0,
                        -1,
                        1
                      ]
                    }
                  ]
                }
                """).getAsJsonObject()), impact);
        // A cached but unselected config has no PluginHandle. It must not block the active host.
        org.spongepowered.asm.mixin.transformer.Config.create("live-dormant.mixins.json",
                MixinEnvironment.getDefaultEnvironment());
        Mixins.addConfiguration("live-companion.mixins.json");
        Mixins.addConfiguration("live-test.mixins.json");
        String resource = NAME.replace('.', '/') + ".class";
        try (var input = service.getResourceAsStream(resource)) {
            var originalBytes = input.readAllBytes();
            // Simulate the new API before Mixin sees the target. The old field and overload are absent.
            if (mode.equals("auto") || replay) {
                var node = new ClassNode();
                new ClassReader(originalBytes).accept(node, 0);
                node.methods.removeIf(m -> m.name.equals("oldStaticShadow") || m.name.equals("originalCall"));
                node.fields.stream().filter(f -> f.name.equals("payload")).forEach(f -> f.desc = f.desc.replace("$Legacy;", "$Modern;"));
                node.methods.stream().filter(m -> m.name.equals("echo")).forEach(m -> {
                    m.desc = m.desc.replace("$Legacy;", "$Modern;");
                    m.localVariables.forEach(v -> v.desc = v.desc.replace("$Legacy;", "$Modern;"));
                });
                var writer = new org.objectweb.asm.ClassWriter(0);
                node.accept(writer);
                originalBytes = writer.toByteArray();
            }
            String fresh = NAME + "$Fresh";
            try (var stream = service.getResourceAsStream(fresh.replace('.', '/') + ".class")) {
                var result = transformer.transformClassBytes(fresh, fresh, stream.readAllBytes());
                var type = new LiveTest().defineClass(fresh, result, 0, result.length);
                int value = (int) type.getMethod("renamed").invoke(type.getConstructor().newInstance());
                int mapped = (int) type.getMethod("mapped").invoke(type.getConstructor().newInstance());
                if (mapped != (mode.equals("auto") ? 42 : 3)) throw new AssertionError("generated refmap " + mapped);
                System.out.println("VERIFIED companion method and @At refmap " + mode + " mapped=" + mapped);
                if (value != (mode.equals("auto") ? 42 : 7)
                        || java.util.Arrays.stream(type.getDeclaredMethods()).anyMatch(m -> m.getName().equals("onlyMain")))
                    throw new AssertionError("generated target " + value);
                System.out.println("VERIFIED generated mixin " + mode + " value=" + value);
            }
            var bytes = transformer.transformClassBytes(NAME, NAME, originalBytes);
            var cls = new LiveTest().defineClass(NAME, bytes, 0, bytes.length);
            var instance = cls.getConstructor().newInstance();
            if (!cls.getMethod("mapped").invoke(instance).equals(42)) throw new AssertionError("source refmap");
            if (!cls.getMethod("number").invoke(instance).equals(42))
                throw new AssertionError("original handler was modified");
            if (mode.equals("auto")) {
                if (!cls.getMethod("onlyMain").invoke(instance).equals(11)
                        || !cls.getMethod("sharedValue").invoke(instance).equals(33)
                        || java.util.Arrays.stream(cls.getDeclaredMethods()).anyMatch(m -> m.getName().equals("onlyOther")))
                    throw new AssertionError("main split");
                for (String suffix : new String[]{"$Other", "$1"}) {
                    String name = NAME + suffix;
                    var node = new org.objectweb.asm.tree.ClassNode();
                    try (var stream = service.getResourceAsStream(name.replace('.', '/') + ".class")) {
                        new org.objectweb.asm.ClassReader(stream).accept(node, 0);
                    }
                    boolean anonymous = suffix.equals("$1");
                    if (anonymous) node.fields.get(0).name = "renamed";
                    var out = new org.objectweb.asm.ClassWriter(0);
                    node.accept(out);
                    var data = transformer.transformClassBytes(name, name, out.toByteArray());
                    var part = new LiveTest().defineClass(name, data, 0, data.length);
                    var ctor = part.getDeclaredConstructor();
                    ctor.setAccessible(true);
                    var read = part.getDeclaredMethod(anonymous ? "readCapture" : "onlyOther");
                    read.setAccessible(true);
                    if (!read.invoke(ctor.newInstance()).equals(anonymous ? 1 : 22)
                            || java.util.Arrays.stream(part.getDeclaredMethods()).anyMatch(m -> m.getName().equals("onlyMain")))
                        throw new AssertionError(name);
                }
            }
            cls.getMethod("draw", boolean.class).invoke(instance, true);
            cls.getMethod("finish", boolean.class).invoke(instance, false);
            cls.getMethod("finish", boolean.class).invoke(instance, true);
            cls.getMethod("inherited", Child.class).invoke(instance, new Child());
            cls.getMethod("modify").invoke(instance);
            cls.getMethod("wrap").invoke(instance);
            cls.getMethod("load").invoke(instance);
            cls.getMethod("store").invoke(instance);
            var rain = cls.getMethod("rain", boolean.class, boolean.class);
            boolean repaired = mode.equals("auto") || replay;
            var autoResult = cls.getMethod("autoHook", long.class, String.class, int.class, int.class).invoke(instance, 7L, "x", 5, 3);
            if (!autoResult.equals(repaired ? 42 : -2)) throw new AssertionError("automatic parameter diff " + autoResult);
            if (!cls.getMethod("testStaticShadow").invoke(instance).equals(repaired ? 42 : 2))
                throw new AssertionError("static shadow");
            var shadowResult = cls.getMethod("checkShadowMethod").invoke(instance);
            var softResult = cls.getMethod("updatedHook", long.class, String.class, Integer.class).invoke(instance, 30L, "x", 12);
            var explicitResult = cls.getMethod("afterExplicit", int.class, int.class).invoke(instance, 5, 3);
            if (!shadowResult.equals(repaired ? 30 : -2) || !softResult.equals(repaired ? 42 : -2)
                    || !explicitResult.equals(repaired ? 42 : -2))
                throw new AssertionError("method migration " + shadowResult + "/" + softResult + "/" + explicitResult);
            System.out.println("VERIFIED shadow methods, handles, soft and explicit parameters " + mode);
            Object upgrade = cls.getMethod("upgraded", int.class, long.class).invoke(instance, 4, 9L);
            Object wrapped = cls.getMethod("wrappedResult").invoke(instance);
            if (!upgrade.equals(repaired ? 13 : 4) || !wrapped.equals((original() + (repaired ? 7 : 0)) * 10))
                throw new AssertionError(mode + " upgrade=" + upgrade + " wrapped=" + wrapped);
            if (!cls.getMethod("ambiguousArg", int.class).invoke(instance, 5).equals(5) ||
                    !cls.getMethod("singleArg", int.class).invoke(instance, 5).equals(repaired ? 10 : 5))
                throw new AssertionError("ambiguous or single parameter upgrade " + mode);
            System.out.println("VERIFIED argument remap, wide bridge, ambiguity and wrapped return " + mode);
            Box box = (Box) cls.getMethod("makeBox", long.class).invoke(instance, 7L);
            if (box.value != 12L) throw new AssertionError("new");
            try {
                cls.getMethod("makeBox", long.class).invoke(instance, -1L);
                throw new AssertionError("null factory result");
            } catch (java.lang.reflect.InvocationTargetException e) {
                if (!(e.getCause() instanceof NullPointerException)) throw e;
            }
            cls.getMethod("writeBox", Box.class, long.class).invoke(instance, box, 10L);
            cls.getMethod("writeGlobal", long.class).invoke(instance, 20L);
            if (box.value != 12 || Box.global != 24 ||
                    !cls.getMethod("readBox", Box.class).invoke(instance, box).equals(13L) ||
                    !cls.getMethod("readGlobal").invoke(instance).equals(27L)) throw new AssertionError("fields");
            var branch = cls.getMethod("branchCall", int.class);
            for (int i : new int[]{0, 1, 2, -1})
                if (!branch.invoke(instance, i).equals(switch (i) { case 0 -> 42; case 1 -> 6; case 2 -> 12; default -> -100; }))
                    throw new AssertionError("branch " + i);
            if (finished != 4 || checked != 3) throw new AssertionError("branch effects");
            var conversions = java.util.Arrays.stream(cls.getDeclaredMethods())
                    .filter(m -> m.getName().matches(".*redirect(readBox|writeBox|readGlobal|writeGlobal|Branch|Box)$"))
                    .filter(m -> java.util.Arrays.stream(m.getParameterTypes()).anyMatch(t -> t.getName().endsWith(".Operation")))
                    .map(java.lang.reflect.Method::getName).toList();
            if (conversions.size() != (repaired ? 6 : 0)) throw new AssertionError("conversions " + conversions);
            System.out.println("VERIFIED redirect branches, exception regions, fields and NEW " + mode);
            var vsyncBridge = cls.getDeclaredMethod("vulkanmod$applySwapInterval", boolean.class);
            vsyncBridge.setAccessible(true);
            for (boolean enabled : List.of(false, true)) {
                vsyncBridge.invoke(instance, enabled);
                if (vsync != (enabled ^ repaired)) throw new AssertionError("vsync bridge " + mode);
            }
            var cross = cls.getMethod("cross", Modern.class, int.class);
            Object value = cross.invoke(instance, new Modern(10), 4);
            if (!value.equals(repaired ? 118 : 23) ||
                    !cross.invoke(instance, new Modern(10), -1).equals(repaired ? 77 : 18))
                throw new AssertionError("cross-target redirect " + mode + " " + value);
            System.out.println("VERIFIED receiver replacement, type adapters and preserved operands " + mode);
            var payload = new Legacy(new Modern(12));
            if (!payload.equals(cls.getMethod("roundTrip", Legacy.class).invoke(instance, payload)) ||
                    !payload.equals(cls.getMethod("getPayload").invoke(instance)) ||
                    !payload.equals(cls.getMethod("callEcho", Legacy.class).invoke(instance, payload)) ||
                    !cls.getMethod("externalReadWrite", int.class).invoke(instance, 6).equals(repaired ? 12 : 7))
                throw new AssertionError("global member type migration " + mode);
            if (!cls.getMethod("getPreviousLevel").invoke(instance).equals(repaired ? 8 : 5) ||
                    !cls.getMethod("callPreviousQuery").invoke(instance).equals(repaired ? 17 : 13))
                throw new AssertionError("same-type redirects " + mode);
            var shadow = cls.getMethod("exerciseShadow").invoke(instance);
            var getter = cls.getMethod("getOldCount").invoke(instance);
            cls.getMethod("setCountCompat", int.class).invoke(instance, 20);
            var invoker = cls.getMethod("invokeOldAdd", int.class).invoke(instance, 4);
            if (!shadow.equals(repaired ? 11 : 3) || !getter.equals(shadow) || !invoker.equals(24))
                throw new AssertionError("member migration " + mode + " " + shadow + " " + getter + " " + invoker);
            System.out.println("VERIFIED shadow, accessor and invoker " + mode);
            var direct = cls.getMethod("directReturn").invoke(instance);
            if (!direct.equals(repaired ? 46 : 6)) throw new AssertionError("direct return " + mode + " " + direct);
            cls.getMethod("conditional").invoke(instance);
            var extras = List.of(cls.getMethod("expr").invoke(instance), emitted,
                    cls.getMethod("returning", boolean.class).invoke(instance, true),
                    cls.getMethod("returning", boolean.class).invoke(instance, false),
                    cls.getMethod("wrapNew", int.class).invoke(instance, 7),
                    cls.getMethod("wrapOld", int.class).invoke(instance, 7),
                    cls.getMethod("assigned").invoke(instance));
            if (!extras.equals(repaired ? List.of(12, 1, 8, 24, 19, 7, 35) : List.of(2, 2, 28, 4, 14, 11, 5)))
                throw new AssertionError("extra injectors " + mode + " " + extras);
            System.out.println("VERIFIED extra injectors and assignment conversion " + mode);
            var check = cls.getMethod("typeCheck", Object.class);
            long tests = java.util.Arrays.stream(cls.getDeclaredMethods()).filter(m -> m.getName().startsWith("vulkanmod$instanceof$")).count();
            if (!check.invoke(instance, "x").equals(repaired ? 2 : 1) ||
                    !check.invoke(instance, 1).equals(repaired ? 1 : 2) ||
                    !cls.getMethod("equivalentCheck", Object.class).invoke(instance, "s").equals(1) ||
                    tests != (repaired ? 2 : 0)) throw new AssertionError("instanceof " + mode + " " + tests);
            if (!cls.getMethod("getInherited").invoke(instance).equals(repaired ? 31 : 11) ||
                    !cls.getMethod("callInherited").invoke(instance).equals(repaired ? 32 : 12))
                throw new AssertionError("inheritance " + mode);
            Receiver receiver = new Receiver();
            var many = cls.getMethod("many", int.class, long.class).invoke(instance, 4, 5L);
            var operation = cls.getMethod("operation", int.class, long.class).invoke(instance, 4, 5L);
            var virtual = cls.getMethod("operationInstance", Receiver.class, int.class, long.class)
                    .invoke(instance, receiver, 4, 5L);
            if (!many.equals(repaired ? 583 : 453) || !operation.equals(repaired ? 1016 : 453) ||
                    !virtual.equals(repaired ? 9 : 4))
                throw new AssertionError(mode + " args=" + many + " wrap=" + operation + " virtual=" + virtual);
            System.out.println("VERIFIED ModifyArgs and repeated static/instance Operation.call " + mode);
            cls.getMethod("changedReceiver", Api.class, Api.class, int.class, long.class)
                    .invoke(instance, receiver, new Receiver(), 4, 9L);
            for (Class<?> type : List.of(Receiver.class, Api.class)) {
                String method = type == Api.class ? "interfaceUpgrade" : "virtualUpgrade";
                var actual = cls.getMethod(method, type, int.class, long.class).invoke(instance, receiver, 4, 9L);
                if (!actual.equals(repaired ? 13 : 4)) throw new AssertionError(method + " " + actual);
            }
            Object redirected = cls.getMethod("redirected", Receiver.class).invoke(instance, receiver);
            cls.getMethod("redirectedVoid").invoke(instance);
            long wrappers = java.util.Arrays.stream(cls.getDeclaredMethods())
                    .filter(m -> m.getName().endsWith("redirectVirtual") || m.getName().endsWith("redirectStatic"))
                    .filter(m -> java.util.Arrays.stream(m.getParameterTypes()).anyMatch(t -> t.getName().endsWith(".Operation")))
                    .count();
            if (!redirected.equals(70) || effects != 1 || recorded != 6 || wrappers != (repaired ? 2 : 0))
                throw new AssertionError(mode + " redirects " + redirected + " " + effects + " " + recorded + " " + wrappers);
            cls.getMethod("rejectA").invoke(instance);
            cls.getMethod("rejectB").invoke(instance);
            if (rejectedCalls != 2) throw new AssertionError("missing conflicting callbacks");
            int mark = EVENTS.length();
            for (String name : List.of("loadAlt", "modifyAlt", "wrapAlt")) cls.getMethod(name).invoke(instance);
            String alt = EVENTS.substring(mark);
            if (!alt.equals(repaired ? "141B41B6" : "323B25B2")) throw new AssertionError(mode + " alt " + alt);
            EVENTS.setLength(mark);
            repairMixed = repaired;
            for (String pass : List.of("firstPass", "secondPass", "generic")) {
                var test = cls.getMethod(pass, boolean.class);
                var stopped = test.invoke(instance, true);
                var normal = test.invoke(instance, false);
                if (!pass.equals("generic") && (!stopped.equals(87) || !normal.equals(pass.equals("firstPass") ? 1 : 2)))
                    throw new AssertionError("return value " + pass);
            }
            if (starts != 6 || passes != 6 || ends != 3 || results != 1) throw new AssertionError("cancellation");
            cls.getMethod("scopeA").invoke(instance);
            cls.getMethod("scopeB").invoke(instance);
            if (!(repaired ? "0101" : "00").contentEquals(STEPS))
                throw new AssertionError("slice-relative cancellation " + STEPS);
            System.out.println("VERIFIED multi-method slices, cancellation and generic references " + mode);
            cls.getMethod("mixed").invoke(instance);
            if (mixedCalls != 2) throw new AssertionError("missing mixed callback");
            System.out.println("VERIFIED mixed capture, LocalRef writeback and @Share " + mode);
            for (String method : List.of("capture", "sugar", "object"))
                cls.getMethod(method).invoke(instance);
            cls.getMethod("wide", long.class).invoke(instance, 9L);
            cls.getMethod("branch", boolean.class).invoke(instance, true);
            cls.getMethod("array").invoke(instance);
            cls.getMethod("repeated").invoke(instance);
            cls.getMethod("conflict", boolean.class).invoke(instance, true);
            cls.getMethod("conflict", boolean.class).invoke(instance, false);
            cls.getMethod("exits", boolean.class).invoke(instance, true);
            cls.getMethod("exits", boolean.class).invoke(instance, false);
            String expectedCaptures = (repaired ? "OOOONONOO" + "OOO" : "EEEEPEPEE" + "EEE")
                    + "EO" + (repaired ? "OO" : "EE");
            if (!expectedCaptures.contentEquals(CAPTURES))
                throw new AssertionError("capture, sugar, object " + CAPTURES);
            for (var name : List.of("dense", "sparse", "guarded", "reuse")) {
                var probe = cls.getMethod(name, int.class);
                int scale = name.equals("dense") ? 1 : 100;
                int[] keys = switch (name) {
                    case "guarded" -> new int[]{1, -1};
                    case "reuse" -> new int[]{1};
                    default -> new int[]{1, 2 * scale, 3 * scale, -1};
                };
                int[] values = switch (name) {
                    case "guarded" -> new int[]{40, 400};
                    case "reuse" -> new int[]{45};
                    default -> new int[]{40, 50, 60, 70};
                };
                for (int i = 0; i < keys.length; i++) {
                    int expectedValue = repaired ? values[i] * 2 + 3 : values[i] + 6;
                    Object actual = probe.invoke(instance, keys[i]);
                    if (!actual.equals(expectedValue))
                        throw new AssertionError(name + " " + mode + " got " + actual + " expected " + expectedValue);
                }
            }
            if (completions != 2) throw new AssertionError("finally " + completions);
            if (!rain.invoke(instance, true, true).equals(0) ||
                    !rain.invoke(instance, false, true).equals(repaired ? 131 : 38) ||
                    !rain.invoke(instance, false, false).equals(repaired ? 35 : 14))
                throw new AssertionError("rain density " + mode + " " + rain.invoke(instance, false, true));
        }
        boolean live = mode.equals("auto");
        // The exported snapshots only contain RenderProbe, not its argument's class hierarchy.
        String expected = live ? "1B*2SE**I1B41B61416" : replay ? "1B*2SE*I1B41B61416" : "*1B2S*EI3B25B23252";
        if (!expected.contentEquals(EVENTS)) throw new AssertionError(mode + " " + EVENTS);
        try (var files = Files.walk(export)) {
            var snapshots = files.filter(Files::isRegularFile).toList();
            if (snapshots.size() != (live ? 3 : 0)) throw new AssertionError(snapshots);
        }
        if (live) {
            try (var entries = Files.list(export)) {
                var session = entries.findFirst().orElseThrow();
                Files.writeString(root.resolve("session.txt"), session.toString());
                var pair = new DynamicPatches(session.resolve("clean"), session.resolve("dirty"));
                checkLocals(pair, session.resolve("clean").resolve(resource), session.resolve("dirty").resolve(resource));
                var moved = pair.inspect(NAME).stream().filter(c -> c.kind() == DynamicPatches.Kind.ORDINAL)
                        .map(DynamicPatches.Change::method).distinct().sorted().toList();
                if (!moved.equals(List.of("conditional()V", "draw(Z)V", "expr()I", "finish(Z)V", "modify()V",
                        "modifyAlt()V", "returning(Z)I", "scopeA()V", "scopeB()V", "wrap()V", "wrapAlt()V")))
                    throw new AssertionError("unexpected ordinal changes " + moved);
                if (Files.mismatch(session.resolve("dirty").resolve(resource), session.resolve("post").resolve(resource)) == -1)
                    throw new AssertionError("callback not injected");
            }
        }
        System.out.println("VERIFIED " + mode + " " + EVENTS + " captures=" + CAPTURES);
    }
}
