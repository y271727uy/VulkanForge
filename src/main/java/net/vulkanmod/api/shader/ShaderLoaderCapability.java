package net.vulkanmod.api.shader;

/**
 * Capabilities currently provided to an independent shader-loader addon.
 * Absence of a value is meaningful: VulkanMod does not expose arbitrary
 * command recording or shader-pack replacement through this API.
 */
public enum ShaderLoaderCapability {
    /** The addon can create and upload core-managed RGBA8 images. */
    MANAGED_IMAGE_UPLOAD,
    /** The addon can publish one managed image as the world source. */
    WORLD_IMAGE_COMPOSITION,
    /** The addon can observe the final-composite boundary. */
    FINAL_COMPOSITE_OBSERVATION,
    /**
     * The addon-owned GPU resource/compositor lifecycle is owner checked and
     * uses the render-thread rules documented by those services. The claim
     * operation itself is synchronized but is not render-thread enforced.
     */
    OWNER_SCOPED_RENDER_THREAD_LIFECYCLE
}
