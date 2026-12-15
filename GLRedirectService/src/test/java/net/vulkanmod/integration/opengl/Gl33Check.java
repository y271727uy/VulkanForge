package net.vulkanmod.integration.opengl;

import java.lang.invoke.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.JarFile;
import net.vulkanmod.glredirect.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static net.vulkanmod.glredirect.GlCallRewriter.Outcome.*;

/** Run :GLRedirectService:verifyGl33 [-PdhJar=path/to/DH.jar]. */
public final class Gl33Check extends ClassLoader {
    record Site(String owner, String name, String desc) {
        String path() { return GlRedirectRules.GL_PREFIX + owner; }
    }
    static final List<Site> sites = List.of(
        new Site("GL11", "glColor4f", "(FFFF)V"), new Site("GL32", "glFogf", "(IF)V"),
        new Site("ARBVertexArrayObject", "glGenVertexArrays", "()I"),
        new Site("ARBVertexArrayObject", "glBindVertexArray", "(I)V"),
        new Site("ARBVertexArrayObject", "glDeleteVertexArrays", "(I)V"),
        new Site("EXTGPUShader4", "glVertexAttribIPointerEXT", "(IIIIJ)V"),
        new Site("ARBTimerQuery", "glQueryCounter", "(II)V"),
        new Site("ARBTimerQuery", "glGetQueryObjectui64", "(II)J"));

    static void check(boolean ok, Object message) { if (!ok) throw new AssertionError(message); }
    static String resource(String path) throws Exception {
        try (var in = Gl33Check.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
    static GlRedirectRules baseline() throws Exception {
        var json = com.google.gson.JsonParser.parseString(resource(GlRedirectRules.MAPPINGS_RESOURCE)).getAsJsonObject();
        var entries = json.getAsJsonArray("mappings").iterator();
        while (entries.hasNext()) {
            var e = entries.next();
            var m = e.getAsJsonObject();
            if (sites.stream().anyMatch(s -> s.path().equals(m.get("source_owner").getAsString())
                    && s.name.equals(m.get("name").getAsString()) && s.desc.equals(m.get("descriptor").getAsString()))) entries.remove();
        }
        return GlRedirectRules.load(json.toString(), resource(GlRedirectRules.EXCLUSIONS_RESOURCE));
    }
    static byte[] bytes(ClassNode c) {
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(out);
        return out.toByteArray();
    }
    static ClassNode fixture(boolean mixed) {
        ClassNode c = new ClassNode();
        c.visit(V17, ACC_PUBLIC, "probe/Calls", null, "java/lang/Object", null);
        var m = c.visitMethod(ACC_PUBLIC | ACC_STATIC, "run", "()V", null, null);
        m.visitCode();
        for (Site s : sites) {
            for (Type t : Type.getArgumentTypes(s.desc)) m.visitInsn(t.getSort() == Type.LONG ? LCONST_0 : t.getSort() == Type.FLOAT ? FCONST_0 : ICONST_0);
            m.visitMethodInsn(INVOKESTATIC, s.path(), s.name, s.desc, false);
            int size = Type.getReturnType(s.desc).getSize();
            if (size > 0) m.visitInsn(size == 2 ? POP2 : POP);
        }
        if (mixed) m.visitMethodInsn(INVOKESTATIC, "org/lwjgl/opengl/KHRDebug", "glPopDebugGroup", "()V", false);
        m.visitInsn(RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        return c;
    }
    static void dh(String path, GlRedirectRules old, GlRedirectRules now) throws Exception {
        try (var jar = new JarFile(path)) {
            for (String name : List.of("LWJGL3Service$VAOMode$2", "LWJGL3Service")) {
                var entry = jar.stream().filter(e -> e.getName().endsWith("/" + name + ".class")).findFirst().orElseThrow();
                var reader = new ClassReader(jar.getInputStream(entry));
                for (var rules : List.of(old, now)) {
                    var node = new ClassNode();
                    reader.accept(node, 0);
                    var result = new GlCallRewriter(rules).rewrite(node);
                    System.out.println(name + (rules == old ? " before " : " after ") + result);
                    if (name.contains("$")) check(result.outcome() == (rules == old ? INCOMPLETE : REWRITTEN), result);
                    else {
                        check(result.outcome() == INCOMPLETE && result.unmapped() == (rules == old ? 8 : 3), result);
                        if (rules == now) for (String method : List.of("glObjectLabel", "glPushDebugGroup", "glPopDebugGroup"))
                            check(result.missing().stream().anyMatch(x -> x.startsWith("org/lwjgl/opengl/KHRDebug." + method + "(")), result);
                    }
                }
            }
        }
    }
    static void stateChecks(GlRedirectRules rules) {
        var state = new GlCompatState();
        state.fogf(0x0B62, 0.25f);
        state.fogf(0x0B62, -1);
        check(state.errors().getAndClear() == 0x501 && state.legacyFog(0x0B62).real(0) == 0.25, "density");
        state.fogf(0x0B65, 0x2601);
        state.fogf(0x0B65, 0x2601 + 0.5f);
        check(state.errors().getAndClear() == 0x500 && state.legacyFog(0x0B65).integer(0) == 0x2601, "mode");
        state.fogf(0x0B66, 1); // GL_FOG_COLOR needs a vector
        check(state.errors().getAndClear() == 0x500, "invalid scalar parameter");
        var core = fixture(false);
        for (var insn : core.methods.get(0).instructions) if (insn instanceof MethodInsnNode m) {
            if (m.owner.endsWith("ARBVertexArrayObject")) m.owner = "org/lwjgl/opengl/GL30";
            if (m.owner.endsWith("ARBTimerQuery")) m.owner = "org/lwjgl/opengl/GL33";
        }
        var arb = fixture(false);
        new GlCallRewriter(rules).rewrite(core);
        new GlCallRewriter(rules).rewrite(arb);
        check(Arrays.equals(bytes(core), bytes(arb)), "ARB/core must link to identical methods");
        int vao = GlCoreFunctions.glGenVertexArrays();
        GlCoreFunctions.glBindVertexArray(vao);
        check(GlCoreFunctions.glIsVertexArray(vao), "VAO binding");
        int vbo = GlCoreFunctions.glGenBuffers();
        GlCoreFunctions.glBindBuffer(0x8892, vbo);
        long offset = (1L << 33) + 12;
        GlCoreFunctions.glVertexAttribIPointer(1, 3, 0x1404, 24, offset);
        var attribute = net.vulkanmod.gl.VkGlVertexArray.current().attribute(1);
        var buffer = attribute.buffer;
        GlCoreFunctions.glBindBuffer(0x8892, 0);
        check(buffer != null && attribute.buffer == buffer && attribute.integer && !attribute.normalized
                && attribute.type == 0x1404 && attribute.size == 3 && attribute.stride == 24 && attribute.offset == offset, "VBO snapshot");
        GlCoreFunctions.glDeleteVertexArrays(vao);
        GlCoreFunctions.glDeleteBuffers(vbo);
        check(!GlCoreFunctions.glIsVertexArray(vao), "VAO deletion");
        System.out.println("Fog validation, ARB/core target equality, VAO lifecycle and 64-bit integer attribute OK");
    }
    public static void main(String[] args) throws Exception {
        var old = baseline();
        var now = GlRedirectRules.loadBundled();
        var c = fixture(false);
        var before = new GlCallRewriter(old).rewrite(c);
        check(before.outcome() == INCOMPLETE && before.unmapped() == 8, before);
        var after = new GlCallRewriter(now).rewrite(c);
        check(after.outcome() == REWRITTEN && after.direct() == 8 && after.unmapped() == 0 && after.missing().isEmpty(), after);
        int i = 0;
        for (var insn : c.methods.get(0).instructions) if (insn instanceof MethodInsnNode call) {
            Site s = sites.get(i++);
            check(now.isMapped(s.path(), s.name, s.desc) && call.owner.equals(GlRedirectRules.DISPATCH)
                    && call.name.equals(s.name) && call.desc.equals(s.desc), s);
            MethodHandles.publicLookup().findStatic(GlCallsiteDispatch.class, s.name,
                    MethodType.fromMethodDescriptorString(s.desc, Gl33Check.class.getClassLoader()));
        }
        byte[] code = bytes(c);
        new Gl33Check().defineClass(null, code, 0, code.length).getDeclaredMethods();
        var mixed = fixture(true);
        var original = bytes(mixed);
        var rejected = new GlCallRewriter(now).rewrite(mixed);
        check(rejected.outcome() == INCOMPLETE && rejected.unmapped() == 1 && Arrays.equals(original, bytes(mixed)), rejected);
        System.out.println("ASM " + before + " -> " + after + "; JVM linkage and atomic rejection OK");
        stateChecks(now);
        if (args.length > 0) dh(args[0], old, now); else System.out.println("DH skipped: supply -PdhJar");
    }
}
