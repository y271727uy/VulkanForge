package net.vulkanmod.api.resources;

import java.util.Objects;

/** A validated namespace/path identifier for addon resource lookup. */
public record ResourceId(String namespace, String path) {
    public ResourceId {
        namespace = requireNamespace(namespace);
        path = requirePath(path);
    }

    private static String requireNamespace(String value) {
        String namespace = Objects.requireNonNull(value, "namespace cannot be null").trim();
        if (!namespace.matches("[a-z0-9_.-]+")) {
            throw new IllegalArgumentException("Invalid resource namespace: " + value);
        }
        return namespace;
    }

    private static String requirePath(String value) {
        String path = Objects.requireNonNull(value, "path cannot be null").trim();
        if (path.isEmpty() || path.startsWith("/") || path.contains("\\")
                || path.contains("../") || path.equals("..") || path.contains("/..")) {
            throw new IllegalArgumentException("Invalid resource path: " + value);
        }
        return path;
    }
}
