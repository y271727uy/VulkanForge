package net.vulkanmod.vulkan.shader;

import net.vulkanmod.integration.opengl.GlFrameSync;
import net.vulkanmod.Initializer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageCopy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static org.lwjgl.vulkan.VK10.*;

/**
 * GL tolerates sampling a texture that is also attached to the draw framebuffer (a feedback loop); drivers return the
 * contents from before the draw. Vulkan forbids sampling an image in COLOR_ATTACHMENT_OPTIMAL inside its own pass.
 * Before such a draw, every recorded command is completed and the attachment is copied into a sampled snapshot,
 * which the descriptor binds instead: the draw reads the pre-draw contents, as on GL.
 * <p>Color costs a GPU wait per feedback draw, so it is a fallback for mods that do this (e.g. in-place blur passes),
 * never a path vanilla rendering takes. Depth is copied inside the frame between two halves of the pass: full-screen
 * passes commonly sample the depth that is still attached with the depth test off (e.g. Distant Horizons' SSAO).
 * Multi-mip/array/MSAA images stay rejected.
 */
public final class AttachmentFeedbackSnapshots {
    /** Source attachment -> snapshot for the draw being prepared; cleared before every preparation. */
    private static final Map<VulkanImage, VulkanImage> CURRENT = new IdentityHashMap<>();
    /** Reused snapshot storage per source image. */
    private static final Map<VulkanImage, VulkanImage> POOL = new WeakHashMap<>();

    /** Mirrored copies, kept apart from {@link #POOL}: one source can need both within a frame. */
    private static final Map<VulkanImage, VulkanImage> MIRROR_POOL = new WeakHashMap<>();
    /** Sources the next prepared draw must sample upside down; see {@link #mirror}. */
    private static List<VulkanImage> mirrored = List.of();

    private AttachmentFeedbackSnapshots() {}

    /** The next prepared draw samples copies of these images with the row order reversed; null for none. */
    public static void mirror(List<VulkanImage> images) {
        mirrored = images == null ? List.of() : images;
    }

    /** Returns true if it snapshotted, which completes recorded work and restarts the render pass. */
    public static boolean prepare(Pipeline pipeline, Framebuffer framebuffer) {
        CURRENT.clear();
        List<VulkanImage> mirrors = mirrored;
        mirrored = List.of();
        if (framebuffer == null || pipeline.getImageDescriptors() == null) return false;
        mirrors = mirrors.stream().distinct().filter(image -> snapshottable(image) && mirrorable(image.format)).toList();
        List<VulkanImage> loops = null;
        for (ImageDescriptor descriptor : pipeline.getImageDescriptors()) {
            if (descriptor.isStorageImage()) continue;
            VulkanImage image = descriptor.getImage();
            if (image == null || mirrors.contains(image) || !snapshottable(image)) continue;
            if (ImageDescriptor.intendedAttachmentLayout(framebuffer, image) == VK_IMAGE_LAYOUT_UNDEFINED) continue;
            if (loops == null) loops = new ArrayList<>(1);
            if (!loops.contains(image)) loops.add(image);
        }
        if (!mirrors.isEmpty()) {
            List<VulkanImage> sources = mirrors;
            GlFrameSync.outsideRenderPass(() -> sources.forEach(source -> recordCopy(source, true)));
        }
        if (loops == null) return !mirrors.isEmpty();
        List<VulkanImage> sources = loops;
        if (sources.stream().allMatch(image -> VulkanImage.isDepthOrStencilFormat(image.format))) {
            GlFrameSync.outsideRenderPass(() -> sources.forEach(source -> recordCopy(source, false)));
            return true;
        }
        GlFrameSync.submitAndWait(() -> {
            for (VulkanImage source : sources) {
                VulkanImage snapshot = storageFor(source, POOL);
                ImageUtil.copyImage(source, snapshot, 0, 0, 0, 0, 0, source.width, source.height);
                snapshot.readOnlyLayout();
                CURRENT.put(source, snapshot);
            }
            return null;
        });
        return true;
    }

    /** Copies into the snapshot on the frame's command buffer, outside a render pass; the barriers order both images. */
    private static void recordCopy(VulkanImage source, boolean mirror) {
        VulkanImage snapshot = storageFor(source, mirror ? MIRROR_POOL : POOL);
        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int layout = source.getCurrentLayout(0);
            source.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            snapshot.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
            if (mirror) {
                VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
                region.srcSubresource().aspectMask(source.aspect).layerCount(1);
                region.srcOffsets(0).set(0, source.height, 0);
                region.srcOffsets(1).set(source.width, 0, 1);
                region.dstSubresource().aspectMask(snapshot.aspect).layerCount(1);
                region.dstOffsets(1).set(source.width, source.height, 1);
                vkCmdBlitImage(commandBuffer, source.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                        snapshot.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region, VK_FILTER_NEAREST);
            } else {
                VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
                region.srcSubresource().aspectMask(source.aspect).layerCount(1);
                region.dstSubresource().aspectMask(snapshot.aspect).layerCount(1);
                region.extent().set(source.width, source.height, 1);
                vkCmdCopyImage(commandBuffer, source.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                        snapshot.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
            }
            snapshot.readOnlyLayout(stack, commandBuffer);
            if (layout == VK_IMAGE_LAYOUT_UNDEFINED) source.readOnlyLayout(stack, commandBuffer);
            else source.transitionImageLayout(stack, commandBuffer, layout);
        }
        CURRENT.put(source, snapshot);
    }

    /** The snapshot standing in for {@code image} in the draw being bound, or null. */
    public static VulkanImage substitute(VulkanImage image) {
        return CURRENT.isEmpty() ? null : CURRENT.get(image);
    }

    private static final Map<Integer, Boolean> MIRRORABLE = new HashMap<>();

    /** Whether the device can blit the format onto itself; without that the draw samples the image as it is stored. */
    private static boolean mirrorable(int format) {
        return MIRRORABLE.computeIfAbsent(format, key -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VkFormatProperties properties = VkFormatProperties.calloc(stack);
                vkGetPhysicalDeviceFormatProperties(DeviceManager.physicalDevice, key, properties);
                int needed = VK_FORMAT_FEATURE_BLIT_SRC_BIT | VK_FORMAT_FEATURE_BLIT_DST_BIT;
                boolean supported = (properties.optimalTilingFeatures() & needed) == needed;
                if (!supported) Initializer.LOGGER.warn("Format {} cannot be blitted: passes mixing row orders may show it upside down", key);
                return supported;
            }
        });
    }

    private static boolean snapshottable(VulkanImage image) {
        return image.samples == VK_SAMPLE_COUNT_1_BIT && image.mipLevels == 1 && image.arrayLayers == 1
                && image.depth == 1
                && (image.usage & VK_IMAGE_USAGE_TRANSFER_SRC_BIT) != 0;
    }

    /** A mismatching old snapshot is released through the deferred free queue. */
    private static VulkanImage storageFor(VulkanImage source, Map<VulkanImage, VulkanImage> pool) {
        VulkanImage snapshot = pool.get(source);
        if (snapshot != null && (snapshot.width != source.width || snapshot.height != source.height
                || snapshot.format != source.format)) {
            snapshot.free();
            snapshot = null;
        }
        if (snapshot == null) {
            snapshot = VulkanImage.builder(source.width, source.height)
                    .setName("attachment feedback snapshot")
                    .setFormat(source.format)
                    .setUsage(VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT)
                    .createVulkanImage();
            pool.put(source, snapshot);
        }
        return snapshot;
    }
}
