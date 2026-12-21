package net.vulkanmod.glredirect;

import org.objectweb.asm.*;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Service-layer view of the same JSON as the game layer. Never resolve game classes via Class.forName. */
final class MigrationRules {
    private static final String TYPE = "\\[*(?:[ZCBSIFJD]|L[\\w$/]+;)";
    private static final java.util.regex.Pattern FIELD = java.util.regex.Pattern.compile(TYPE);
    private static final java.util.regex.Pattern METHOD = java.util.regex.Pattern.compile("\\((?:" + TYPE + ")*\\)(?:V|" + TYPE + ")");
    record Member(String owner, String name, String desc) {
        Member {
            if (!name.matches("[\\w$]+") || !(FIELD.matcher(desc).matches() || METHOD.matcher(desc).matches()))
                throw new IllegalArgumentException("Invalid member " + name + desc);
        }
    }
    record Pair(Type from, Type to) {}
    final Map<String, String> relocations = new HashMap<>();
    private final Map<Member, Member> members = new HashMap<>();
    private final Map<String, String> types = new HashMap<>();
    private final Map<Pair, Member> adapters = new HashMap<>();
    private final Set<String> markers = new HashSet<>();
    private final Map<String, Optional<ClassNode>> headers = new ConcurrentHashMap<>();
    /** Answers of {@link #replacement}, negative ones included: it runs for every field and call instruction. */
    private final Map<Query, Optional<Member>> replacements = new ConcurrentHashMap<>();
    private final List<Path> roots;
    /** Which root serves each class, once the scan has listed them; null until then. */
    private volatile Index index;

    private record Query(String owner, String name, String desc, int flags) {
    }

    /**
     * @param classes   internal class name -> position in {@code roots} of the first indexed root serving it
     * @param unindexed positions of roots that were not listed (skipped or unreadable files), ascending
     */
    private record Index(Map<String, Integer> classes, int[] unindexed) {
    }

    static MigrationRules bundled(List<Path> roots) throws IOException {
        try (var in = MigrationRules.class.getResourceAsStream("/glredirect/vulkanmod_mixin_compat.json")) {
            if (in == null) throw new IOException("Missing migration rules");
            return new MigrationRules(new String(in.readAllBytes(), StandardCharsets.UTF_8), roots);
        }
    }

    MigrationRules(String json, List<Path> roots) {
        this.roots = List.copyOf(roots);
        var config = (Map<?, ?>) MiniJson.parse(json);
        if (!Long.valueOf(1).equals(config.get("schema_version"))) throw new IllegalArgumentException("Migration schema");
        if (config.get("global_types") instanceof Map<?, ?> globals) globals.forEach((from, to) -> {
            if (!FIELD.matcher((String) from).matches() || !FIELD.matcher((String) to).matches() || from.equals(to))
                throw new IllegalArgumentException("Invalid type mapping " + from + " -> " + to);
            types.put((String) from, (String) to);
            markers.add((String) from);
        });
        if (config.get("member_mappings") instanceof List<?> mappings) for (var value : mappings) {
            var rule = (Map<?, ?>) value;
            String owner = ((String) rule.get("target_class")).replace('.', '/');
            markers.add(owner);
            Member source = parse(owner, (String) rule.get("from"));
            Member destination = parse(owner, (String) rule.get("to"));
            if (source.desc.startsWith("(") != destination.desc.startsWith("(") ||
                    source.desc.startsWith("(") && Type.getArgumentTypes(source.desc).length != Type.getArgumentTypes(destination.desc).length)
                throw new IllegalArgumentException("Incompatible member mapping " + source);
            if (members.putIfAbsent(source, destination) != null)
                throw new IllegalArgumentException("Duplicate member " + source);
        }
        if (config.get("type_adapters") instanceof List<?> mappings) for (var value : mappings) {
            String selector = (String) value;
            int end = selector.indexOf(';');
            Member method = parse(selector.substring(1, end), selector.substring(end + 1));
            var args = Type.getArgumentTypes(method.desc);
            var result = Type.getReturnType(method.desc);
            if (args.length != 1 || result == Type.VOID_TYPE ||
                    adapters.putIfAbsent(new Pair(args[0], result), method) != null)
                throw new IllegalArgumentException("Invalid adapter " + selector);
        }
        if (config.get("class_relocations") instanceof Map<?, ?> mappings) mappings.forEach((from, to) -> {
            String old = internal((String) from), next = internal((String) to);
            if (headers.computeIfAbsent(next, this::header).isEmpty())
                throw new IllegalArgumentException("Missing relocation target " + next);
            if (relocations.putIfAbsent(old, next) != null) throw new IllegalArgumentException("Duplicate " + old);
            markers.add(old);
        });
        if (!Collections.disjoint(relocations.keySet(), relocations.values()))
            throw new IllegalArgumentException("Chained class relocations");
    }

    private static String internal(String name) {
        String result = name.replace('.', '/');
        if (!result.matches("[\\w$]+(/[\\w$]+)+") || result.startsWith("java/"))
            throw new IllegalArgumentException("Invalid relocation " + name);
        return result;
    }

    private static Member parse(String owner, String text) {
        int split = text.indexOf('(');
        if (split > 0) return new Member(owner, text.substring(0, split), text.substring(split));
        split = text.indexOf(':');
        return new Member(owner, text.substring(0, split), text.substring(split + 1));
    }

    boolean candidate(String constants) {
        if (markers.isEmpty()) return false;
        for (String marker : markers) if (constants.contains(marker)) return true;
        return false;
    }

    /** Constant-pool substrings that make a class a migration candidate. */
    Set<String> markers() {
        return Collections.unmodifiableSet(markers);
    }

    List<Path> roots() {
        return roots;
    }

    /**
     * Replaces the per-lookup probe of every root with one map lookup. {@code classes} lists, per root position, the
     * classes it serves; roots missing from it are still probed, in order, so the first root wins exactly as before.
     */
    void index(Map<Integer, List<String>> classes) {
        Map<String, Integer> owners = new HashMap<>();
        List<Integer> unindexed = new ArrayList<>();
        for (int i = 0; i < roots.size(); i++) {
            List<String> names = classes.get(i);
            if (names == null) {
                unindexed.add(i);
                continue;
            }
            for (String name : names) owners.putIfAbsent(name, i);
        }
        index = new Index(owners, unindexed.stream().mapToInt(Integer::intValue).toArray());
    }

    private Optional<ClassNode> header(String owner) {
        if (owner.startsWith("/") || owner.contains("..") || owner.contains("\\") || owner.contains(":"))
            return Optional.empty();
        if (owner.startsWith("java/")) {
            try (var in = Object.class.getResourceAsStream("/" + owner + ".class")) {
                if (in == null) return Optional.empty();
                var node = new ClassNode();
                new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                return Optional.of(node);
            } catch (IOException ignored) {
                return Optional.empty();
            }
        }
        Index current = index;
        if (current == null) {
            for (Path root : roots) {
                Path file = root.resolve(owner + ".class");
                if (Files.isRegularFile(file)) return read(owner, file);
            }
            return Optional.empty();
        }
        Integer hit = current.classes.get(owner);
        int limit = hit == null ? Integer.MAX_VALUE : hit;
        for (int position : current.unindexed) {
            if (position >= limit) break;
            Path file = roots.get(position).resolve(owner + ".class");
            if (Files.isRegularFile(file)) return read(owner, file);
        }
        return hit == null ? Optional.empty() : read(owner, roots.get(hit).resolve(owner + ".class"));
    }

    private static Optional<ClassNode> read(String owner, Path file) {
        try (var in = Files.newInputStream(file)) {
            var node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return owner.equals(node.name) ? Optional.of(node) : Optional.empty();
        } catch (IOException ignored) {
            return Optional.empty();
        }
    }

    private Type migrated(Type type) {
        return Type.getType(types.getOrDefault(type.getDescriptor(), type.getDescriptor()));
    }

    private String descriptor(String desc) {
        if (!desc.startsWith("(")) return types.getOrDefault(desc, desc);
        var args = Type.getArgumentTypes(desc);
        for (int i = 0; i < args.length; i++) args[i] = migrated(args[i]);
        return Type.getMethodDescriptor(migrated(Type.getReturnType(desc)), args);
    }

    private int access(ClassNode owner, Member key) {
        var hierarchy = new Hierarchy(name -> headers.computeIfAbsent(name, this::header).orElse(null));
        var declaration = hierarchy.resolve(owner, key.name, key.desc);
        return declaration == null ? -1 : declaration.access();
    }

    /**
     * The member a reference should use instead, or null. Memoised: the answer depends only on the reference and on
     * class headers, which do not change during a launch. A reference that cannot even be a configured member (a
     * name such as Kotlin's {@code foo-impl}) has no replacement instead of failing the whole class.
     */
    Member replacement(String owner, String name, String desc, boolean stat, boolean write, boolean itf) {
        int flags = (stat ? 1 : 0) | (write ? 2 : 0) | (itf ? 4 : 0);
        return replacements.computeIfAbsent(new Query(owner, name, desc, flags), query -> {
            Member source;
            try {
                source = new Member(owner, name, desc);
            } catch (IllegalArgumentException notAMember) {
                return Optional.empty();
            }
            return Optional.ofNullable(replacement(source, stat, write, itf));
        }).orElse(null);
    }

    Member replacement(Member source, boolean stat, boolean write, boolean itf) {
        Member explicit = members.get(source);
        if (explicit == null && (types.isEmpty() || descriptor(source.desc).equals(source.desc))) return null;
        ClassNode owner = headers.computeIfAbsent(source.owner, this::header).orElse(null);
        if (owner == null || (owner.access & Opcodes.ACC_PUBLIC) == 0) return null;
        if (source.desc.startsWith("(") && itf != ((owner.access & Opcodes.ACC_INTERFACE) != 0)) return null;
        if (explicit == null && access(owner, source) != -1) return null;
        Member next = explicit != null ? explicit : new Member(source.owner, source.name, descriptor(source.desc));
        int flags = access(owner, next);
        if (flags == -1 || (flags & Opcodes.ACC_PUBLIC) == 0 || stat != ((flags & Opcodes.ACC_STATIC) != 0)
                || write && (flags & Opcodes.ACC_FINAL) != 0) return null;
        return next;
    }

    void convert(GeneratorAdapter gen, Type from, Type to) {
        if (from.equals(to)) return;
        var adapter = adapters.get(new Pair(from, to));
        if (adapter != null) {
            gen.invokeStatic(Type.getObjectType(adapter.owner), new Method(adapter.name, adapter.desc));
            return;
        }
        if (box(from).equals(to)) { gen.valueOf(from); return; }
        if (box(to).equals(from)) { gen.unbox(to); return; }
        String wider = switch (from.getSort()) {
            case Type.BYTE -> "SIJFD";
            case Type.SHORT, Type.CHAR -> "IJFD";
            case Type.INT -> "JD";
            case Type.FLOAT -> "D";
            default -> "";
        };
        if (!wider.contains(to.getDescriptor())) throw new IllegalArgumentException("Missing adapter " + from + " -> " + to);
        gen.cast(from, to);
    }

    private static Type box(Type t) {
        return switch (t.getSort()) {
            case Type.BOOLEAN -> Type.getType(Boolean.class);
            case Type.BYTE -> Type.getType(Byte.class);
            case Type.CHAR -> Type.getType(Character.class);
            case Type.SHORT -> Type.getType(Short.class);
            case Type.INT -> Type.getType(Integer.class);
            case Type.LONG -> Type.getType(Long.class);
            case Type.FLOAT -> Type.getType(Float.class);
            case Type.DOUBLE -> Type.getType(Double.class);
            default -> t;
        };
    }
}
