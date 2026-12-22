package net.vulkanmod.vulkan.texture;

import net.vulkanmod.integration.opengl.GlBlitPlan;
import net.vulkanmod.integration.opengl.GlFramebufferPlan;
import static org.lwjgl.vulkan.VK10.*;

/** Host-only physical preflight for the shared GL plan. Null limitation means the native command is representable. */
public final class ImageBlitPlan {
    public static String limitation(GlBlitPlan.Transfer transfer,
            ImageSubresourcePlan.Image source, int sourceFormat, int sourceAspect, int sourceUsage,
            ImageSubresourcePlan.Image destination, int destinationFormat, int destinationAspect, int destinationUsage,
            int sourceFeatures, int destinationFeatures) {
        if (transfer == null || source == null || destination == null) return "Missing transfer/image description";
        if ((sourceUsage & VK_IMAGE_USAGE_TRANSFER_SRC_BIT) == 0 || (destinationUsage & VK_IMAGE_USAGE_TRANSFER_DST_BIT) == 0)
            return "Image lacks transfer usage";
        if (GlCompressedFormats.forVk(sourceFormat) != null || GlCompressedFormats.forVk(destinationFormat) != null)
            return "Framebuffer blits do not reinterpret compressed blocks";
        int aspect=transfer.aspect();
        if (Integer.bitCount(aspect)!=1 || (aspect & (VK_IMAGE_ASPECT_COLOR_BIT|VK_IMAGE_ASPECT_DEPTH_BIT|VK_IMAGE_ASPECT_STENCIL_BIT))==0 ||
                (sourceAspect & aspect)==0 || (destinationAspect & aspect)==0) return "Invalid or unavailable transfer aspect";
        String bad=attachment(transfer.source(),source,sourceFormat,transfer.from());
        if (bad != null) return bad;
        bad=attachment(transfer.destination(),destination,destinationFormat,transfer.to());
        if (bad != null) return bad;
        if (transfer.filter()!=GlBlitPlan.NEAREST && transfer.filter()!=GlBlitPlan.LINEAR) return "Invalid GL filter";
        if (aspect!=VK_IMAGE_ASPECT_COLOR_BIT && (sourceFormat!=destinationFormat || transfer.filter()!=GlBlitPlan.NEAREST))
            return "Depth/stencil blits require identical format and nearest filtering";
        if (aspect==VK_IMAGE_ASPECT_COLOR_BIT && (transfer.source().category().numericClass()!=transfer.destination().category().numericClass() ||
                transfer.source().category().integer() && transfer.filter()==GlBlitPlan.LINEAR))
            return "Color numeric classes/filter do not match";
        boolean equal=transfer.from().width()==transfer.to().width() && transfer.from().height()==transfer.to().height();
        boolean flipped=(transfer.from().x1()<transfer.from().x0())!=(transfer.to().x1()<transfer.to().x0()) ||
                (transfer.from().y1()<transfer.from().y0())!=(transfer.to().y1()<transfer.to().y0());
        if (transfer.from().width()==0 || transfer.from().height()==0 || transfer.to().width()==0 || transfer.to().height()==0)
            return "Empty transfer must be removed by the GL planner";
        if (transfer.source().image()==transfer.destination().image() && transfer.source().mip()==transfer.destination().mip() &&
                selectedLayer(transfer.source())==selectedLayer(transfer.destination()) && transfer.from().overlaps(transfer.to()))
            return "Overlapping same-subresource transfer is not submitted";
        return switch (transfer.mode()) {
            case RASTER -> throw new IllegalArgumentException("Drawn transfers are checked by RasterTransfer");
            case COPY -> source.samples()!=destination.samples() || sourceFormat!=destinationFormat || !equal || flipped ?
                    "Copy requires equal samples, identical formats, equal extents and no relative flip" : null;
            case RESOLVE -> source.samples()==VK_SAMPLE_COUNT_1_BIT || destination.samples()!=VK_SAMPLE_COUNT_1_BIT ||
                    source.type()!=VK_IMAGE_TYPE_2D || destination.type()!=VK_IMAGE_TYPE_2D || aspect!=VK_IMAGE_ASPECT_COLOR_BIT ||
                    sourceFormat!=destinationFormat || !equal || flipped ?
                    "Only equal-format/equal-extent multisample-to-single color resolve is implemented" : null;
            case RESOLVE_BLIT -> source.samples()==VK_SAMPLE_COUNT_1_BIT || destination.samples()!=VK_SAMPLE_COUNT_1_BIT ||
                    source.type()!=VK_IMAGE_TYPE_2D || destination.type()!=VK_IMAGE_TYPE_2D || aspect!=VK_IMAGE_ASPECT_COLOR_BIT || !equal ?
                    "Only equal-extent multisample-to-single color resolve is implemented" :
                    (sourceFeatures & VK_FORMAT_FEATURE_BLIT_SRC_BIT)==0 || (destinationFeatures & VK_FORMAT_FEATURE_BLIT_DST_BIT)==0 ?
                    "Device format lacks real blit support" : null;
            case BLIT -> {
                if (source.samples()!=VK_SAMPLE_COUNT_1_BIT || destination.samples()!=VK_SAMPLE_COUNT_1_BIT)
                    yield "Vulkan blit requires single-sample images";
                if ((source.type()==VK_IMAGE_TYPE_3D)!=(destination.type()==VK_IMAGE_TYPE_3D))
                    yield "Cross 2D/3D scaling/flip requires an intermediate image";
                if ((sourceFeatures & VK_FORMAT_FEATURE_BLIT_SRC_BIT)==0 || (destinationFeatures & VK_FORMAT_FEATURE_BLIT_DST_BIT)==0)
                    yield "Device format lacks real blit support";
                if (transfer.filter()==GlBlitPlan.LINEAR && (sourceFeatures & VK_FORMAT_FEATURE_SAMPLED_IMAGE_FILTER_LINEAR_BIT)==0)
                    yield "Source format lacks linear filtering support";
                yield null;
            }
        };
    }
    private static int selectedLayer(GlFramebufferPlan.Attachment attachment) { return attachment.layered()?0:attachment.layer(); }
    private static String attachment(GlFramebufferPlan.Attachment attachment, ImageSubresourcePlan.Image image, int format, GlBlitPlan.Rect rectangle) {
        if (attachment == null || rectangle == null || attachment.category()==null) return "Missing attachment metadata";
        int mip=attachment.mip();
        if (mip<0 || mip>=image.levels() || attachment.format()!=format || attachment.vkSamples()!=image.samples())
            return "Stale format/sample/mip attachment metadata";
        if ((attachment.textureTarget()==0x806F)!=(image.type()==VK_IMAGE_TYPE_3D)) return "Attachment target differs from actual image type";
        int layer=selectedLayer(attachment);
        if (layer<0 || layer >= (image.type()==VK_IMAGE_TYPE_3D ? image.mipDepth(mip) : image.layers())) return "Attachment layer/slice exceeds image";
        if (rectangle.left()<0 || rectangle.bottom()<0 || Math.max(rectangle.x0(),rectangle.x1())>image.mipWidth(mip) ||
                Math.max(rectangle.y0(),rectangle.y1())>image.mipHeight(mip)) return "Transfer rectangle exceeds actual image";
        return null;
    }
    public static int vkFilter(int glFilter) {
        if (glFilter==GlBlitPlan.NEAREST) return VK_FILTER_NEAREST;
        if (glFilter==GlBlitPlan.LINEAR) return VK_FILTER_LINEAR;
        throw new IllegalArgumentException("Invalid GL transfer filter");
    }
    private ImageBlitPlan() { }
}
