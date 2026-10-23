package net.vulkanmod.vulkan.memory.mesh;

/** Exact event counters for persistent mesh cache diagnostics. */
public final class MeshCacheCounters {
    private long lookups;
    private long hits;
    private long misses;
    private long uploadsStarted;
    private long uploadsCompleted;

    public synchronized void recordHit() {
        lookups++;
        hits++;
    }

    public synchronized void recordMiss() {
        lookups++;
        misses++;
    }

    public synchronized void recordUploadStarted() {
        uploadsStarted++;
    }

    public synchronized void recordUploadCompleted() {
        uploadsCompleted++;
    }

    public synchronized long lookups() {
        return lookups;
    }

    public synchronized long hits() {
        return hits;
    }

    public synchronized long misses() {
        return misses;
    }

    public synchronized long uploadsStarted() {
        return uploadsStarted;
    }

    public synchronized long uploadsCompleted() {
        return uploadsCompleted;
    }
}
