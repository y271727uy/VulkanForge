package net.vulkanmod.api.events;

/** Handle returned by event registration; closing it removes the listener. */
@FunctionalInterface
public interface EventSubscription extends AutoCloseable {
    @Override
    void close();
}
