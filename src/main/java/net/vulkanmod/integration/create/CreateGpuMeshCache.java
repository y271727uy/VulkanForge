package net.vulkanmod.integration.create;

import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuDevice;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Identity-keyed geometry owned solely through the GPU API. Epoch pins protect queued draws until flush ends.
 * Device-reset callers must clear this cache before the allocator is drained, never afterwards.
 */
final class CreateGpuMeshCache {
    private static final int VERTEX_STRIDE = 32;
    private static final long BUDGET_BYTES = 64L * 1024L * 1024L;

    private final IdentityHashMap<Object, Entry> cache = new IdentityHashMap<>();
    private long resourceGeneration = Long.MIN_VALUE;
    private long deviceGeneration = Long.MIN_VALUE;
    private long bytes;
    private long clock;
    private long hits;
    private long misses;
    private long uploads;
    private long evictions;
    private boolean epoch;

    record UploadData(ByteBuffer bytes, int vertexCount) { }

    /** Source bytes are copied by createBuffer before this method returns; no borrowed CPU memory is retained. */
    static Mesh uploadUncached(GpuDevice device, Object identity, UploadData data) {
        if (device == null || identity == null) return null;
        Layout layout = layout(data);
        if (layout == null || layout.totalBytes() > BUDGET_BYTES) return null;
        GpuBuffer vertices = null;
        GpuBuffer indices = null;
        ByteBuffer indexBytes = MemoryUtil.memAlloc(layout.indexBytes()).order(ByteOrder.nativeOrder());
        try {
            for (int base = 0; base < data.vertexCount(); base += 4) {
                indexBytes.putInt(base).putInt(base + 1).putInt(base + 2)
                        .putInt(base + 2).putInt(base + 3).putInt(base);
            }
            indexBytes.flip();
            // duplicate/slice preserve a reusable geometry packer's position and limit.
            ByteBuffer source = data.bytes().duplicate();
            vertices = device.createBuffer(() -> "Create immutable wheel vertices", GpuBuffer.USAGE_VERTEX, source);
            indices = device.createBuffer(() -> "Create immutable wheel indices", GpuBuffer.USAGE_INDEX, indexBytes);
            return new Mesh(vertices, indices, data.vertexCount(), layout.indexCount(), layout.totalBytes());
        } catch (RuntimeException | Error failure) {
            try {
                if (indices != null) indices.close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            try {
                if (vertices != null) vertices.close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        } finally {
            MemoryUtil.memFree(indexBytes);
        }
    }

    Mesh getOrCreate(GpuDevice device, Object identity, long resourceGeneration, long deviceGeneration,
                     Supplier<UploadData> source) {
        if (device == null || identity == null) return null;
        if (this.resourceGeneration != resourceGeneration || this.deviceGeneration != deviceGeneration) {
            clearEntries();
            this.resourceGeneration = resourceGeneration;
            this.deviceGeneration = deviceGeneration;
        }
        Entry existing = cache.get(identity);
        if (existing != null && existing.mesh.usable()) {
            hits++;
            existing.lastUse = ++clock;
            existing.pinned |= epoch;
            return existing.mesh;
        }
        if (existing != null) {
            cache.remove(identity);
            bytes -= existing.mesh.memoryBytes();
            existing.mesh.close();
        }
        misses++;
        UploadData data = source == null ? null : source.get();
        if (data == null) return null;
        Layout layout = layout(data);
        if (layout == null || !makeRoom(layout.totalBytes())) return null;
        Mesh created = uploadUncached(device, identity, data);
        if (created == null) return null;
        cache.put(identity, new Entry(created, ++clock, epoch));
        bytes += created.memoryBytes();
        uploads++;
        return created;
    }

    /** Starts a new world-stage interval. A missed prior flush cannot keep old entries pinned indefinitely. */
    void beginEpoch() {
        unpin();
        epoch = true;
    }

    /** Call in the flush finally block, after no queued draw can refer to an evictable mesh. */
    void endEpoch() {
        unpin();
        epoch = false;
    }

    private void unpin() {
        for (Entry entry : cache.values()) entry.pinned = false;
    }

    private boolean makeRoom(long requiredBytes) {
        if (requiredBytes > BUDGET_BYTES) return false;
        while (bytes > BUDGET_BYTES - requiredBytes) {
            Object victimKey = null;
            Entry victim = null;
            for (Map.Entry<Object, Entry> candidate : cache.entrySet()) {
                Entry entry = candidate.getValue();
                if (!entry.pinned && (victim == null || entry.lastUse < victim.lastUse)) {
                    victimKey = candidate.getKey();
                    victim = entry;
                }
            }
            // All remaining bytes belong to meshes already admitted to this flush. Keep them intact.
            if (victim == null) return false;
            cache.remove(victimKey);
            bytes -= victim.mesh.memoryBytes();
            victim.mesh.close();
            evictions++;
        }
        return true;
    }

    void clear() {
        try {
            clearEntries();
        } finally {
            resourceGeneration = Long.MIN_VALUE;
            deviceGeneration = Long.MIN_VALUE;
            epoch = false;
        }
    }

    private void clearEntries() {
        Throwable failure = null;
        try {
            for (Entry entry : cache.values()) {
                try {
                    entry.mesh.close();
                } catch (RuntimeException | Error cleanup) {
                    if (failure == null) failure = cleanup;
                    else failure.addSuppressed(cleanup);
                }
            }
        } finally {
            cache.clear();
            bytes = 0L;
        }
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
    }

    int entries() { return cache.size(); }
    long gpuBytes() { return bytes; }
    long hits() { return hits; }
    long misses() { return misses; }
    long uploads() { return uploads; }
    long evictions() { return evictions; }

    /** Invalid or unrepresentable input is an admission rejection, not an optimized-path failure. */
    private static Layout layout(UploadData data) {
        if (data == null || data.bytes() == null || data.vertexCount() <= 0 || data.vertexCount() % 4 != 0) {
            return null;
        }
        try {
            int vertexBytes = Math.multiplyExact(data.vertexCount(), VERTEX_STRIDE);
            if (data.bytes().remaining() != vertexBytes) return null;
            int indexCount = Math.multiplyExact(data.vertexCount() / 4, 6);
            int indexBytes = Math.multiplyExact(indexCount, Integer.BYTES);
            return new Layout(indexCount, indexBytes, Math.addExact((long) vertexBytes, indexBytes));
        } catch (ArithmeticException overflow) {
            return null;
        }
    }

    private record Layout(int indexCount, int indexBytes, long totalBytes) { }

    private static final class Entry {
        final Mesh mesh;
        long lastUse;
        boolean pinned;

        Entry(Mesh mesh, long lastUse, boolean pinned) {
            this.mesh = mesh;
            this.lastUse = lastUse;
            this.pinned = pinned;
        }
    }

    static final class Mesh implements AutoCloseable {
        private final GpuBuffer vertices;
        private final GpuBuffer indices;
        private final int vertexCount;
        private final int indexCount;
        private final long memoryBytes;
        private boolean closed;

        private Mesh(GpuBuffer vertices, GpuBuffer indices, int vertexCount, int indexCount, long memoryBytes) {
            this.vertices = vertices;
            this.indices = indices;
            this.vertexCount = vertexCount;
            this.indexCount = indexCount;
            this.memoryBytes = memoryBytes;
        }

        GpuBuffer vertices() { return vertices; }
        GpuBuffer indices() { return indices; }
        int indexCount() { return indexCount; }
        int vertexCount() { return vertexCount; }
        long memoryBytes() { return memoryBytes; }
        boolean usable() { return !closed && !vertices.isClosed() && !indices.isClosed(); }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            try {
                vertices.close();
            } finally {
                indices.close();
            }
        }
    }
}
