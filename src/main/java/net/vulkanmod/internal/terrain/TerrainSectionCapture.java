package net.vulkanmod.internal.terrain;

import net.minecraft.core.BlockPos;
import net.vulkanmod.render.chunk.build.RenderRegion;

import java.util.Arrays;

/** Worker-owned primitive capture for one 16x16x16 render section. */
public final class TerrainSectionCapture {
    public static final int COLUMN_COUNT = 16 * 16;
    private static final int EMPTY_HEIGHT = Integer.MIN_VALUE;

    private final TerrainSurfaceSectionKey key;
    private final int[] stateIds = new int[COLUMN_COUNT];
    private final int[] heights = new int[COLUMN_COUNT];
    private final int[] biomeIds = new int[COLUMN_COUNT];
    private final byte[] packedLight = new byte[COLUMN_COUNT];
    private final byte[] flags = new byte[COLUMN_COUNT];

    public TerrainSectionCapture(TerrainSurfaceSectionKey key) {
        this.key = key;
        Arrays.fill(stateIds, -1);
        Arrays.fill(heights, EMPTY_HEIGHT);
        Arrays.fill(biomeIds, -1);
    }

    public TerrainSurfaceSectionKey key() {
        return key;
    }

    /** Hot-loop operation: primitive compare and writes only. */
    public boolean shouldReplace(int localX, int localY, int localZ) {
        int index = (localZ << 4) | localX;
        return stateIds[index] < 0 || key.originY() + localY > heights[index];
    }

    /** Writes metadata for a candidate already selected by {@link #shouldReplace}. */
    public void consider(int localX, int localY, int localZ, int stateId,
                         int packedLight, int flags) {
        int index = (localZ << 4) | localX;
        int absoluteY = key.originY() + localY;
        if (!shouldReplace(localX, localY, localZ)) return;
        stateIds[index] = stateId;
        heights[index] = absoluteY;
        this.packedLight[index] = (byte) packedLight;
        this.flags[index] = (byte) flags;
    }

    /** Resolves copied biome semantics only for the at-most-256 final candidates. */
    public void resolveBiomes(RenderRegion region, BlockPos.MutableBlockPos mutablePos) {
        for (int index = 0; index < COLUMN_COUNT; index++) {
            if (stateIds[index] < 0) {
                continue;
            }
            int localX = index & 15;
            int localZ = index >>> 4;
            mutablePos.set(key.originX() + localX, heights[index], key.originZ() + localZ);
            biomeIds[index] = region.getBiomeId(mutablePos);
        }
    }

    public int stateId(int index) { return stateIds[index]; }
    public int height(int index) { return heights[index]; }
    public int biomeId(int index) { return biomeIds[index]; }
    public int packedLight(int index) { return Byte.toUnsignedInt(packedLight[index]); }
    public int flags(int index) { return Byte.toUnsignedInt(flags[index]); }

    void setBiome(int localX, int localZ, int biomeId) {
        biomeIds[(localZ << 4) | localX] = biomeId;
    }

    public boolean present(int index) {
        return stateIds[index] >= 0;
    }

    public int retainedBytes() {
        return stateIds.length * Integer.BYTES
                + heights.length * Integer.BYTES
                + biomeIds.length * Integer.BYTES
                + packedLight.length + flags.length;
    }
}
