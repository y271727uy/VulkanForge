package net.vulkanmod.api.terrain;

import net.vulkanmod.api.events.EventSubscription;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Read-only access to accepted semantic terrain surface publications.
 *
 * <p>Callbacks run on the Minecraft renderer/acceptance thread. They must
 * enqueue or copy lightweight work and must not wait for addon workers. The
 * immutable snapshot may safely be retained after the callback returns.</p>
 */
public interface TerrainSurfaceAccess {
    boolean isAvailable();

    Optional<TerrainSurfaceWorldInfo> currentWorld();

    /** Returns final compact snapshots for the currently loaded chunks. */
    List<TerrainSurfaceChunkSnapshot> currentChunks();

    EventSubscription subscribe(Consumer<TerrainSurfaceUpdate> listener);

    static TerrainSurfaceAccess unavailable() {
        return new TerrainSurfaceAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public Optional<TerrainSurfaceWorldInfo> currentWorld() {
                return Optional.empty();
            }

            @Override
            public List<TerrainSurfaceChunkSnapshot> currentChunks() {
                return List.of();
            }

            @Override
            public EventSubscription subscribe(Consumer<TerrainSurfaceUpdate> listener) {
                Objects.requireNonNull(listener, "listener cannot be null");
                return () -> { };
            }
        };
    }
}
