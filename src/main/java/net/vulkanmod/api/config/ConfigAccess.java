package net.vulkanmod.api.config;

import java.nio.file.Path;
import java.util.Objects;

/** Safe location access for addon-owned configuration files. */
public interface ConfigAccess {
    Path directory();

    default Path file(String fileName) {
        Objects.requireNonNull(fileName, "fileName cannot be null");
        Path root = directory().toAbsolutePath().normalize();
        Path candidate = root.resolve(fileName).normalize();
        if (!candidate.startsWith(root)) {
            throw new IllegalArgumentException("Configuration path escapes the addon config directory");
        }
        return candidate;
    }
}
