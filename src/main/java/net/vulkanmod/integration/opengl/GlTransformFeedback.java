package net.vulkanmod.integration.opengl;

import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.integration.opengl.shader.GlFeedbackLayout;
import net.vulkanmod.integration.opengl.shader.GlGeometryLayout;
import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkMemoryBarrier;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.vulkan.EXTTransformFeedback.*;
import static org.lwjgl.vulkan.VK10.*;

/**
 * GL 3.0 transform feedback on VK_EXT_transform_feedback.
 * <p>
 * Vulkan needs begin/end inside one render pass instance while a GL feedback block may span passes, so every GL draw is
 * its own Vulkan feedback block. Without a geometry shader the CPU knows how much a draw writes (list topologies); with
 * one, Vulkan reports it in a counter buffer that is read when the capture is collected. Draws capture into host-visible buffers; EndTransformFeedback completes the GPU work and
 * distributes the captured vertices to the bound GL buffers, whose stores live on the CPU ({@link VkGlBuffer}).
 */
public final class GlTransformFeedback {
    private static final long CHUNK_BYTES = 1 << 20;

    private static final int COUNTERS_PER_BUFFER = 256;

    /**
     * Captured vertices of one draw. {@code rotated}: indices were reordered to put GL's last vertex first. With a
     * geometry shader {@code vertices} is only the space reserved, until {@link #count} reads the counter.
     */
    private static final class Slice {
        final Buffer buffer;
        final long offset;
        final boolean rotated;
        long vertices;
        Buffer counter;
        long counterOffset;
        GlQueryObjects.FeedbackCount query;

        Slice(Buffer buffer, long offset, long vertices, boolean rotated) {
            this.buffer = buffer;
            this.offset = offset;
            this.vertices = vertices;
            this.rotated = rotated;
        }

        /** Once the draw has executed. {@code room}: vertices the GL buffers can still take. */
        void count(int stride, int verticesPerPrimitive, long room) {
            if (counter != null) {
                long captured = Integer.toUnsignedLong(MemoryUtil.memGetInt(counter.getDataPtr() + counterOffset)) / stride;
                vertices = Math.min(vertices, captured);
                counter = null;
            }
            vertices = Math.min(vertices, room / verticesPerPrimitive * verticesPerPrimitive);
            if (query != null) query.resolve(vertices / verticesPerPrimitive);
            query = null;
        }
    }

    private static final class Session {
        final GlShaderProgramStore.Executable executable;
        final GlFeedbackLayout layout;
        final int verticesPerPrimitive;
        final VkGlBuffer.FeedbackRange[] ranges;
        final long capacity;
        long written;
        final List<Slice> slices = new ArrayList<>();
        final List<Buffer> chunks = new ArrayList<>();
        final List<Buffer> counters = new ArrayList<>();
        int countersUsed;
        long chunkUsed;

        Session(GlShaderProgramStore.Executable executable, int verticesPerPrimitive, VkGlBuffer.FeedbackRange[] ranges, long capacity) {
            this.executable = executable;
            this.layout = executable.feedback();
            this.verticesPerPrimitive = verticesPerPrimitive;
            this.ranges = ranges;
            this.capacity = capacity;
        }

        Slice allocate(long vertices, boolean rotated) {
            long bytes = vertices * layout.stride();
            Buffer chunk = chunks.isEmpty() ? null : chunks.get(chunks.size() - 1);
            if (chunk == null || bytes > chunk.getBufferSize() - chunkUsed) {
                chunk = new Buffer(VK_BUFFER_USAGE_TRANSFORM_FEEDBACK_BUFFER_BIT_EXT, MemoryTypes.HOST_MEM);
                chunk.createBuffer(Math.max(bytes, Math.min(CHUNK_BYTES, (capacity - written) * layout.stride())));
                chunks.add(chunk);
                chunkUsed = 0;
            }
            Slice slice = new Slice(chunk, chunkUsed, vertices, rotated);
            chunkUsed += bytes;
            return slice;
        }

        void addCounter(Slice slice) {
            if (counters.isEmpty() || countersUsed == COUNTERS_PER_BUFFER) {
                Buffer buffer = new Buffer(VK_BUFFER_USAGE_TRANSFORM_FEEDBACK_COUNTER_BUFFER_BIT_EXT, MemoryTypes.HOST_MEM);
                buffer.createBuffer(COUNTERS_PER_BUFFER * 4L);
                counters.add(buffer);
                countersUsed = 0;
            }
            slice.counter = counters.get(counters.size() - 1);
            slice.counterOffset = countersUsed++ * 4L;
            // A draw whose commands never execute captured nothing.
            MemoryUtil.memPutInt(slice.counter.getDataPtr() + slice.counterOffset, 0);
        }

        /** The GPU is done with every slice: settle how much each of them holds. */
        void count() {
            long total = 0;
            for (Slice slice : slices) {
                slice.count(layout.stride(), verticesPerPrimitive, capacity - total);
                total += slice.vertices;
            }
            written = total;
        }

        void free() {
            for (Buffer chunk : chunks) chunk.scheduleFree();
            for (Buffer counter : counters) counter.scheduleFree();
            chunks.clear();
            counters.clear();
            slices.clear();
        }
    }

    private static Session session;
    private static boolean unsupportedReported;

    private GlTransformFeedback() { }

    public static boolean active() { return session != null; }

    /** LinkProgram on the program feedback was begun with is an error while feedback is active. */
    static boolean uses(int program) { return session != null && session.executable.program() == program; }

    private static void error(int code) { VRenderSystem.getCompatState().errors().record(code); }

    private static int verticesPerPrimitive(int mode) {
        return switch (mode) {
            case 0 -> 1;          // POINTS
            case 1, 2, 3, 0xA, 0xB -> 2;    // LINES, LINE_LOOP, LINE_STRIP, LINES_ADJACENCY, LINE_STRIP_ADJACENCY
            case 4, 5, 6, 0xC, 0xD -> 3;    // TRIANGLES, TRIANGLE_STRIP, TRIANGLE_FAN, TRIANGLES_ADJACENCY, TRIANGLE_STRIP_ADJACENCY
            default -> 0;
        };
    }

    public static void begin(int primitiveMode) {
        if (primitiveMode != 0 && primitiveMode != 1 && primitiveMode != 4) { error(GlCompatErrors.GL_INVALID_ENUM); return; }
        if (session != null || !GlProgramRuntime.customProgramActive()) { error(GlCompatErrors.GL_INVALID_OPERATION); return; }
        var executable = GlProgramRuntime.store().currentExecutable();
        if (executable == null || executable.feedback().empty()) { error(GlCompatErrors.GL_INVALID_OPERATION); return; }
        if (!DeviceManager.transformFeedbackEnabled) {
            if (!unsupportedReported) {
                unsupportedReported = true;
                Initializer.LOGGER.warn("GL transform feedback needs VK_EXT_transform_feedback, which this device lacks");
            }
            error(GlCompatErrors.GL_INVALID_OPERATION);
            return;
        }
        var targets = executable.feedback().targets();
        var ranges = new VkGlBuffer.FeedbackRange[targets.size()];
        long capacity = Long.MAX_VALUE;
        for (int i = 0; i < ranges.length; i++) {
            ranges[i] = VkGlBuffer.feedbackRange(i);
            if (ranges[i] == null || ranges[i].buffer().isMapped()) { error(GlCompatErrors.GL_INVALID_OPERATION); return; }
            capacity = Math.min(capacity, ranges[i].size() / targets.get(i).stride());
        }
        session = new Session(executable, verticesPerPrimitive(primitiveMode), ranges, capacity);
    }

    /** Draw validation: what is captured, a geometry shader's output if there is one, must be of the type feedback was begun with. */
    static boolean acceptsMode(int mode, GlGeometryLayout geometry) {
        if (session == null) return true;
        int size = geometry == null ? verticesPerPrimitive(mode) : geometry.outputPrimitiveVertices();
        if (size == session.verticesPerPrimitive) return true;
        error(GlCompatErrors.GL_INVALID_OPERATION);
        return false;
    }

    /**
     * Called with pipeline and render pass bound, right before the draw is recorded. Returns whether the draw is being
     * captured, in which case {@link #endDraw()} must follow it. Primitives that no longer fit are drawn, not captured.
     */
    static boolean beginDraw(GlShaderProgramStore.Executable executable, GlVertexDraw.Packet packet) {
        if (session == null || session.executable != executable || !Renderer.isDrawReady()) return false;
        int size = session.verticesPerPrimitive;
        GlGeometryLayout geometry = executable.geometry();
        long drawn = packet.primitives() * (geometry == null ? 1 : geometry.maxPrimitives());
        long primitives = Math.min(drawn, (session.capacity - session.written) / size);
        if (primitives <= 0) return false;
        Slice slice = session.allocate(primitives * size, packet.rotated);
        if (geometry != null) session.addCounter(slice);
        VkCommandBuffer commands = Renderer.getCommandBuffer();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            vkCmdBindTransformFeedbackBuffersEXT(commands, 0, stack.longs(slice.buffer.getId()), stack.longs(slice.offset),
                    stack.longs(slice.vertices * session.layout.stride()));
        }
        vkCmdBeginTransformFeedbackEXT(commands, 0, (java.nio.LongBuffer) null, null);
        session.slices.add(slice);
        slice.query = GlQueryObjects.expectFeedback();
        if (geometry == null) {
            session.written += slice.vertices;
            if (slice.query != null) slice.query.resolve(primitives);
            slice.query = null;
        }
        return true;
    }

    static void endDraw() {
        Slice slice = session.slices.get(session.slices.size() - 1);
        if (slice.counter == null) {
            vkCmdEndTransformFeedbackEXT(Renderer.getCommandBuffer(), 0, (java.nio.LongBuffer) null, null);
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            vkCmdEndTransformFeedbackEXT(Renderer.getCommandBuffer(), 0, stack.longs(slice.counter.getId()), stack.longs(slice.counterOffset));
        }
    }

    /** All submitted work has completed: a query needs the primitive counts before EndTransformFeedback. */
    static void countCaptured() {
        if (session != null) session.count();
    }

    public static void end() {
        if (session == null) { error(GlCompatErrors.GL_INVALID_OPERATION); return; }
        Session finished = session;
        session = null;
        if (finished.slices.isEmpty()) return;
        try {
            GlFrameSync.submitAndWait(() -> {
                if (Renderer.isRecording()) {
                    try (MemoryStack stack = MemoryStack.stackPush()) {
                        var barrier = VkMemoryBarrier.calloc(1, stack);
                        barrier.get(0).sType$Default().srcAccessMask(VK_ACCESS_TRANSFORM_FEEDBACK_WRITE_BIT_EXT | VK_ACCESS_TRANSFORM_FEEDBACK_COUNTER_WRITE_BIT_EXT)
                                .dstAccessMask(VK_ACCESS_HOST_READ_BIT);
                        vkCmdPipelineBarrier(Renderer.getCommandBuffer(), VK_PIPELINE_STAGE_TRANSFORM_FEEDBACK_BIT_EXT,
                                VK_PIPELINE_STAGE_HOST_BIT, 0, barrier, null, null);
                    }
                    Renderer.getInstance().flushForReadback();
                }
                store(finished);
                return null;
            });
        } catch (OutOfMemoryError failure) {
            error(0x505);
        } finally {
            finished.free();
        }
    }

    /** Splits the interleaved capture into the GL buffers, undoing the provoking-vertex rotation of GlPrimitiveRestart. */
    private static void store(Session finished) {
        finished.count();
        if (finished.written == 0) return;
        int size = finished.verticesPerPrimitive, captured = finished.layout.stride();
        for (int i = 0; i < finished.ranges.length; i++) {
            var target = finished.layout.targets().get(i);
            ByteBuffer out = MemoryUtil.memAlloc(Math.toIntExact(finished.written * target.stride()));
            try {
                long destination = MemoryUtil.memAddress(out);
                for (Slice slice : finished.slices) {
                    long source = slice.buffer.getDataPtr() + slice.offset + target.offset();
                    for (long v = 0; v < slice.vertices; v++) {
                        long from = slice.rotated ? GlPrimitiveRestart.unrotated(v, size) : v;
                        MemoryUtil.memCopy(source + from * captured, destination, target.stride());
                        destination += target.stride();
                    }
                }
                VkGlBuffer.writeFeedback(finished.ranges[i], out);
            } finally {
                MemoryUtil.memFree(out);
            }
        }
    }

    /** Device teardown. */
    public static void destroy() {
        if (session != null) session.free();
        session = null;
        unsupportedReported = false;
    }
}
