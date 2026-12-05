package net.vulkanmod.gpu.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import net.vulkanmod.gpu.GpuBuffer;

final class GlBuffer extends GpuBuffer {
    final int id;
    private boolean closed;

    GlBuffer(int usage, long size, int id) {
        super(usage, size);
        this.id = id;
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
