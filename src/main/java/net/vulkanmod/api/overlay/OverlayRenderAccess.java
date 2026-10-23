package net.vulkanmod.api.overlay;

import net.vulkanmod.api.events.EventSubscription;
import net.vulkanmod.api.gpu.GpuResourceException;
import net.vulkanmod.api.gpu.GpuResourceFailure;

import java.util.Objects;

/** Owner-bound, standard-pipeline 2D rendering access for VulkanMod addons. */
public interface OverlayRenderAccess {
    boolean isAvailable();

    /** Registers a deterministic callback in the explicit HUD or SCREEN stage. */
    EventSubscription registerLayer(OverlayStage stage, OverlayLayer layer);

    /** Creates a core-owned instanced batch; the caller owns the close handle. */
    OverlayBatch createBatch(OverlayBatchDescriptor descriptor);

    /** Returns the latest development counters, or a disabled snapshot. */
    default OverlayMetrics metrics() {
        return OverlayMetrics.disabled();
    }

    static OverlayRenderAccess unavailable() {
        return new OverlayRenderAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public EventSubscription registerLayer(OverlayStage stage, OverlayLayer layer) {
                Objects.requireNonNull(stage, "stage cannot be null");
                Objects.requireNonNull(layer, "layer cannot be null");
                return () -> { };
            }

            @Override
            public OverlayBatch createBatch(OverlayBatchDescriptor descriptor) {
                throw new GpuResourceException(GpuResourceFailure.SERVICE_UNAVAILABLE,
                        "Overlay rendering is unavailable before renderer readiness or after shutdown");
            }
        };
    }
}
