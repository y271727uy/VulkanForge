package net.vulkanmod.internal.terrain;

import net.vulkanmod.api.terrain.TerrainSurfaceChunkKey;
import net.vulkanmod.api.terrain.TerrainSurfaceChunkSnapshot;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

/** Core-owned immutable implementation backed by private primitive arrays. */
final class TerrainSurfaceChunkSnapshotImpl implements TerrainSurfaceChunkSnapshot {
    private final TerrainSurfaceChunkKey key;
    private final long generation;
    private final int[] stateIds;
    private final int[] heights;
    private final int[] biomeIds;
    private final byte[] packedLight;
    private final byte[] flags;

    TerrainSurfaceChunkSnapshotImpl(TerrainSurfaceChunkKey key, long generation,
                                    int[] stateIds, int[] heights, int[] biomeIds,
                                    byte[] packedLight, byte[] flags) {
        this.key = key;
        this.generation = generation;
        this.stateIds = stateIds;
        this.heights = heights;
        this.biomeIds = biomeIds;
        this.packedLight = packedLight;
        this.flags = flags;
    }

    static TerrainSurfaceChunkSnapshotImpl empty(TerrainSurfaceChunkKey key, long generation) {
        int[] states = new int[COLUMNS];
        int[] heights = new int[COLUMNS];
        int[] biomes = new int[COLUMNS];
        Arrays.fill(states, -1);
        Arrays.fill(heights, Integer.MIN_VALUE);
        Arrays.fill(biomes, -1);
        return new TerrainSurfaceChunkSnapshotImpl(key, generation, states, heights, biomes,
                new byte[COLUMNS], new byte[COLUMNS]);
    }

    TerrainSurfaceChunkSnapshotImpl withGeneration(long nextGeneration) {
        return new TerrainSurfaceChunkSnapshotImpl(key, nextGeneration,
                Arrays.copyOf(stateIds, stateIds.length),
                Arrays.copyOf(heights, heights.length),
                Arrays.copyOf(biomeIds, biomeIds.length),
                Arrays.copyOf(packedLight, packedLight.length),
                Arrays.copyOf(flags, flags.length));
    }

    int stateIdAt(int index) { return stateIds[index]; }
    int heightAt(int index) { return heights[index]; }
    int biomeIdAt(int index) { return biomeIds[index]; }
    int packedLightAt(int index) { return Byte.toUnsignedInt(packedLight[index]); }
    int flagsAt(int index) { return Byte.toUnsignedInt(flags[index]); }

    int[] mutableStateIdsCopy() { return Arrays.copyOf(stateIds, stateIds.length); }
    int[] mutableHeightsCopy() { return Arrays.copyOf(heights, heights.length); }
    int[] mutableBiomeIdsCopy() { return Arrays.copyOf(biomeIds, biomeIds.length); }
    byte[] mutablePackedLightCopy() { return Arrays.copyOf(packedLight, packedLight.length); }
    byte[] mutableFlagsCopy() { return Arrays.copyOf(flags, flags.length); }

    @Override public long worldEpoch() { return key.worldEpoch(); }
    @Override public String dimensionId() { return key.dimensionId(); }
    @Override public int chunkX() { return key.chunkX(); }
    @Override public int chunkZ() { return key.chunkZ(); }
    @Override public long generation() { return generation; }

    @Override public IntBuffer stateIds() { return IntBuffer.wrap(stateIds).asReadOnlyBuffer(); }
    @Override public IntBuffer heights() { return IntBuffer.wrap(heights).asReadOnlyBuffer(); }
    @Override public IntBuffer biomeIds() { return IntBuffer.wrap(biomeIds).asReadOnlyBuffer(); }
    @Override public ByteBuffer packedLight() { return ByteBuffer.wrap(packedLight).asReadOnlyBuffer(); }
    @Override public ByteBuffer flags() { return ByteBuffer.wrap(flags).asReadOnlyBuffer(); }

    long retainedBytes() {
        return (long) stateIds.length * Integer.BYTES
                + (long) heights.length * Integer.BYTES
                + (long) biomeIds.length * Integer.BYTES
                + packedLight.length + flags.length;
    }
}
