package net.vulkanmod.render.chunk.buffer;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;

/** Track ownership in element units, including the first allocation at offset zero. */
public final class AreaBuffer {
    public enum Usage { VERTEX, INDEX }
    public static final class Segment { int offset; }
    private final Set<Integer> live = new HashSet<>();
    private final int stride;
    private int bytes;

    public AreaBuffer(Usage usage, int initialSize, int stride) { this.stride = stride; }

    public Segment allocateSegment(int size) {
        Segment segment = new Segment();
        segment.offset = bytes;
        bytes += size;
        if (!live.add(segment.offset / stride)) throw new AssertionError("duplicate allocation");
        return segment;
    }

    public void upload(Segment segment, ByteBuffer source, int offset) {
        UploadManager.INSTANCE.record();
    }

    public void freeSegment(int offset) {
        if (offset != -1 && !live.remove(offset)) throw new AssertionError("invalid retirement " + offset);
    }

    public boolean owns(int offset) { return live.contains(offset); }
    public int count() { return live.size(); }
    public void freeBuffer() {}
}
