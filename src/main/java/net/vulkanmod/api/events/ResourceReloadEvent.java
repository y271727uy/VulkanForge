package net.vulkanmod.api.events;

/**
 * Notification emitted from the client reload listener's apply phase.
 * Generation is an adapter-local notification counter, not a GPU fence.
 */
public record ResourceReloadEvent(long generation) {
}
