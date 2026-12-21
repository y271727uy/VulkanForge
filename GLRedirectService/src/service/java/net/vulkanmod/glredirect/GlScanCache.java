package net.vulkanmod.glredirect;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Scan results of unchanged mod files from the previous launch, so a relaunch reads no class bytes at all.
 *
 * <p>A file's result depends only on its bytes and on the redirect contract, so an entry is keyed by the file
 * (identity, size, and modification time or CRC) and the whole cache by a fingerprint of the contract: the bundled
 * rule tables and the classes that decide. Anything unreadable or stale is simply ignored and rescanned.
 */
final class GlScanCache {
    private static final int MAGIC = 0x564D4743; // "VMGC"
    private static final int FORMAT = 1;
    /** Everything a cached decision depends on besides the mod file itself. */
    private static final List<Class<?>> DECIDING_CLASSES = List.of(GlCandidateScanner.class, GlCallRewriter.class,
            GlRedirectRules.class, MigrationRules.class, GlScanCache.class);
    private static final List<String> DECIDING_RESOURCES = List.of(GlRedirectRules.MAPPINGS_RESOURCE,
            GlRedirectRules.EXCLUSIONS_RESOURCE, "/glredirect/vulkanmod_mixin_compat.json");

    /** @param stamp modification time for a file on disk, CRC for a nested jar */
    record Key(String file, long size, long stamp) {
    }

    private final Path path;
    private final byte[] fingerprint;
    private final Map<Key, GlCandidateScanner.Result> previous;
    private final Map<Key, GlCandidateScanner.Result> current = new ConcurrentHashMap<>();
    private volatile boolean changed;

    private GlScanCache(Path path, byte[] fingerprint, Map<Key, GlCandidateScanner.Result> previous) {
        this.path = path;
        this.fingerprint = fingerprint;
        this.previous = previous;
    }

    /** @param typeMarkers part of the fingerprint: they decide which classes are type candidates */
    static GlScanCache open(Path path, Set<String> typeMarkers) {
        byte[] fingerprint = fingerprint(typeMarkers);
        Map<Key, GlCandidateScanner.Result> previous = Map.of();
        if (Files.isRegularFile(path)) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
                previous = read(in, fingerprint);
            } catch (IOException | RuntimeException e) {
                previous = Map.of();
            }
        }
        GlScanCache cache = new GlScanCache(path, fingerprint, previous);
        cache.changed = previous.isEmpty();
        return cache;
    }

    /** The cached result for this exact file, or null. A hit is carried over to the next save. */
    GlCandidateScanner.Result get(Key key) {
        GlCandidateScanner.Result result = previous.get(key);
        if (result != null) current.put(key, result);
        return result;
    }

    void put(Key key, GlCandidateScanner.Result result) {
        current.put(key, result);
        changed = true;
    }

    int hits() {
        int hits = 0;
        for (Key key : current.keySet()) if (previous.containsKey(key)) hits++;
        return hits;
    }

    /** Writes this launch's entries only, so removed or updated files drop out. Atomic: a reader never sees half. */
    void save() throws IOException {
        if (!changed && current.size() == previous.size()) return;
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)))) {
                write(out);
            }
            try {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void write(DataOutputStream out) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(FORMAT);
        out.writeInt(fingerprint.length);
        out.write(fingerprint);
        out.writeInt(current.size());
        for (Map.Entry<Key, GlCandidateScanner.Result> entry : current.entrySet()) {
            Key key = entry.getKey();
            GlCandidateScanner.Result result = entry.getValue();
            out.writeUTF(key.file());
            out.writeLong(key.size());
            out.writeLong(key.stamp());
            out.writeInt(result.classes());
            writeStrings(out, result.candidates());
            writeMap(out, result.mixinExcluded());
            writeMap(out, result.excluded());
            writeStrings(out, result.typeCandidates());
            out.writeInt(result.incomplete().size());
            for (GlCandidateScanner.Incomplete incomplete : result.incomplete()) {
                out.writeUTF(incomplete.className());
                out.writeInt(incomplete.unmapped());
                out.writeInt(incomplete.unsupported());
                writeStrings(out, incomplete.missing());
            }
        }
    }

    private static Map<Key, GlCandidateScanner.Result> read(DataInputStream in, byte[] fingerprint) throws IOException {
        if (in.readInt() != MAGIC || in.readInt() != FORMAT) return Map.of();
        byte[] stored = new byte[in.readInt()];
        in.readFully(stored);
        if (!Arrays.equals(stored, fingerprint)) return Map.of();
        int count = in.readInt();
        Map<Key, GlCandidateScanner.Result> entries = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            Key key = new Key(in.readUTF(), in.readLong(), in.readLong());
            int classes = in.readInt();
            Set<String> candidates = readStrings(in);
            Map<String, String> mixinExcluded = readMap(in);
            Map<String, String> excluded = readMap(in);
            Set<String> typeCandidates = readStrings(in);
            int incompleteCount = in.readInt();
            List<GlCandidateScanner.Incomplete> incomplete = new ArrayList<>(incompleteCount);
            for (int j = 0; j < incompleteCount; j++) {
                incomplete.add(new GlCandidateScanner.Incomplete(in.readUTF(), in.readInt(), in.readInt(), List.copyOf(readStrings(in))));
            }
            entries.put(key, new GlCandidateScanner.Result(candidates, mixinExcluded, excluded, classes, typeCandidates,
                    List.copyOf(incomplete)));
        }
        return entries;
    }

    private static void writeStrings(DataOutputStream out, java.util.Collection<String> values) throws IOException {
        out.writeInt(values.size());
        for (String value : values) out.writeUTF(value);
    }

    private static Set<String> readStrings(DataInputStream in) throws IOException {
        int count = in.readInt();
        Set<String> values = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) values.add(in.readUTF());
        return values;
    }

    private static void writeMap(DataOutputStream out, Map<String, String> values) throws IOException {
        out.writeInt(values.size());
        for (Map.Entry<String, String> entry : values.entrySet()) {
            out.writeUTF(entry.getKey());
            out.writeUTF(entry.getValue());
        }
    }

    private static Map<String, String> readMap(DataInputStream in) throws IOException {
        int count = in.readInt();
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) values.put(in.readUTF(), in.readUTF());
        return values;
    }

    private static byte[] fingerprint(Set<String> typeMarkers) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Class<?> type : DECIDING_CLASSES) {
                digest.update(bytes(type, type.getSimpleName() + ".class"));
            }
            for (String resource : DECIDING_RESOURCES) {
                digest.update(bytes(GlScanCache.class, resource));
            }
            for (String marker : new java.util.TreeSet<>(typeMarkers)) {
                digest.update(marker.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A missing input still yields a fixed marker, so the fingerprint stays deterministic. */
    private static byte[] bytes(Class<?> anchor, String name) {
        try (InputStream in = anchor.getResourceAsStream(name)) {
            byte[] content = in == null ? new byte[0] : in.readAllBytes();
            byte[] framed = new byte[content.length + 1];
            System.arraycopy(content, 0, framed, 0, content.length);
            framed[content.length] = (byte) (in == null ? 0 : 1);
            return framed;
        } catch (IOException e) {
            return new byte[]{-1};
        }
    }
}
