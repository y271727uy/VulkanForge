package net.vulkanmod.internal.device;

import net.vulkanmod.api.device.DeviceCapabilitySnapshot;
import net.vulkanmod.api.device.DeviceCapability;
import net.vulkanmod.api.device.DeviceRequirement;
import net.vulkanmod.api.device.DeviceRequirementAccess;
import net.vulkanmod.api.device.DeviceRequirementRegistration;

import java.util.Objects;
import java.util.Optional;

/** Extension-context implementation of the optional device requirement access. */
public final class DeviceRequirementAccessImpl implements DeviceRequirementAccess {
    private final String ownerId;
    private final DeviceRequirementRegistry registry;

    public DeviceRequirementAccessImpl(String ownerId, DeviceRequirementRegistry registry) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public boolean isAvailable() {
        return registry.isAvailable();
    }

    @Override
    public boolean isRegistrationOpen() {
        return registry.isRegistrationOpen();
    }

    @Override
    public DeviceRequirementRegistration register(DeviceRequirement requirement) {
        return registry.register(ownerId, requirement);
    }

    @Override
    public Optional<DeviceRequirementRegistration> find(DeviceCapability capability) {
        return registry.find(ownerId, capability);
    }

    @Override
    public DeviceCapabilitySnapshot capabilities() {
        return registry.snapshot();
    }
}
