package net.vulkanmod.internal.terrain;

import java.util.Objects;

/** Internal worker/result identity; never exposed through the public API. */
public record TerrainSurfaceSectionKey(long worldEpoch, String dimensionId,
                                       int sectionX, int sectionY, int sectionZ) {
    public TerrainSurfaceSectionKey {
        dimensionId = Objects.requireNonNull(dimensionId, "dimensionId cannot be null").trim();
        if (dimensionId.isEmpty()) {
            throw new IllegalArgumentException("dimensionId cannot be blank");
        }
    }

    public int originX() {
        return sectionX << 4;
    }

    public int originY() {
        return sectionY << 4;
    }

    public int originZ() {
        return sectionZ << 4;
    }

    public net.vulkanmod.api.terrain.TerrainSurfaceChunkKey chunkKey() {
        return new net.vulkanmod.api.terrain.TerrainSurfaceChunkKey(
                worldEpoch, dimensionId, sectionX, sectionZ);
    }
}
