package net.vulkanmod.api.nativebackend;

import java.util.Objects;

/** Immutable identity and compatibility metadata for one backend. */
public record NativeBackendMetadata(
        String id,
        String displayName,
        String implementationVersion,
        NativeBackendApiVersion apiVersion,
        String vendor,
        NativeBackendImplementationType implementationType,
        String platform,
        String architecture,
        String nativeAbiVersion) {
    public NativeBackendMetadata {
        id = requireIdentifier(id, "id");
        displayName = requireText(displayName, "displayName");
        implementationVersion = requireText(implementationVersion, "implementationVersion");
        apiVersion = Objects.requireNonNull(apiVersion, "apiVersion cannot be null");
        vendor = requireText(vendor, "vendor");
        implementationType = Objects.requireNonNull(
                implementationType, "implementationType cannot be null");
        platform = requireIdentifier(platform, "platform");
        architecture = requireIdentifier(architecture, "architecture");
        nativeAbiVersion = requireText(nativeAbiVersion, "nativeAbiVersion");
    }

    private static String requireIdentifier(String value, String field) {
        value = requireText(value, field);
        if (!value.matches("[a-z0-9][a-z0-9_.-]*")) {
            throw new IllegalArgumentException(
                    field + " must use lowercase letters, digits, '.', '_' or '-': " + value);
        }
        return value;
    }

    private static String requireText(String value, String field) {
        value = Objects.requireNonNull(value, field + " cannot be null").trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException(field + " cannot be blank");
        }
        return value;
    }
}
