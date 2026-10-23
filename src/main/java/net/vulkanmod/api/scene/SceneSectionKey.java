package net.vulkanmod.api.scene;

import java.util.Objects;

/**
 * Immutable identity of one extracted section.
 *
 * <p>The dimension id and epoch distinguish sessions; coordinates are section
 * coordinates, not block coordinates. The epoch
 * prevents a completion from an older world from being applied to a reused
 * section slot. Phase 3C does not expose chunk objects or renderer section
 * handles.</p>
 */
public record SceneSectionKey(long worldEpoch, String dimensionId,
                              int sectionX, int sectionY, int sectionZ) {
    public SceneSectionKey {
        dimensionId = Objects.requireNonNull(dimensionId, "dimensionId cannot be null").trim();
        if (dimensionId.isEmpty()) {
            throw new IllegalArgumentException("dimensionId cannot be blank");
        }
    }

    public int originX() {
        return sectionX << 4;
    }

    public int originY() {
        return sectionY << 4;
    }

    public int originZ() {
        return sectionZ << 4;
    }
}
