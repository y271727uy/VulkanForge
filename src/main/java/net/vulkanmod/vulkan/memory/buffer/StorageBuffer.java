package net.vulkanmod.vulkan.memory.buffer;

import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryType;
import net.vulkanmod.vulkan.memory.MemoryTypes;

import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;

/** Host-visible storage buffer used by small internal dynamic-data paths. */
public final class StorageBuffer extends Buffer {
    public StorageBuffer(int size) {
        this(size, MemoryTypes.HOST_MEM);
    }

    public StorageBuffer(int size, MemoryType type) {
        super(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, type);
        this.createBuffer(size);
    }

    /**
     * Replaces the allocation while leaving descriptor ownership on this
     * object. The old allocation is retired through the normal GPU lifetime
     * queue, so in-flight descriptor reads cannot race the resize.
     */
    public void growSafely(int newSize) {
        if (newSize <= this.bufferSize) {
            return;
        }
        long oldId = this.id;
        long oldAllocation = this.allocation;
        this.createBuffer(newSize);
        this.usedBytes = 0L;
        this.offset = 0L;
        if (oldId != 0L) {
            MemoryManager memoryManager = MemoryManager.getInstance();
            Runnable retire = () -> MemoryManager.freeBuffer(oldId, oldAllocation);
            if (memoryManager != null) {
                memoryManager.addGpuRetirementOp(retire);
            } else {
                retire.run();
            }
        }
    }

    /** Invalidates the Java handle after an already-idle device resource reset. */
    public void invalidateAfterDeviceReset() {
        this.id = 0L;
        this.allocation = 0L;
        this.bufferSize = 0L;
        this.usedBytes = 0L;
        this.offset = 0L;
        this.dataPtr = 0L;
    }
}
