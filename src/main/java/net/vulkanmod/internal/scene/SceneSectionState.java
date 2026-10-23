package net.vulkanmod.internal.scene;

import net.vulkanmod.api.scene.SceneSectionKey;

import java.util.Objects;

/** Render-section-local token state; renderer slot identity never leaves this package. */
public final class SceneSectionState {
    private SceneSectionKey key;
    private long generation;

    public void assign(SceneSectionKey newKey, long minimumGeneration) {
        if (Objects.equals(this.key, newKey)) {
            return;
        }
        this.key = newKey;
        this.generation = Math.max(0L, minimumGeneration);
    }

    public void assign(SceneSectionKey newKey) {
        assign(newKey, 0L);
    }

    public long beginBuild() {
        this.generation = increment(this.generation);
        return this.generation;
    }

    public boolean matches(SceneSectionKey expectedKey, long expectedGeneration) {
        return Objects.equals(this.key, expectedKey) && this.generation == expectedGeneration;
    }

    public SceneSectionKey key() {
        return this.key;
    }

    public long generation() {
        return this.generation;
    }

    private static long increment(long value) {
        if (value == Long.MAX_VALUE) {
            throw new IllegalStateException("Scene section generation exhausted");
        }
        return value + 1L;
    }
}
