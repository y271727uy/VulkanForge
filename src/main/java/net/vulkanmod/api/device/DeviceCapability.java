package net.vulkanmod.api.device;

/**
 * Optional logical-device capability that an addon may request before VulkanMod
 * creates the logical device. All requests in this initial API are optional.
 */
public enum DeviceCapability {
    /** Vulkan acceleration structures and their required device feature. */
    ACCELERATION_STRUCTURE,

    /** Vulkan ray-query support, including acceleration structures. */
    RAY_QUERY,

    /** Vulkan ray-tracing pipeline support, including acceleration structures. */
    RAY_TRACING_PIPELINE,

    /** Vulkan 1.2 buffer-device-address support. */
    BUFFER_DEVICE_ADDRESS
}
