package net.vulkanmod.api.terrain;

/** Kinds of changes emitted by {@link TerrainSurfaceAccess}. */
public enum TerrainSurfaceUpdateType {
    WORLD_RESET,
    CHUNK_PUBLISHED,
    CHUNK_REMOVED
}
