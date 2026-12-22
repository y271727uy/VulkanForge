package net.vulkanmod.integration.opengl;

import java.lang.invoke.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.jar.JarFile;
import net.vulkanmod.glredirect.*;
import net.vulkanmod.gl.VkGlBuffer;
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
    static final List<Site> debugSites = List.of(
        new Site("KHRDebug", "glObjectLabel", "(IILjava/lang/CharSequence;)V"),
        new Site("KHRDebug", "glPushDebugGroup", "(IILjava/lang/CharSequence;)V"),
        new Site("KHRDebug", "glPopDebugGroup", "()V"));

    static GlRedirectRules baseline(List<Site> excluded) throws Exception {
        var json = com.google.gson.JsonParser.parseString(resource(GlRedirectRules.MAPPINGS_RESOURCE)).getAsJsonObject();
        var entries = json.getAsJsonArray("mappings").iterator();
        while (entries.hasNext()) {
            var e = entries.next();
            var m = e.getAsJsonObject();
            if (excluded.stream().anyMatch(s -> s.path().equals(m.get("source_owner").getAsString())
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
        if (mixed) m.visitMethodInsn(INVOKESTATIC, "org/lwjgl/opengl/TestUnsupported", "glMissingForAtomicCheck", "()V", false);
        m.visitInsn(RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        return c;
    }
    static void dh(String path, GlRedirectRules old, GlRedirectRules now) throws Exception {
        try (var jar = new JarFile(path)) {
            for (String name : List.of("LWJGL3Service", "LWJGL3Service$VAOMode$1", "LWJGL3Service$VAOMode$2",
                    "GLBuffer", "GLState", "GlGenericObjectRenderer", "ForgeClientProxy", "GlVanillaFadeRenderer",
                    "GlVanillaFadeRenderer_forge")) {
                var entry = jar.stream().filter(e -> e.getName().endsWith("/" + name + ".class")).findFirst()
                        .orElseThrow(() -> new AssertionError(name));
                try (var input = jar.getInputStream(entry)) {
                    var reader = new ClassReader(input);
                    for (var rules : List.of(old, now)) {
                        var node = new ClassNode();
                        reader.accept(node, 0);
                        var r = new GlCallRewriter(rules).rewrite(node);
                        System.out.println(entry.getName() + (rules == old ? " before " : " after ") + r);
                        if (name.equals("LWJGL3Service") && rules == old) {
                            check(r.outcome() == INCOMPLETE && r.direct() == 0 && r.capabilities() == 0
                                    && r.unmapped() == 3 && r.unsupported() == 0, r);
                            for (var site : debugSites) check(r.missing().contains(site.path()+"."+site.name+site.desc), r);
                        } else {
                            check(r.outcome() == REWRITTEN && r.unmapped() == 0 && r.unsupported() == 0, r);
                            if (name.equals("LWJGL3Service")) check(r.direct() == 142 && r.capabilities() == 45, r);
                        }
                    }
                }
            }
        }
    }

    static void debugChecks(GlRedirectRules now) throws Exception {
        var c = new ClassNode();
        c.visit(V17, ACC_PUBLIC, "probe/Debug", null, "java/lang/Object", null);
        var m = c.visitMethod(ACC_PUBLIC | ACC_STATIC, "run", "()V", null, null);
        m.visitCode();
        for (Site site : debugSites) {
            if (!site.desc.equals("()V")) {
                m.visitInsn(ICONST_1);
                m.visitInsn(ICONST_2);
                m.visitLdcInsn("group");
            }
            m.visitMethodInsn(INVOKESTATIC, site.path(), site.name, site.desc, false);
        }
        m.visitInsn(RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        var r = new GlCallRewriter(now).rewrite(c);
        check(r.outcome() == REWRITTEN && r.direct() == 3 && r.unmapped() == 0 && r.unsupported() == 0, r);
        int i = 0;
        for (var insn : c.methods.get(0).instructions) if (insn instanceof MethodInsnNode call) {
            var site = debugSites.get(i++);
            check(call.owner.equals(GlRedirectRules.DISPATCH) && call.name.equals(site.name) && call.desc.equals(site.desc)
                    && now.isFunctionServed(site.name), site);
            MethodHandles.publicLookup().findStatic(GlCallsiteDispatch.class, call.name,
                    MethodType.fromMethodDescriptorString(call.desc, Gl33Check.class.getClassLoader()));
        }
        byte[] code = bytes(c);
        new Gl33Check().defineClass(null, code, 0, code.length).getDeclaredMethods();
        check(!GlCompatCapabilities.isSupported("OpenGL43") && !GlCompatCapabilities.isSupported("GL_KHR_debug"), "flags");
        var state = net.vulkanmod.vulkan.VRenderSystem.getCompatState();
        var d = state.debug();
        var errors = state.errors();
        int app = 0x824A, third = 0x8249;
        long version = state.drawStateVersion();
        check(GlCoreFunctions.glGetInteger(0x826D) == 1 && d.current().source() == app, "root");
        int depth = GlCoreFunctions.glGetInteger(0x826C);
        int message = GlCoreFunctions.glGetInteger(0x9143);
        int label = GlCoreFunctions.glGetInteger(0x82E8);
        GlCoreFunctions.glPushDebugGroup(app, 4, "outer");
        var outer = d.current();
        var buf = java.nio.ByteBuffer.wrap(new byte[]{0, 65, 66}).position(1);
        GlCoreFunctions.glPushDebugGroup(third, -1, buf);
        check(d.depth() == 3 && d.current().equals(new GlDebugState.Group(third, -1, "AB")) && buf.position() == 1, "nested");
        GlCoreFunctions.glPopDebugGroup();
        check(d.current() == outer, "restore");
        d.push(0, 1, "bad");
        check(errors.getAndClear() == 0x500 && d.current() == outer, "source");
        d.push(app, 1, "\u00e9".repeat(message / 2));
        check(errors.getAndClear() == 0x501 && d.current() == outer, "byte length");
        for (int n = 2; n < depth; n++) d.push(app, n, "");
        var top = d.current();
        d.push(app, 3, "overflow");
        check(errors.getAndClear() == 0x503 && d.current() == top && d.depth() == depth, "overflow");
        for (int n = 0; n < depth; n++) d.pop();
        check(errors.getAndClear() == 0x504 && d.depth() == 1, "underflow");
        check(state.drawStateVersion() == version, "group affected render state");
        int b = GlCoreFunctions.glGenBuffers(), a = GlCoreFunctions.glGenVertexArrays();
        GlCoreFunctions.glBindBuffer(0x8892, b);
        GlCoreFunctions.glBindVertexArray(a);
        check(a == b, "fixture needs matching names");
        version = state.drawStateVersion();
        int buffer = 0x82E0, vao = 0x8074;
        GlCoreFunctions.glObjectLabel(buffer, b, "first");
        GlCoreFunctions.glObjectLabel(vao, a, "array");
        check("first".equals(d.label(buffer, b)), "namespaces");
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            long ptr = org.lwjgl.system.MemoryUtil.memAddress(stack.UTF8("changed"));
            GlCoreFunctions.nglObjectLabel(buffer, b, -1, ptr);
            d.push(app, 55, 3, ptr);
            check("changed".equals(d.label(buffer, b)) && d.current().message().equals("cha"), "native lengths");
            d.pop();
        }
        d.objectLabel(buffer, b, "\u00e9".repeat(label / 2));
        check(errors.getAndClear() == 0x501 && "changed".equals(d.label(buffer, b)), "label length");
        d.objectLabel(0, b, "bad");
        check(errors.getAndClear() == 0x500, "identifier");
        d.objectLabel(buffer, 0, "bad");
        check(errors.getAndClear() == 0x501, "name");
        d.objectLabel(buffer, b, null);
        check(d.label(buffer, b) == null && "array".equals(d.label(vao, a)), "clear");
        d.objectLabel(buffer, b, "a".repeat(label - 1));
        check(state.drawStateVersion() == version && errors.getAndClear() == 0, "labels affected rendering");
        GlCoreFunctions.glDeleteBuffers(b);
        check(d.label(buffer, b) == null && "array".equals(d.label(vao, a)), "delete");
        // Force allocator wrap in this isolated JVM; exercise actual deletion and re-creation.
        GlCoreFunctions.glDeleteVertexArrays(a);
        check(d.label(vao, a) == null, "VAO retired");
        var allocator = Arrays.stream(net.vulkanmod.gl.VkGlVertexArray.class.getDeclaredFields())
                .filter(f -> java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == int.class
                        && !java.lang.reflect.Modifier.isFinal(f.getModifiers()) && f.getName().toLowerCase(Locale.ROOT).contains("next"))
                .findFirst().orElseThrow();
        allocator.setAccessible(true);
        allocator.setInt(null, a);
        int reused = GlCoreFunctions.glGenVertexArrays();
        GlCoreFunctions.glBindVertexArray(reused);
        check(reused == a && GlCoreFunctions.glIsVertexArray(a) && d.label(vao, a) == null, "name reuse");
        d.objectLabel(vao, a, "replacement");
        check("replacement".equals(d.label(vao, a)), "new label");
        d.push(app, 44, "reset");
        state.reset();
        check(state.debug().depth() == 1 && state.debug().label(vao, a) == null, "context reset");
        GlCoreFunctions.glDeleteVertexArrays(a);
        System.out.println("KHRDebug: " + r + "; ABI, state and lifetime OK");
    }

    static void outputChecks(GlRedirectRules now, String path) throws Exception {
        var added = List.of(
            new Site("GLUtil", "setupDebugMessageCallback", "(Ljava/io/PrintStream;)Lorg/lwjgl/system/Callback;"),
            new Site("GL43C", "glDebugMessageControl", "(III[IZ)V"),
            new Site("KHRDebug", "glDebugMessageControl", "(III[IZ)V"),
            new Site("KHRDebug", "glDebugMessageCallback", "(Lorg/lwjgl/opengl/GLDebugMessageCallbackI;J)V"),
            new Site("ARBDebugOutput", "glDebugMessageControlARB", "(III[IZ)V"),
            new Site("AMDDebugOutput", "glDebugMessageEnableAMD", "(II[IZ)V"));
        for (var site : added) {
            check(now.isMapped(site.path(), site.name, site.desc), site);
            MethodHandles.publicLookup().findStatic(GlCallsiteDispatch.class, site.name,
                    MethodType.fromMethodDescriptorString(site.desc, Gl33Check.class.getClassLoader()));
        }
        var stream = new java.io.ByteArrayOutputStream();
        check(GlCallsiteDispatch.setupDebugMessageCallback(new java.io.PrintStream(stream)) == null && stream.size() > 0, "bootstrap");
        var state = new GlCompatState();
        int debugOutput = 0x92E0;
        var live = net.vulkanmod.vulkan.VRenderSystem.getCompatState();
        long version = live.drawStateVersion();
        check(!GlCoreFunctions.glIsEnabled(debugOutput) && GlCoreFunctions.glGetInteger(debugOutput) == 0, "debug default");
        GlCompatFunctions.enable(debugOutput);
        check(GlCoreFunctions.glIsEnabled(debugOutput) && GlCoreFunctions.glGetBoolean(debugOutput), "debug enabled");
        GlCompatFunctions.disable(debugOutput);
        check(!GlCoreFunctions.glIsEnabled(debugOutput) && GlCoreFunctions.glGetInteger(debugOutput) == 0
                && live.drawStateVersion() == version && live.errors().getAndClear() == 0, "debug disabled");
        var out = state.debug().output;
        int[] count = {0};
        out.register((org.lwjgl.opengl.GLDebugMessageCallbackI) (source, type, id, severity, length, msg, user) -> {
            check(user == 42 && id == 0x500 && length > 0, "callback ABI");
            count[0]++;
        }, 42);
        state.errors().record(0x500);
        check(count[0] == 0 && state.errors().getAndClear() == 0x500, "disabled output still records errors");
        state.enable(debugOutput);
        state.errors().record(0x500);
        state.disable(debugOutput);
        state.errors().record(0x500);
        check(count[0] == 1, "disabled callback");
        state.enable(debugOutput);
        out.control(0x1100, 0x1100, 0x9146, null, false, false);
        state.errors().record(0x500);
        state.debug().push(0x824A, 1, "child");
        out.control(0x8246, 0x824C, 0x1100, new int[]{0x500}, true, true);
        state.errors().record(0x500);
        state.debug().pop();
        state.errors().record(0x500);
        out.register(null, 0);
        check(count[0] == 2, "callback filters");
        state.reset();
        check(!state.isEnabled(debugOutput), "reset disables output");
        if (path == null) return;
        var old = baseline(added);
        int classes = 0, rewritten = 0, incomplete = 0, direct = 0, flags = 0, targets = 0;
        try (var jar = new JarFile(path)) {
            for (var e : jar.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                classes++;
                try (var in = jar.getInputStream(e)) {
                    var reader = new ClassReader(in);
                    var node = new ClassNode();
                    reader.accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    if (node.name.endsWith("/GLProxy") || node.name.endsWith("/LWJGL3DebugSupport")) {
                        var before = new GlCallRewriter(old).rewrite(node);
                        System.out.println(node.name + " before " + before);
                        check(before.outcome() == INCOMPLETE && before.unmapped() == (node.name.endsWith("/GLProxy") ? 1 : 16), before);
                        targets++;
                    }
                    var r = new GlCallRewriter(now).rewrite(node);
                    if (r.outcome() == INCOMPLETE) { incomplete++; System.out.println(node.name + " " + r); }
                    if (r.outcome() == REWRITTEN) {
                        rewritten++;
                        direct += r.direct();
                        flags += r.capabilities();
                        System.out.println(node.name + " after " + r);
                    }
                }
            }
        }
        System.out.printf("DH classes=%d rewritten=%d incomplete=%d direct=%d flags=%d%n", classes, rewritten, incomplete, direct, flags);
        check(targets == 2 && incomplete == 0, "DH coverage");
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
    private static void storageBindings() {
        int ssbo=GlCoreFunctions.glGenBuffers(), ubo=GlCoreFunctions.glGenBuffers();
        int target=VkGlBuffer.SHADER_STORAGE_BUFFER;
        try {
            GlCoreFunctions.glBindBuffer(target,ssbo);
            GlCoreFunctions.nglBufferStorage(target,128,0L,0x41);
            var view=GlCoreFunctions.glMapBufferRange(target,0,128,0x41);
            check(view!=null && view.isReadOnly(),"persistent read mapping");
            GlCoreFunctions.glBindBufferBase(0x8A11,0,ubo);
            GlCoreFunctions.glBindBufferRange(target,0,ssbo,16,32);
            var range=VkGlBuffer.getStorageBindingInfo(0);
            check(range.buffer()==ssbo && range.offset()==16 && range.size()==32,"storage range");
            check(VkGlBuffer.getUniformBindingInfo(0).buffer()==ubo,"independent binding namespaces");
            VkGlBuffer.getBuffer(ssbo).getData().put(16,(byte)7);
            check(view.get(16)==7,"persistent store visibility");
        } finally {
            GlCoreFunctions.glDeleteBuffers(ssbo);
            GlCoreFunctions.glDeleteBuffers(ubo);
        }
        check(VkGlBuffer.getStorageBufferBinding()==0 && VkGlBuffer.getStorageBindingInfo(0).buffer()==0,
                "storage bindings cleared on deletion");
        System.out.println("Persistent SSBO mapping, indexed ranges and deletion OK");
    }

    private static void feedbackState() {
        var errors=net.vulkanmod.vulkan.VRenderSystem.getCompatState().errors();
        while(errors.getAndClear()!=0) { }
        int target=VkGlBuffer.TRANSFORM_FEEDBACK_BUFFER, buffer=GlCoreFunctions.glGenBuffers();
        GlCoreFunctions.glBindBuffer(target,buffer);
        GlCoreFunctions.glBufferData(target,new float[8],0x88E9);
        GlCoreFunctions.glBindBufferRange(target,1,buffer,8,16);
        check(errors.getAndClear()==0 && VkGlBuffer.feedbackRange(1).size()==16 && VkGlBuffer.feedbackRange(0)==null,"feedback range");
        GlCoreFunctions.glBindBufferRange(target,0,buffer,2,16);
        check(errors.getAndClear()==0x501,"feedback offset alignment");
        GlCoreFunctions.glBindBufferBase(target,4,buffer);
        check(errors.getAndClear()==0x501,"feedback index range");
        var captured=org.lwjgl.system.MemoryUtil.memAlloc(24);
        for(int i=0;i<6;i++)captured.putFloat(i*4,i+1);
        VkGlBuffer.writeFeedback(new VkGlBuffer.FeedbackRange(VkGlBuffer.getBuffer(buffer),16,16),captured);
        org.lwjgl.system.MemoryUtil.memFree(captured);
        float[] read=new float[8];GlCoreFunctions.glGetBufferSubData(target,0,read);
        check(Arrays.equals(read,new float[]{0,0,0,0,1,2,3,4}),Arrays.toString(read));
        GlCoreFunctions.glBeginTransformFeedback(7);check(errors.getAndClear()==0x500,"feedback mode");
        GlCoreFunctions.glBeginTransformFeedback(4);check(errors.getAndClear()==0x502,"feedback without program");
        GlCoreFunctions.glEndTransformFeedback();check(errors.getAndClear()==0x502,"end without begin");
        GlCoreFunctions.glDeleteBuffers(buffer);
        check(VkGlBuffer.feedbackRange(1)==null && VkGlBuffer.getFeedbackBufferBinding()==0,"feedback bindings cleared on deletion");
        // Captured order undoes GlPrimitiveRestart's last-vertex rotation for every converted topology.
        int[][] expected={{0,1,2,3},{0,1,1,2,2,3,3,0},{0,1,1,2,2,3},{0,1,2},{0,1,2,2,1,3},{0,1,2,0,2,3}};int[] modes={1,2,3,4,5,6};
        for(int m=0;m<modes.length;m++) {
            int mode=modes[m],size=mode<4?2:3;var emitted=new ArrayList<Integer>();
            GlPrimitiveRestart.emit(null,4,0,mode,true,true,emitted::add);
            var ordered=new ArrayList<Integer>();
            for(int v=0;v<emitted.size();v++)ordered.add(emitted.get((int)GlPrimitiveRestart.unrotated(v,size)));
            check(ordered.equals(Arrays.stream(expected[m]).boxed().toList()),"mode "+mode+": "+ordered);
            // Devices with a LAST provoking mode get GL's own order; the others get the same vertex first.
            var natural=new ArrayList<Integer>();
            GlPrimitiveRestart.emit(null,4,0,mode,true,false,natural::add);
            check(natural.equals(ordered),"unrotated mode "+mode+": "+natural);
            for(int v=0;v<natural.size();v+=size)check(emitted.get(v).equals(natural.get(v+size-1)),"provoking vertex, mode "+mode);
        }
        // Each restart segment closes its own loop; a lone vertex draws nothing.
        int marker=GlPrimitiveRestart.MARKER;int[] loops={5,6,7,marker,9,marker,3,4};var closed=new ArrayList<Integer>();
        GlPrimitiveRestart.emit(loops,loops.length,0,2,true,false,closed::add);
        check(closed.equals(List.of(5,6,6,7,7,5,3,4,4,3)) && GlPrimitiveRestart.outputCount(loops,loops.length,2)==10,"line loop restart: "+closed);
        // Adjacency primitives: whole for a geometry shader, without their adjacent vertices otherwise.
        record Adjacent(int mode,int count,List<Integer> whole,List<Integer> plain){}
        for(var c:List.of(new Adjacent(0xA,9,List.of(0,1,2,3,4,5,6,7),List.of(1,2,5,6)),new Adjacent(0xB,5,List.of(0,1,2,3,1,2,3,4),List.of(1,2,2,3)),
                new Adjacent(0xC,7,List.of(0,1,2,3,4,5),List.of(0,2,4)),new Adjacent(0xD,5,List.of(),List.of()),
                new Adjacent(0xD,6,List.of(0,1,2,5,4,3),List.of(0,2,4)),
                new Adjacent(0xD,10,List.of(0,1,2,6,4,3, 4,0,2,5,6,8, 4,2,6,9,8,7),List.of(0,2,4,4,2,6,4,6,8)))) {
            for(boolean whole:new boolean[]{true,false}) {
                var emitted=new ArrayList<Integer>();var expectedOrder=whole?c.whole:c.plain;
                GlPrimitiveRestart.emit(null,c.count,0,c.mode,true,false,whole,emitted::add);
                check(emitted.equals(expectedOrder)&&GlPrimitiveRestart.outputCount(null,c.count,c.mode,whole)==emitted.size(),"adjacency "+c+": "+emitted);
            }
            var rotated=new ArrayList<Integer>();int size=c.mode<0xC?2:3;
            GlPrimitiveRestart.emit(null,c.count,0,c.mode,true,true,false,rotated::add);
            for(int v=0;v<rotated.size();v++)check(rotated.get((int)GlPrimitiveRestart.unrotated(v,size)).equals(c.plain.get(v)),"rotated adjacency "+c+": "+rotated);
        }
        System.out.println("Transform feedback bindings, errors and vertex order OK");
    }

    private static void computeSites(GlRedirectRules rules) throws Exception {
        var rewriter=new GlCallRewriter(rules);
        var sites=List.of(
                new Site("GL45","glMemoryBarrier","(I)V"),
                new Site("GL45","nglBufferStorage","(IJJI)V"),
                new Site("GL45","glMapBufferRange","(IJJI)Ljava/nio/ByteBuffer;"),
                new Site("GL43","glDispatchCompute","(III)V"),
                new Site("GL42","glBindImageTexture","(IIIZIII)V"),
                new Site("GL43","glGetProgramInterfacei","(III)I"),
                new Site("GL43","glGetProgramResourceName","(IIII)Ljava/lang/String;"),
                new Site("GL43","glGetProgramResourceiv","(IIILjava/nio/IntBuffer;Ljava/nio/IntBuffer;Ljava/nio/IntBuffer;)V"),
                new Site("GL46C","nglMultiDrawElementsIndirectCount","(IIJJII)V"),
                new Site("ARBIndirectParameters","nglMultiDrawElementsIndirectCountARB","(IIJJII)V"),
                new Site("GL45","glGetTextureLevelParameteriv","(III[I)V"),
                new Site("GL45","glGetTextureParameteriv","(II[I)V"),
                new Site("EXTDirectStateAccess","glGetTextureLevelParameterivEXT","(IIII[I)V"),
                new Site("EXTDirectStateAccess","glGetTextureParameterivEXT","(III[I)V"));
        var node=new ClassNode();
        var method=new MethodNode(ACC_STATIC,"test","()V",null,null);
        node.methods.add(method);
        for(var site:sites) {
            method.visitMethodInsn(INVOKESTATIC,site.path(),site.name,site.desc,false);
            MethodHandles.publicLookup().findStatic(GlCallsiteDispatch.class,site.name,
                    MethodType.fromMethodDescriptorString(site.desc, Gl33Check.class.getClassLoader()));
        }
        var result=rewriter.rewrite(node);
        check(result.outcome()==REWRITTEN && result.direct()==sites.size(),result);
        System.out.println("Compute, buffer, query and indirect dispatch linkage OK");
    }

    public static void main(String[] args) throws Exception {
        var old = baseline(sites);
        var now = GlRedirectRules.loadBundled();
        computeSites(now);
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
        outputChecks(now, args.length == 0 ? null : args[0]);
        debugChecks(now);
        stateChecks(now);
        storageBindings();
        feedbackState();
        net.vulkanmod.integration.opengl.shader.FeedbackShaderCheck.verify();
        net.vulkanmod.integration.opengl.shader.GeometryShaderCheck.verify();
        net.vulkanmod.integration.opengl.shader.GlslFormsCheck.verify();
        PixelPathCheck.verify();
        if (args.length > 0) {
            dh(args[0], baseline(debugSites), now);
            net.vulkanmod.integration.opengl.shader.DhShaderCheck.verify(args[0]);
        } else System.out.println("DH skipped: supply -PdhJar");
    }
}
