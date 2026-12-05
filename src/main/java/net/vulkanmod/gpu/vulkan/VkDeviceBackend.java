package net.vulkanmod.gpu.vulkan;

import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.TextureFormat;
import net.vulkanmod.gpu.backend.CommandEncoderBackend;
import net.vulkanmod.gpu.backend.GpuDeviceBackend;
import org.jetbrains.annotations.Nullable;

import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.texture.ImageUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBufferImageCopy;
import org.lwjgl.vulkan.VkBufferMemoryBarrier;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageCopy;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Vulkan backend: records into VulkanMod's current frame, using its Vulkan images, framebuffers and render passes,
 * and the Vulkan pipelines VulkanMod builds from the game's shader programs.
 */
public final class VkDeviceBackend implements GpuDeviceBackend {
    private final Map<ResourceLocation, VkCustomPipeline> customPipelines = new HashMap<>();
    private final List<VkTarget> targets = new ArrayList<>();
    private boolean closed;

    @Override
    public String getBackendName() {
        return "Vulkan";
    }

    @Override
    public CommandEncoderBackend createCommandEncoder() {
        return (label, color, clearColor, depth, clearDepth) -> color == null
                ? new VkRenderPassBackend(this)
                : new VkRenderPassBackend(this, this.target((VkTexture) color.texture(), depth == null ? null : (VkTexture) depth.texture()),
                        clearColor, clearDepth);
    }

    @Override
    public GpuTexture createTexture(String label, int usage, TextureFormat format, int width, int height) {
        return new VkTexture(this, label, usage, format, width, height);
    }

    @Override
    public GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, ByteBuffer data) {
        return (usage & GpuBuffer.USAGE_MAP_READ) != 0
                ? new VkReadbackBuffer(usage, data)
                : new VkGpuBuffer(usage, data);
    }

    @Override
    public void writeToTexture(GpuTexture texture, ByteBuffer pixels, int x, int y, int width, int height) {
        VkTexture vkTexture = (VkTexture) texture;
        vkTexture.image.uploadSubTextureAsync(0, width, height, x, y, 0, 0, width, pixels);
        vkTexture.initialized = true;
    }

    /**
     * Recorded into the frame between render passes (like VulkanMod's framebuffer blits), so it is ordered with
     * the draws before and after it; the interrupted render target is resumed afterwards.
     */
    @Override
    public void copyTextureToTexture(GpuTexture source, GpuTexture destination, int srcX, int srcY, int dstX, int dstY,
                                     int width, int height) {
        VkTexture src = (VkTexture) source;
        VkTexture dst = (VkTexture) destination;
        if (!Renderer.isRecording()) {
            ImageUtil.copyImage(src.image, dst.image, 0, dstX, dstY, srcX, srcY, width, height);
            dst.initialized = true;
            return;
        }
        VkGlFramebuffer previous = VkGlFramebuffer.getBoundFramebuffer();
        Renderer.Scissor scissor = Renderer.getScissor();
        Renderer.getInstance().endRenderPass();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
            int srcLayout = restingLayout(src);
            int dstLayout = restingLayout(dst);
            src.image.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            dst.image.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);

            VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
            region.srcSubresource().aspectMask(src.image.aspect).mipLevel(0).baseArrayLayer(0).layerCount(1);
            region.srcOffset().set(srcX, srcY, 0);
            region.dstSubresource().aspectMask(dst.image.aspect).mipLevel(0).baseArrayLayer(0).layerCount(1);
            region.dstOffset().set(dstX, dstY, 0);
            region.extent().set(width, height, 1);
            vkCmdCopyImage(commandBuffer, src.image.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    dst.image.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);

            src.image.transitionImageLayout(stack, commandBuffer, srcLayout);
            dst.image.transitionImageLayout(stack, commandBuffer, dstLayout);
            dst.initialized = true;
        } finally {
            VkRenderPassBackend.resume(previous);
            Renderer.restoreScissor(scissor);
        }
    }

    private static int restingLayout(VkTexture texture) {
        int layout = texture.image.getCurrentLayout(0);
        return layout == VK_IMAGE_LAYOUT_UNDEFINED ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : layout;
    }

    @Override
    public void copyTextureToBuffer(GpuTexture source, GpuBuffer destination, long offset, Runnable onDone,
                                    Runnable onCancel, int x, int y, int width, int height) {
        if (!Renderer.isRecording()) {
            throw new IllegalStateException("Texture readback requires an active Vulkan frame");
        }
        VkTexture src = (VkTexture) source;
        VkReadbackBuffer dst = (VkReadbackBuffer) destination;
        VkGlFramebuffer previous = VkGlFramebuffer.getBoundFramebuffer();
        Renderer.Scissor scissor = Renderer.getScissor();
        Renderer renderer = Renderer.getInstance();
        renderer.endRenderPass();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
            int previousLayout = restingLayout(src);
            src.image.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);

            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
            region.bufferOffset(offset);
            region.imageSubresource().aspectMask(src.image.aspect).mipLevel(0).baseArrayLayer(0).layerCount(1);
            region.imageOffset().set(x, y, 0);
            region.imageExtent().set(width, height, 1);
            vkCmdCopyImageToBuffer(commandBuffer, src.image.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    dst.id(), region);
            VkBufferMemoryBarrier.Buffer barrier = VkBufferMemoryBarrier.calloc(1, stack)
                    .sType$Default().srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT)
                    .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .buffer(dst.id()).offset(offset).size((long) width * height * Integer.BYTES);
            vkCmdPipelineBarrier(commandBuffer, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                    0, null, barrier, null);

            src.image.transitionImageLayout(stack, commandBuffer, previousLayout);
            MemoryManager.getInstance().addSubmissionOp(renderer.getFrameSerial(), () -> {
                try {
                    if (this.closed) {
                        onCancel.run();
                    } else {
                        onDone.run();
                    }
                } finally {
                    dst.releaseIfClosed();
                }
            });
        } finally {
            VkRenderPassBackend.resume(previous);
            Renderer.restoreScissor(scissor);
        }
    }

    @Override
    public void writeToBuffer(GpuBuffer buffer, long offset, ByteBuffer data) {
        if (buffer instanceof VkReadbackBuffer readback) {
            readback.write(offset, data);
        } else {
            ((VkGpuBuffer) buffer).write(offset, data);
        }
    }

    VkCustomPipeline customPipeline(RenderPipeline pipeline) {
        return this.customPipelines.computeIfAbsent(pipeline.location(), ignored -> new VkCustomPipeline(pipeline));
    }

    @Override
    public void close() {
        this.closed = true;
        this.customPipelines.values().forEach(VkCustomPipeline::close);
        this.customPipelines.clear();
        this.targets.forEach(VkTarget::close);
        this.targets.clear();
    }

    private VkTarget target(VkTexture color, @Nullable VkTexture depth) {
        for (VkTarget target : this.targets) {
            if (target.color == color && target.depth == depth) {
                return target;
            }
        }
        VkTarget target = new VkTarget(color, depth);
        this.targets.add(target);
        return target;
    }

    void onTextureClosed(VkTexture texture) {
        this.targets.removeIf(target -> {
            if (target.uses(texture)) {
                target.close();
                return true;
            }
            return false;
        });
    }
}
