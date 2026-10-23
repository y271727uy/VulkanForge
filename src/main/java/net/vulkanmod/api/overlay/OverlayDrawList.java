package net.vulkanmod.api.overlay;

/** Render-thread-owned command list for one overlay stage dispatch. */
public interface OverlayDrawList {
    /** Draws the batch's latest worker-safe instance payload. */
    default void draw(OverlayBatch batch, int instanceCount) {
        draw(batch, instanceCount, null);
    }

    /** Draws with an optional rectangular clip; null means no clip. */
    void draw(OverlayBatch batch, int instanceCount, OverlayScissor scissor);
}
