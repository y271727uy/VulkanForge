package net.vulkanmod.internal.terrain;

import java.util.concurrent.atomic.AtomicLong;

/** Low-overhead development counters for the semantic terrain service. */
public final class TerrainSurfaceMetrics {
    private final boolean enabled = Boolean.parseBoolean(
            System.getProperty("vulkanmod.debug.terrainSurfaceMetrics", "false"))
            || Boolean.parseBoolean(System.getProperty("vulkanmod.devTerrainSurface", "false"));

    private final AtomicLong sectionCaptures = new AtomicLong();
    private final AtomicLong sectionCaptureNanos = new AtomicLong();
    private final AtomicLong sectionCaptureBytes = new AtomicLong();
    private final AtomicLong captureAllocations = new AtomicLong();
    private final AtomicLong acceptedSectionCaptures = new AtomicLong();
    private final AtomicLong rejectedSectionCaptures = new AtomicLong();
    private final AtomicLong chunkSurfacePublications = new AtomicLong();
    private final AtomicLong chunkSurfaceRemovals = new AtomicLong();
    private final AtomicLong worldResets = new AtomicLong();
    private final AtomicLong dirtyColumns = new AtomicLong();
    private final AtomicLong fallbackColumns = new AtomicLong();
    private final AtomicLong fallbackProbeBlocks = new AtomicLong();
    private final AtomicLong acceptedPublicationNanos = new AtomicLong();

    public boolean enabled() { return enabled; }

    public void recordCapture(long nanos, int bytes) {
        if (!enabled) return;
        sectionCaptures.incrementAndGet();
        sectionCaptureNanos.addAndGet(nanos);
        sectionCaptureBytes.addAndGet(bytes);
        captureAllocations.incrementAndGet();
    }

    public void recordAccepted(int fallbackColumnCount, int fallbackBlocks, int dirtyCount,
                               long publicationNanos) {
        if (!enabled) return;
        acceptedSectionCaptures.incrementAndGet();
        fallbackColumns.addAndGet(fallbackColumnCount);
        fallbackProbeBlocks.addAndGet(fallbackBlocks);
        dirtyColumns.addAndGet(dirtyCount);
        acceptedPublicationNanos.addAndGet(publicationNanos);
    }

    public void recordRejected() {
        if (enabled) rejectedSectionCaptures.incrementAndGet();
    }

    public void recordPublication() { if (enabled) chunkSurfacePublications.incrementAndGet(); }
    public void recordRemoval() { if (enabled) chunkSurfaceRemovals.incrementAndGet(); }
    public void recordWorldReset() { if (enabled) worldResets.incrementAndGet(); }

    public Snapshot snapshot(int subscribers, int liveChunks, long liveBytes) {
        return new Snapshot(enabled, subscribers, liveChunks, liveBytes,
                sectionCaptures.get(), sectionCaptureNanos.get(), sectionCaptureBytes.get(),
                captureAllocations.get(), acceptedSectionCaptures.get(), rejectedSectionCaptures.get(),
                chunkSurfacePublications.get(), chunkSurfaceRemovals.get(), worldResets.get(),
                dirtyColumns.get(), fallbackColumns.get(), fallbackProbeBlocks.get(),
                acceptedPublicationNanos.get());
    }

    public record Snapshot(boolean enabled, int subscribers, int liveSurfaceChunks,
                           long liveSurfaceBytes, long sectionCaptures,
                           long sectionCaptureNanos, long sectionCaptureBytes,
                           long captureAllocations, long acceptedSectionCaptures,
                           long rejectedSectionCaptures, long chunkSurfacePublications,
                           long chunkSurfaceRemovals, long worldResets, long dirtyColumns,
                           long fallbackColumns, long fallbackProbeBlocks,
                           long acceptedPublicationNanos) { }
}
