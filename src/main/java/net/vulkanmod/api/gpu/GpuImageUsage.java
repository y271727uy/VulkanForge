package net.vulkanmod.api.gpu;

/** Semantic usage requested for a VulkanMod-owned 2D image. */
public enum GpuImageUsage {
    /** The image may be sampled by a core-owned shader. */
    SAMPLED,
    /** The image may be written by a future typed GPU service. */
    STORAGE,
    /** The image can be registered as a world-compositor source. */
    COMPOSITOR_SOURCE
}
