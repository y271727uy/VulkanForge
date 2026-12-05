package net.vulkanmod.vulkan.shader.descriptor;

import net.vulkanmod.dev.PerformanceProbe;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.texture.VulkanImage;

import java.util.List;

import static org.lwjgl.vulkan.VK10.*;

public class ImageDescriptor implements Descriptor {

    public enum AttachmentBindingDecision {
        WRITE_DESCRIPTOR,
        OMIT_UNUSED_ALIAS,
        REJECT_FEEDBACK_LOOP
    }

    private final int descriptorType;
    private final int binding;
    public final String qualifier;
    public final String name;
    public final int imageIdx;

    public boolean useSampler;
    public boolean isReadOnlyLayout;
    private int layout;
    private int mipLevel = -1;
    private ImageDescriptor[] storagePeers;

    public ImageDescriptor(int binding, String type, String name, int imageIdx) {
        this(binding, type, name, imageIdx, false);
    }

    public ImageDescriptor(int binding, String type, String name, int imageIdx, boolean isStorageImage) {
        this(binding, type, name, imageIdx, isStorageImage ? VK_DESCRIPTOR_TYPE_STORAGE_IMAGE : VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER);
    }

    public ImageDescriptor(int binding, String type, String name, int imageIdx, int descriptorType) {
        this.binding = binding;
        this.qualifier = type;
        this.name = name;
        this.imageIdx = imageIdx;

        if (this.imageIdx == -1) {
            throw new IllegalArgumentException();
        }

        this.descriptorType = descriptorType;

        boolean isStorageImage = isStorageImage();
        this.useSampler = !isStorageImage;
        setLayout(isStorageImage ? VK_IMAGE_LAYOUT_GENERAL
                : isDepthSamplerName(name) ? VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL
                : VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
    }

    @Override
    public int getBinding() {
        return binding;
    }

    @Override
    public int getType() {
        return descriptorType;
    }

    @Override
    public int getStages() {
        return VK_SHADER_STAGE_ALL_GRAPHICS | VK_SHADER_STAGE_COMPUTE_BIT;
    }

    public void setLayout(int layout) {
        this.layout = layout;
        this.isReadOnlyLayout = layout == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL
                || layout == VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL;
    }

    public int getLayout() {
        return storagePeers == null || storagePeers.length == 0 ? layout : getLayout(getImage());
    }

    /**
     * Resolves read-only layouts against the physical image format, including
     * color fallbacks and depth images bound under ordinary sampler names.
     */
    public int getLayout(VulkanImage image) {
        if (isStorageImage()) {
            return VK_IMAGE_LAYOUT_GENERAL;
        }
        if (storagePeers != null && image != null) {
            for (ImageDescriptor storage : storagePeers) {
                if (samePhysicalImage(image, storage.getImage())) {
                    return VK_IMAGE_LAYOUT_GENERAL;
                }
            }
        }
        if (image != null && (layout == VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL
                || layout == VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL)) {
            return VulkanImage.isDepthOrStencilFormat(image.format)
                    ? VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL
                    : VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        }
        return layout;
    }

    public void setMipLevel(int mipLevel) {
        this.mipLevel = mipLevel;
    }

    public int getMipLevel() {
        return mipLevel;
    }

    public VulkanImage getImage() {
        long perfStart = PerformanceProbe.start(PerformanceProbe.Cpu.TEXTURES);
        try {

        return VTextureSelector.getImage(this.imageIdx);
    
        } finally {
            PerformanceProbe.stop(PerformanceProbe.Cpu.TEXTURES, perfStart);
        }
    }

    public long getImageView(VulkanImage image) {
        long perfStart = PerformanceProbe.start(PerformanceProbe.Cpu.TARGETS);
        try {

        long view;

        VTextureSelector.SampledView sampledView = this.getSampledView();
        if (sampledView != null)
            view = sampledView.handle();
        else if (mipLevel == -1)
            view = !isStorageImage() && VulkanImage.isDepthOrStencilFormat(image.format)
                    ? image.getDepthSampleImageView() : image.getImageView();
        else
            view = image.getLevelImageView(mipLevel);

        return view;
    
        } finally {
            PerformanceProbe.stop(PerformanceProbe.Cpu.TARGETS, perfStart);
        }
    }

    public long getSampler(VulkanImage image) {
        long perfStart = PerformanceProbe.start(PerformanceProbe.Cpu.SAMPLERS);
        try {

        VTextureSelector.SampledView sampledView = this.getSampledView();
        if (sampledView != null) {
            return sampledView.sampler();
        }
        return "sampler2DShadow".equals(this.qualifier) && VulkanImage.isDepthOrStencilFormat(image.format)
                ? image.getDepthCompareSampler() : image.getSampler();
    
        } finally {
            PerformanceProbe.stop(PerformanceProbe.Cpu.SAMPLERS, perfStart);
        }
    }

    @org.jetbrains.annotations.Nullable
    public VTextureSelector.SampledView getSampledView() {
        return this.mipLevel == -1 && this.useSampler ? VTextureSelector.getSampledView(this.imageIdx) : null;
    }

    public boolean isStorageImage() {
        return this.descriptorType == VK_DESCRIPTOR_TYPE_STORAGE_IMAGE;
    }

    public static AttachmentBindingDecision attachmentBindingDecision(int activeAttachmentLayout,
                                                                       boolean descriptorUsed) {
        if (activeAttachmentLayout == VK_IMAGE_LAYOUT_UNDEFINED) {
            return AttachmentBindingDecision.WRITE_DESCRIPTOR;
        }
        // An inactive alias of the current framebuffer attachment cannot be sampled by the
        // shader. Preserve the existing omission contract so it does not create a feedback loop.
        if (!descriptorUsed) {
            return AttachmentBindingDecision.OMIT_UNUSED_ALIAS;
        }
        return AttachmentBindingDecision.REJECT_FEEDBACK_LOOP;
    }

    /** Planned attachments are authoritative even before the render pass is bound.
     * Conservatively cover every mip: descriptor read transitions currently cover the whole image.
     */
    public static int intendedAttachmentLayout(Framebuffer framebuffer, VulkanImage image) {
        if (samePhysicalImage(image, framebuffer.getDepthAttachment())
                || samePhysicalImage(image, framebuffer.getStencilAttachment())) {
            return VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;
        }
        for (VulkanImage color : framebuffer.getColorAttachments()) {
            if (samePhysicalImage(image, color)) {
                return VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
            }
        }
        return VK_IMAGE_LAYOUT_UNDEFINED;
    }

    private static boolean samePhysicalImage(VulkanImage image, VulkanImage attachment) {
        return image != null && attachment != null
                && (image == attachment || (image.getId() != VK_NULL_HANDLE && image.getId() == attachment.getId()));
    }

    public static void normalizeAliasedStorageLayouts(List<ImageDescriptor> descriptors) {
        // Capture descriptor references once; physical bindings can change on resize or per pass.
        ImageDescriptor[] storagePeers = descriptors.stream().filter(ImageDescriptor::isStorageImage)
                .toArray(ImageDescriptor[]::new);
        for (ImageDescriptor descriptor : descriptors) {
            if (!descriptor.isStorageImage()) {
                descriptor.storagePeers = storagePeers;
            }
        }
    }

    private static boolean isDepthSamplerName(String name) {
        return "DepthSampler".equals(name)
                || name.startsWith("depthtex")
                || name.startsWith("gdepth")
                || name.startsWith("shadowtex")
                || "shadow".equals(name)
                || "watershadow".equals(name);
    }

    public static class State {
        long imageView, sampler;
        int layout;
        boolean descriptorWritten;

        public State(long imageView, long sampler) {
            set(imageView, sampler, VK_IMAGE_LAYOUT_UNDEFINED, false);
        }

        public void set(long imageView, long sampler) {
            set(imageView, sampler, VK_IMAGE_LAYOUT_UNDEFINED, false);
        }

        public void set(long imageView, long sampler, int layout, boolean descriptorWritten) {
            this.imageView = imageView;
            this.sampler = sampler;
            this.layout = layout;
            this.descriptorWritten = descriptorWritten;
        }

        public boolean isCurrentState(long imageView, long sampler) {
            return this.imageView == imageView && this.sampler == sampler;
        }

        public boolean isCurrentState(long imageView, long sampler, int layout, boolean descriptorWritten) {
            return this.imageView == imageView && this.sampler == sampler
                    && this.layout == layout && this.descriptorWritten == descriptorWritten;
        }

    }
}
