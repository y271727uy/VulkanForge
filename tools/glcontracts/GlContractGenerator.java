package net.vulkanmod.tools.glcontracts;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Generates the GL call-site dispatch and the coremod's mapping table from one source of truth.
 *
 * <p>Convention: every {@code public static} method of {@code GlCoreFunctions} has the exact name and descriptor of the
 * LWJGL static it replaces, and its presence means "supported". Each such signature gets a guarded entry point in
 * {@code GlCallsiteDispatch} and is redirected from every {@code GLxx}/{@code GLxxC} class ({@code GL*}) and from every
 * opted-in extension class that declares it. Only exceptions are written down, in {@code gl-functions.contracts}.
 *
 * <p>Nothing is loaded or initialised: LWJGL is read as class files with ASM, {@code GlCoreFunctions} as source text.
 * Every inconsistency fails the build instead of being skipped.
 *
 * <p>Arguments: lwjgl-opengl jar, contracts file, GlCoreFunctions.java, GlDispatchSupport.java, generated java root,
 * generated resource root.
 */
public final class GlContractGenerator {
    static final String PACKAGE = "net.vulkanmod.integration.opengl";
    static final String DISPATCH = "net/vulkanmod/integration/opengl/GlCallsiteDispatch";
    static final String FAMILY = "org/lwjgl/opengl/GL*";
    static final Pattern FAMILY_MEMBER = Pattern.compile("org/lwjgl/opengl/GL[1-4][0-9]C?");
    static final String CORE = "GlCoreFunctions";

    record Sig(String name, String desc) implements Comparable<Sig> {
        static Sig parse(String text, String where) {
            int paren = text.indexOf('(');
            if (paren <= 0) throw fail(where + ": expected name(descriptor), got " + text);
            String desc = text.substring(paren);
            try {
                Type.getMethodType(desc).getArgumentTypes();
            } catch (RuntimeException e) {
                throw fail(where + ": invalid descriptor " + desc);
            }
            return new Sig(text.substring(0, paren), desc);
        }

        @Override
        public int compareTo(Sig other) {
            int byName = name.compareTo(other.name);
            return byName != 0 ? byName : desc.compareTo(other.desc);
        }

        @Override
        public String toString() {
            return name + desc;
        }
    }

    /** How one entry point is produced. body is a Java call expression over p0..pN; null for a special entry. */
    record Entry(Sig sig, String body, String guard, String origin) {
    }

    record Mapping(String owner, Sig sig) implements Comparable<Mapping> {
        @Override
        public int compareTo(Mapping other) {
            int byOwner = owner.compareTo(other.owner);
            return byOwner != 0 ? byOwner : sig.compareTo(other.sig);
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 6) {
            throw fail("usage: <lwjgl-opengl.jar> <contracts> <GlCoreFunctions.java> <GlDispatchSupport.java> <java out> <resources out>");
        }
        Path jar = Path.of(args[0]);
        Path contracts = Path.of(args[1]);
        Path core = Path.of(args[2]);
        Path support = Path.of(args[3]);
        Path javaOut = Path.of(args[4]);
        Path resourcesOut = Path.of(args[5]);

        Map<Sig, Set<String>> lwjgl = readLwjgl(jar);
        Contracts table = Contracts.read(contracts, lwjgl);
        Map<Sig, Entry> entries = new TreeMap<>();
        Set<Sig> handWritten = new TreeSet<>();
        for (Sig sig : readSignatures(support, false)) if (lwjgl.containsKey(sig)) handWritten.add(sig);
        if (!handWritten.equals(table.specials)) {
            throw fail("GlDispatchSupport declares " + handWritten + " but the table's specials are " + table.specials);
        }
        for (Sig sig : readSignatures(core, true)) {
            if (!lwjgl.containsKey(sig)) throw fail(CORE + "." + sig + " is not an LWJGL GL static; only LWJGL-shaped adapters may live there");
            entries.put(sig, new Entry(sig, CORE + "." + sig.name + "(" + params(sig) + ")", null, "convention"));
        }
        for (var handler : table.handlers.entrySet()) {
            Sig sig = handler.getKey();
            if (entries.containsKey(sig)) throw fail("handler " + sig + " duplicates the " + CORE + " convention; remove the table line");
            String body = handler.getValue();
            if (!body.contains("(")) body = body + "(" + params(sig) + ")";
            entries.put(sig, new Entry(sig, body, null, "handler"));
        }
        for (Sig sig : table.specials) {
            if (entries.containsKey(sig)) throw fail("special " + sig + " also has a generated entry");
            entries.put(sig, new Entry(sig, null, null, "special"));
        }
        if (table.compatibilityRemoved) {
            for (var method : lwjgl.entrySet()) {
                Sig sig = method.getKey();
                if (entries.containsKey(sig) || !compatibilityOnly(method.getValue())) continue;
                entries.put(sig, new Entry(sig, removedBody(sig), null, "compatibility"));
            }
        }
        for (var guard : table.guards.entrySet()) {
            Entry entry = entries.get(guard.getKey());
            if (entry == null || entry.body == null) throw fail("metadata " + guard.getKey() + " names no generated entry");
            entries.put(guard.getKey(), new Entry(entry.sig, entry.body, guard.getValue(), entry.origin));
        }

        Set<Mapping> mappings = new TreeSet<>();
        Map<String, Integer> perOwner = new HashMap<>();
        for (Entry entry : entries.values()) {
            Set<String> owners = lwjgl.getOrDefault(entry.sig, Set.of());
            int before = mappings.size();
            if (owners.stream().anyMatch(o -> FAMILY_MEMBER.matcher(o).matches())) mappings.add(new Mapping(FAMILY, entry.sig));
            for (String owner : owners) {
                if (table.owners.contains(owner)) {
                    mappings.add(new Mapping(owner, entry.sig));
                    perOwner.merge(owner, 1, Integer::sum);
                }
            }
            for (String source : table.sources.getOrDefault(entry.sig, Set.of())) mappings.add(new Mapping(source, entry.sig));
            if (mappings.size() == before) {
                throw fail(entry.sig + " (" + entry.origin + ") is declared only by " + owners
                        + ", none of which is GL* or an opted-in owner: nothing would ever call it");
            }
        }
        for (String owner : table.owners) {
            if (!perOwner.containsKey(owner)) throw fail("owner " + owner + " contributes no mapping; remove the table line");
        }
        for (var source : table.sources.entrySet()) {
            if (!entries.containsKey(source.getKey())) throw fail("source line names " + source.getKey() + ", which has no entry point");
        }

        writeDispatch(javaOut, entries);
        writeMappings(resourcesOut, mappings);
        long generated = entries.values().stream().filter(e -> e.body != null).count();
        System.out.println("GL contracts: entries=" + entries.size() + " generated=" + generated
                + " special=" + table.specials.size() + " handlers=" + table.handlers.size()
                + " owners=" + table.owners.size() + " mappings=" + mappings.size());
    }

    /** Declared by a GLxx class but by no GLxxC class: a command of the compatibility profile only. */
    static boolean compatibilityOnly(Set<String> owners) {
        boolean compatibility = false;
        for (String owner : owners) {
            if (!FAMILY_MEMBER.matcher(owner).matches()) continue;
            if (owner.endsWith("C")) return false;
            compatibility = true;
        }
        return compatibility;
    }

    /** A call to GlDispatchSupport.removed with the zero result of the signature's return type. */
    static String removedBody(Sig sig) {
        Type result = Type.getReturnType(sig.desc);
        return switch (result.getSort()) {
            case Type.VOID -> "removed()";
            case Type.BOOLEAN -> "removed(false)";
            case Type.INT -> "removed(0)";
            case Type.BYTE, Type.SHORT, Type.CHAR -> "(" + javaType(result) + ") removed(0)";
            case Type.LONG -> "removed(0L)";
            case Type.FLOAT -> "removed(0f)";
            case Type.DOUBLE -> "removed(0d)";
            default -> "(" + javaType(result) + ") removed((Object) null)";
        };
    }

    // ---- LWJGL ----

    /** Public static methods of every top-level class in org/lwjgl/opengl, by signature, with their declaring classes. */
    static Map<Sig, Set<String>> readLwjgl(Path jar) throws IOException {
        Map<Sig, Set<String>> methods = new HashMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : zip.stream().toList()) {
                String name = entry.getName();
                if (!name.startsWith("org/lwjgl/opengl/") || !name.endsWith(".class") || name.indexOf('$') >= 0
                        || name.indexOf('/', "org/lwjgl/opengl/".length()) >= 0) continue;
                try (InputStream in = zip.getInputStream(entry)) {
                    new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                        private String owner;

                        @Override
                        public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                            owner = (access & Opcodes.ACC_PUBLIC) != 0 ? name : null;
                        }

                        @Override
                        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                            int publicStatic = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
                            if (owner != null && (access & publicStatic) == publicStatic) {
                                methods.computeIfAbsent(new Sig(name, desc), k -> new TreeSet<>()).add(owner);
                            }
                            return null;
                        }
                    }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                }
            }
        }
        if (methods.size() < 1000) throw fail("only " + methods.size() + " LWJGL GL statics found in " + jar);
        return methods;
    }

    // ---- GlCoreFunctions source ----

    private static final Pattern IMPORT = Pattern.compile("^import ([\\w.]+);\\s*$");
    private static final Pattern METHOD = Pattern.compile("^\\s*public static ([\\w.\\[\\]]+) (\\w+)\\(([^)]*)\\)\\s*\\{");
    private static final Set<String> JAVA_LANG = Set.of("String", "CharSequence", "Object");

    /** strict: every public static line must be a one-line method signature (GlCoreFunctions holds nothing else). */
    static List<Sig> readSignatures(Path source, boolean strict) throws IOException {
        List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
        Map<String, String> imports = new HashMap<>();
        for (String line : lines) {
            Matcher m = IMPORT.matcher(line);
            if (m.matches()) {
                String fqn = m.group(1);
                imports.put(fqn.substring(fqn.lastIndexOf('.') + 1), fqn);
            }
        }
        List<Sig> sigs = new ArrayList<>();
        Set<Sig> seen = new LinkedHashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!line.contains("public static")) continue;
            Matcher m = METHOD.matcher(line);
            if (!m.find()) {
                if (!strict) continue;
                throw fail(source.getFileName() + ":" + (i + 1) + ": public static methods must keep their signature on one line: " + line.strip());
            }
            String where = source.getFileName() + ":" + (i + 1);
            StringBuilder desc = new StringBuilder("(");
            String params = m.group(3).strip();
            if (!params.isEmpty()) {
                for (String param : params.split(",")) {
                    String[] parts = param.strip().split("\\s+");
                    if (parts.length != 2) throw fail(where + ": cannot read parameter '" + param.strip() + "'");
                    desc.append(descriptor(parts[0], imports, where));
                }
            }
            desc.append(')').append(descriptor(m.group(1), imports, where));
            Sig sig = new Sig(m.group(2), desc.toString());
            if (!seen.add(sig)) throw fail(where + ": duplicate " + sig);
            sigs.add(sig);
        }
        return sigs;
    }

    static String descriptor(String type, Map<String, String> imports, String where) {
        int dims = 0;
        while (type.endsWith("[]")) {
            dims++;
            type = type.substring(0, type.length() - 2);
        }
        String base = switch (type) {
            case "void" -> "V";
            case "boolean" -> "Z";
            case "byte" -> "B";
            case "char" -> "C";
            case "short" -> "S";
            case "int" -> "I";
            case "long" -> "J";
            case "float" -> "F";
            case "double" -> "D";
            default -> {
                String fqn;
                if (type.contains(".")) fqn = type;
                else if (imports.containsKey(type)) fqn = imports.get(type);
                else if (JAVA_LANG.contains(type)) fqn = "java.lang." + type;
                else throw fail(where + ": cannot resolve type " + type + "; import it or write it fully qualified");
                yield "L" + fqn.replace('.', '/') + ";";
            }
        };
        return "[".repeat(dims) + base;
    }

    // ---- output ----

    static String params(Sig sig) {
        int count = Type.getArgumentTypes(sig.desc).length;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < count; i++) names.add("p" + i);
        return String.join(", ", names);
    }

    static String javaType(Type type) {
        return switch (type.getSort()) {
            case Type.ARRAY -> javaType(type.getElementType()) + "[]".repeat(type.getDimensions());
            case Type.OBJECT -> type.getClassName().replace('$', '.');
            default -> type.getClassName();
        };
    }

    static void writeDispatch(Path root, Map<Sig, Entry> entries) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append("package ").append(PACKAGE).append(";\n\n");
        out.append("/**\n");
        out.append(" * GENERATED by tools/glcontracts from GlCoreFunctions and tools/glcontracts/gl-functions.contracts. Do not edit.\n");
        out.append(" * Entry points of the Forge GL call-site coremod. Hand-written entries and the guard live in\n");
        out.append(" * {@link GlDispatchSupport}; rewritten call sites name this class, and the JVM resolves inherited statics.\n");
        out.append(" */\n");
        out.append("public final class GlCallsiteDispatch extends GlDispatchSupport {\n");
        out.append("    /** Every function name with an entry point, generated or special. */\n");
        out.append("    static final java.util.Set<String> FUNCTIONS = java.util.Set.of(\n");
        Set<String> names = new TreeSet<>();
        for (Sig sig : entries.keySet()) names.add(sig.name);
        List<String> quoted = names.stream().map(n -> "            \"" + n + "\"").toList();
        out.append(String.join(",\n", quoted)).append(");\n\n");
        out.append("    private GlCallsiteDispatch() {\n    }\n");
        for (Entry entry : entries.values()) {
            if (entry.body == null) continue;
            Type method = Type.getMethodType(entry.sig.desc);
            Type[] args = method.getArgumentTypes();
            List<String> params = new ArrayList<>();
            for (int i = 0; i < args.length; i++) params.add(javaType(args[i]) + " p" + i);
            boolean returns = method.getReturnType().getSort() != Type.VOID;
            String name = entry.sig.name;
            out.append('\n');
            out.append("    public static ").append(javaType(method.getReturnType())).append(' ').append(name)
                    .append('(').append(String.join(", ", params)).append(") {\n");
            out.append("        enter(\"").append(name).append('"');
            if (entry.guard != null) out.append(", ").append(entry.guard);
            out.append(");\n");
            out.append("        try {\n");
            out.append("            ").append(returns ? "return " : "").append(entry.body).append(";\n");
            out.append("        } catch (RuntimeException | LinkageError failure) {\n");
            out.append("            fault(\"").append(name).append("\", failure);\n");
            out.append("            throw failure;\n");
            out.append("        }\n");
            out.append("    }\n");
        }
        out.append("}\n");
        Path file = root.resolve(PACKAGE.replace('.', '/')).resolve("GlCallsiteDispatch.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
    }

    static void writeMappings(Path root, Set<Mapping> mappings) throws IOException {
        StringBuilder out = new StringBuilder("{\n  \"schema_version\": 1,\n  \"mappings\": [\n");
        List<String> rows = new ArrayList<>();
        for (Mapping m : mappings) {
            rows.add("    {\"source_owner\": \"" + m.owner + "\", \"name\": \"" + m.sig.name + "\", \"descriptor\": \""
                    + m.sig.desc + "\", \"target_owner\": \"" + DISPATCH + "\", \"target_name\": \"" + m.sig.name + "\"}");
        }
        out.append(String.join(",\n", rows)).append("\n  ]\n}\n");
        Path file = root.resolve("glredirect/vulkanmod_gl_redirect_mappings.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
    }

    // ---- contracts table ----

    static final class Contracts {
        final Set<String> owners = new TreeSet<>();
        final Map<Sig, Set<String>> sources = new TreeMap<>();
        final Map<Sig, String> handlers = new LinkedHashMap<>();
        final Map<Sig, String> guards = new LinkedHashMap<>();
        final Set<Sig> specials = new TreeSet<>();
        boolean compatibilityRemoved;

        static Contracts read(Path file, Map<Sig, Set<String>> lwjgl) throws IOException {
            Contracts table = new Contracts();
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                int comment = line.indexOf('#');
                if (comment >= 0) line = line.substring(0, comment);
                line = line.strip();
                if (line.isEmpty()) continue;
                String where = file.getFileName() + ":" + (i + 1);
                String[] parts = line.split("\\s+", 3);
                switch (parts[0]) {
                    case "owner" -> {
                        expect(parts, 2, where);
                        if (FAMILY_MEMBER.matcher(parts[1]).matches()) throw fail(where + ": " + parts[1] + " is already covered by GL*");
                        if (!table.owners.add(parts[1])) throw fail(where + ": duplicate owner " + parts[1]);
                    }
                    case "source" -> {
                        expect(parts, 3, where);
                        Sig sig = Sig.parse(parts[2], where);
                        if (parts[1].startsWith("org/lwjgl/")) throw fail(where + ": LWJGL owners are opted in with 'owner'");
                        if (!table.sources.computeIfAbsent(sig, k -> new TreeSet<>()).add(parts[1])) throw fail(where + ": duplicate source");
                    }
                    case "handler" -> {
                        expect(parts, 3, where);
                        Sig sig = lwjglSig(parts[1], lwjgl, where);
                        if (table.handlers.put(sig, parts[2]) != null) throw fail(where + ": duplicate handler " + sig);
                    }
                    case "metadata" -> {
                        expect(parts, 3, where);
                        Sig sig = lwjglSig(parts[1], lwjgl, where);
                        if (table.guards.put(sig, parts[2]) != null) throw fail(where + ": duplicate metadata " + sig);
                    }
                    case "special" -> {
                        expect(parts, 2, where);
                        Sig sig = lwjglSig(parts[1], lwjgl, where);
                        if (!table.specials.add(sig)) throw fail(where + ": duplicate special " + sig);
                    }
                    case "compatibility" -> {
                        expect(parts, 2, where);
                        if (!parts[1].equals("removed")) throw fail(where + ": only 'compatibility removed' is defined");
                        if (table.compatibilityRemoved) throw fail(where + ": duplicate compatibility line");
                        table.compatibilityRemoved = true;
                    }
                    default -> throw fail(where + ": unknown directive " + parts[0]);
                }
            }
            return table;
        }

        private static Sig lwjglSig(String text, Map<Sig, Set<String>> lwjgl, String where) {
            Sig sig = Sig.parse(text, where);
            if (!lwjgl.containsKey(sig)) throw fail(where + ": " + sig + " is not an LWJGL GL static");
            return sig;
        }

        private static void expect(String[] parts, int count, String where) {
            if (parts.length != count) throw fail(where + ": expected " + count + " fields");
        }
    }

    static IllegalStateException fail(String message) {
        return new IllegalStateException("GL contracts: " + message);
    }
}
