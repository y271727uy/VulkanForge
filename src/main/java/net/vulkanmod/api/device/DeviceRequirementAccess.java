package net.vulkanmod.api.device;

import java.util.Optional;

/**
 * Addon-facing access to the optional device capability registry.
 *
 * <p>Forge addons declare requirements through static mod metadata before
 * device creation. This access is used at runtime to observe the result for
 * the owning extension. The legacy mutation methods remain only for source
 * compatibility and are not the canonical declaration mechanism.</p>
 */
public interface DeviceRequirementAccess {
    boolean isAvailable();

    /** @deprecated Static Forge mod metadata is the canonical declaration path. */
    @Deprecated(since = "1.1.0", forRemoval = false)
    boolean isRegistrationOpen();

    /**
     * @deprecated Declare requirements with the Forge
     * {@code vulkanmod_device_requirements} mod property instead. Calls made
     * after registry sealing return a rejected result and never recreate the
     * Vulkan logical device.
     */
    @Deprecated(since = "1.1.0", forRemoval = false)
    DeviceRequirementRegistration register(DeviceRequirement requirement);

    /**
     * Returns the metadata-discovered requirement for this extension, if any.
     * Older external context implementations may return an empty result.
     */
    default Optional<DeviceRequirementRegistration> find(DeviceCapability capability) {
        return Optional.empty();
    }

    DeviceCapabilitySnapshot capabilities();

    static DeviceRequirementAccess unavailable() {
        return new DeviceRequirementAccess() {
            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public boolean isRegistrationOpen() {
                return false;
            }

            @Override
            public DeviceRequirementRegistration register(DeviceRequirement requirement) {
                return new DeviceRequirementRegistration(
                        "unavailable",
                        requirement,
                        DeviceRequirementStatus.REJECTED,
                        "Device requirement access is unavailable");
            }

            @Override
            public Optional<DeviceRequirementRegistration> find(DeviceCapability capability) {
                return Optional.empty();
            }

            @Override
            public DeviceCapabilitySnapshot capabilities() {
                return DeviceCapabilitySnapshot.notInitialized();
            }
        };
    }
}
