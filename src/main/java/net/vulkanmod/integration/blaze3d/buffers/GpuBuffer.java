package net.vulkanmod.integration.blaze3d.buffers;

import java.nio.ByteBuffer;

public abstract class GpuBuffer implements AutoCloseable {
    public static final int USAGE_MAP_READ = 1;
    public static final int USAGE_MAP_WRITE = 1 << 1;
    public static final int USAGE_VERTEX = 1 << 2;
    public static final int USAGE_INDEX = 1 << 3;
    public static final int USAGE_COPY_SRC = 1 << 4;
    public static final int USAGE_COPY_DST = 1 << 5;
    public static final int USAGE_UNIFORM = 1 << 6;
    public static final int USAGE_UNIFORM_TEXEL_BUFFER = 1 << 7;
    public static final int USAGE_HINT_CLIENT_STORAGE = 1 << 8;

    private final int usage;
    private final int size;

    protected GpuBuffer(int usage, int size) {
        this.usage = usage;
        this.size = size;
    }

    public int usage() {
        return this.usage;
    }

    public int size() {
        return this.size;
    }

    public GpuBufferSlice slice() {
        return new GpuBufferSlice(this, 0, this.size);
    }

    public abstract boolean isClosed();

    public interface MappedView extends AutoCloseable {
        ByteBuffer data();

        @Override
        void close();
    }
}


