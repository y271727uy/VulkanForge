package net.vulkanmod.api.events;

import java.util.function.Consumer;

/** Read-only notifications for resource reload completion. */
public interface ResourceReloadEvents {
    EventSubscription register(Consumer<ResourceReloadEvent> listener);

    static ResourceReloadEvents unavailable() {
        return listener -> {
            if (listener == null) {
                throw new NullPointerException("listener cannot be null");
            }
            return () -> { };
        };
    }
}
