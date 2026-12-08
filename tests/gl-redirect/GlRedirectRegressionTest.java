package test.glredirect;

import net.minecraftforge.coremod.api.ASMAPI;
import net.vulkanmod.integration.opengl.GlCompatFunctions;
import net.vulkanmod.integration.opengl.GlProgramRuntime;
import net.vulkanmod.integration.opengl.GlDepthReadback;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;
import org.openjdk.nashorn.api.scripting.ClassFilter;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

import javax.script.Invocable;
import javax.script.ScriptEngine;
import javax.script.ScriptException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.invoke.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntUnaryOperator;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Real production JS, real ASM, filtered Nashorn, and JVM execution; no copied transformer. */
public final class GlRedirectRegressionTest implements Opcodes {
    private static final String DISPATCH = "net/vulkanmod/integration/opengl/GlCallsiteDispatch";
    private static final String FIXTURE = "test/glredirect/Fixture";
    private static final String MODERN = "icyllis/modernui/TestFixture";
    private static final String ARC = "icyllis/arc3d/TestFixture";
    private static final String PREFIX = "vulkanmod.glRedirect.";
    private static final String[] FLAGS = {"service", "disabled", "resolved", "client", "vulkanBackend", "nativeBridge", "diagnostics"};
    private static final String PROFILES = "coremods/vulkanmod_gl_redirect_profiles.json";
    private static final String EXTRA_PROFILES = "coremods/vulkanmod_gl_redirect_profiles.extra.json";
    private static String script, mapping, profiles;
    private static ClassFilter filter;
    private static int assertions;

    public interface BindFn { void accept(int target, int framebuffer); }
    public interface ScissorFn { void accept(int x, int y, int width, int height); }

    public static void main(String[] args) throws Throwable {
        if (args.length != 4) throw new IllegalArgumentException("script mapping coremods-sources profiles required");
        script = Files.readString(Path.of(args[0]));
        mapping = Files.readString(Path.of(args[1]));
        filter = forgeFilter(Path.of(args[2]));
        profiles = Files.readString(Path.of(args[3]));
        testFilter();
        testDispatchSignatures();
        testMappingAndTargets();
        testProfiles();
        testGates();
        testLaunchStatePublication();
        testExecution();
        testScissorExecution();
        testEntireAuditedSurface();
        testNegativeCallsAndHandles();
        testBootstrapAndCondy();
        testDiagnostics();
        testAllOrNothing();
        testCapabilityReads();
        testServiceOwnership();
        System.out.println("PASS real JS/ASM/JVM: " + assertions + " assertions; Forge 5.2.4 ClassFilter, ASM 9.8, Nashorn 15.4");
    }

    private static ClassFilter forgeFilter(Path sources) throws Exception {
        String text;
        try (ZipFile zip = new ZipFile(sources.toFile())) {
            var entry = zip.getEntry("net/minecraftforge/coremod/CoreModEngine.java");
            if (entry == null) throw new AssertionError("Forge CoreModEngine source missing");
            try (var in = zip.getInputStream(entry)) { text = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        }
        Set<String> packages = allowedSet(text, "ALLOWED_PACKAGES");
        Set<String> classes = allowedSet(text, "ALLOWED_CLASSES");
        check(classes.contains("org.objectweb.asm.Handle"), "production filter allows Handle");
        check(!classes.contains("org.objectweb.asm.ConstantDynamic"), "production filter excludes ConstantDynamic");
        // This is exactly CoreModEngine.checkClass's class-or-immediate-package predicate.
        return name -> classes.contains(name) || (name.lastIndexOf('.') != -1
                && packages.contains(name.substring(0, name.lastIndexOf('.'))));
    }

    private static Set<String> allowedSet(String source, String name) {
        var region = Pattern.compile("static\\s+final\\s+Set<String>\\s+" + name
                + "\\s*=\\s*Set\\.of\\((.*?)\\);", Pattern.DOTALL).matcher(source);
        if (!region.find()) throw new AssertionError("Unrecognized Forge filter source contract: " + name);
        Set<String> values = new HashSet<>();
        var strings = Pattern.compile("\"([^\"]+)\"").matcher(region.group(1));
        while (strings.find()) values.add(strings.group(1));
        check(!values.isEmpty(), "nonempty production " + name);
        return values;
    }

    private static void testFilter() throws Exception {
        Harness h = new Harness();
        check(h.registered(), "valid production config registers");
        h.engine.eval("Java.type('org.objectweb.asm.Handle'); Java.type('org.objectweb.asm.Type');");
        try {
            h.engine.eval("Java.type('org.objectweb.asm.ConstantDynamic')");
            throw new AssertionError("ClassFilter failed to deny ConstantDynamic");
        } catch (ScriptException | RuntimeException expected) { assertions++; }
        check(!script.contains("Java.type('org.objectweb.asm.ConstantDynamic')")
                && !script.contains("Java.type(\"org.objectweb.asm.ConstantDynamic\")"), "production does not import forbidden condy class");
    }

    private static void testDispatchSignatures() throws Exception {
        Class<?> dispatch = Class.forName("net.vulkanmod.integration.opengl.GlCallsiteDispatch");
        var bind = dispatch.getDeclaredMethod("glBindFramebuffer", int.class, int.class);
        var status = dispatch.getDeclaredMethod("glCheckFramebufferStatus", int.class);
        check(java.lang.reflect.Modifier.isPublic(bind.getModifiers()) && java.lang.reflect.Modifier.isStatic(bind.getModifiers())
                && bind.getReturnType() == void.class, "real public static bind target descriptor");
        check(java.lang.reflect.Modifier.isPublic(status.getModifiers()) && java.lang.reflect.Modifier.isStatic(status.getModifiers())
                && status.getReturnType() == int.class, "real public static status target descriptor");
    }

    private static void testMappingAndTargets() throws Exception {
        String[] mutations = {
                "__mapping.schema_version=2;",
                "delete __mapping.mappings;",
                "__mapping.mappings={};",
                "__mapping.mappings.push(__mapping.mappings[0]);",
                "__mapping.mappings[0].source_owner='org/lwjgl/opengl/GL31';",
                "__mapping.mappings[0].name='glBlitFramebuffer';",
                "__mapping.mappings[0].descriptor='(J)V';",
                "__mapping.mappings[0].target_owner='evil/Target';",
                "__mapping.mappings[0].target_name='different';",
                "delete __mapping.mappings[0].descriptor;"
        };
        for (String mutation : mutations) {
            Harness h = new Harness(mutation, defaultTargets(), Map.of());
            check(!h.registered(), "invalid mapping rejected: " + mutation);
            check(logsContain("configuration rejected"), "invalid mapping explains rejection");
        }
        for (String targets : List.of("[\"org.lwjgl.opengl.GL30\"]", "[\"net.vulkanmod.Fixture\"]", "[\"com.mojang.blaze3d.Fixture\"]", "[\"not/a/Class\"]", "{}")) {
            Harness h = new Harness("", targets, Map.of());
            check(!h.registered(), "invalid targets rejected: " + targets);
        }
        Harness empty = new Harness("", "[]", Map.of());
        check(!empty.registered(), "empty allowlist registers no transformer");
    }

    private static void testGates() throws Exception {
        Harness disabled = new Harness("", defaultTargets(), Map.of("disabled", "true"));
        check(!disabled.registered(), "disabled=true registers no transformer");
        Harness byDefault = new Harness("", defaultTargets(), Map.of());
        check(byDefault.registered(), "redirect registers unless explicitly disabled");
        for (String[] gate : new String[][]{{"resolved", "backend-unresolved"}, {"client", "non-client"}, {"vulkanBackend", "backend-opengl"}}) {
            Harness h = new Harness();
            System.setProperty(PREFIX + gate[0], "false");
            ClassNode node = oneDirect(FIXTURE);
            h.transform(node);
            check(redirectedCount(node) == 0, "false gate leaves calls: " + gate[0]);
            check(logsContain(gate[1]), "gate reason: " + gate[1]);
        }
        Harness absent = new Harness();
        System.clearProperty(PREFIX + "resolved");
        ClassNode node = oneDirect(FIXTURE);
        absent.transform(node);
        check(redirectedCount(node) == 0 && logsContain("backend-unresolved"), "absent resolved fails closed");
        Harness notListed = new Harness();
        node = oneDirect("thirdparty/NotAllowlisted");
        notListed.transform(node);
        check(redirectedCount(node) == 0 && logsContain("not-allowlisted"), "runtime allowlist is checked");
        for (String name : List.of(MODERN, ARC)) {
            Harness bridge = new Harness();
            System.setProperty(PREFIX + "nativeBridge", "true");
            node = oneDirect(name);
            bridge.transform(node);
            check(redirectedCount(node) == 0 && logsContain("native-bridge-excluded"), "native bridge freezes " + name);
            ClassNode normal = oneDirect(FIXTURE);
            bridge.transform(normal);
            check(redirectedCount(normal) == 1, "native bridge does not globally disable redirect");
            System.setProperty(PREFIX + "nativeBridge", "false");
            node = oneDirect(name);
            bridge.transform(node);
            check(redirectedCount(node) == 1, "excluded prefix permitted only when native bridge disabled");
        }
    }

    private static void testExecution() throws Throwable {
        Harness h = new Harness();
        ClassNode fixture = newClass(FIXTURE);
        for (String owner : List.of("GL30", "GL30C")) {
            for (boolean bind : List.of(true, false)) {
                addDirect(fixture, owner + suffix(bind, "Direct"), owner, bind);
                addLdc(fixture, owner + suffix(bind, "Handle"), owner, bind);
                addLambda(fixture, owner + suffix(bind, "Lambda"), owner, bind, false);
                addLambda(fixture, owner + suffix(bind, "AltLambda"), owner, bind, true);
            }
        }
        h.transform(fixture);
        check(redirectedCount(fixture) == 16, "four source signatures across direct/LDC/indy and altMetafactory");
        check(summaryCounter(2) == 4 && summaryCounter(3) == 4 && summaryCounter(4) == 8, "summary counts direct/LDC/indy accurately");
        check(summaryCounter(5) == 0 && summaryCounter(6) == 0, "normal lambda Type arguments cause no false diagnostics");
        byte[] first = bytes(fixture);
        h.transform(fixture);
        check(Arrays.equals(first, bytes(fixture)), "second transformation is bytecode-idempotent");
        StringWriter problems = new StringWriter();
        CheckClassAdapter.verify(new ClassReader(first), GlRedirectRegressionTest.class.getClassLoader(), false, new PrintWriter(problems));
        check(problems.toString().isBlank(), "ASM verification: " + problems);
        Class<?> loaded = new Loader().define(first);
        int binds = GlCompatFunctions.binds, checks = GlCompatFunctions.checks;
        for (String owner : List.of("GL30", "GL30C")) {
            loaded.getMethod(owner + "BindDirect").invoke(null);
            check((int) loaded.getMethod(owner + "CheckDirect").invoke(null) == 0x8CD5, "direct status result");
            MethodHandle bind = (MethodHandle) loaded.getMethod(owner + "BindHandle").invoke(null);
            MethodHandle status = (MethodHandle) loaded.getMethod(owner + "CheckHandle").invoke(null);
            check(bind.type().equals(MethodType.methodType(void.class, int.class, int.class)), "LDC bind method type");
            bind.invokeExact(17, 23);
            check((int) status.invokeExact(17) == 0x8CD5, "LDC status invocation");
            for (String carrier : List.of("Lambda", "AltLambda")) {
                ((BindFn) loaded.getMethod(owner + "Bind" + carrier).invoke(null)).accept(17, 23);
                check(((IntUnaryOperator) loaded.getMethod(owner + "Check" + carrier).invoke(null)).applyAsInt(17) == 0x8CD5,
                        "indy actual execution " + owner + carrier);
            }
        }
        check(GlCompatFunctions.binds - binds == 8, "all eight transformed bind paths delegated");
        check(GlCompatFunctions.checks - checks == 8, "all eight transformed status paths delegated");
        check(GlCompatFunctions.lastTarget == 17 && GlCompatFunctions.lastFramebuffer == 23, "arguments survive every carrier");
    }

    private static void testScissorExecution() throws Throwable {
        Harness h = new Harness();
        var target = Class.forName("net.vulkanmod.integration.opengl.GlCallsiteDispatch")
                .getDeclaredMethod("glScissor", int.class, int.class, int.class, int.class);
        check(java.lang.reflect.Modifier.isPublic(target.getModifiers()) && java.lang.reflect.Modifier.isStatic(target.getModifiers())
                && target.getReturnType() == void.class, "real public static scissor target descriptor");
        ClassNode node = newClass(FIXTURE);
        MethodNode direct = method(node, "scissorDirect", "()V");
        for (int value : new int[]{1, 2, 3, 4}) direct.instructions.add(new IntInsnNode(BIPUSH, value));
        direct.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glScissor", "(IIII)V", false));
        direct.instructions.add(new InsnNode(RETURN));
        Handle source = new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL11", "glScissor", "(IIII)V", false);
        MethodNode ldc = method(node, "scissorHandle", "()Ljava/lang/invoke/MethodHandle;");
        ldc.instructions.add(new LdcInsnNode(source)); ldc.instructions.add(new InsnNode(ARETURN));
        for (boolean alt : List.of(false, true)) {
            String descriptor = "()" + Type.getDescriptor(ScissorFn.class);
            MethodNode lambda = method(node, alt ? "scissorAlt" : "scissorLambda", descriptor);
            String bootstrapDescriptor = alt
                    ? "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;[Ljava/lang/Object;)Ljava/lang/invoke/CallSite;"
                    : "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;";
            Handle bootstrap = new Handle(H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", alt ? "altMetafactory" : "metafactory", bootstrapDescriptor, false);
            Object[] arguments = alt ? new Object[]{Type.getMethodType("(IIII)V"), source, Type.getMethodType("(IIII)V"), 0}
                    : new Object[]{Type.getMethodType("(IIII)V"), source, Type.getMethodType("(IIII)V")};
            lambda.instructions.add(new InvokeDynamicInsnNode("accept", descriptor, bootstrap, arguments));
            lambda.instructions.add(new InsnNode(ARETURN));
        }
        h.transform(node);
        check(redirectedCount(node) == 4, "scissor direct/LDC/indy/alt transformed");
        check(summaryCounter(2) == 1 && summaryCounter(3) == 1 && summaryCounter(4) == 2 && summaryCounter(6) == 0,
                "scissor carrier summary and Type constant handling");
        byte[] transformed = bytes(node);
        h.transform(node);
        check(Arrays.equals(transformed, bytes(node)), "scissor transformation idempotent");
        StringWriter problems = new StringWriter();
        CheckClassAdapter.verify(new ClassReader(transformed), GlRedirectRegressionTest.class.getClassLoader(), false, new PrintWriter(problems));
        check(problems.toString().isBlank(), "scissor ASM verification: " + problems);
        Class<?> loaded = new Loader().define(transformed);
        int before = GlCompatFunctions.scissors;
        loaded.getMethod("scissorDirect").invoke(null);
        ((MethodHandle) loaded.getMethod("scissorHandle").invoke(null)).invokeExact(1, 2, 3, 4);
        ((ScissorFn) loaded.getMethod("scissorLambda").invoke(null)).accept(1, 2, 3, 4);
        ((ScissorFn) loaded.getMethod("scissorAlt").invoke(null)).accept(1, 2, 3, 4);
        check(GlCompatFunctions.scissors - before == 4, "all four scissor carriers actually delegated");
        check(GlCompatFunctions.lastX == 1 && GlCompatFunctions.lastY == 2 && GlCompatFunctions.lastWidth == 3
                && GlCompatFunctions.lastHeight == 4, "scissor coordinates preserved");

        Harness negativeHarness = new Harness();
        ClassNode negative = newClass(FIXTURE);
        MethodNode m = method(negative, "negativeScissor", "()V");
        List<AbstractInsnNode> original = List.of(
                // Not GL version-family members: the LWJGL entry class and an extension class.
                new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL", "glScissor", "(IIII)V", false),
                new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/ARBViewportArray", "glScissor", "(IIII)V", false),
                new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glScissor", "(III)V", false),
                new MethodInsnNode(INVOKEVIRTUAL, "org/lwjgl/opengl/GL11", "glScissor", "(IIII)V", false),
                new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glScissor", "(IIII)V", true),
                new LdcInsnNode(new Handle(H_INVOKEVIRTUAL, "org/lwjgl/opengl/GL11", "glScissor", "(IIII)V", false)),
                new LdcInsnNode(new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL11", "glScissor", "(IIII)V", true)),
                new LdcInsnNode(new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL50", "glScissor", "(IIII)V", false)));
        for (var insn : original) m.instructions.add(insn);
        negativeHarness.transform(negative);
        check(redirectedCount(negative) == 0, "scissor owner/descriptor/opcode/interface/tag negative cases remain untouched");
    }

    private static void testEntireAuditedSurface() throws Throwable {
        Harness h = new Harness();
        ScriptObjectMirror data = (ScriptObjectMirror) h.engine.get("__mapping");
        ScriptObjectMirror mappings = (ScriptObjectMirror) data.get("mappings");
        check(mappings.size() == 792, "full approved mapping count: " + mappings.size());
        ClassNode node = newClass(FIXTURE);
        List<String> names = new ArrayList<>();
        List<String> descriptors = new ArrayList<>();
        int index = 0;
        for (Object value : mappings.values()) {
            ScriptObjectMirror entry = (ScriptObjectMirror) value;
            String owner = String.valueOf(entry.get("source_owner"));
            // Family entries are exercised through a core-profile owner (direct) and a legacy owner (handle).
            boolean family = owner.equals("org/lwjgl/opengl/GL*");
            String handleOwner = family ? "org/lwjgl/opengl/GL11" : owner;
            if (family) owner = index % 2 == 0 ? "org/lwjgl/opengl/GL33C" : "org/lwjgl/opengl/GL45C";
            String name = String.valueOf(entry.get("name"));
            String desc = String.valueOf(entry.get("descriptor"));
            names.add(name); descriptors.add(desc);
            MethodNode method = method(node, "call" + index, desc);
            int slot = 0;
            for (Type type : Type.getArgumentTypes(desc)) {
                method.instructions.add(new VarInsnNode(type.getOpcode(ILOAD), slot));
                slot += type.getSize();
            }
            method.instructions.add(new MethodInsnNode(INVOKESTATIC, owner, name, desc, false));
            method.instructions.add(new InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)));
            MethodNode handle = method(node, "handle" + index, "()Ljava/lang/invoke/MethodHandle;");
            handle.instructions.add(new LdcInsnNode(new Handle(H_INVOKESTATIC, handleOwner, name, desc, false)));
            handle.instructions.add(new InsnNode(ARETURN));
            index++;
        }
        for (String owner : List.of("GL20", "GL43")) {
            MethodNode lambda = method(node, "createShader" + owner, "()Ljava/util/function/IntUnaryOperator;");
            Handle bootstrap = new Handle(H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
                    "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false);
            lambda.instructions.add(new InvokeDynamicInsnNode("applyAsInt", "()Ljava/util/function/IntUnaryOperator;", bootstrap,
                    Type.getMethodType("(I)I"), new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/" + owner, "glCreateShader", "(I)I", false), Type.getMethodType("(I)I")));
            lambda.instructions.add(new InsnNode(ARETURN));
        }
        h.transform(node);
        check(redirectedCount(node) == names.size() * 2 + 2, "all sources direct/LDC plus two original-style shader create indy handles");
        check(summaryCounter(2) == names.size() && summaryCounter(3) == names.size() && summaryCounter(5) == 0,
                "complete surface summary includes exact MC source aliases");
        byte[] classfile = bytes(node);
        StringWriter errors = new StringWriter();
        CheckClassAdapter.verify(new ClassReader(classfile), GlRedirectRegressionTest.class.getClassLoader(), false, new PrintWriter(errors));
        check(errors.toString().isBlank(), "all-surface ASM validation: " + errors);
        Class<?> loaded = new Loader().define(classfile);
        Class<?> dispatcher = Class.forName("net.vulkanmod.integration.opengl.GlCallsiteDispatch");
        for (String owner : List.of("GL20", "GL43")) {
            IntUnaryOperator creator = (IntUnaryOperator) loaded.getMethod("createShader" + owner).invoke(null);
            check(creator.applyAsInt(35633) == GlProgramRuntime.intResult, "actual shader creation indy return: " + owner);
            check(GlProgramRuntime.lastFunction.equals("glCreateShader") && GlProgramRuntime.lastArgs[0].equals(35633),
                    "actual shader creation indy delegate: " + owner);
        }
        for (int i = 0; i < names.size(); i++) {
            Type[] types = Type.getArgumentTypes(descriptors.get(i));
            Class<?>[] classes = new Class<?>[types.length];
            Object[] arguments = new Object[types.length];
            for (int j = 0; j < types.length; j++) {
                classes[j] = argumentClass(types[j]); arguments[j] = sampleArgument(classes[j], j);
            }
            var target = dispatcher.getDeclaredMethod(names.get(i), classes);
            check(java.lang.reflect.Modifier.isPublic(target.getModifiers()) && java.lang.reflect.Modifier.isStatic(target.getModifiers()),
                    "real dispatcher target exists: " + names.get(i));
            loaded.getMethod("call" + i, classes).invoke(null, arguments);
            ((MethodHandle) loaded.getMethod("handle" + i).invoke(null)).invokeWithArguments(arguments);
            // Only the FloatBuffer overload is the hand-written depth readback; the ByteBuffer one is a Core adapter.
            boolean depthRead = names.get(i).equals("glReadPixels") && arguments[arguments.length - 1] instanceof java.nio.FloatBuffer;
            if (names.get(i).equals("getCapabilities")) {
                // Answered by the dispatch's own empty capabilities object; the native GL.getCapabilities() is never reached.
                check(!"getCapabilities".equals(GlProgramRuntime.lastFunction), "native capabilities never queried");
            } else if (!Set.of("glBindFramebuffer", "glCheckFramebufferStatus", "glScissor", "glEnable", "glDisable", "glLogicOp").contains(names.get(i)) && !depthRead) {
                check(GlProgramRuntime.lastFunction.equals(names.get(i)), "correct service function: " + names.get(i));
                check(Arrays.equals(GlProgramRuntime.lastArgs, arguments), "typed arguments preserved: " + names.get(i));
            } else if (names.get(i).equals("glLogicOp")) {
                check(net.vulkanmod.vulkan.VRenderSystem.lastLogicOp == (int) arguments[0], "logic operation argument preserved");
            } else if (Set.of("glEnable", "glDisable").contains(names.get(i))) {
                check(GlCompatFunctions.lastCap == (int) arguments[0], "capability argument preserved");
            } else if (depthRead) {
                check(Arrays.equals(GlDepthReadback.lastArgs, arguments), "depth service arguments/buffer preserved");
            }
        }
        h.transform(node);
        check(Arrays.equals(classfile, bytes(node)), "entire expanded surface idempotent");
    }

    private static Class<?> argumentClass(Type type) throws ClassNotFoundException {
        return switch (type.getSort()) {
            case Type.BYTE -> byte.class;
            case Type.SHORT -> short.class;
            case Type.INT -> int.class;
            case Type.FLOAT -> float.class;
            case Type.LONG -> long.class;
            case Type.BOOLEAN -> boolean.class;
            case Type.DOUBLE -> double.class;
            case Type.ARRAY -> Class.forName(type.getDescriptor().replace('/', '.'));
            default -> Class.forName(type.getClassName());
        };
    }

    private static Object sampleArgument(Class<?> type, int index) {
        if (type == byte.class) return (byte) (0x80 + index);
        if (type == short.class) return (short) (-32768 + index);
        if (type == int.class) return 17 + index;
        if (type == float.class) return 1.25f + index;
        if (type == long.class) return 1234567890123L + index;
        if (type == boolean.class) return false;
        if (type == double.class) return 0.75 + index;
        if (type == java.nio.ByteBuffer.class) return java.nio.ByteBuffer.allocate(16);
        if (type == org.lwjgl.opengl.GLDebugMessageCallbackI.class) return null;
        if (type == CharSequence[].class) return new CharSequence[]{"uniform-a", "uniform-b"};
        if (type == CharSequence.class) return "uniform-name";
        if (type == java.nio.FloatBuffer.class) return java.nio.FloatBuffer.allocate(16);
        if (type == java.nio.ShortBuffer.class) return java.nio.ShortBuffer.allocate(4);
        if (type == java.nio.IntBuffer.class) return java.nio.IntBuffer.allocate(4);
        if (type == java.nio.LongBuffer.class) return java.nio.LongBuffer.allocate(4);
        if (type == java.nio.DoubleBuffer.class) return java.nio.DoubleBuffer.allocate(4);
        if (type == org.lwjgl.PointerBuffer.class) return org.lwjgl.PointerBuffer.allocateDirect(4);
        if (type == short[].class) return new short[]{17, -23};
        if (type == long[].class) return new long[]{0x123456789abcdefL, -23};
        if (type == double[].class) return new double[]{1.25, -2.5};
        if (type == float[].class) return new float[]{1.25f, -2.5f};
        if (type == int[].class) return new int[]{17, -23};
        throw new AssertionError("unhandled fixture argument: " + type);
    }

    private static void testNegativeCallsAndHandles() throws Exception {
        Harness h = new Harness();
        ClassNode node = newClass(FIXTURE);
        MethodNode m = method(node, "negative", "()V");
        for (String name : List.of("glEnable", "glDisable", "glLogicOp")) {
            m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/ARBImaging", name, "(I)V", false));
            m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL20", name, "(J)V", false));
            m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL20", name, "(I)V", true));
        }
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/ARBFramebufferObject", "glBindFramebuffer", "(II)V", false));
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "(IJ)V", false));
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL30", "nglBindFramebuffer", "(II)V", false));
        m.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "(II)V", false));
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "(II)V", true));
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, DISPATCH, "glBindFramebuffer", "(II)V", false));
        List<Handle> handles = List.of(
                new Handle(H_INVOKEVIRTUAL, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "(II)V", false),
                new Handle(H_INVOKEINTERFACE, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "(II)V", true),
                new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "(II)V", true),
                new Handle(H_GETSTATIC, "org/lwjgl/opengl/GL30", "glBindFramebuffer", "I", false),
                new Handle(H_NEWINVOKESPECIAL, "org/lwjgl/opengl/GL30", "<init>", "()V", false),
                new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL30C", "glBindFramebuffer", "(I)V", false));
        for (Handle value : handles) m.instructions.add(new LdcInsnNode(value));
        h.transform(node);
        check(redirectedCount(node) == 1, "negative calls unchanged; only preexisting dispatch reference counted");
        int index = 0;
        for (AbstractInsnNode insn : m.instructions) {
            if (insn instanceof LdcInsnNode ldc) check(ldc.cst == handles.get(index++), "negative Handle identity preserved");
        }
        // Negative tree intentionally includes invalid combinations; it is not passed off as a valid classfile.
        check(index == handles.size(), "all negative tags exercised");
    }

    public static Object constant(MethodHandles.Lookup lookup, String name, Class<?> type, Object value) { return value; }

    private static void testBootstrapAndCondy() throws Exception {
        Harness h = new Harness();
        ClassNode node = newClass(FIXTURE);
        Handle source = sourceHandle("GL30", false);
        Handle bootstrap = new Handle(H_INVOKESTATIC, Type.getInternalName(GlRedirectRegressionTest.class), "constant",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;Ljava/lang/Object;)Ljava/lang/Object;", false);
        ConstantDynamic inner = new ConstantDynamic("inner", "Ljava/lang/Object;", bootstrap, source);
        ConstantDynamic outer = new ConstantDynamic("outer", "Ljava/lang/Object;", bootstrap, inner);
        MethodNode ldcMethod = method(node, "constant", "()Ljava/lang/Object;");
        LdcInsnNode ldc = new LdcInsnNode(outer);
        ldcMethod.instructions.add(ldc);
        ldcMethod.instructions.add(new InsnNode(ARETURN));
        MethodNode indyMethod = method(node, "bootstrapOnly", "()V");
        InvokeDynamicInsnNode indy = new InvokeDynamicInsnNode("ignored", "()V", source, outer, Type.getType("Ljava/lang/String;"), "literal", 7);
        indyMethod.instructions.add(indy);
        indyMethod.instructions.add(new InsnNode(RETURN));
        h.transform(node);
        check(ldc.cst == outer, "LDC condy identity unchanged");
        check(outer.getBootstrapMethodArgument(0) == inner && inner.getBootstrapMethodArgument(0) == source,
                "nested condy and enclosed GL Handle are not recursively rewritten");
        check(indy.bsm == source, "bootstrap Handle itself is never redirected");
        check(indy.bsmArgs[0] == outer, "indy condy argument remains opaque");
        check(indy.bsmArgs[1].equals(Type.getType("Ljava/lang/String;")) && indy.bsmArgs[2].equals("literal")
                && indy.bsmArgs[3].equals(7), "ordinary indy arguments retain values and order");
        check(redirectedCount(node) == 0, "no false success for bootstrap/condy");
        check(logsContain("unsupported_constant"), "opaque constant boundary appears in summary");
        // Serialize and execute a separate VALID nested-condy fixture to prove JVM preservation.
        ClassNode valid = newClass(FIXTURE);
        MethodNode cm = method(valid, "constant", "()Ljava/lang/Object;");
        cm.instructions.add(new LdcInsnNode(outer)); cm.instructions.add(new InsnNode(ARETURN));
        h.transform(valid);
        Class<?> loaded = new Loader().define(bytes(valid));
        Object resolved = loaded.getMethod("constant").invoke(null);
        check(resolved instanceof MethodHandle && ((MethodHandle) resolved).type().equals(MethodType.methodType(int.class, int.class)),
                "unchanged nested condy resolves in JVM without invoking its GL Handle");
    }

    private static void testLaunchStatePublication() throws Exception {
        Class<?> state = Class.forName("net.vulkanmod.integration.opengl.GlRedirectLaunchState");
        var begin = state.getMethod("beginResolution");
        var publish = state.getMethod("publish", boolean.class, boolean.class, boolean.class);
        Harness h = new Harness();
        for (String flag : List.of("resolved", "client", "vulkanBackend", "nativeBridge"))
            System.setProperty("coremod." + PREFIX + flag, "true");
        begin.invoke(null);
        check(!ASMAPI.getSystemPropertyFlag(PREFIX + "resolved"), "beginResolution defeats stale resolved alias");
        ClassNode unresolved = oneDirect(FIXTURE); h.transform(unresolved);
        check(redirectedCount(unresolved) == 0, "real beginResolution leaves JS gate closed");
        publish.invoke(null, false, false, true);
        check(!ASMAPI.getSystemPropertyFlag(PREFIX + "client"), "stale alias cannot turn server into client");
        check(!ASMAPI.getSystemPropertyFlag(PREFIX + "vulkanBackend"), "stale alias cannot turn OpenGL into Vulkan");
        for (String flag : List.of("resolved", "client", "vulkanBackend", "nativeBridge")) {
            String canonical = PREFIX + flag;
            check(canonical.equals(System.getProperty("coremod." + canonical)), "legacy alias points to canonical: " + flag);
            check(Boolean.getBoolean(System.getProperty("coremod." + canonical, "TRUE")) == Boolean.getBoolean(canonical),
                    "Forge 5.0.1 indirect semantics equal canonical: " + flag);
        }
        ClassNode server = oneDirect(FIXTURE); h.transform(server);
        check(redirectedCount(server) == 0 && logsContain("non-client"), "real nonclient publication gates JS");
        publish.invoke(null, true, false, false);
        ClassNode opengl = oneDirect(FIXTURE); h.transform(opengl);
        check(redirectedCount(opengl) == 0 && logsContain("backend-opengl"), "real OpenGL publication gates JS");
        publish.invoke(null, true, true, false);
        ClassNode vulkan = oneDirect(FIXTURE); h.transform(vulkan);
        check(redirectedCount(vulkan) == 1, "real Vulkan publication opens JS gate");
    }

    private static long summaryCounter(int argument) {
        for (int i = ASMAPI.EVENTS.size() - 1; i >= 0; i--) {
            var event = ASMAPI.EVENTS.get(i);
            if (event.template().startsWith("VULKANMOD_GL_REDIRECT class="))
                return ((Number) event.arguments()[argument]).longValue();
        }
        throw new AssertionError("missing class summary");
    }

    private static void testCapabilityReads() throws Exception {
        Harness h = new Harness();
        ClassNode node = newClass(FIXTURE);
        MethodNode m = method(node, "debugAvailable", "()Z");
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL", "getCapabilities", "()Lorg/lwjgl/opengl/GLCapabilities;", false));
        m.instructions.add(new FieldInsnNode(GETFIELD, "org/lwjgl/opengl/GLCapabilities", "GL_KHR_debug", "Z"));
        m.instructions.add(new InsnNode(IRETURN));
        h.transform(node);
        check(redirectedCount(node) == 2, "getCapabilities and the flag read both reach the dispatch");
        check(summaryCounter(2) == 1 && summaryCounter(9) == 1, "summary counts one direct call and one capability read");
        byte[] classfile = bytes(node);
        StringWriter problems = new StringWriter();
        CheckClassAdapter.verify(new ClassReader(classfile), GlRedirectRegressionTest.class.getClassLoader(), false, new PrintWriter(problems));
        check(problems.toString().isBlank(), "capability rewrite ASM verification: " + problems);
        Class<?> loaded = new Loader().define(classfile);
        check(Boolean.FALSE.equals(loaded.getMethod("debugAvailable").invoke(null)),
                "redirected class sees the compatibility layer's answer, not the native driver's true");
        h.transform(node);
        check(Arrays.equals(classfile, bytes(node)), "capability rewrite idempotent");

        ClassNode address = newClass(FIXTURE);
        MethodNode a = method(address, "debugAddress", "()J");
        a.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL", "getCapabilities", "()Lorg/lwjgl/opengl/GLCapabilities;", false));
        a.instructions.add(new FieldInsnNode(GETFIELD, "org/lwjgl/opengl/GLCapabilities", "glPushDebugGroup", "J"));
        a.instructions.add(new InsnNode(LRETURN));
        byte[] before = bytes(address);
        h.transform(address);
        check(Arrays.equals(before, bytes(address)), "function-address field keeps the class incomplete and untouched");
        check(logsContain("GLCapabilities.glPushDebugGroup"), "address field reported as missing");
    }

    private static void testAllOrNothing() throws Exception {
        // One covered and one uncovered GL call: rewriting only the first would leave the second on a missing GL context.
        Harness h = new Harness();
        ClassNode mixed = newClass(FIXTURE);
        addDirect(mixed, "bind", "GL30", true);
        addLdc(mixed, "handle", "GL30", false);
        MethodNode gap = method(mixed, "gap", "()V");
        // Query objects are phase two: glGenQueries remains unmapped.
        gap.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL15", "glGenQueries", "()I", false));
        gap.instructions.add(new InsnNode(POP));
        gap.instructions.add(new InsnNode(RETURN));
        byte[] before = bytes(mixed);
        h.transform(mixed);
        check(Arrays.equals(before, bytes(mixed)), "incomplete class keeps its original bytecode");
        check(redirectedCount(mixed) == 0, "no partial rewrite");
        check(logsContain("reason=incomplete") || logsContain("incomplete"), "incomplete reason logged");
        check(summaryCounter(2) == 0 && summaryCounter(3) == 0 && summaryCounter(5) == 1, "summary reports zero rewrites, one gap");
        check(ASMAPI.EVENTS.stream().anyMatch(e -> e.template().startsWith("VULKANMOD_GL_REDIRECT_MISSING")
                && String.valueOf(e.arguments()[1]).contains("org/lwjgl/opengl/GL15.glGenQueries()I")), "missing signature reported");

        // An unmapped GlStateManager call is already Vulkan-backed and must not block an otherwise covered class.
        Harness gsm = new Harness();
        ClassNode covered = newClass(FIXTURE);
        addDirect(covered, "bind", "GL30", true);
        MethodNode state = method(covered, "state", "()V");
        state.instructions.add(new MethodInsnNode(INVOKESTATIC, "com/mojang/blaze3d/platform/GlStateManager", "_enableBlend", "()V", false));
        state.instructions.add(new InsnNode(RETURN));
        gsm.transform(covered);
        check(redirectedCount(covered) == 1 && logsContain("processed"), "unmapped GlStateManager calls do not block conversion");

        // Opaque constants could hide GL handles, so they prevent a completeness proof.
        Harness opaque = new Harness();
        ClassNode condy = newClass(FIXTURE);
        addDirect(condy, "bind", "GL30", true);
        MethodNode c = method(condy, "condy", "()Ljava/lang/Object;");
        Handle bootstrap = new Handle(H_INVOKESTATIC, Type.getInternalName(GlRedirectRegressionTest.class), "constant",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;Ljava/lang/Object;)Ljava/lang/Object;", false);
        c.instructions.add(new LdcInsnNode(new ConstantDynamic("c", "Ljava/lang/Object;", bootstrap, 1)));
        c.instructions.add(new InsnNode(ARETURN));
        opaque.transform(condy);
        check(redirectedCount(condy) == 0 && logsContain("incomplete"), "opaque constant blocks the whole class");

        Harness none = new Harness();
        ClassNode plain = newClass(FIXTURE);
        method(plain, "nothing", "()V").instructions.add(new InsnNode(RETURN));
        none.transform(plain);
        check(logsContain("reason=no-gl") || logsContain("no-gl"), "class without GL sites reports no-gl");
    }

    private static void testServiceOwnership() throws Exception {
        Harness h = new Harness("", defaultTargets(), Map.of("service", "true"));
        check(h.registered(), "profiles still register for non-GL special rules when the service is present");
        ClassNode node = oneDirect(FIXTURE);
        h.transform(node);
        check(redirectedCount(node) == 0 && logsContain("service-owned"), "service owns GL rewriting; JS leaves GL calls alone");
        System.clearProperty(PREFIX + "service");
    }

    private static void testDiagnostics() throws Exception {
        Harness carriers = new Harness();
        System.setProperty(PREFIX + "diagnostics", "true");
        ClassNode carrierNode = newClass(FIXTURE);
        MethodNode carrierMethod = method(carrierNode, "carriers", "()V");
        carrierMethod.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glUnknownDirect", "()V", false));
        carrierMethod.instructions.add(new LdcInsnNode(new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL11", "glUnknownLdc", "()V", false)));
        carrierMethod.instructions.add(new InvokeDynamicInsnNode("opaque", "()V",
                new Handle(H_INVOKESTATIC, "test/glredirect/Bootstrap", "bootstrap", "()V", false),
                new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/GL11", "glUnknownIndy", "()V", false)));
        carriers.transform(carrierNode);
        Set<String> seenCarriers = new HashSet<>();
        for (var event : ASMAPI.EVENTS) if (event.template().startsWith("VULKANMOD_GL_REDIRECT_DETAIL")) {
            check(event.template().contains("carrier={}"), "detail log declares carrier field");
            check(event.arguments().length == 6 && event.arguments()[1].equals("unmapped"), "detail log structured arguments");
            seenCarriers.add(String.valueOf(event.arguments()[2]));
        }
        check(seenCarriers.equals(Set.of("direct", "ldc", "indy")), "detail log distinguishes all three carriers");
        Harness quiet = new Harness();
        ClassNode node = unknownCalls(FIXTURE, 40);
        quiet.transform(node);
        check(detailCount() == 0, "detail diagnostics disabled by default");
        check(logsContain("incomplete") && summaryCounter(5) == 40, "default summary counts every unmapped site");
        Harness noisy = new Harness();
        System.setProperty(PREFIX + "diagnostics", "true");
        node = unknownCalls(FIXTURE, 40);
        noisy.transform(node);
        check(detailCount() == 16, "details limited to sixteen per class");
        noisy.transform(node);
        check(detailCount() == 16, "detail budget persists across repeat transforms");
        check(redirectedCount(node) == 0, "unknown GL calls never transformed");
        Harness dedup = new Harness();
        System.setProperty(PREFIX + "diagnostics", "true");
        node = newClass(FIXTURE);
        MethodNode repeated = method(node, "repeat", "()V");
        for (int i = 0; i < 40; i++) repeated.instructions.add(new MethodInsnNode(INVOKESTATIC,
                "org/lwjgl/opengl/GL11", "glSameUnmapped", "()V", false));
        dedup.transform(node);
        check(summaryCounter(5) == 40, "site counters do not deduplicate evidence");
        check(detailCount() == 1, "same unmapped signature emits only one detail");
        dedup.transform(node);
        check(detailCount() == 1, "same signature does not relog on repeated transformation");
        for (Object value : List.of(Type.getType("Ljava/lang/String;"), Type.getMethodType("(I)I"), "text", 7,
                1.5f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.0f, -0.0f,
                3L, Long.MIN_VALUE, Long.MAX_VALUE, 2.5d, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0d, -0.0d)) {
            Harness ordinary = new Harness();
            ClassNode constants = newClass(FIXTURE);
            MethodNode m = method(constants, "ordinary", "()V");
            LdcInsnNode scalarLdc = new LdcInsnNode(value);
            m.instructions.add(scalarLdc);
            m.instructions.add(new InsnNode(value instanceof Long || value instanceof Double ? POP2 : POP));
            InvokeDynamicInsnNode scalarIndy = new InvokeDynamicInsnNode("opaque", "()V",
                    new Handle(H_INVOKESTATIC, "test/glredirect/Bootstrap", "bootstrap", "()V", false), value);
            m.instructions.add(scalarIndy);
            m.instructions.add(new InsnNode(RETURN));
            byte[] before = bytes(constants);
            ordinary.transform(constants);
            check(Arrays.equals(before, bytes(constants)), "constant-only classfile unchanged: " + value.getClass().getName());
            check(scalarLdc.cst == value, "LDC constant object preserved: " + value.getClass().getName());
            check(scalarIndy.bsmArgs[0] == value, "indy constant object preserved: " + value.getClass().getName());
            ordinary.engine.put("__constant", value);
            String safeShape = String.valueOf(ordinary.engine.eval("typeof __constant + '|' + Object.prototype.toString.call(__constant) + '|' + typeof __constant.doubleValue + '|' + typeof __constant.longValue + '|' + String(__constant)"));
            check(summaryCounter(6) == 0, "ordinary constant must not be unsupported: " + value.getClass().getName() + " shape=" + safeShape);
        }
    }

    private static final class Harness {
        final ScriptEngine engine;
        final ScriptObjectMirror registrations;
        Harness() throws Exception { this("", defaultTargets(), Map.of()); }
        Harness(String mutation, String targets, Map<String, String> overrides) throws Exception {
            this(mutation, profileJson("test", targets), null, overrides);
        }
        Harness(String mutation, String profileDocument, String extraDocument, Map<String, String> overrides) throws Exception {
            ASMAPI.DATA.clear(); ASMAPI.LOGS.clear(); ASMAPI.EVENTS.clear();
            for (String flag : FLAGS) {
                System.clearProperty("coremod." + PREFIX + flag);
                System.setProperty(PREFIX + flag, (flag.equals("service") || flag.equals("disabled") || flag.equals("nativeBridge") || flag.equals("diagnostics")) ? "false" : "true");
            }
            for (var entry : overrides.entrySet()) System.setProperty(PREFIX + entry.getKey(), entry.getValue());
            engine = new NashornScriptEngineFactory().getScriptEngine(filter);
            engine.put("__mappingJson", mapping);
            engine.eval("var __mapping = JSON.parse(__mappingJson);");
            if (!mutation.isEmpty()) engine.eval(mutation);
            ASMAPI.DATA.put("coremods/vulkanmod_gl_redirect_mappings.json", engine.get("__mapping"));
            engine.put("__profileJson", profileDocument);
            ASMAPI.DATA.put(PROFILES, engine.eval("JSON.parse(__profileJson)"));
            // Absent extra file: the stub throws like Forge's loader does for a missing resource.
            if (extraDocument != null) {
                engine.put("__extraJson", extraDocument);
                ASMAPI.DATA.put(EXTRA_PROFILES, engine.eval("JSON.parse(__extraJson)"));
            }
            engine.eval(script);
            registrations = (ScriptObjectMirror) ((Invocable) engine).invokeFunction("initializeCoreMod");
        }
        boolean registered() { return !registrations.isEmpty(); }
        void transform(ClassNode node) throws Exception {
            check(registered(), "transform registered before invocation: " + ASMAPI.LOGS);
            Object result = ((Invocable) engine).invokeFunction("redirectGlCalls", node);
            check(result == node, "transform returns the original ClassNode");
        }
    }

    private static String profileJson(String id, String classes) {
        return "{\"schema_version\":1,\"profiles\":[{\"id\":\"" + id + "\",\"classes\":" + classes + "}]}";
    }

    private static void testProfiles() throws Exception {
        Harness production = new Harness("", profiles, null, Map.of());
        check(production.registered(), "shipped profiles file registers");
        check(logsContain("ldlib"), "shipped profiles include ldlib");
        ClassNode ldlibShader = oneDirect("com/lowdragmc/lowdraglib/client/shader/management/Shader");
        production.transform(ldlibShader);
        check(redirectedCount(ldlibShader) == 1, "built-in ldlib profile admits LDLib Shader without build configuration");
        ClassNode fixture = oneDirect(FIXTURE);
        production.transform(fixture);
        check(redirectedCount(fixture) == 0 && logsContain("not-allowlisted"), "shipped profiles do not admit test fixtures");

        Harness extra = new Harness("", profiles, profileJson("probe-fixture", "[\"" + FIXTURE.replace('/', '.') + "\"]"), Map.of());
        check(extra.registered() && logsContain("probe-fixture"), "optional extra profile is merged");
        fixture = oneDirect(FIXTURE);
        extra.transform(fixture);
        check(redirectedCount(fixture) == 1, "extra profile admits its fixture");

        String[] invalid = {
                "{\"schema_version\":2,\"profiles\":[{\"id\":\"a\",\"classes\":[\"x.Y\"]}]}",
                "{\"schema_version\":1,\"profiles\":[]}",
                "{\"schema_version\":1,\"profiles\":[{\"id\":\"Bad Id\",\"classes\":[\"x.Y\"]}]}",
                "{\"schema_version\":1,\"profiles\":[{\"id\":\"a\",\"classes\":[\"x.Y\"],\"extra\":1}]}",
                "{\"schema_version\":1,\"profiles\":[{\"id\":\"a\",\"classes\":[\"x.Y\"]},{\"id\":\"a\",\"classes\":[\"x.Z\"]}]}",
                "{\"schema_version\":1,\"profiles\":[{\"id\":\"a\",\"classes\":[\"x.Y\"]},{\"id\":\"b\",\"classes\":[\"x.Y\"]}]}"
        };
        for (String document : invalid) {
            check(!new Harness("", document, null, Map.of()).registered(), "invalid profiles rejected: " + document);
            check(logsContain("configuration rejected"), "invalid profiles explain rejection");
        }
        check(!new Harness("", profiles, profileJson("ldlib", "[\"x.Y\"]"), Map.of()).registered(),
                "extra profile cannot reuse a built-in id");
        check(!new Harness("", profiles, "{}", Map.of()).registered(), "malformed extra profile fails closed");
    }

    private static String defaultTargets() {
        return "[\"" + FIXTURE.replace('/', '.') + "\",\"" + MODERN.replace('/', '.') + "\",\"" + ARC.replace('/', '.') + "\"]";
    }
    private static boolean logsContain(String value) { return ASMAPI.LOGS.stream().anyMatch(line -> line.contains(value)); }
    private static long detailCount() { return ASMAPI.LOGS.stream().filter(line -> line.contains("VULKANMOD_GL_REDIRECT_DETAIL")).count(); }
    private static String suffix(boolean bind, String carrier) { return (bind ? "Bind" : "Check") + carrier; }
    private static String glName(boolean bind) { return bind ? "glBindFramebuffer" : "glCheckFramebufferStatus"; }
    private static String glDesc(boolean bind) { return bind ? "(II)V" : "(I)I"; }
    private static Handle sourceHandle(String owner, boolean bind) {
        return new Handle(H_INVOKESTATIC, "org/lwjgl/opengl/" + owner, glName(bind), glDesc(bind), false);
    }
    private static ClassNode newClass(String name) {
        ClassNode node = new ClassNode(ASM9); node.version = V17; node.access = ACC_PUBLIC | ACC_FINAL;
        node.name = name; node.superName = "java/lang/Object"; return node;
    }
    private static MethodNode method(ClassNode node, String name, String desc) {
        MethodNode method = new MethodNode(ASM9, ACC_PUBLIC | ACC_STATIC, name, desc, null, null);
        node.methods.add(method); return method;
    }
    private static ClassNode oneDirect(String name) {
        ClassNode node = newClass(name); addDirect(node, "bind", "GL30", true); return node;
    }
    private static void addDirect(ClassNode node, String name, String owner, boolean bind) {
        MethodNode m = method(node, name, bind ? "()V" : "()I");
        m.instructions.add(new IntInsnNode(BIPUSH, 17));
        if (bind) m.instructions.add(new IntInsnNode(BIPUSH, 23));
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/" + owner, glName(bind), glDesc(bind), false));
        m.instructions.add(new InsnNode(bind ? RETURN : IRETURN));
    }
    private static void addLdc(ClassNode node, String name, String owner, boolean bind) {
        MethodNode m = method(node, name, "()Ljava/lang/invoke/MethodHandle;");
        m.instructions.add(new LdcInsnNode(sourceHandle(owner, bind))); m.instructions.add(new InsnNode(ARETURN));
    }
    private static void addLambda(ClassNode node, String name, String owner, boolean bind, boolean alt) {
        String iface = bind ? Type.getDescriptor(BindFn.class) : "Ljava/util/function/IntUnaryOperator;";
        MethodNode m = method(node, name, "()" + iface);
        String bootstrapDesc = alt
                ? "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;[Ljava/lang/Object;)Ljava/lang/invoke/CallSite;"
                : "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;";
        Handle bootstrap = new Handle(H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", alt ? "altMetafactory" : "metafactory", bootstrapDesc, false);
        Object[] args = alt ? new Object[]{Type.getMethodType(glDesc(bind)), sourceHandle(owner, bind), Type.getMethodType(glDesc(bind)), 0}
                : new Object[]{Type.getMethodType(glDesc(bind)), sourceHandle(owner, bind), Type.getMethodType(glDesc(bind))};
        m.instructions.add(new InvokeDynamicInsnNode(bind ? "accept" : "applyAsInt", "()" + iface, bootstrap, args));
        m.instructions.add(new InsnNode(ARETURN));
    }
    private static ClassNode unknownCalls(String name, int count) {
        ClassNode node = newClass(name); MethodNode m = method(node, "unknown", "()V");
        for (int i = 0; i < count; i++) m.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glUnmapped" + i, "()V", false));
        m.instructions.add(new InsnNode(RETURN)); return node;
    }
    private static int redirectedCount(ClassNode node) {
        int count = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals(DISPATCH)) count++;
            if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Handle handle && handle.getOwner().equals(DISPATCH)) count++;
            if (insn instanceof InvokeDynamicInsnNode indy) for (Object arg : indy.bsmArgs)
                if (arg instanceof Handle handle && handle.getOwner().equals(DISPATCH)) count++;
        }
        return count;
    }
    private static byte[] bytes(ClassNode node) { ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer); return writer.toByteArray(); }
    private static final class Loader extends ClassLoader {
        Loader() { super(GlRedirectRegressionTest.class.getClassLoader()); }
        Class<?> define(byte[] bytes) { return defineClass(null, bytes, 0, bytes.length); }
    }
    private static void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
}
