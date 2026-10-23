package net.vulkanmod.vulkan.memory.mesh;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Identity-keyed cache for immutable external model geometry. */
public final class PersistentExternalMeshCache<K> {
    public static final long DEFAULT_BUDGET_BYTES = 64L * 1024L * 1024L;
    private final Map<IdentityKey<K>, PersistentExternalMesh> entries = new HashMap<>();
    private long resourceGeneration = Long.MIN_VALUE;
    private long deviceGeneration = Long.MIN_VALUE;
    private final MeshCacheCounters counters = new MeshCacheCounters();
    private long reloadClears;
    private long evictions;

    public synchronized PersistentExternalMesh getOrCreate(K key, long resourceGeneration,
                                                            long deviceGeneration,
                                                            ByteBuffer packedBytes,
                                                            int vertexCount) {
        return getOrCreate(key, resourceGeneration, deviceGeneration,
                () -> packedBytes == null ? null : new UploadData(packedBytes, vertexCount));
    }

    /**
     * Resolves the cache before invoking the supplier. Callers can therefore
     * identify a TemplateMesh on every draw without repacking static bytes on
     * a cache hit.
     */
    public synchronized PersistentExternalMesh getOrCreate(K key, long resourceGeneration,
                                                            long deviceGeneration,
                                                            Supplier<UploadData> uploadSupplier) {
        if (key == null) {
            return null;
        }
        if (this.resourceGeneration != resourceGeneration || this.deviceGeneration != deviceGeneration) {
            clearInternal();
            this.resourceGeneration = resourceGeneration;
            this.deviceGeneration = deviceGeneration;
        }

        PersistentExternalMesh existing = entries.get(new IdentityKey<>(key));
        if (existing != null && existing.state() != PersistentExternalMesh.State.RETIRED) {
            counters.recordHit();
            return existing;
        }

        counters.recordMiss();
        UploadData uploadData = uploadSupplier == null ? null : uploadSupplier.get();
        if (uploadData == null) {
            return null;
        }
        PersistentExternalMesh created = PersistentExternalMesh.upload(
                key, uploadData.packedBytes(), uploadData.vertexCount(), resourceGeneration, deviceGeneration,
                () -> completedUpload());
        if (created == null) {
            return null;
        }
        counters.recordUploadStarted();
        entries.put(new IdentityKey<>(key), created);
        evictToBudget(created);
        return created;
    }

    private synchronized void completedUpload() {
        counters.recordUploadCompleted();
    }

    public synchronized void clearForResourceGeneration(long nextGeneration) {
        if (this.resourceGeneration == nextGeneration) {
            return;
        }
        clearInternal();
        this.resourceGeneration = nextGeneration;
        reloadClears++;
    }

    public synchronized void clearForDeviceGeneration(long nextGeneration) {
        if (this.deviceGeneration == nextGeneration) {
            return;
        }
        clearInternal();
        this.deviceGeneration = nextGeneration;
    }

    public synchronized void clear() {
        clearInternal();
    }

    private void clearInternal() {
        for (PersistentExternalMesh entry : entries.values()) {
            entry.scheduleRetirement();
        }
        entries.clear();
    }

    public synchronized int entryCount() {
        return entries.size();
    }

    public synchronized long gpuBytes() {
        long bytes = 0L;
        for (PersistentExternalMesh entry : entries.values()) {
            bytes += entry.memoryBytes();
        }
        return bytes;
    }

    public synchronized long lookups() { return counters.lookups(); }
    public synchronized long hits() { return counters.hits(); }
    public synchronized long misses() { return counters.misses(); }
    public synchronized long uploadsStarted() { return counters.uploadsStarted(); }
    public synchronized long uploadsCompleted() { return counters.uploadsCompleted(); }
    public synchronized long reloadClears() { return reloadClears; }
    public synchronized long evictions() { return evictions; }
    public long budgetBytes() { return DEFAULT_BUDGET_BYTES; }

    private void evictToBudget(PersistentExternalMesh newest) {
        while (gpuBytes() > DEFAULT_BUDGET_BYTES && !entries.isEmpty()) {
            IdentityKey<K> candidateKey = null;
            PersistentExternalMesh candidate = null;
            for (Map.Entry<IdentityKey<K>, PersistentExternalMesh> entry : entries.entrySet()) {
                PersistentExternalMesh mesh = entry.getValue();
                if (mesh == newest && entries.size() > 1) continue;
                if (candidate == null || mesh.lastUsedSubmission() < candidate.lastUsedSubmission()) {
                    candidateKey = entry.getKey();
                    candidate = mesh;
                }
            }
            if (candidateKey == null) break;
            entries.remove(candidateKey);
            candidate.scheduleRetirement();
            evictions++;
        }
    }

    public record UploadData(ByteBuffer packedBytes, int vertexCount) {
    }
}
