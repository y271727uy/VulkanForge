package net.vulkanmod.api.render;

import net.vulkanmod.api.events.EventSubscription;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Optional render-stage observation hooks backed by the current Forge events.
 * Callbacks are synchronous observations and cannot insert or mutate a pass.
 */
public interface RenderHooks {
    /**
     * Registers a read-only callback. Registration is opt-in; no render hook is
     * installed until the first supported callback is registered. Registering
     * an unsupported stage returns a no-op subscription.
     */
    default EventSubscription registerStage(RenderStage stage, Consumer<RenderEvent> callback) {
        Objects.requireNonNull(stage, "stage cannot be null");
        Objects.requireNonNull(callback, "callback cannot be null");
        return () -> { };
    }

    /** Returns whether this installation can observe the requested stage. */
    default boolean isStageSupported(RenderStage stage) {
        return false;
    }
}
