package net.vulkanmod.internal.terrain;

/** One targeted fallback-column result. */
public final class TerrainSurfaceCandidate {
    public static final TerrainSurfaceCandidate EMPTY =
            new TerrainSurfaceCandidate(false, Integer.MIN_VALUE, -1, -1, 0, 0,
                    Integer.MIN_VALUE, 0);

    public static TerrainSurfaceCandidate empty(int blocksProbed) {
        return new TerrainSurfaceCandidate(false, Integer.MIN_VALUE, -1, -1, 0, 0,
                Integer.MIN_VALUE, blocksProbed);
    }

    private final boolean present;
    private final int height;
    private final int stateId;
    private final int biomeId;
    private final int packedLight;
    private final int flags;
    private final int sourceSectionY;
    private final int blocksProbed;

    private TerrainSurfaceCandidate(boolean present, int height, int stateId, int biomeId,
                                    int packedLight, int flags, int sourceSectionY,
                                    int blocksProbed) {
        this.present = present;
        this.height = height;
        this.stateId = stateId;
        this.biomeId = biomeId;
        this.packedLight = packedLight;
        this.flags = flags;
        this.sourceSectionY = sourceSectionY;
        this.blocksProbed = blocksProbed;
    }

    public static TerrainSurfaceCandidate present(int height, int stateId, int biomeId,
                                                   int packedLight, int flags,
                                                   int sourceSectionY, int blocksProbed) {
        return new TerrainSurfaceCandidate(true, height, stateId, biomeId, packedLight,
                flags, sourceSectionY, blocksProbed);
    }

    public boolean present() { return present; }
    public int height() { return height; }
    public int stateId() { return stateId; }
    public int biomeId() { return biomeId; }
    public int packedLight() { return packedLight; }
    public int flags() { return flags; }
    public int sourceSectionY() { return sourceSectionY; }
    public int blocksProbed() { return blocksProbed; }
}
