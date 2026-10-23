package net.vulkanmod.api.terrain;

import java.util.Objects;

/** Runtime identity of one chunk in one terrain-surface world epoch. */
public record TerrainSurfaceChunkKey(long worldEpoch, String dimensionId, int chunkX, int chunkZ) {
    public TerrainSurfaceChunkKey {
        dimensionId = Objects.requireNonNull(dimensionId, "dimensionId cannot be null").trim();
        if (dimensionId.isEmpty()) {
            throw new IllegalArgumentException("dimensionId cannot be blank");
        }
    }
}
