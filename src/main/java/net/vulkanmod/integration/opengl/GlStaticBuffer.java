package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.device.DeviceManager;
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
 * GL buffer stores live in host memory ({@link VkGlBuffer}). A store specified for static drawing is copied by its first
 * draw, others once they went unchanged for a frame. A store that changes again soon after being copied has to stay
 * unchanged for longer each time, so streamed buffers keep using the per-draw path; one whose copy served for a while
 * starts over, so occasional updates cost one upload each. A copy is never overwritten: a change retires it, and frames in flight keep reading
 * the contents they were recorded with. Render thread only.
 */
public final class GlStaticBuffer {
    private static final int MAX_REQUIRED_FRAMES = 64, WORTHWHILE_FRAMES = 8, MAX_RANGES = 4096, INDEX_BLOCK = 1024;
    /** Larger stores would not fit the staging buffer (64 MiB); they are read from host memory instead. */
    private static final int MAX_STAGED_BYTES = 32 * 1024 * 1024;
    private static final Set<GlStaticBuffer> LIVE = Collections.newSetFromMap(new IdentityHashMap<>());

    private record IndexStart(long offset, int bytes) { }

    private final VkGlBuffer store;
    private final Map<IndexStart, long[]> maxIndices = new HashMap<>();
    private Buffer device;
    private long generation = Long.MIN_VALUE, unchangedSince, copiedAt;
    /** Frames the store must stay unchanged before it is copied; 0 leaves it to the store's usage hint. */
    private int requiredFrames;

    public GlStaticBuffer(VkGlBuffer store) { this.store = store; }

    /** Whether draws may use {@link #device()} now; also notes whether the store changed since the last draw. */
    boolean stable() {
        long serial = Renderer.getInstance().getFrameSerial(), current = store.contentGeneration();
        if (current != generation) {
            release();
            generation = current;
            unchangedSince = serial;
        }
        int required = requiredFrames > 0 ? requiredFrames : store.staticDraw() ? 0 : 1;
        return store.byteSize() > 0 && (device != null || serial - unchangedSince >= required);
    }

    /** The copy of the current contents, uploading them on first use. Only valid after {@link #stable()}. */
    Buffer device() {
        if (device == null) {
            int size = store.byteSize();
            ByteBuffer source = store.vertexView(0, size);
            Buffer buffer = new Buffer(VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT,
                    !sharedMemory() && size <= MAX_STAGED_BYTES ? MemoryTypes.GPU_MEM : MemoryTypes.HOST_MEM);
            buffer.createBuffer(size);
            device = buffer;
            copiedAt = Renderer.getInstance().getFrameSerial();
            LIVE.add(this);
            buffer.copyBuffer(source, size, 0);
        }
        return device;
    }

    /** Integrated GPUs read host memory at full speed; staging would only add a submission per buffer. */
    private static boolean sharedMemory() {
        return DeviceManager.deviceProperties != null
                && DeviceManager.deviceProperties.deviceType() == VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU;
    }

    /** Largest unsigned 16 or 32 bit index of a range inside the store. Only valid after {@link #stable()}. */
    long maxIndex(long offset, int count, int bytes) {
        // Draws often share one index buffer and differ only in count: keep running maxima per block of each start.
        long address = MemoryUtil.memAddress(store.vertexView(offset, (long) count * bytes));
        IndexStart start = new IndexStart(offset, bytes);
        int blocks = count / INDEX_BLOCK;
        long[] running = maxIndices.get(start);
        int known = running == null ? 0 : running.length;
        if (known < blocks) {
            long[] extended = new long[blocks];
            if (known > 0) System.arraycopy(running, 0, extended, 0, known);
            for (int i = known; i < blocks; i++)
                extended[i] = Math.max(i == 0 ? 0 : extended[i - 1], scan(address, i * INDEX_BLOCK, (i + 1) * INDEX_BLOCK, bytes));
            if (maxIndices.size() >= MAX_RANGES) maxIndices.clear();
            maxIndices.put(start, running = extended);
        }
        long max = scan(address, blocks * INDEX_BLOCK, count, bytes);
        if (blocks > 0) max = Math.max(max, running[blocks - 1]);
        return max;
    }

    private static long scan(long address, int from, int to, int bytes) {
        long max = 0;
        if (bytes == 2) for (int i = from; i < to; i++) max = Math.max(max, Short.toUnsignedInt(MemoryUtil.memGetShort(address + i * 2L)));
        else for (int i = from; i < to; i++) max = Math.max(max, Integer.toUnsignedLong(MemoryUtil.memGetInt(address + i * 4L)));
        return max;
    }

    /** The store changed or is gone: drop the copy once the frames that may read it have completed. */
    public void release() {
        maxIndices.clear();
        if (device == null) return;
        device.scheduleFree();
        device = null;
        LIVE.remove(this);
        Renderer renderer = Renderer.getInstance();
        boolean worthwhile = renderer == null || renderer.getFrameSerial() - copiedAt >= WORTHWHILE_FRAMES;
        requiredFrames = worthwhile ? 0 : Math.min(Math.max(requiredFrames, 1) * 2, MAX_REQUIRED_FRAMES);
    }

    /** Device teardown. */
    public static void destroy() {
        for (GlStaticBuffer buffer : LIVE.toArray(GlStaticBuffer[]::new)) buffer.release();
    }
}
