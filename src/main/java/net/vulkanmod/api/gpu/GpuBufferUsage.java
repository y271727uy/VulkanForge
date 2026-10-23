package net.vulkanmod.api.gpu;

/** Semantic usage requested for a managed fixed-size GPU buffer. */
public enum GpuBufferUsage {
    /** Generic storage/data-buffer access. */
    STORAGE,
    /** Enables Vulkan buffer-device-address creation internally. */
    DEVICE_ADDRESS,
    /** Future acceleration-structure geometry/build input. */
    ACCELERATION_STRUCTURE_BUILD_INPUT
}
