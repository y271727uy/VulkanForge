package net.vulkanmod.gpu;

/**
 * A block of GPU-visible memory. Created and owned through {@link GpuDevice}; backends subclass it. Contents can
 * be replaced with {@link CommandEncoder#writeToBuffer} if the buffer has {@link #USAGE_COPY_DST}.
 */
public abstract class GpuBuffer implements AutoCloseable {
    public static final int USAGE_VERTEX = 1;
    public static final int USAGE_INDEX = 1 << 1;
    public static final int USAGE_COPY_DST = 1 << 2;

    private final int usage;
    private final long size;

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

    public abstract boolean isClosed();

    @Override
    public abstract void close();
}
