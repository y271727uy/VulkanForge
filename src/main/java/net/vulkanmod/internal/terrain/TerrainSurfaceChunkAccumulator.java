package net.vulkanmod.internal.terrain;

import net.vulkanmod.api.terrain.TerrainSurfaceChunkKey;

import java.util.Arrays;

/**
 * Render-thread-owned final 16x16 surface accumulator. It retains one public
 * snapshot and one owner-section integer per column, not every section build.
 */
public final class TerrainSurfaceChunkAccumulator {
    private static final int NO_OWNER = Integer.MIN_VALUE;

    private final TerrainSurfaceChunkKey key;
    private final int[] ownerSectionY = new int[TerrainSectionCapture.COLUMN_COUNT];
    private TerrainSurfaceChunkSnapshotImpl current;
    private boolean initialized;

    public TerrainSurfaceChunkAccumulator(TerrainSurfaceChunkKey key) {
        this.key = key;
        Arrays.fill(ownerSectionY, NO_OWNER);
        this.current = TerrainSurfaceChunkSnapshotImpl.empty(key, 0L);
    }

    public ApplyResult apply(TerrainSectionCapture capture, TerrainSurfaceColumnProbe probe,
                             long publicationGeneration) {
        if (!key.equals(capture.key().chunkKey())) {
            throw new IllegalArgumentException("capture belongs to a different chunk");
        }

        int[] states = null;
        int[] heights = null;
        int[] biomes = null;
        byte[] lights = null;
        byte[] flags = null;
        long[] dirty = new long[4];
        int dirtyCount = 0;
        int fallbackColumns = 0;
        int fallbackBlocks = 0;

        for (int index = 0; index < TerrainSectionCapture.COLUMN_COUNT; index++) {
            boolean candidatePresent = capture.present(index);
            int candidateSourceY = capture.key().sectionY();
            if (candidatePresent) {
                if (candidateSourceY < ownerSectionY[index]) {
                    continue;
                }
                if (candidateSourceY == ownerSectionY[index]
                        && same(index, capture.stateId(index), capture.height(index), capture.biomeId(index),
                        capture.packedLight(index), capture.flags(index))) {
                    continue;
                }
                if (states == null) {
                    states = current.mutableStateIdsCopy();
                    heights = current.mutableHeightsCopy();
                    biomes = current.mutableBiomeIdsCopy();
                    lights = current.mutablePackedLightCopy();
                    flags = current.mutableFlagsCopy();
                }
                ownerSectionY[index] = candidateSourceY;
                if (set(index, states, heights, biomes, lights, flags,
                        capture.stateId(index), capture.height(index), capture.biomeId(index),
                        capture.packedLight(index), capture.flags(index))) {
                    dirtyCount = markDirty(dirty, index, dirtyCount);
                }
                continue;
            }

            if (ownerSectionY[index] != candidateSourceY) {
                continue;
            }

            TerrainSurfaceCandidate fallback = probe == null
                    ? TerrainSurfaceCandidate.EMPTY
                    : probe.probe(key, index & 15, index >>> 4, capture.key().originY());
            fallbackColumns++;
            fallbackBlocks += fallback.blocksProbed();
            if (states == null) {
                states = current.mutableStateIdsCopy();
                heights = current.mutableHeightsCopy();
                biomes = current.mutableBiomeIdsCopy();
                lights = current.mutablePackedLightCopy();
                flags = current.mutableFlagsCopy();
            }
            ownerSectionY[index] = fallback.present() ? fallback.sourceSectionY() : NO_OWNER;
            if (set(index, states, heights, biomes, lights, flags,
                    fallback.present() ? fallback.stateId() : -1,
                    fallback.present() ? fallback.height() : Integer.MIN_VALUE,
                    fallback.present() ? fallback.biomeId() : -1,
                    fallback.present() ? fallback.packedLight() : 0,
                    fallback.present() ? fallback.flags() : 0)) {
                dirtyCount = markDirty(dirty, index, dirtyCount);
            }
        }

        boolean initialPublication = !initialized;
        initialized = true;
        if (initialPublication) {
            dirty = new long[]{-1L, -1L, -1L, -1L};
            dirtyCount = TerrainSectionCapture.COLUMN_COUNT;
        }

        if (dirtyCount == 0) {
            return new ApplyResult(current, new long[4], false, 0, fallbackColumns, fallbackBlocks);
        }

        current = new TerrainSurfaceChunkSnapshotImpl(key, publicationGeneration,
                states == null ? current.mutableStateIdsCopy() : states,
                heights == null ? current.mutableHeightsCopy() : heights,
                biomes == null ? current.mutableBiomeIdsCopy() : biomes,
                lights == null ? current.mutablePackedLightCopy() : lights,
                flags == null ? current.mutableFlagsCopy() : flags);
        return new ApplyResult(current, dirty, true, dirtyCount, fallbackColumns, fallbackBlocks);
    }

    TerrainSurfaceChunkSnapshotImpl current() {
        return current;
    }

    public int ownerSectionY(int index) {
        return ownerSectionY[index];
    }

    private boolean same(int index, int stateId, int height, int biomeId, int packedLight, int flags) {
        return current.stateIdAt(index) == stateId
                && current.heightAt(index) == height
                && current.biomeIdAt(index) == biomeId
                && current.packedLightAt(index) == packedLight
                && current.flagsAt(index) == flags;
    }

    private static boolean set(int index, int[] states, int[] heights, int[] biomes,
                               byte[] lights, byte[] flags, int stateId, int height,
                               int biomeId, int packedLight, int flagBits) {
        boolean changed = states[index] != stateId || heights[index] != height
                || biomes[index] != biomeId
                || Byte.toUnsignedInt(lights[index]) != packedLight
                || Byte.toUnsignedInt(flags[index]) != flagBits;
        states[index] = stateId;
        heights[index] = height;
        biomes[index] = biomeId;
        lights[index] = (byte) packedLight;
        flags[index] = (byte) flagBits;
        return changed;
    }

    private static int markDirty(long[] mask, int index, int count) {
        long bit = 1L << (index & 63);
        int word = index >>> 6;
        if ((mask[word] & bit) == 0L) {
            mask[word] |= bit;
            return count + 1;
        }
        return count;
    }

    public record ApplyResult(TerrainSurfaceChunkSnapshotImpl snapshot, long[] dirtyMask,
                              boolean changed, int dirtyCount,
                              int fallbackColumns, int fallbackBlocks) {
        public ApplyResult {
            dirtyMask = Arrays.copyOf(dirtyMask, 4);
        }
    }
}
