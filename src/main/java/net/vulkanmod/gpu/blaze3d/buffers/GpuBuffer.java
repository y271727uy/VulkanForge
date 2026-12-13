package net.vulkanmod.gpu.blaze3d.buffers;

import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import net.vulkanmod.gpu.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import java.nio.ByteBuffer;

/**
 * A block of GPU-visible memory. Created and owned through {@link GpuDevice}; backends subclass it. Contents can
 * be replaced with {@link CommandEncoder#writeToBuffer} if the buffer has {@link #USAGE_COPY_DST}.
 */
public abstract class GpuBuffer implements net.vulkanmod.api.gpu.buffer.GpuBuffer {
    /** The implementation behind a public buffer; every buffer is one. */
    public static GpuBuffer of(net.vulkanmod.api.gpu.buffer.GpuBuffer buffer) {
        if (buffer == null || buffer instanceof GpuBuffer) {
            return (GpuBuffer) buffer;
        }
        throw new IllegalArgumentException("Not a VulkanMod GPU buffer: " + buffer);
    }

    private final int usage;
    private final long size;
    private boolean readbackPending;

    protected GpuBuffer(int usage, long size) {
        this.usage = usage;
        this.size = size;
    }

    public int usage() {
        return this.usage;
    }

    public long size() {
        return this.size;
    }

    /**
     * Copies bytes into {@code out} from its position to its limit without advancing it.
     * Call on the render thread, after any texture readback into this buffer completes.
     */
    public final void read(long offset, ByteBuffer out) {
        RenderSystem.assertOnRenderThread();
        if (this.isClosed() || (this.usage & USAGE_MAP_READ) == 0) {
            throw new IllegalStateException("Reading requires an open USAGE_MAP_READ buffer");
        }
        this.checkNoPendingReadback();
        if (offset < 0 || offset > this.size - out.remaining()) {
            throw new IllegalArgumentException("Read range is outside the buffer");
        }
        if (out.isReadOnly()) {
            throw new IllegalArgumentException("Read destination is read-only");
        }
        if (out.hasRemaining()) {
            this.readBytes(offset, out.slice());
        }
    }

    protected void readBytes(long offset, ByteBuffer out) {
        throw new UnsupportedOperationException("Buffer does not support readback");
    }

    protected final boolean isReadbackPending() {
        return this.readbackPending;
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public final void checkNoPendingReadback() {
        if (this.readbackPending) {
            throw new IllegalStateException("Buffer already has a pending texture readback");
        }
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public final void beginReadback() {
        this.readbackPending = true;
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public final void finishReadback() {
        this.readbackPending = false;
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public final void notifyReadback(Runnable callback) {
        this.finishReadback();
        try {
            callback.run();
        } catch (RuntimeException exception) {
            LogUtils.getLogger().error("GPU texture readback callback failed", exception);
        }
    }

    public abstract boolean isClosed();

    @Override
    public abstract void close();
}
