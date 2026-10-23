package net.vulkanmod.api.render;

/** Read-only chunk metadata reserved for future world extraction adapters. */
public interface ChunkInfo {
    int chunkX();

    int chunkZ();

    boolean loaded();
}
