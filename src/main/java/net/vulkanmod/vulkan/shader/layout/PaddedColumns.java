package net.vulkanmod.vulkan.shader.layout;

import net.vulkanmod.vulkan.util.MappedBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * A std140 field whose columns each start on a 16-byte boundary (mat2, and arrays of scalars, vectors
 * and matrices). The source is the tightly packed MC {@code Uniform} buffer. Columns the source does not
 * cover (a shorter "count" in the shader JSON) are zeroed instead of reading past its end.
 */
final class PaddedColumns extends Uniform {
    private static final int COLUMN_STRIDE = 16;

    PaddedColumns(Info info) {
        super(info);
    }

    @Override
    void update(long ptr) {
        if (this.values == null) {
            return;
        }
        MappedBuffer src = this.values.get();
        int rowBytes = this.info.paddedRows * 4;
        long sourceBytes = src.buffer.capacity();
        long copyStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.UNIFORM_COPY);
        try {
            for (int column = 0; column < this.info.paddedColumns; column++) {
                long sourceOffset = (long) column * rowBytes;
                long destination = ptr + this.offset + (long) column * COLUMN_STRIDE;
                if (sourceOffset + rowBytes <= sourceBytes) {
                    MemoryUtil.memCopy(src.ptr + sourceOffset, destination, rowBytes);
                } else {
                    MemoryUtil.memSet(destination, 0, rowBytes);
                }
            }
        } finally {
            net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.UNIFORM_COPY, copyStart);
        }
    }
}
