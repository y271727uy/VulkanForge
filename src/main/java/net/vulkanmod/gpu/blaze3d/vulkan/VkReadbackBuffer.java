package net.vulkanmod.gpu.blaze3d.vulkan;

import net.vulkanmod.gpu.blaze3d.buffers.GpuBuffer;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT;

final class VkReadbackBuffer extends GpuBuffer {
    private Buffer buffer;
    private boolean closed;

    VkReadbackBuffer(int usage, ByteBuffer source) {
        super(usage, source.remaining());
        this.buffer = new Buffer(VK_BUFFER_USAGE_TRANSFER_DST_BIT, MemoryTypes.HOST_MEM);
        this.buffer.createBuffer(source.remaining());
        this.write(0, source);
    }

    long id() {
        return this.buffer.getId();
    }

    void write(long offset, ByteBuffer data) {
        MemoryUtil.memByteBuffer(this.buffer.getDataPtr() + offset, data.remaining()).put(data.duplicate());
    }

    @Override
    protected void readBytes(long offset, ByteBuffer out) {
        out.put(MemoryUtil.memByteBuffer(this.buffer.getDataPtr() + offset, out.remaining()));
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        this.closed = true;
        this.releaseIfClosed();
    }

    void releaseIfClosed() {
        if (this.closed && !this.isReadbackPending() && this.buffer != null) {
            this.buffer.scheduleFree();
            this.buffer = null;
        }
    }
}
