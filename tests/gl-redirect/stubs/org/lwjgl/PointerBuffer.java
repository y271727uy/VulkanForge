package org.lwjgl;

/** Identity-only fixture for dispatch argument preservation; never supplies native buffer semantics. */
public final class PointerBuffer {
    private PointerBuffer() { }
    public static PointerBuffer allocateDirect(int capacity) {
        if (capacity < 0) throw new IllegalArgumentException("negative capacity");
        return new PointerBuffer();
    }
}
