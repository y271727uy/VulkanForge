package net.vulkanmod.api.render;

import java.util.UUID;

/** Read-only entity metadata for future extraction consumers. */
public interface EntityInfo {
    UUID id();

    String typeId();

    double x();

    double y();

    double z();

    boolean alive();
}
