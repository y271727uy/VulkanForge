package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Device copy of a GL buffer store whose contents stay the same between frames, so draws can bind it directly.
 * <p>
 * GL buffer stores live in host memory ({@link VkGlBuffer}). A store is only copied once it went unchanged for a few
 * frames; one that keeps changing after being copied has to stay unchanged for longer each time, so streamed buffers
 * keep using the per-draw path. A copy is never overwritten: a change retires it, and frames in flight keep reading
 * the contents they were recorded with. Render thread only.
 */
public final class GlStaticBuffer {
    private static final int MAX_REQUIRED_FRAMES = 64, MAX_RANGES = 4096;
    /** Larger stores would not fit the staging buffer (64 MiB); they are read from host memory instead. */
    private static final int MAX_STAGED_BYTES = 32 * 1024 * 1024;
    private static final Set<GlStaticBuffer> LIVE = Collections.newSetFromMap(new IdentityHashMap<>());

    private record IndexRange(long offset, int count, int bytes) { }

    private final VkGlBuffer store;
    private final Map<IndexRange, Long> maxIndices = new HashMap<>();
    private Buffer device;
    private long generation = Long.MIN_VALUE, unchangedSince;
    private int requiredFrames = 1;

    public GlStaticBuffer(VkGlBuffer store) { this.store = store; }

    /** Whether draws may use {@link #device()} now; also notes whether the store changed since the last draw. */
    boolean stable() {
        long serial = Renderer.getInstance().getFrameSerial(), current = store.contentGeneration();
        if (current != generation) {
            release();
            generation = current;
            unchangedSince = serial;
            return false;
        }
        return store.byteSize() > 0 && (device != null || serial - unchangedSince >= requiredFrames);
    }

    /** The copy of the current contents, uploading them on first use. Only valid after {@link #stable()}. */
    Buffer device() {
        if (device == null) {
            int size = store.byteSize();
            ByteBuffer source = store.vertexView(0, size);
            Buffer buffer = new Buffer(VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT,
                    size <= MAX_STAGED_BYTES ? MemoryTypes.GPU_MEM : MemoryTypes.HOST_MEM);
            buffer.createBuffer(size);
            device = buffer;
            LIVE.add(this);
            buffer.copyBuffer(source, size, 0);
        }
        return device;
    }

    /** Largest unsigned 16 or 32 bit index of a range inside the store. Only valid after {@link #stable()}. */
    long maxIndex(long offset, int count, int bytes) {
        IndexRange range = new IndexRange(offset, count, bytes);
        Long known = maxIndices.get(range);
        if (known != null) return known;
        long address = MemoryUtil.memAddress(store.vertexView(offset, (long) count * bytes)), max = 0;
        if (bytes == 2) for (int i = 0; i < count; i++) max = Math.max(max, Short.toUnsignedInt(MemoryUtil.memGetShort(address + i * 2L)));
        else for (int i = 0; i < count; i++) max = Math.max(max, Integer.toUnsignedLong(MemoryUtil.memGetInt(address + i * 4L)));
        if (maxIndices.size() >= MAX_RANGES) maxIndices.clear();
        maxIndices.put(range, max);
        return max;
    }

    /** The store changed or is gone: drop the copy once the frames that may read it have completed. */
    public void release() {
        maxIndices.clear();
        if (device == null) return;
        device.scheduleFree();
        device = null;
        LIVE.remove(this);
        requiredFrames = Math.min(requiredFrames * 2, MAX_REQUIRED_FRAMES);
    }

    /** Device teardown. */
    public static void destroy() {
        for (GlStaticBuffer buffer : LIVE.toArray(GlStaticBuffer[]::new)) buffer.release();
    }
}
