package net.vulkanmod.api.events;

import java.util.function.Consumer;

/** Client lifecycle events. */
public interface ClientEvents {
    /** Registers a listener called after all accepted extensions initialize. */
    EventSubscription onReady(Consumer<ClientReadyEvent> listener);
}
