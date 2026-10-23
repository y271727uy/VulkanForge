package net.vulkanmod.api.overlay;

/** Snapshot of optional low-cost development counters for the last frame. */
public record OverlayMetrics(
        boolean enabled,
        long drawCalls,
        long batches,
        long instances,
        long bytesUploaded,
        long partialImageUploads,
        long imageUploadQueueDepth,
        long dynamicBufferBytes,
        long cpuSubmissionNanos) {
    public static OverlayMetrics disabled() {
        return new OverlayMetrics(false, 0, 0, 0, 0, 0, 0, 0, 0);
    }
}
