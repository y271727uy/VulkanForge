package net.vulkanmod.api.terrain;

import java.util.Objects;

/** Runtime identity of the client world represented by terrain updates. */
public record TerrainSurfaceWorldInfo(String dimensionId, long epoch) {
    public TerrainSurfaceWorldInfo {
        dimensionId = Objects.requireNonNull(dimensionId, "dimensionId cannot be null").trim();
        if (dimensionId.isEmpty()) {
            throw new IllegalArgumentException("dimensionId cannot be blank");
        }
    }
}
