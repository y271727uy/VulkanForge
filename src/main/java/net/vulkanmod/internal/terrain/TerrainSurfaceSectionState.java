package net.vulkanmod.internal.terrain;

import java.util.Objects;

/** Render-section-local identity token used to reject late worker results. */
public final class TerrainSurfaceSectionState {
    private TerrainSurfaceSectionKey key;
    private long generation;

    public void assign(TerrainSurfaceSectionKey nextKey) {
        if (Objects.equals(this.key, nextKey)) {
            return;
        }
        this.key = nextKey;
        this.generation = 0L;
    }

    public long beginBuild() {
        if (generation == Long.MAX_VALUE) {
            throw new IllegalStateException("terrain surface section generation exhausted");
        }
        return ++generation;
    }

    public boolean matches(TerrainSurfaceSectionKey expectedKey, long expectedGeneration) {
        return Objects.equals(key, expectedKey) && generation == expectedGeneration;
    }

    public TerrainSurfaceSectionKey key() { return key; }
    public long generation() { return generation; }
}
