package net.vulkanmod.api.device;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Immutable identity plus a read-only lifecycle result for one registration.
 * The result is a live, read-only view of the owning registry.
 */
public final class DeviceRequirementRegistration {
    private final String ownerId;
    private final DeviceRequirement requirement;
    private final Supplier<DeviceRequirementStatus> status;
    private final Supplier<String> diagnostic;

    public DeviceRequirementRegistration(
            String ownerId,
            DeviceRequirement requirement,
            DeviceRequirementStatus status,
            String diagnostic) {
        this(ownerId, requirement, () -> status, () -> diagnostic);
    }

    /** Creates a read-only registration view backed by lifecycle snapshots. */
    public DeviceRequirementRegistration(
            String ownerId,
            DeviceRequirement requirement,
            Supplier<DeviceRequirementStatus> status,
            Supplier<String> diagnostic) {
        this.ownerId = requireText(ownerId, "ownerId");
        this.requirement = Objects.requireNonNull(requirement, "requirement cannot be null");
        this.status = Objects.requireNonNull(status, "status cannot be null");
        this.diagnostic = Objects.requireNonNull(diagnostic, "diagnostic cannot be null");
    }

    public String ownerId() {
        return ownerId;
    }

    public DeviceRequirement requirement() {
        return requirement;
    }

    public DeviceCapability capability() {
        return requirement.capability();
    }

    public DeviceRequirementStatus status() {
        return Objects.requireNonNull(status.get(), "status supplier returned null");
    }

    public String diagnostic() {
        return requireText(diagnostic.get(), "diagnostic");
    }

    public boolean isAvailable() {
        return status() == DeviceRequirementStatus.ENABLED;
    }

    private static String requireText(String value, String field) {
        value = Objects.requireNonNull(value, field + " cannot be null").trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException(field + " cannot be blank");
        }
        return value;
    }
}
