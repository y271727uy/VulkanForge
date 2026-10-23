package net.vulkanmod.api.overlay;

import net.vulkanmod.api.gpu.ManagedGpuImage;

import java.util.Objects;

/** Describes one standard textured 2D batch; pipeline choice is core-owned. */
public record OverlayBatchDescriptor(ManagedGpuImage texture, int maxInstances, String debugLabel) {
    public OverlayBatchDescriptor {
        texture = Objects.requireNonNull(texture, "texture cannot be null");
        if (maxInstances <= 0) {
            throw new IllegalArgumentException("Overlay batch maxInstances must be positive");
        }
        debugLabel = Objects.requireNonNull(debugLabel, "debugLabel cannot be null").trim();
        if (debugLabel.isEmpty()) {
            debugLabel = "overlay-batch";
        }
    }
}
