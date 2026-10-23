package net.vulkanmod.api.extension;

import java.util.Objects;

/** Immutable metadata implementation used by {@link ExtensionMetadata#of}. */
public record BasicExtensionMetadata(String id, String name, String version, String apiVersion)
        implements ExtensionMetadata {
    public BasicExtensionMetadata {
        id = requireText(id, "id");
        name = requireText(name, "name");
        version = requireText(version, "version");
        apiVersion = requireText(apiVersion, "apiVersion");
    }

    private static String requireText(String value, String field) {
        return Objects.requireNonNull(value, field + " cannot be null").trim().isEmpty()
                ? throwInvalid(field)
                : value.trim();
    }

    private static String throwInvalid(String field) {
        throw new IllegalArgumentException(field + " cannot be blank");
    }
}
