package net.vulkanmod.api.render;

import java.util.List;

/**
 * Explicit orientation contract for addon-facing rendering observations and
 * controlled world-image composition.
 *
 * <p>This is descriptive metadata, not a request to mutate the renderer. The
 * stock renderer keeps its negative-height Vulkan viewport and its existing
 * {@code DrawUtil.blitToScreen()} UV convention. An independent loader owns
 * any source-language or pack-specific conversion it performs before it
 * publishes a managed image.</p>
 */
public final class RenderCoordinateContract {
    public enum Origin {
        TOP_LEFT,
        BOTTOM_LEFT
    }

    public enum AxisDirection {
        INCREASING_UP,
        INCREASING_DOWN
    }

    public enum ViewportConvention {
        VULKAN_NEGATIVE_HEIGHT
    }

    public enum DepthRange {
        ZERO_TO_ONE
    }

    /** Identifies who owns an orientation conversion for a named operation. */
    public enum ConversionOwner {
        CORE_RENDERER,
        EXTERNAL_LOADER,
        OPERATION_DEFINED
    }

    /** A normalized UV pair; no implicit flip or half-texel adjustment is applied. */
    public record Uv(float u, float v) {
    }

    private static final RenderCoordinateContract STOCK = new RenderCoordinateContract(
            Origin.TOP_LEFT,
            Origin.TOP_LEFT,
            AxisDirection.INCREASING_UP,
            AxisDirection.INCREASING_DOWN,
            ViewportConvention.VULKAN_NEGATIVE_HEIGHT,
            DepthRange.ZERO_TO_ONE,
            ConversionOwner.EXTERNAL_LOADER,
            ConversionOwner.CORE_RENDERER,
            ConversionOwner.EXTERNAL_LOADER,
            List.of(new Uv(0.0F, 0.0F), new Uv(2.0F, 0.0F), new Uv(0.0F, 2.0F)),
            List.of(new Uv(0.0F, 1.0F), new Uv(2.0F, 1.0F), new Uv(0.0F, -1.0F)),
            List.of(new Uv(0.0F, 0.0F), new Uv(2.0F, 0.0F), new Uv(0.0F, 2.0F)));

    private final Origin framebufferOrigin;
    private final Origin sampledImageOrigin;
    private final AxisDirection ndcYDirection;
    private final AxisDirection storageImageRowDirection;
    private final ViewportConvention viewportConvention;
    private final DepthRange depthRange;
    private final ConversionOwner logicalUvConversionOwner;
    private final ConversionOwner stockPhysicalBlitConversionOwner;
    private final ConversionOwner storageImageConversionOwner;
    private final List<Uv> logicalFullscreenTriangle;
    private final List<Uv> stockPhysicalBlitTriangle;
    private final List<Uv> stockInvertedPhysicalBlitTriangle;

    private RenderCoordinateContract(Origin framebufferOrigin, Origin sampledImageOrigin,
                                     AxisDirection ndcYDirection, AxisDirection storageImageRowDirection,
                                     ViewportConvention viewportConvention, DepthRange depthRange,
                                     ConversionOwner logicalUvConversionOwner,
                                     ConversionOwner stockPhysicalBlitConversionOwner,
                                     ConversionOwner storageImageConversionOwner,
                                     List<Uv> logicalFullscreenTriangle,
                                     List<Uv> stockPhysicalBlitTriangle,
                                     List<Uv> stockInvertedPhysicalBlitTriangle) {
        this.framebufferOrigin = framebufferOrigin;
        this.sampledImageOrigin = sampledImageOrigin;
        this.ndcYDirection = ndcYDirection;
        this.storageImageRowDirection = storageImageRowDirection;
        this.viewportConvention = viewportConvention;
        this.depthRange = depthRange;
        this.logicalUvConversionOwner = logicalUvConversionOwner;
        this.stockPhysicalBlitConversionOwner = stockPhysicalBlitConversionOwner;
        this.storageImageConversionOwner = storageImageConversionOwner;
        this.logicalFullscreenTriangle = List.copyOf(logicalFullscreenTriangle);
        this.stockPhysicalBlitTriangle = List.copyOf(stockPhysicalBlitTriangle);
        this.stockInvertedPhysicalBlitTriangle = List.copyOf(stockInvertedPhysicalBlitTriangle);
    }

    /** Returns the immutable contract used by the stock renderer. */
    public static RenderCoordinateContract stock() {
        return STOCK;
    }

    /** Framebuffer row zero is the top row of the stock presentation contract. */
    public Origin framebufferOrigin() {
        return framebufferOrigin;
    }

    /** Managed sampled images use the same row-zero description as stock presentation. */
    public Origin sampledImageOrigin() {
        return sampledImageOrigin;
    }

    /** NDC positive Y points upward before the stock viewport conversion. */
    public AxisDirection ndcYDirection() {
        return ndcYDirection;
    }

    /** imageStore/imageLoad row indices increase toward the bottom of an image. */
    public AxisDirection storageImageRowDirection() {
        return storageImageRowDirection;
    }

    public ViewportConvention viewportConvention() {
        return viewportConvention;
    }

    public DepthRange depthRange() {
        return depthRange;
    }

    /** Logical UV conversion is not performed by VulkanMod core. */
    public ConversionOwner logicalUvConversionOwner() {
        return logicalUvConversionOwner;
    }

    /** DrawUtil.blitToScreen owns the stock physical blit conversion. */
    public ConversionOwner stockPhysicalBlitConversionOwner() {
        return stockPhysicalBlitConversionOwner;
    }

    /** Storage-image indexing is defined by the image's own dimensions. */
    public ConversionOwner storageImageConversionOwner() {
        return storageImageConversionOwner;
    }

    /** Fullscreen logical triangle used by an external logical-UV producer. */
    public List<Uv> logicalFullscreenTriangle() {
        return logicalFullscreenTriangle;
    }

    /** Existing stock physical blit UV triangle; do not replace globally. */
    public List<Uv> stockPhysicalBlitTriangle() {
        return stockPhysicalBlitTriangle;
    }

    /** Existing stock variant used when a physical source is explicitly inverted. */
    public List<Uv> stockInvertedPhysicalBlitTriangle() {
        return stockInvertedPhysicalBlitTriangle;
    }

    /** gl_FragCoord-derived texels are already in the physical row domain. */
    public boolean fragCoordIsAlreadyPhysical() {
        return true;
    }

    /** Fixed texelFetch coordinates use the sampled image's requested mip height. */
    public boolean texelFetchUsesRequestedMipHeight() {
        return true;
    }

    /** imageStore/imageLoad coordinates use the storage image's own height. */
    public boolean storageImageUsesOwnHeight() {
        return true;
    }
}
