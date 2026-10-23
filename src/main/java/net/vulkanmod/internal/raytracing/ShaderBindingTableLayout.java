package net.vulkanmod.internal.raytracing;

/** Pure byte layout for one raygen, one miss, and one triangle-hit record. */
public final class ShaderBindingTableLayout {
    private ShaderBindingTableLayout() {
    }

    public record Region(long offset, long stride, long size) {
    }

    public record Layout(Region raygen, Region miss, Region triangleHit, long totalSize) {
    }

    public static Layout calculate(long handleSize, long handleAlignment, long baseAlignment) {
        if (handleSize <= 0 || handleAlignment <= 0 || baseAlignment <= 0) {
            throw new IllegalArgumentException("SBT sizes and alignments must be positive");
        }

        try {
            long stride = alignUp(handleSize, handleAlignment);
            Region raygen = new Region(alignUp(0, baseAlignment), stride, stride);
            long raygenEnd = Math.addExact(raygen.offset(), raygen.size());
            Region miss = new Region(alignUp(raygenEnd, baseAlignment), stride, stride);
            long missEnd = Math.addExact(miss.offset(), miss.size());
            Region triangleHit = new Region(alignUp(missEnd, baseAlignment), stride, stride);
            long totalSize = Math.addExact(triangleHit.offset(), triangleHit.size());
            return new Layout(raygen, miss, triangleHit, totalSize);
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("SBT layout exceeds the signed long range", overflow);
        }
    }

    private static long alignUp(long value, long alignment) {
        long remainder = value % alignment;
        return remainder == 0 ? value : Math.addExact(value, alignment - remainder);
    }
}
