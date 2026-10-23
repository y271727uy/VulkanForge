package net.vulkanmod.api.device;

/** State of one capability in a {@link DeviceCapabilitySnapshot}. */
public enum DeviceCapabilityState {
    /** VulkanMod has not queried the selected physical device yet. */
    UNKNOWN,
    /** The selected physical device does not satisfy this capability. */
    UNSUPPORTED,
    /** The selected physical device supports this capability, but it is not enabled. */
    SUPPORTED,
    /** The capability was requested and enabled on the logical device. */
    ENABLED,
    /** Device creation or capability publication failed. */
    FAILED
}
