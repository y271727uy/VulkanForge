package net.vulkanmod.glredirect;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import probe.types.BinaryClient;
import probe.types.BinaryClient.Api;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class MigrationCheck extends ClassLoader {
    private static final String NAME = BinaryClient.class.getName();
    private static final String CONFIG = """
            {"schema_version":1,
             "global_types":{"I":"Ljava/lang/Integer;"},
             "member_mappings":[
               {"target_class":"probe.types.BinaryClient$Api","from":"legacy:I","to":"current:Ljava/lang/Integer;"},
               {"target_class":"probe.types.BinaryClient$Api","from":"oldStatic:J","to":"newStatic:Ljava/lang/Long;"},
               {"target_class":"probe.types.BinaryClient$Api","from":"original(I)I","to":"replacement(Ljava/lang/Integer;)Ljava/lang/Integer;"}
             ],
             "class_relocations":{"probe.types.BinaryClient$OldToken":"probe.types.BinaryClient$NewToken"}}
            """;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(BinaryClient.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var gl = GlRedirectRules.loadBundled();
        // Mixed GlStateManager/LWJGL calls must create names in the store used by glAttachShader.
        String gsm = GlRedirectRules.GL_STATE_MANAGER;
        if (!gl.isMapped(gsm, "glCreateShader", "(I)I")
                || !gl.isMapped(gsm, "glCreateProgram", "()I")
                || !gl.isMapped(gsm, "glAttachShader", "(II)V")) {
            throw new AssertionError("GlStateManager shader/program ownership is split");
        }
        MigrationRules.bundled(List.of(root));
        var rules = new MigrationRules(CONFIG, List.of(root));
        try {
            new MigrationRules(CONFIG.replace("BinaryClient$NewToken", "BinaryClient$Missing"), List.of(root));
            throw new AssertionError("missing relocation class");
        } catch (IllegalArgumentException expected) {
            // Invalid configuration must not partially migrate a class.
        }
        var scanner = new GlCandidateScanner(gl, rules::candidate);
        var scan = scanner.scan(root);
        if (!scan.typeCandidates().contains(NAME) || scan.candidates().contains(NAME))
            throw new AssertionError("ordinary class without GL");
        byte[] bytes = Files.readAllBytes(root.resolve(NAME.replace('.', '/') + ".class"));
        Path zip = Files.createTempFile("migration", ".jar");
        try {
            try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
                out.putNextEntry(new ZipEntry(NAME.replace('.', '/') + ".class"));
                out.write(bytes);
                out.closeEntry();
            }
            if (!scanner.scanJar(zip, (a, b) -> true).typeCandidates().equals(Set.of(NAME)))
                throw new AssertionError("zip scan");
        } finally { Files.deleteIfExists(zip); }
        var input = new ClassNode();
        new ClassReader(bytes).accept(input, 0);
        // Simulate an older binary whose same-name int members were replaced by Integer.
        for (var m : input.methods) if (m.name.equals("unchangedName")) for (var n : m.instructions) {
            if (n instanceof FieldInsnNode f) f.name = "migrated";
            if (n instanceof MethodInsnNode call) call.name = "echo";
        }
        var transformer = new GlRedirectTransformer(gl, Set.of(), rules, Set.of(NAME));
        String prefix = "vulkanmod.glRedirect.";
        System.setProperty(prefix + "resolved", "true");
        System.setProperty(prefix + "client", "true");
        System.setProperty(prefix + "vulkanBackend", "false");
        if (transformer.transform(input, null) != input) throw new AssertionError("OpenGL");
        System.setProperty(prefix + "vulkanBackend", "true");
        System.setProperty(prefix + "client", "false");
        if (transformer.transform(input, null) != input) throw new AssertionError("dedicated server");
        System.setProperty(prefix + "client", "true");
        input.invisibleAnnotations = List.of(new AnnotationNode("Lorg/spongepowered/asm/mixin/Mixin;"));
        if (transformer.transform(input, null) != input) throw new AssertionError("Mixin class");
        input.invisibleAnnotations = null;
        String actualName = input.name;
        input.name = "org/embeddedt/embeddium/Blocked";
        var excluded = new GlRedirectTransformer(gl, Set.of(), rules, Set.of(input.name.replace('/', '.')));
        if (excluded.transform(input, null) != input) throw new AssertionError("shared exclusions");
        input.name = actualName;
        var changed = transformer.transform(input, null);
        var writer = new ClassWriter(0);
        changed.accept(writer);
        byte[] result = writer.toByteArray();
        var cls = new MigrationCheck().defineClass(NAME, result, 0, result.length);
        var api = new Api();
        if (!cls.getMethod("exercise", Api.class).invoke(null, api).equals(37) || api.current != 7 ||
                Api.newStatic != 11L || api.legacy != 0 || Api.oldStatic != 0)
            throw new AssertionError("field, method and indy");
        if (!cls.getMethod("unchangedName", Api.class).invoke(null, api).equals(6) || api.migrated != 6)
            throw new AssertionError("global types");
        if (!(cls.getMethod("create", boolean.class).invoke(null, false) instanceof BinaryClient.NewToken) ||
                !cls.getField("tokens").getGenericType().getTypeName().contains("NewToken"))
            throw new AssertionError("class relocation");
        input.fields.add(new FieldNode(1, "collision", "Lprobe/types/BinaryClient$OldToken;", null, null));
        input.fields.add(new FieldNode(1, "collision", "Lprobe/types/BinaryClient$NewToken;", null, null));
        try {
            ClassMigration.rewrite(rules, input);
            throw new AssertionError("relocation collision");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("collision")) throw expected;
        }
        System.out.println("VERIFIED ordinary class migration, directory/zip discovery, backend gate, handles and signatures");
    }
}
