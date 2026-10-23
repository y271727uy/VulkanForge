package net.vulkanmod.internal.overlay;

import net.vulkanmod.api.overlay.OverlayMetrics;

/** Render-thread counters with a property-gated disabled fast path. */
final class OverlayMetricsCollector {
    private static final boolean ENABLED = Boolean.getBoolean("vulkanmod.debug.overlayMetrics");
    private long drawCalls;
    private long batches;
    private long instances;
    private long bytesUploaded;
    private long partialImageUploads;
    private long imageUploadQueueDepth;
    private long dynamicBufferBytes;
    private long cpuSubmissionNanos;
    private OverlayMetrics last = OverlayMetrics.disabled();

    boolean enabled() {
        return ENABLED;
    }

    void beginFrame() {
        if (!ENABLED) {
            return;
        }
        drawCalls = 0;
        batches = 0;
        instances = 0;
        bytesUploaded = 0;
        partialImageUploads = 0;
        imageUploadQueueDepth = 0;
        dynamicBufferBytes = 0;
        cpuSubmissionNanos = 0;
    }

    void draw(long instanceCount) {
        if (ENABLED) {
            drawCalls++;
            batches++;
            instances += instanceCount;
        }
    }

    void upload(long bytes) {
        if (ENABLED) {
            bytesUploaded += bytes;
            dynamicBufferBytes += bytes;
        }
    }

    void partialUpload(long bytes) {
        partialUploads(bytes, 1L);
    }

    void partialUploads(long bytes, long count) {
        if (ENABLED) {
            partialImageUploads += count;
            bytesUploaded += bytes;
        }
    }

    void queueDepth(long depth) {
        if (ENABLED) {
            imageUploadQueueDepth = depth;
        }
    }

    void cpuSubmission(long nanos) {
        if (ENABLED) {
            cpuSubmissionNanos += nanos;
        }
    }

    void endFrame() {
        if (ENABLED) {
            last = new OverlayMetrics(true, drawCalls, batches, instances, bytesUploaded,
                    partialImageUploads, imageUploadQueueDepth, dynamicBufferBytes, cpuSubmissionNanos);
        }
    }

    OverlayMetrics snapshot() {
        return last;
    }
}
