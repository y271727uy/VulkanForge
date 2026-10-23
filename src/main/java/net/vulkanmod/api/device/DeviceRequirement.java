package net.vulkanmod.api.device;

import java.util.Objects;

/** Immutable declaration of one optional device capability. */
public record DeviceRequirement(DeviceCapability capability) {
    public DeviceRequirement {
        capability = Objects.requireNonNull(capability, "capability cannot be null");
    }

    /** Creates an optional requirement for the supplied typed capability. */
    public static DeviceRequirement optional(DeviceCapability capability) {
        return new DeviceRequirement(capability);
    }
}
