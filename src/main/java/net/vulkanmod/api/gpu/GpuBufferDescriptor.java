package net.vulkanmod.api.gpu;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Immutable descriptor for a fixed-size managed GPU buffer. */
public record GpuBufferDescriptor(long size, Set<GpuBufferUsage> usage, String debugLabel) {
    public GpuBufferDescriptor {
        Objects.requireNonNull(usage, "usage cannot be null");
        EnumSet<GpuBufferUsage> copy = EnumSet.noneOf(GpuBufferUsage.class);
        copy.addAll(usage);
        usage = Collections.unmodifiableSet(copy);
        debugLabel = debugLabel == null ? "" : debugLabel.trim();
    }

    public static GpuBufferDescriptor of(long size, GpuBufferUsage... usage) {
        Objects.requireNonNull(usage, "usage cannot be null");
        EnumSet<GpuBufferUsage> values = EnumSet.noneOf(GpuBufferUsage.class);
        Collections.addAll(values, usage);
        return new GpuBufferDescriptor(size, values, "");
    }
}
