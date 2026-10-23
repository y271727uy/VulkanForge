package net.vulkanmod.api.scene;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable notification describing one scene-cache change.
 *
 * <p>World reset updates carry a world; section updates carry a snapshot; and
 * section removals carry a key. Phase 3C notifications are observational and
 * do not grant access to renderer scheduling or GPU synchronization.</p>
 */
public record SceneUpdate(
        SceneUpdateType type,
        Optional<SceneWorldInfo> world,
        Optional<SceneSectionKey> sectionKey,
        Optional<SceneSectionSnapshot> snapshot,
        long generation) {
    public SceneUpdate {
        type = Objects.requireNonNull(type, "type cannot be null");
        world = Objects.requireNonNull(world, "world cannot be null");
        sectionKey = Objects.requireNonNull(sectionKey, "sectionKey cannot be null");
        snapshot = Objects.requireNonNull(snapshot, "snapshot cannot be null");

        if (type == SceneUpdateType.WORLD_RESET && world.isEmpty()) {
            throw new IllegalArgumentException("WORLD_RESET requires world metadata");
        }
        if (type == SceneUpdateType.SECTION_PUBLISHED && snapshot.isEmpty()) {
            throw new IllegalArgumentException("SECTION_PUBLISHED requires a snapshot");
        }
        if (type == SceneUpdateType.SECTION_REMOVED && sectionKey.isEmpty()) {
            throw new IllegalArgumentException("SECTION_REMOVED requires a section key");
        }
    }

    /** Creates a world-reset notification with generation zero. */
    public static SceneUpdate worldReset(SceneWorldInfo world) {
        return new SceneUpdate(
                SceneUpdateType.WORLD_RESET,
                Optional.of(Objects.requireNonNull(world, "world cannot be null")),
                Optional.empty(),
                Optional.empty(),
                0L);
    }

    /** Creates a section publication notification. */
    public static SceneUpdate sectionPublished(SceneSectionSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot cannot be null");
        return new SceneUpdate(
                SceneUpdateType.SECTION_PUBLISHED,
                Optional.empty(),
                Optional.of(snapshot.key()),
                Optional.of(snapshot),
                snapshot.generation());
    }

    /** Creates a section-removal notification. */
    public static SceneUpdate sectionRemoved(SceneSectionKey key, long generation) {
        return new SceneUpdate(
                SceneUpdateType.SECTION_REMOVED,
                Optional.empty(),
                Optional.of(Objects.requireNonNull(key, "key cannot be null")),
                Optional.empty(),
                generation);
    }
}
