package net.vulkanmod.integration.mixincompat.analysis;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipFile;

/** Snapshot-backed lookup only. Loading the target class via the game loader here would recurse into Mixin. */
public final class ClassLookup {
    private final Path root;
    private final Map<String, Optional<ClassNode>> cache = new ConcurrentHashMap<>();

    // Resolve only hierarchy metadata for live snapshots. Never define or transform the class.
    public ClassLookup() {
        this.root = null;
    }

    ClassLookup(Path root) {
        if (!Files.isDirectory(root) && !Files.isRegularFile(root))
            throw new IllegalArgumentException("Missing bytecode snapshot " + root);
        this.root = root;
    }

    ClassNode find(String owner) {
        if (!owner.matches("[\\w$/]+") || owner.startsWith("/")) return null;
        return cache.computeIfAbsent(owner, this::read).orElse(null);
    }

    private Optional<ClassNode> read(String owner) {
        String name = owner + ".class";
        try {
            if (root == null) {
                // The game and this library occupy different named modules in the GAME layer.
                try (var in = ClassLookup.class.getClassLoader().getResourceAsStream(name)) {
                    if (in == null) return Optional.empty();
                    var node = new ClassNode();
                    new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    return Optional.of(node).filter(c -> owner.equals(c.name));
                }
            }
            if (Files.isDirectory(root)) {
                var path = root.resolve(name);
                if (!Files.isRegularFile(path)) return Optional.empty();
                try (var in = Files.newInputStream(path)) { return decode(owner, in); }
            }
            try (var jar = new ZipFile(root.toFile())) {
                var entry = jar.getEntry(name);
                if (entry == null) return Optional.empty();
                try (var in = jar.getInputStream(entry)) { return decode(owner, in); }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + name + " from " + root, e);
        }
    }

    private static Optional<ClassNode> decode(String owner, InputStream in) throws IOException {
        var node = new ClassNode();
        new ClassReader(in).accept(node, ClassReader.SKIP_FRAMES);
        return Optional.of(node).filter(c -> owner.equals(c.name));
    }

    public boolean inherits(String child, String parent) {
        var queue = new ArrayDeque<String>();
        var seen = new HashSet<String>();
        queue.add(child);
        while (!queue.isEmpty()) {
            String current = queue.remove();
            if (current.equals(parent)) return true;
            if (!seen.add(current)) continue;
            var node = find(current);
            if (node == null) continue;
            if (node.superName != null) queue.add(node.superName);
            queue.addAll(node.interfaces);
        }
        return false;
    }
}

