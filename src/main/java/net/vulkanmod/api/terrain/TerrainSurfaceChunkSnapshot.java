package net.vulkanmod.api.terrain;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Immutable semantic surface data for one complete 16x16 chunk.
 *
 * <p>Column index is {@code (localZ << 4) | localX}. The returned buffers are
 * read-only views positioned at zero and contain exactly 256 values. They are
 * snapshots, not live Minecraft or renderer storage, and may be retained by an
 * addon after its callback returns.</p>
 */
public interface TerrainSurfaceChunkSnapshot {
    int COLUMNS = 16 * 16;

    /** Candidate contains a non-air block or a non-empty fluid. */
    int FLAG_HAS_BLOCK = 1;
    /** Candidate contains a non-empty fluid state. */
    int FLAG_HAS_FLUID = 1 << 1;
    /** Candidate block state carries the vanilla waterlogged property. */
    int FLAG_WATERLOGGED = 1 << 2;
    /** Candidate block emits light according to its block-state definition. */
    int FLAG_EMISSIVE_HINT = 1 << 3;

    long worldEpoch();

    String dimensionId();

    int chunkX();

    int chunkZ();

    /** Surface publication serial; comparable only within this API runtime. */
    long generation();

    /** State registry IDs, or -1 for a column without a candidate. */
    IntBuffer stateIds();

    /** Absolute block Y of the selected candidate, or Integer.MIN_VALUE if empty. */
    IntBuffer heights();

    /** Runtime biome registry IDs, or -1 when no candidate exists. */
    IntBuffer biomeIds();

    /** Bits 0..3 are block light; bits 4..7 are sky light. */
    ByteBuffer packedLight();

    /** Candidate metadata flags. */
    ByteBuffer flags();

    default TerrainSurfaceChunkKey key() {
        return new TerrainSurfaceChunkKey(worldEpoch(), dimensionId(), chunkX(), chunkZ());
    }

    static int index(int localX, int localZ) {
        if (localX < 0 || localX >= 16 || localZ < 0 || localZ >= 16) {
            throw new IndexOutOfBoundsException("local column outside 16x16 chunk: " + localX + "," + localZ);
        }
        return (localZ << 4) | localX;
    }
}
