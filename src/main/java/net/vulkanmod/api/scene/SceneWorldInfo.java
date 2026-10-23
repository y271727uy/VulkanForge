package net.vulkanmod.api.scene;

import java.util.Objects;

/**
 * Immutable identity metadata for one extracted client world.
 *
 * <p>The epoch changes when the active world changes. Phase 3C does not
 * expose a world object, block access, entities, or lighting state.</p>
 */
public record SceneWorldInfo(String dimensionId, long epoch) {
    public SceneWorldInfo {
        dimensionId = Objects.requireNonNull(dimensionId, "dimensionId cannot be null").trim();
        if (dimensionId.isEmpty()) {
            throw new IllegalArgumentException("dimensionId cannot be blank");
        }
    }
}
