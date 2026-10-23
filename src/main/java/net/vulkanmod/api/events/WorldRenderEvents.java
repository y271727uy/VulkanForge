package net.vulkanmod.api.events;

import net.vulkanmod.api.rendering.WorldRenderContext;

import java.util.function.Consumer;

/** Observation hooks adapted from Forge's world-render stage event. */
public interface WorldRenderEvents {
    EventSubscription register(Consumer<WorldRenderContext> listener);
}
