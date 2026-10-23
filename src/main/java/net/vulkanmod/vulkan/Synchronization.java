package net.vulkanmod.vulkan;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.util.VUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkDevice;

import java.nio.LongBuffer;

import static org.lwjgl.vulkan.VK10.*;

/***
 * Synchronization utility to sync in frame ops that need to be completed before executing main cmd buffer.
 */
public class Synchronization {
    private static final int ALLOCATION_SIZE = 50;

    public static final Synchronization INSTANCE = new Synchronization(ALLOCATION_SIZE);

    private final LongBuffer fences;
    private int idx = 0;

    private final ObjectArrayList<CommandPool.CommandBuffer> fenceCbs = new ObjectArrayList<>();
    private final ObjectArrayList<Runnable> fenceCallbacks = new ObjectArrayList<>();

    private final LongArrayList semaphores = new LongArrayList();
    private final ObjectArrayList<CommandPool.CommandBuffer> semaphoreCbs = new ObjectArrayList<>();

    Synchronization(int allocSize) {
        this.fences = MemoryUtil.memAllocLong(allocSize);
    }

    public void addCommandBuffer(CommandPool.CommandBuffer commandBuffer) {
        addCommandBuffer(commandBuffer, false);
    }

    public synchronized void addCommandBuffer(CommandPool.CommandBuffer commandBuffer, boolean useSemaphore) {
        addCommandBuffer(commandBuffer, useSemaphore, null);
    }

    public synchronized void addCommandBuffer(CommandPool.CommandBuffer commandBuffer, boolean useSemaphore, Runnable callback) {
        if (!useSemaphore) {
            this.addFence(commandBuffer.getFence());
            this.fenceCbs.add(commandBuffer);
            if (callback != null) {
                this.fenceCallbacks.add(callback);
            }
        }
        else {
            this.semaphores.add(commandBuffer.getSemaphore());
            this.semaphoreCbs.add(commandBuffer);
        }
    }

    /** Registers a completion callback for a semaphore-backed upload command without resetting its command buffer here. */
    public synchronized void addFenceCompletion(CommandPool.CommandBuffer commandBuffer, Runnable callback) {
        this.addFence(commandBuffer.getFence());
        if (callback != null) {
            this.fenceCallbacks.add(callback);
        }
    }

    public synchronized void addFence(long fence) {
        if (idx == ALLOCATION_SIZE)
            waitFences();

        fences.put(idx, fence);
        idx++;
    }

    public synchronized void waitFences() {
        if (idx == 0)
            return;

        VkDevice device = Vulkan.getVkDevice();

        fences.limit(idx);

        int waitResult = vkWaitForFences(device, fences, true, VUtil.UINT64_MAX);
        if (waitResult == VK_ERROR_DEVICE_LOST) {
            net.vulkanmod.internal.gpu.RayTracingManager.recordDeviceLost("synchronization-fence-wait");
            throw new RuntimeException("Synchronization fence wait failed: VK_ERROR_DEVICE_LOST");
        }

        this.fenceCbs.forEach(CommandPool.CommandBuffer::reset);
        this.fenceCbs.clear();
        this.fenceCallbacks.forEach(Runnable::run);
        this.fenceCallbacks.clear();

        fences.limit(ALLOCATION_SIZE);
        idx = 0;
    }

    public synchronized void addWaitSemaphore(long semaphore) {
        this.semaphores.add(semaphore);
    }

    public LongBuffer getWaitSemaphores(MemoryStack stack) {
        var buffer = stack.mallocLong(this.semaphores.size())
                          .put(this.semaphores.elements(), 0, this.semaphores.size());
        buffer.flip();

        this.semaphores.clear();
        return buffer;
    }

    public void scheduleCbReset() {
        final var frameSemaphoreCbs = this.semaphoreCbs.clone();
        MemoryManager.getInstance().addGpuRetirementOp(
                () -> {
                    frameSemaphoreCbs.forEach(CommandPool.CommandBuffer::reset);
                }
        );

        this.semaphoreCbs.clear();
    }

    public static void waitFence(long fence) {
        VkDevice device = Vulkan.getVkDevice();

        int waitResult = vkWaitForFences(device, fence, true, VUtil.UINT64_MAX);
        if (waitResult == VK_ERROR_DEVICE_LOST) {
            net.vulkanmod.internal.gpu.RayTracingManager.recordDeviceLost("single-fence-wait");
            throw new RuntimeException("Fence wait failed: VK_ERROR_DEVICE_LOST");
        }
    }

    public static boolean checkFenceStatus(long fence) {
        VkDevice device = Vulkan.getVkDevice();
        return vkGetFenceStatus(device, fence) == VK_SUCCESS;
    }

}
