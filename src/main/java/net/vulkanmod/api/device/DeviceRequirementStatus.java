package net.vulkanmod.api.device;

/** Resolution status for one addon device requirement. */
public enum DeviceRequirementStatus {
    /** The requirement was accepted but the selected device has not been resolved. */
    PENDING,
    /** The requirement was enabled on the logical device. */
    ENABLED,
    /** The requirement is not available; consult the diagnostic and capability snapshot for the reason. */
    UNAVAILABLE,
    /** Registration was attempted after the pre-device registration window closed. */
    REJECTED,
    /** Logical-device creation failed while resolving the requirement. */
    FAILED
}
