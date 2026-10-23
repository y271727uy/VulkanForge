package net.vulkanmod.api.gpu;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Immutable descriptor for a fixed-size, single-layer managed 2D image. */
public record GpuImageDescriptor(int width, int height, GpuImageFormat format,
                                 Set<GpuImageUsage> usage, String debugLabel) {
    public GpuImageDescriptor {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive");
        }
        Objects.requireNonNull(format, "format cannot be null");
        Objects.requireNonNull(usage, "usage cannot be null");
        EnumSet<GpuImageUsage> copy = EnumSet.noneOf(GpuImageUsage.class);
        copy.addAll(usage);
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("Image usage cannot be empty");
        }
        usage = Collections.unmodifiableSet(copy);
        debugLabel = debugLabel == null ? "" : debugLabel.trim();
    }

    public static GpuImageDescriptor rgba8(int width, int height, GpuImageUsage... usage) {
        Objects.requireNonNull(usage, "usage cannot be null");
        EnumSet<GpuImageUsage> values = EnumSet.noneOf(GpuImageUsage.class);
        Collections.addAll(values, usage);
        return new GpuImageDescriptor(width, height, GpuImageFormat.RGBA8_UNORM, values, "");
    }

    /** Exact source size required by the initial RGBA8 upload contract. */
    public long byteSize() {
        return Math.multiplyExact(Math.multiplyExact((long) width, height), 4L);
    }
}
