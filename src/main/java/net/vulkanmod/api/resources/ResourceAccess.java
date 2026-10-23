package net.vulkanmod.api.resources;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/** Read-only access to resources already visible to Minecraft's resource manager. */
public interface ResourceAccess {
    boolean exists(ResourceId resource);

    Optional<InputStream> open(ResourceId resource) throws IOException;
}
