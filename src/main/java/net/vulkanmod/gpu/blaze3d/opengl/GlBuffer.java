package net.vulkanmod.gpu.blaze3d.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import net.vulkanmod.gpu.blaze3d.buffers.GpuBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

final class GlBuffer extends GpuBuffer {
    final int id;
    private boolean closed;

    GlBuffer(int usage, long size, int id) {
        super(usage, size);
        this.id = id;
    }

    @Override
    protected void readBytes(long offset, ByteBuffer out) {
        int previous = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        ByteBuffer target = out.isDirect() ? out : MemoryUtil.memAlloc(out.remaining());
        try {
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, this.id);
            GL15.glGetBufferSubData(GL21.GL_PIXEL_PACK_BUFFER, offset, target);
            if (target != out) {
                out.put(target);
            }
        } finally {
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previous);
            if (target != out) {
                MemoryUtil.memFree(target);
            }
        }
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            GlStateManager._glDeleteBuffers(this.id);
        }
    }
}
