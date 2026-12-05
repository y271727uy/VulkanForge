package net.vulkanmod.gpu.vulkan;

import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Device-local buffer with a host copy of its contents. A write updates the host copy; the next draw then moves
 * the buffer to a fresh device allocation and retires the old one once in-flight frames are done with it (as
 * VulkanMod's own VBOs do), so earlier draws keep their contents and nothing waits on the GPU. The host copy also
 * feeds VulkanMod's streamed path for pipelines that need expanded vertices.
 */
final class VkGpuBuffer extends GpuBuffer {
    private final int vkUsage;
    private ByteBuffer contents;
    private Buffer device;
    private boolean dirty = true;

    VkGpuBuffer(int usage, ByteBuffer source) {
        super(usage, source.remaining());
        int vkUsage = 0;
        if ((usage & USAGE_VERTEX) != 0) vkUsage |= VK_BUFFER_USAGE_VERTEX_BUFFER_BIT;
        if ((usage & USAGE_INDEX) != 0) vkUsage |= VK_BUFFER_USAGE_INDEX_BUFFER_BIT;
        this.vkUsage = vkUsage;
        this.contents = MemoryUtil.memAlloc(source.remaining());
        MemoryUtil.memCopy(source, this.contents);
    }

    void write(long offset, ByteBuffer data) {
        MemoryUtil.memCopy(MemoryUtil.memAddress(data), MemoryUtil.memAddress(this.contents) + offset, data.remaining());
        this.dirty = true;
    }

    /** The device buffer holding the current contents, uploading them first if they changed. */
    Buffer deviceBuffer() {
        if (this.dirty) {
            if (this.device != null) {
                this.device.scheduleFree();
            }
            int size = this.contents.capacity();
            Buffer buffer = new Buffer(this.vkUsage, MemoryTypes.GPU_MEM);
            buffer.createBuffer(size);
            buffer.copyBuffer(MemoryUtil.memSlice(this.contents, 0, size), size, 0);
            this.device = buffer;
            this.dirty = false;
        }
        return this.device;
    }

    ByteBuffer slice(int offset, int length) {
        return MemoryUtil.memSlice(this.contents, offset, length);
    }

    @Override
    public boolean isClosed() {
        return this.contents == null;
    }

    @Override
    public void close() {
        if (this.contents != null) {
            MemoryUtil.memFree(this.contents);
            this.contents = null;
            if (this.device != null) {
                this.device.scheduleFree();
                this.device = null;
            }
        }
    }
}
