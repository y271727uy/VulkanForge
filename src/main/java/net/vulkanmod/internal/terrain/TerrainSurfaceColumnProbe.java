package net.vulkanmod.internal.terrain;

import net.vulkanmod.api.terrain.TerrainSurfaceChunkKey;

/** Internal one-column fallback hook used only when the current owner disappears. */
@FunctionalInterface
public interface TerrainSurfaceColumnProbe {
    /**
     * Finds the first candidate below {@code maxYExclusive}. The implementation
     * must inspect only this local x/z column and return EMPTY when none exists.
     */
    TerrainSurfaceCandidate probe(TerrainSurfaceChunkKey chunk, int localX, int localZ,
                                  int maxYExclusive);
}
