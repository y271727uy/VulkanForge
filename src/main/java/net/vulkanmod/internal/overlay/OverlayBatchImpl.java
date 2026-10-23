package net.vulkanmod.internal.overlay;

import net.vulkanmod.api.gpu.ManagedGpuImage;
import net.vulkanmod.api.overlay.OverlayBatch;
import net.vulkanmod.api.overlay.OverlayBatchDescriptor;
import net.vulkanmod.api.overlay.OverlayInstanceLayout;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** CPU payload and lifetime half of one owner-bound overlay batch. */
final class OverlayBatchImpl implements OverlayBatch {
    private final OverlayManager manager;
    private final String ownerId;
    private final ManagedGpuImage texture;
    private final int maxInstances;
    private final String debugLabel;
    private final List<Slot> slots = new ArrayList<>();
    private Slot pending;
    private Slot active;
    private volatile boolean closed;
    private long generation;
    private long nativeAllocationCount;
    private long nativeGrowthCount;

    OverlayBatchImpl(OverlayManager manager, String ownerId, OverlayBatchDescriptor descriptor) {
        this.manager = manager;
        this.ownerId = ownerId;
        this.texture = descriptor.texture();
        this.maxInstances = descriptor.maxInstances();
        this.debugLabel = descriptor.debugLabel();
    }

    @Override
    public int instanceStride() {
        return OverlayInstanceLayout.STRIDE_BYTES;
    }

    @Override
    public int maxInstances() {
        return maxInstances;
    }

    @Override
    public ManagedGpuImage texture() {
        return texture;
    }

    @Override
    public void updateInstances(ByteBuffer source, int instanceCount) {
        if (source == null) {
            throw new IllegalArgumentException("Overlay instance source cannot be null");
        }
        if (instanceCount < 0 || instanceCount > maxInstances) {
            throw new IllegalArgumentException("Overlay instance count exceeds batch capacity " + maxInstances);
        }
        int expected = OverlayInstanceLayout.byteSize(instanceCount);
        if (source.remaining() != expected) {
            throw new IllegalArgumentException(
                    "Overlay instance payload requires exactly " + expected + " bytes, got " + source.remaining());
        }
        Slot slot;
        long writeGeneration;
        synchronized (this) {
            if (closed) {
                throw new IllegalStateException("Overlay batch is closed: " + debugLabel);
            }
            slot = acquireWritableSlot(expected);
            slot.writing = true;
            writeGeneration = generation;
        }

        try {
            slot.ensureCapacity(expected, this);
            ByteBuffer destination = slot.bytes;
            destination.clear();
            destination.put(source.duplicate()).flip();
        } catch (Throwable failure) {
            synchronized (this) {
                slot.writing = false;
                retire(slot);
            }
            throw failure;
        }

        synchronized (this) {
            slot.writing = false;
            if (closed || writeGeneration != generation) {
                retire(slot);
                if (closed) {
                    throw new IllegalStateException("Overlay batch is closed: " + debugLabel);
                }
                return;
            }
            retire(pending);
            pending = slot;
            slot.retired = false;
            slot.instanceCount = instanceCount;
        }
    }

    @Override
    public void clearInstances() {
        synchronized (this) {
            generation++;
            retire(pending);
            retire(active);
            pending = null;
            active = null;
        }
    }

    synchronized Payload acquirePayload() {
        if (closed) {
            return null;
        }
        if (pending != null) {
            retire(active);
            active = pending;
            pending = null;
            active.retired = false;
        }
        return active == null ? null : new Payload(active);
    }

    void releasePayload(Payload payload) {
        if (payload != null) {
            payload.release();
        }
    }

    String ownerId() {
        return ownerId;
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            generation++;
            retire(pending);
            retire(active);
            pending = null;
            active = null;
            for (Slot slot : slots) {
                slot.retired = true;
                slot.freeIfClosedAndUnused();
            }
        }
        manager.closeBatch(this);
    }

    boolean isClosed() {
        return closed;
    }

    synchronized long nativeAllocationCount() {
        return nativeAllocationCount;
    }

    synchronized long nativeGrowthCount() {
        return nativeGrowthCount;
    }

    private Slot acquireWritableSlot(int requiredBytes) {
        Slot smaller = null;
        for (Slot slot : slots) {
            if (slot == active || slot == pending || slot.writing || slot.references != 0 || slot.freed) {
                continue;
            }
            if (slot.capacityBytes >= requiredBytes) {
                slot.retired = false;
                return slot;
            }
            if (smaller == null || slot.capacityBytes > smaller.capacityBytes) {
                smaller = slot;
            }
        }
        if (smaller != null) {
            smaller.retired = false;
            return smaller;
        }
        int largestCapacity = 0;
        for (Slot slot : slots) {
            largestCapacity = Math.max(largestCapacity, slot.capacityBytes);
        }
        if (requiredBytes > largestCapacity) {
            nativeGrowthCount++;
        }
        Slot created = new Slot(this, requiredBytes);
        slots.add(created);
        nativeAllocationCount++;
        return created;
    }

    private synchronized void recordGrowth() {
        nativeGrowthCount++;
    }

    private void retire(Slot slot) {
        if (slot != null) {
            slot.retired = true;
            slot.freeIfClosedAndUnused();
        }
    }

    final class Payload {
        private final Slot slot;
        private boolean released;

        private Payload(Slot slot) {
            this.slot = slot;
            slot.references++;
        }

        ByteBuffer bytes() {
            return slot.bytes;
        }

        int instanceCount() {
            return slot.instanceCount;
        }

        synchronized void retain() {
            if (released) {
                throw new IllegalStateException("Released overlay payload was retained");
            }
            synchronized (OverlayBatchImpl.this) {
                if (slot.freed) {
                    throw new IllegalStateException("Freed overlay payload was retained");
                }
                slot.references++;
            }
        }

        synchronized void release() {
            if (released) {
                throw new IllegalStateException("Overlay payload released more than acquired");
            }
            released = true;
            synchronized (OverlayBatchImpl.this) {
                if (slot.references <= 0) {
                    throw new IllegalStateException("Overlay payload reference count underflow");
                }
                slot.references--;
                slot.freeIfClosedAndUnused();
            }
        }
    }

    private static final class Slot {
        private final OverlayBatchImpl owner;
        private ByteBuffer bytes;
        private int capacityBytes;
        private int instanceCount;
        private int references;
        private boolean writing;
        private boolean retired = true;
        private boolean freed;

        private Slot(OverlayBatchImpl owner, int capacityBytes) {
            this.owner = owner;
            this.bytes = MemoryUtil.memAlloc(capacityBytes);
            this.capacityBytes = capacityBytes;
        }

        private void ensureCapacity(int requiredBytes, OverlayBatchImpl owner) {
            if (capacityBytes >= requiredBytes) {
                return;
            }
            ByteBuffer replacement = MemoryUtil.memAlloc(requiredBytes);
            ByteBuffer previous = bytes;
            bytes = replacement;
            capacityBytes = requiredBytes;
            MemoryUtil.memFree(previous);
            owner.recordGrowth();
        }

        private void freeIfClosedAndUnused() {
            if (owner.closed && retired && !writing && references == 0 && !freed) {
                MemoryUtil.memFree(bytes);
                freed = true;
                bytes = null;
            }
        }
    }
}
