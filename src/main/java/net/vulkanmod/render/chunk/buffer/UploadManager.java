package net.vulkanmod.render.chunk.buffer;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.vulkanmod.vulkan.Synchronization;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.memory.buffer.StagingBuffer;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.queue.Queue;
import net.vulkanmod.vulkan.queue.TransferQueue;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBufferMemoryBarrier;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkMemoryBarrier;

import java.nio.ByteBuffer;

import static org.lwjgl.vulkan.VK10.*;

public class UploadManager {
    public static UploadManager INSTANCE;

    public static void createInstance() {
        INSTANCE = new UploadManager();
    }

    Queue queue = DeviceManager.getTransferQueue();
    CommandPool.CommandBuffer commandBuffer;

    LongOpenHashSet dstBuffers = new LongOpenHashSet();
    private final ObjectArrayList<Runnable> completionCallbacks = new ObjectArrayList<>();

    public boolean submitUploads() {
        if (this.commandBuffer == null)
            return false;

        this.queue.submitCommands(this.commandBuffer);

        Runnable completionCallback = null;
        if (!this.completionCallbacks.isEmpty()) {
            ObjectArrayList<Runnable> callbacks = this.completionCallbacks.clone();
            this.completionCallbacks.clear();
            completionCallback = () -> callbacks.forEach(Runnable::run);
        }

        Synchronization.INSTANCE.addCommandBuffer(this.commandBuffer, false, completionCallback);

        this.commandBuffer = null;
        this.dstBuffers.clear();
        return true;
    }

    public void addCompletionCallback(Runnable callback) {
        if (callback != null) {
            this.completionCallbacks.add(callback);
        }
    }

    public boolean hasPendingUploads() {
        return this.commandBuffer != null;
    }

    /** Fence for the currently recording transfer batch, for explicit upload readiness diagnostics. */
    public long pendingFence() {
        return this.commandBuffer == null ? 0L : this.commandBuffer.getFence();
    }

    public void recordUpload(Buffer buffer, long dstOffset, long bufferSize, ByteBuffer src) {
        StagingBuffer stagingBuffer = Vulkan.getStagingBuffer();
        stagingBuffer.copyBuffer((int) bufferSize, src);

        beginCommands();
        VkCommandBuffer commandBuffer = this.commandBuffer.getHandle();

        if (!this.dstBuffers.add(buffer.getId())) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VkMemoryBarrier.Buffer barrier = VkMemoryBarrier.calloc(1, stack);
                barrier.sType$Default();
                barrier.srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT);
                barrier.dstAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT);

                net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.BARRIERS);
                { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_BARRIER);
                try { vkCmdPipelineBarrier(commandBuffer,
                        VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
                        0,
                        barrier,
                        null,
                        null); }
                finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_BARRIER, commandStart); } }
            }

            this.dstBuffers.clear();
        }

        TransferQueue.uploadBufferCmd(commandBuffer, stagingBuffer.getId(), stagingBuffer.getOffset(), buffer.getId(), dstOffset, bufferSize);
    }

    public void copyBuffer(Buffer src, Buffer dst) {
        copyBuffer(src, 0, dst, 0, src.getBufferSize());
    }

    public void copyBuffer(Buffer src, long srcOffset, Buffer dst, long dstOffset, long size) {
        beginCommands();

        VkCommandBuffer commandBuffer = this.commandBuffer.getHandle();

        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkMemoryBarrier.Buffer barrier = VkMemoryBarrier.calloc(1, stack);
            barrier.sType$Default();

            VkBufferMemoryBarrier.Buffer bufferMemoryBarriers = VkBufferMemoryBarrier.calloc(1, stack);
            VkBufferMemoryBarrier bufferMemoryBarrier = bufferMemoryBarriers.get(0);
            bufferMemoryBarrier.sType$Default();
            bufferMemoryBarrier.buffer(src.getId());
            bufferMemoryBarrier.srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT);
            bufferMemoryBarrier.dstAccessMask(VK_ACCESS_TRANSFER_READ_BIT);
            bufferMemoryBarrier.size(VK_WHOLE_SIZE);

            net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.BARRIERS);
            { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_BARRIER);
            try { vkCmdPipelineBarrier(commandBuffer,
                    VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
                    0,
                    barrier,
                    bufferMemoryBarriers,
                    null); }
            finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_BARRIER, commandStart); } }
        }

        this.dstBuffers.add(dst.getId());

        TransferQueue.uploadBufferCmd(commandBuffer, src.getId(), srcOffset, dst.getId(), dstOffset, size);
    }

    public void syncUploads() {
        submitUploads();

        Synchronization.INSTANCE.waitFences();
    }

    private void beginCommands() {
        if (this.commandBuffer == null)
            this.commandBuffer = queue.beginCommands();
    }

}
