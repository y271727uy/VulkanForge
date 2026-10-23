package net.vulkanmod.api.nativebackend;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** Immutable, extensible capability identifiers reported by a backend. */
public final class NativeBackendCapabilities {
    private final Set<String> identifiers;

    private NativeBackendCapabilities(Collection<String> identifiers) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String identifier : identifiers) {
            normalized.add(validateIdentifier(identifier));
        }
        this.identifiers = Collections.unmodifiableSet(normalized);
    }

    public static NativeBackendCapabilities of(String... identifiers) {
        Objects.requireNonNull(identifiers, "identifiers cannot be null");
        return new NativeBackendCapabilities(Arrays.asList(identifiers));
    }

    public static NativeBackendCapabilities of(Collection<String> identifiers) {
        return new NativeBackendCapabilities(
                Objects.requireNonNull(identifiers, "identifiers cannot be null"));
    }

    public static NativeBackendCapabilities none() {
        return new NativeBackendCapabilities(Set.of());
    }

    public boolean supports(String identifier) {
        return identifier != null && identifiers.contains(identifier);
    }

    public Set<String> identifiers() {
        return identifiers;
    }

    private static String validateIdentifier(String identifier) {
        identifier = Objects.requireNonNull(identifier, "capability identifier cannot be null").trim();
        if (!identifier.matches("[a-z0-9][a-z0-9_.-]*")) {
            throw new IllegalArgumentException(
                    "Capability identifier must use lowercase letters, digits, '.', '_' or '-': " + identifier);
        }
        return identifier;
    }
}
