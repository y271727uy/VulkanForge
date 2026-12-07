package net.vulkanmod.vulkan.texture;

import net.vulkanmod.dev.PerformanceProbe;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.util.VUtil;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

public abstract class ImageUtil {

    public static void copyBufferToImageCmd(MemoryStack stack, VkCommandBuffer commandBuffer, long buffer,
                                            long image, int arrayLayer,
                                            int mipLevel, int width, int height, int xOffset, int yOffset,
                                            int bufferOffset, int bufferRowLenght, int bufferImageHeight) {
        VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
        region.bufferOffset(bufferOffset);
        region.bufferRowLength(bufferRowLenght);
        region.bufferImageHeight(bufferImageHeight);
        region.imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT);
        region.imageSubresource().mipLevel(mipLevel);
        region.imageSubresource().baseArrayLayer(arrayLayer);
        region.imageSubresource().layerCount(1);
        region.imageOffset().set(xOffset, yOffset, 0);
        region.imageExtent(VkExtent3D.calloc(stack).set(width, height, 1));

        vkCmdCopyBufferToImage(commandBuffer, buffer, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
    }

    public static void downloadTexture(VulkanImage image, long ptr) {
        downloadRegion(image, 0, 0, 0, image.width, image.height, ptr);
    }

    /** Copies a region of one mip level to {@code ptr} as tightly packed rows, waiting for the copy. */
    public static void downloadRegion(VulkanImage image, int mipLevel, int x, int y, int width, int height, long ptr) {
        try (MemoryStack stack = stackPush()) {
            int prevLayout = image.getCurrentLayout(mipLevel);
            if (prevLayout == VK_IMAGE_LAYOUT_UNDEFINED) {
                prevLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
            }
            CommandPool.CommandBuffer commandBuffer = DeviceManager.getGraphicsQueue().beginCommands();
            image.transitionImageLayout(stack, commandBuffer.getHandle(), mipLevel, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);

            long imageSize = (long) width * height * image.formatSize;

            LongBuffer pStagingBuffer = stack.mallocLong(1);
            PointerBuffer pStagingAllocation = stack.pointers(0L);
            MemoryManager.getInstance().createBuffer(imageSize, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                                                     VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                                                     pStagingBuffer, pStagingAllocation);

            copyImageToBufferCmd(stack, commandBuffer.getHandle(), pStagingBuffer.get(0), image.getId(), mipLevel, width,
                              height, x, y, 0, 0, 0);
            image.transitionImageLayout(stack, commandBuffer.getHandle(), mipLevel, prevLayout);

            long fence = DeviceManager.getGraphicsQueue().submitCommands(commandBuffer);
            vkWaitForFences(DeviceManager.vkDevice, fence, true, VUtil.UINT64_MAX);

            MemoryManager.MapAndCopy(pStagingAllocation.get(0),
                                     (data) -> VUtil.memcpy(data.getByteBuffer(0, (int) imageSize), ptr));

            MemoryManager.freeBuffer(pStagingBuffer.get(0), pStagingAllocation.get(0));
        }
    }

    /**
     * Synchronous depth-aspect-only copy. Caller must first submit all rendering that writes this image.
     * Combined depth/stencil formats copy only the depth plane (D32 -> 4 bytes, D24 -> 4, D16 -> 2).
     * Coordinates are Vulkan image coordinates, not GL coordinates. No renderer/pass is started here.
     */
    public static java.nio.ByteBuffer downloadDepthPixel(VulkanImage image, int x, int y) {
        if (image == null || (image.aspect & VK_IMAGE_ASPECT_DEPTH_BIT) == 0)
            throw new IllegalArgumentException("A real depth image is required");
        if ((image.usage & VK_IMAGE_USAGE_TRANSFER_SRC_BIT) == 0)
            throw new IllegalStateException("Depth image lacks TRANSFER_SRC usage: " + image.name);
        if (x < 0 || y < 0 || x >= image.width || y >= image.height)
            throw new IndexOutOfBoundsException("Depth pixel is outside the image");
        int bytes = switch (image.format) {
            case VK_FORMAT_D32_SFLOAT, VK_FORMAT_D32_SFLOAT_S8_UINT, VK_FORMAT_D24_UNORM_S8_UINT -> 4;
            case VK_FORMAT_D16_UNORM -> 2;
            default -> throw new UnsupportedOperationException("Unsupported depth copy format: " + image.format);
        };
        int previousLayout = image.getCurrentLayout(0);
        if (previousLayout == VK_IMAGE_LAYOUT_UNDEFINED)
            throw new IllegalStateException("Cannot read undefined depth image contents");
        long buffer = 0L;
        long allocation = 0L;
        CommandPool.CommandBuffer commands = null;
        boolean submitted = false;
        boolean completed = false;
        try (MemoryStack stack = stackPush()) {
            LongBuffer pBuffer = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.mallocPointer(1);
            MemoryManager.getInstance().createBuffer(bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                    VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, pBuffer, pAllocation);
            buffer = pBuffer.get(0);
            allocation = pAllocation.get(0);
            commands = DeviceManager.getGraphicsQueue().beginCommands();
            VkCommandBuffer commandBuffer = commands.getHandle();
            // Combined depth/stencil layout transitions cover both aspects, while the copy covers DEPTH only.
            image.transitionImageLayout(stack, commandBuffer, 0, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
            region.bufferOffset(0).bufferRowLength(0).bufferImageHeight(0);
            region.imageSubresource().aspectMask(VK_IMAGE_ASPECT_DEPTH_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1);
            region.imageOffset().set(x, y, 0);
            region.imageExtent().set(1, 1, 1);
            vkCmdCopyImageToBuffer(commandBuffer, image.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, buffer, region);
            VkBufferMemoryBarrier.Buffer hostBarrier = VkBufferMemoryBarrier.calloc(1, stack);
            hostBarrier.sType$Default().srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT)
                    .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                    .buffer(buffer).offset(0).size(bytes);
            vkCmdPipelineBarrier(commandBuffer, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT,
                    0, null, hostBarrier, null);
            image.transitionImageLayout(stack, commandBuffer, 0, previousLayout);
            checkDepthResult(vkEndCommandBuffer(commandBuffer), "end depth copy command buffer");
            checkDepthResult(vkResetFences(DeviceManager.vkDevice, commands.getFence()), "reset depth copy fence");
            VkSubmitInfo submit = VkSubmitInfo.calloc(stack).sType$Default().pCommandBuffers(stack.pointers(commandBuffer));
            checkDepthResult(vkQueueSubmit(DeviceManager.getGraphicsQueue().vkQueue(), submit, commands.getFence()),
                    "submit depth copy");
            submitted = true;
            checkDepthResult(vkWaitForFences(DeviceManager.vkDevice, commands.getFence(), true, VUtil.UINT64_MAX),
                    "wait depth copy fence");
            completed = true;
            PointerBuffer mapped = stack.mallocPointer(1);
            checkDepthResult(org.lwjgl.util.vma.Vma.vmaMapMemory(net.vulkanmod.vulkan.Vulkan.getAllocator(), allocation, mapped),
                    "map depth staging");
            try {
                java.nio.ByteBuffer result = java.nio.ByteBuffer.allocate(bytes).order(java.nio.ByteOrder.nativeOrder());
                result.put(org.lwjgl.system.MemoryUtil.memByteBuffer(mapped.get(0), bytes)).flip();
                return result;
            } finally {
                org.lwjgl.util.vma.Vma.vmaUnmapMemory(net.vulkanmod.vulkan.Vulkan.getAllocator(), allocation);
            }
        } finally {
            // Never free a staging allocation or recycle a command buffer while a submitted copy may still use it.
            // A failed fence wait is fatal; retain those resources for device teardown rather than use-after-free.
            if (!submitted || completed) {
                if (buffer != 0L) MemoryManager.freeBuffer(buffer, allocation);
                if (commands != null) {
                    vkResetCommandBuffer(commands.getHandle(), 0);
                    commands.reset();
                }
            }
        }
    }

    private static void checkDepthResult(int result, String operation) {
        if (result != VK_SUCCESS) throw new IllegalStateException(operation + " failed with VkResult " + result);
    }

    public static void copyImageToBuffer(VulkanImage image, Buffer buffer, int mipLevel,
                                         int width, int height, int xOffset, int yOffset,
                                         int bufferOffset, int bufferRowLength, int bufferImageHeight) {
        try (MemoryStack stack = stackPush()) {
            int prevLayout = image.getCurrentLayout(mipLevel);
            CommandPool.CommandBuffer commandBuffer = DeviceManager.getGraphicsQueue().beginCommands();
            image.transitionImageLayout(stack, commandBuffer.getHandle(), mipLevel, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);

            copyImageToBufferCmd(stack, commandBuffer.getHandle(), buffer.getId(), image.getId(), mipLevel, width,
                                 height, xOffset, yOffset, bufferOffset, bufferRowLength, bufferImageHeight);
            image.transitionImageLayout(stack, commandBuffer.getHandle(), mipLevel, prevLayout);

            long fence = DeviceManager.getGraphicsQueue().submitCommands(commandBuffer);
            vkWaitForFences(DeviceManager.vkDevice, fence, true, VUtil.UINT64_MAX);
        }
    }

    public static void copyImageToBufferCmd(MemoryStack stack, VkCommandBuffer commandBuffer, long buffer, long image,
                                            int mipLevel, int width, int height, int xOffset, int yOffset, int bufferOffset,
                                            int bufferRowLength, int bufferImageHeight) {
        VkBufferImageCopy.Buffer region = VkBufferImageCopy.calloc(1, stack);
        region.bufferOffset(bufferOffset);
        region.bufferRowLength(bufferRowLength);
        region.bufferImageHeight(bufferImageHeight);
        region.imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT);
        region.imageSubresource().mipLevel(mipLevel);
        region.imageSubresource().baseArrayLayer(0);
        region.imageSubresource().layerCount(1);
        region.imageOffset().set(xOffset, yOffset, 0);
        region.imageExtent().set(width, height, 1);

        vkCmdCopyImageToBuffer(commandBuffer, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, buffer, region);
    }

    public static void copyImage(VulkanImage srcImage, VulkanImage dstImage, int mipLevel,
                                 int dstX, int dstY, int srcX, int srcY, int width, int height) {
        copyImage(srcImage, dstImage, mipLevel, mipLevel, dstX, dstY, srcX, srcY, width, height);
    }

    public static void copyImage(VulkanImage srcImage, VulkanImage dstImage, int srcMipLevel, int dstMipLevel,
                                 int dstX, int dstY, int srcX, int srcY, int width, int height) {
        try (MemoryStack stack = stackPush()) {
            int srcPrevLayout = srcImage.getCurrentLayout(srcMipLevel);
            int dstPrevLayout = dstImage.getCurrentLayout(dstMipLevel);

            CommandPool.CommandBuffer commandBuffer = DeviceManager.getGraphicsQueue().beginCommands();
            VkCommandBuffer vkCommandBuffer = commandBuffer.getHandle();

            srcImage.transitionImageLayout(stack, vkCommandBuffer, srcMipLevel, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
            dstImage.transitionImageLayout(stack, vkCommandBuffer, dstMipLevel, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);

            VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
            region.srcSubresource()
                  .aspectMask(srcImage.aspect)
                  .mipLevel(srcMipLevel)
                  .baseArrayLayer(0)
                  .layerCount(1);
            region.srcOffset().set(srcX, srcY, 0);

            region.dstSubresource()
                  .aspectMask(dstImage.aspect)
                  .mipLevel(dstMipLevel)
                  .baseArrayLayer(0)
                  .layerCount(1);
            region.dstOffset().set(dstX, dstY, 0);
            region.extent().set(width, height, 1);

            net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.COPIES);
            vkCmdCopyImage(vkCommandBuffer,
                           srcImage.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                           dstImage.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                           region);

            srcImage.transitionImageLayout(stack, vkCommandBuffer, srcMipLevel,
                    srcPrevLayout == VK_IMAGE_LAYOUT_UNDEFINED ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : srcPrevLayout);
            dstImage.transitionImageLayout(stack, vkCommandBuffer, dstMipLevel,
                    dstPrevLayout == VK_IMAGE_LAYOUT_UNDEFINED ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : dstPrevLayout);

            long fence = DeviceManager.getGraphicsQueue().submitCommands(commandBuffer);
            vkWaitForFences(DeviceManager.vkDevice, fence, true, VUtil.UINT64_MAX);
        }
    }

    public static void blitFramebuffer(VulkanImage dstImage, int srcX0, int srcY0, int srcX1, int srcY1, int dstX0, int dstY0, int dstX1, int dstY1) {
        try (MemoryStack stack = stackPush()) {

            VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();

            Renderer.getInstance().endRenderPass(commandBuffer);

            dstImage.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);

            // NOTE: source image selection is still hardcoded here
            VulkanImage srcImage = Renderer.getInstance().getSwapChain().getColorAttachment();

            srcImage.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);

            VkImageBlit.Buffer blit = VkImageBlit.calloc(1, stack);
            blit.srcOffsets(0, VkOffset3D.calloc(stack).set(0, 0, 0));
            blit.srcOffsets(1, VkOffset3D.calloc(stack).set(srcImage.width, srcImage.height, 1));
            blit.srcSubresource()
                .aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
                .mipLevel(0)
                .baseArrayLayer(0)
                .layerCount(1);

            blit.dstOffsets(0, VkOffset3D.calloc(stack).set(0, 0, 0));
            blit.dstOffsets(1, VkOffset3D.calloc(stack).set(dstImage.width, dstImage.height, 1));
            blit.dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0)
                .layerCount(1);

            net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.BLITS);
            vkCmdBlitImage(commandBuffer, srcImage.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                           dstImage.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, blit, VK_FILTER_LINEAR);

            dstImage.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);

            Renderer.getInstance().getMainPass().rebindMainTarget();

        }
    }

    public static void generateMipmaps(VulkanImage image) {
        try (MemoryStack stack = stackPush()) {
            CommandPool.CommandBuffer commandBuffer = DeviceManager.getGraphicsQueue().beginCommands();
            generateMipmapsCmd(stack, commandBuffer.getHandle(), image);
            long fence = DeviceManager.getGraphicsQueue().submitCommands(commandBuffer);
            vkWaitForFences(DeviceManager.vkDevice, fence, true, VUtil.UINT64_MAX);
        }
    }

    public static void generateMipmapsCmd(MemoryStack stack, VkCommandBuffer commandBuffer, VulkanImage image) {
        long perfStart = PerformanceProbe.start(PerformanceProbe.Cpu.COPY_SETUP);
        int perfGpu = PerformanceProbe.gpuStart(PerformanceProbe.ENABLED && PerformanceProbe.DETAIL ? "mipmaps_" + image.name : "");
        try {

        boolean depthStencil = (image.aspect & (VK_IMAGE_ASPECT_DEPTH_BIT | VK_IMAGE_ASPECT_STENCIL_BIT)) != 0;
        int sampledLayout = depthStencil ? VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL
                : VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        // Vulkan depth/stencil blits require nearest filtering, independently of the sampling filter.
        int blitFilter = depthStencil ? VK_FILTER_NEAREST : VK_FILTER_LINEAR;
        if (image.mipLevels <= 1) {
            image.transitionImageLayout(stack, commandBuffer, sampledLayout);
            return;
        }

        image.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);

        for (int level = 1; level < image.mipLevels; level++) {
            int previousLevel = level - 1;
            image.transitionImageLayout(stack, commandBuffer, previousLevel, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);

            VkImageBlit.Buffer blit = VkImageBlit.calloc(1, stack);
            blit.srcOffsets(0, VkOffset3D.calloc(stack).set(0, 0, 0));
            blit.srcOffsets(1, VkOffset3D.calloc(stack).set(
                    Math.max(1, image.width >> previousLevel),
                    Math.max(1, image.height >> previousLevel), 1));
            blit.srcSubresource()
                    .aspectMask(image.aspect)
                    .mipLevel(previousLevel)
                    .baseArrayLayer(0)
                    .layerCount(1);

            blit.dstOffsets(0, VkOffset3D.calloc(stack).set(0, 0, 0));
            blit.dstOffsets(1, VkOffset3D.calloc(stack).set(
                    Math.max(1, image.width >> level),
                    Math.max(1, image.height >> level), 1));
            blit.dstSubresource()
                    .aspectMask(image.aspect)
                    .mipLevel(level)
                    .baseArrayLayer(0)
                    .layerCount(1);

            net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.BLITS);
            vkCmdBlitImage(commandBuffer, image.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    image.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, blit, blitFilter);
        }

        image.transitionImageLayout(stack, commandBuffer, sampledLayout);
    
        } finally {
            PerformanceProbe.stop(PerformanceProbe.Cpu.COPY_SETUP, perfStart);
            PerformanceProbe.gpuStop(perfGpu);
        }
    }

}
