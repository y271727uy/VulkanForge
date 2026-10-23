package net.vulkanmod.api.scene;

import java.util.List;
import java.util.Objects;

/**
 * Immutable geometry snapshot for one section and build generation.
 *
 * <p>Snapshots are data-only. Phase 3C does not expose section rebuild tasks,
 * block state, lighting, renderer ownership, GPU handles, or command
 * recording.</p>
 */
public record SceneSectionSnapshot(
        SceneSectionKey key,
        long generation,
        List<SceneGeometryLayer> layers) {
    public SceneSectionSnapshot {
        key = Objects.requireNonNull(key, "key cannot be null");
        Objects.requireNonNull(layers, "layers cannot be null");
        layers = List.copyOf(layers);
    }

    /** Returns an immutable empty snapshot for a section generation. */
    public static SceneSectionSnapshot empty(SceneSectionKey key, long generation) {
        return new SceneSectionSnapshot(key, generation, List.of());
    }

    /** Approximate retained Java payload bytes for diagnostics and budgeting. */
    public long memoryBytes() {
        long bytes = 0L;
        for (SceneGeometryLayer layer : layers) {
            bytes += (long) layer.positions().remaining() * Float.BYTES;
            bytes += (long) layer.indices().remaining() * Integer.BYTES;
        }
        return bytes;
    }
}
