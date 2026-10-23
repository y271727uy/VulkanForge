package net.vulkanmod.api.scene;

import net.vulkanmod.api.events.EventSubscription;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Read-only access to the core-owned extracted scene snapshot.
 *
 * <p>Phase 3C exposes snapshot data and update observation only. It does not
 * expose renderer objects, Minecraft objects, GPU resources, command
 * recording, or acceleration structures.</p>
 */
public interface SceneAccess {
    /** Returns whether scene extraction is currently available. */
    boolean isAvailable();

    /** Returns the current world identity, or empty when no world is active. */
    Optional<SceneWorldInfo> currentWorld();

    /**
     * Returns the current section snapshots as an immutable point-in-time
     * list. The snapshots and their geometry are also immutable. When a
     * consumer joins an active world, the renderer requests a capture so
     * this list can replay the current scene without retaining geometry while
     * there are no consumers.
     */
    List<SceneSectionSnapshot> currentSections();

    /**
     * Subscribes to immutable scene updates. Callbacks observe updates and
     * cannot mutate renderer state. Callbacks are delivered on the Minecraft
     * render thread after accepted terrain uploads complete.
     */
    EventSubscription subscribe(Consumer<SceneUpdate> listener);

    /**
     * Returns the conservative implementation used when extraction is not
     * installed or is unavailable on the current runtime.
     */
    static SceneAccess unavailable() {
        return new SceneAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public Optional<SceneWorldInfo> currentWorld() {
                return Optional.empty();
            }

            @Override
            public List<SceneSectionSnapshot> currentSections() {
                return List.of();
            }

            @Override
            public EventSubscription subscribe(Consumer<SceneUpdate> listener) {
                Objects.requireNonNull(listener, "listener cannot be null");
                return () -> { };
            }
        };
    }
}
