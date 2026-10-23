package net.vulkanmod.api.render;

/**
 * Stable logical observation labels over VulkanMod's renderer boundaries.
 * These values are not Vulkan render passes or framebuffer access points.
 */
public enum RenderStage {
    BEFORE_WORLD,
    AFTER_WORLD,
    BEFORE_PARTICLES,
    AFTER_PARTICLES,
    BEFORE_UI,
    AFTER_UI,
    /**
     * Final world-image composition after world finalization and before
     * first-person hand, HUD, screen, and presentation work. This is a
     * read-only observation boundary, not a command-recording API.
     */
    FINAL_COMPOSITE
}
