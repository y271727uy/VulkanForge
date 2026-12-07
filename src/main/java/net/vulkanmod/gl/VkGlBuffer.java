package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.integration.opengl.GlCompatErrors;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Render-thread-owned CPU buffer stores. No supported operation writes these buffers on the GPU. */
public class VkGlBuffer {
    private static int ID_COUNTER = 1;
    private static final Int2ReferenceOpenHashMap<VkGlBuffer> map = new Int2ReferenceOpenHashMap<>();
    private static VkGlBuffer arrayBufferBound, pixelPackBufferBound,
            pixelUnpackBufferBound, uniformBufferBound;
    private record UniformBinding(VkGlBuffer buffer, long offset, long size, boolean wholeStore) { }
    private static final UniformBinding[] uniformBindings = new UniformBinding[GlBufferLimits.UNIFORM_BUFFER_BINDINGS];

    final int id;
    // Kept package-visible for the existing texture pack/unpack paths.
    ByteBuffer data;
    private boolean mapped, deleted;
    private int vertexReferences;

    public VkGlBuffer(int id) { this.id = id; }

    public static int glGenBuffers() {
        if (ID_COUNTER <= 0) { error(GL32.GL_OUT_OF_MEMORY); return 0; }
        int id = ID_COUNTER++;
        map.put(id, new VkGlBuffer(id));
        return id;
    }

    public static void glBindBuffer(int target, int buffer) {
        if (!validTarget(target)) return;
        VkGlBuffer object = namedBuffer(buffer);
        if (buffer != 0 && object == null) return;
        bind(target, object);
    }

    private static VkGlBuffer namedBuffer(int id) {
        VkGlBuffer buffer = map.get(id);
        // Core-profile object names must have been generated first. Java negative ints are GLuint bit patterns.
        if (id != 0 && buffer == null) error(GlCompatErrors.GL_INVALID_OPERATION);
        return buffer;
    }

    private static void bind(int target, VkGlBuffer buffer) {
        int id = buffer == null ? 0 : buffer.id;
        switch (target) {
            case GL32.GL_ARRAY_BUFFER -> { arrayBufferBound = buffer; VRenderSystem.getCompatState().bindArrayBuffer(id); }
            case GL32.GL_ELEMENT_ARRAY_BUFFER -> VkGlVertexArray.bindElement(buffer);
            case GL32.GL_PIXEL_PACK_BUFFER -> pixelPackBufferBound = buffer;
            case GL32.GL_PIXEL_UNPACK_BUFFER -> pixelUnpackBufferBound = buffer;
            case GL32.GL_UNIFORM_BUFFER -> uniformBufferBound = buffer;
        }
    }

    public static void glBindBufferBase(int target, int index, int buffer) {
        if (!validIndexedTarget(target, index)) return;
        VkGlBuffer object = namedBuffer(buffer);
        if (buffer != 0 && object == null) return;
        uniformBindings[index] = object == null ? null : new UniformBinding(object, 0, 0, true);
        bind(target, object);
    }

    public static void glBindBufferRange(int target, int index, int buffer, long offset, long size) {
        if (!validIndexedTarget(target, index)) return;
        VkGlBuffer object = namedBuffer(buffer);
        if (buffer != 0 && object == null) return;
        // GL ignores offset/size when unbinding name zero.
        if (object != null && (offset < 0 || size <= 0
                || offset % GlBufferLimits.UNIFORM_BUFFER_OFFSET_ALIGNMENT != 0
                || !within(offset, size, object.size()))) {
            error(GlCompatErrors.GL_INVALID_VALUE); return;
        }
        uniformBindings[index] = object == null ? null : new UniformBinding(object, offset, size, false);
        bind(target, object);
    }

    private static boolean validIndexedTarget(int target, int index) {
        if (target != GL32.GL_UNIFORM_BUFFER) { error(GlCompatErrors.GL_INVALID_ENUM); return false; }
        if (index < 0 || index >= uniformBindings.length) { error(GlCompatErrors.GL_INVALID_VALUE); return false; }
        return true;
    }

    public static int getUniformBufferBinding() { return uniformBufferBound == null ? 0 : uniformBufferBound.id; }

    /** Validates the current indexed binding; never captures a store/address across draws. */
    public static boolean validateUniformBinding(int binding, int requiredSize) {
        if (binding < 0 || binding >= uniformBindings.length || requiredSize <= 0
                || requiredSize > GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE) {
            error(GlCompatErrors.GL_INVALID_VALUE); return false;
        }
        UniformBinding bound = uniformBindings[binding];
        if (bound == null || bound.buffer.mapped) { error(GlCompatErrors.GL_INVALID_OPERATION); return false; }
        long available = bound.wholeStore ? bound.buffer.size() : bound.size;
        if (available < requiredSize || !within(bound.offset, available, bound.buffer.size())) {
            error(GlCompatErrors.GL_INVALID_OPERATION); return false;
        }
        return true;
    }

    /** Copies exactly the block's proven size from the binding at this instant. */
    public static boolean copyUniformBinding(int binding, int requiredSize, long destination) {
        if (!validateUniformBinding(binding, requiredSize)) return false;
        if (destination == 0) { error(GlCompatErrors.GL_INVALID_VALUE); return false; }
        UniformBinding bound = uniformBindings[binding];
        MemoryUtil.memCopy(bound.buffer.address() + bound.offset, destination, requiredSize);
        return true;
    }

    public static void glBufferData(int target, ByteBuffer source, int usage) {
        if (source == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = dataTarget(target, source.remaining(), usage);
        if (buffer == null) return;
        ByteBuffer replacement = allocate(source.remaining());
        if (replacement == null) return;
        replacement.put(source.duplicate()).clear();
        buffer.replace(replacement);
    }

    public static void glBufferData(int target, long size, int usage) { glBufferData(target, size, 0, usage); }

    public static void glBufferData(int target, long size, long source, int usage) {
        VkGlBuffer buffer = dataTarget(target, size, usage);
        if (buffer == null) return;
        ByteBuffer replacement = allocate((int) size);
        if (replacement == null) return;
        if (size != 0 && source != 0) MemoryUtil.memCopy(source, MemoryUtil.memAddress(replacement), size);
        buffer.replace(replacement);
    }

    public static void glBufferData(int target, float[] source, int usage) {
        if (source == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = dataTarget(target, (long) source.length * Float.BYTES, usage);
        if (buffer == null) return;
        ByteBuffer replacement = allocate(source.length * Float.BYTES);
        if (replacement == null) return;
        replacement.asFloatBuffer().put(source);
        buffer.replace(replacement);
    }

    public static void glBufferData(int target, int[] source, int usage) {
        if (source == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = dataTarget(target, (long) source.length * Integer.BYTES, usage);
        if (buffer == null) return;
        ByteBuffer replacement = allocate(source.length * Integer.BYTES);
        if (replacement == null) return;
        replacement.asIntBuffer().put(source);
        buffer.replace(replacement);
    }

    private static VkGlBuffer dataTarget(int target, long size, int usage) {
        if (!validTarget(target)) return null;
        if (size < 0) { error(GlCompatErrors.GL_INVALID_VALUE); return null; }
        if (!validUsage(usage)) { error(GlCompatErrors.GL_INVALID_ENUM); return null; }
        VkGlBuffer buffer = getBoundBuffer(target);
        if (buffer == null) return null;
        if (size > Integer.MAX_VALUE) { error(GL32.GL_OUT_OF_MEMORY); return null; }
        return buffer;
    }

    public static void glBufferSubData(int target, long offset, long size, long source) {
        VkGlBuffer buffer = transferTarget(target, offset, size);
        if (buffer == null || !validPointer(source, size)) return;
        if (size != 0) MemoryUtil.memCopy(source, buffer.address() + offset, size);
    }

    public static void glGetBufferSubData(int target, long offset, long size, long destination) {
        VkGlBuffer buffer = transferTarget(target, offset, size);
        if (buffer == null || !validPointer(destination, size)) return;
        if (size != 0) MemoryUtil.memCopy(buffer.address() + offset, destination, size);
    }

    public static void glBufferSubData(int target, long offset, float[] source) {
        if (source == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, (long) source.length * Float.BYTES);
        if (buffer != null) buffer.view(offset).asFloatBuffer().put(source);
    }

    public static void glBufferSubData(int target, long offset, int[] source) {
        if (source == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, (long) source.length * Integer.BYTES);
        if (buffer != null) buffer.view(offset).asIntBuffer().put(source);
    }

    public static void glGetBufferSubData(int target, long offset, float[] destination) {
        if (destination == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, (long) destination.length * Float.BYTES);
        if (buffer != null) buffer.view(offset).asFloatBuffer().get(destination);
    }

    public static void glGetBufferSubData(int target, long offset, int[] destination) {
        if (destination == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, (long) destination.length * Integer.BYTES);
        if (buffer != null) buffer.view(offset).asIntBuffer().get(destination);
    }

    public static void glGetBufferSubData(int target, long offset, ByteBuffer destination) {
        if (destination == null || destination.isReadOnly()) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, destination.remaining());
        if (buffer != null && destination.hasRemaining()) {
            ByteBuffer source = buffer.view(offset); source.limit(destination.remaining());
            destination.duplicate().put(source);
        }
    }

    public static void glGetBufferSubData(int target, long offset, FloatBuffer destination) {
        if (destination == null || destination.isReadOnly()) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, (long) destination.remaining() * Float.BYTES);
        if (buffer != null && destination.hasRemaining()) {
            FloatBuffer source = buffer.view(offset).asFloatBuffer(); source.limit(destination.remaining());
            destination.duplicate().put(source);
        }
    }

    public static void glGetBufferSubData(int target, long offset, IntBuffer destination) {
        if (destination == null || destination.isReadOnly()) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        VkGlBuffer buffer = transferTarget(target, offset, (long) destination.remaining() * Integer.BYTES);
        if (buffer != null && destination.hasRemaining()) {
            IntBuffer source = buffer.view(offset).asIntBuffer(); source.limit(destination.remaining());
            destination.duplicate().put(source);
        }
    }

    private static VkGlBuffer transferTarget(int target, long offset, long size) {
        if (!validTarget(target)) return null;
        if (offset < 0 || size < 0 || offset > Integer.MAX_VALUE || size > Integer.MAX_VALUE) {
            error(GlCompatErrors.GL_INVALID_VALUE); return null;
        }
        VkGlBuffer buffer = getBoundBuffer(target);
        if (buffer == null) return null;
        if (!within(offset, size, buffer.size())) { error(GlCompatErrors.GL_INVALID_VALUE); return null; }
        if (buffer.mapped) { error(GlCompatErrors.GL_INVALID_OPERATION); return null; }
        return buffer;
    }

    private static boolean within(long offset, long size, long capacity) {
        return offset >= 0 && size >= 0 && offset <= capacity && size <= capacity - offset;
    }

    private static boolean validPointer(long pointer, long size) {
        if (size != 0 && pointer == 0) { error(GlCompatErrors.GL_INVALID_VALUE); return false; }
        return true;
    }

    public static ByteBuffer glMapBuffer(int target, int access) {
        return mapBuffer(target, access, -1, false);
    }

    /** Maps the whole store, exposing the caller's requested Java view length; oldBuffer reuse is optional. */
    public static ByteBuffer glMapBuffer(int target, int access, long length, ByteBuffer oldBuffer) {
        return mapBuffer(target, access, length, true);
    }

    private static ByteBuffer mapBuffer(int target, int access, long length, boolean explicitLength) {
        if (!validTarget(target)) return null;
        if (access != GL32.GL_READ_ONLY && access != GL32.GL_WRITE_ONLY && access != GL32.GL_READ_WRITE) {
            error(GlCompatErrors.GL_INVALID_ENUM); return null;
        }
        VkGlBuffer buffer = getBoundBuffer(target);
        if (buffer == null) return null;
        if (explicitLength && (length < 0 || length > buffer.size())) {
            error(GlCompatErrors.GL_INVALID_VALUE); return null;
        }
        if (buffer.mapped || buffer.size() == 0) { error(GlCompatErrors.GL_INVALID_OPERATION); return null; }
        buffer.mapped = true;
        ByteBuffer result = buffer.view(0);
        if (explicitLength) result.limit((int) length);
        result = result.slice().order(ByteOrder.nativeOrder());
        return access == GL32.GL_READ_ONLY ? result.asReadOnlyBuffer().order(ByteOrder.nativeOrder()) : result;
    }

    public static boolean glUnmapBuffer(int target) {
        if (!validTarget(target)) return false;
        VkGlBuffer buffer = getBoundBuffer(target);
        if (buffer == null) return false;
        if (!buffer.mapped) { error(GlCompatErrors.GL_INVALID_OPERATION); return false; }
        buffer.mapped = false;
        return true;
    }

    public static void glDeleteBuffers(IntBuffer ids) {
        if (ids == null) { error(GlCompatErrors.GL_INVALID_VALUE); return; }
        for (int i = ids.position(); i < ids.limit(); i++) glDeleteBuffers(ids.get(i));
    }

    public static void glDeleteBuffers(int id) {
        VkGlBuffer buffer = map.remove(id);
        if (buffer == null) return;
        if (arrayBufferBound == buffer) bind(GL32.GL_ARRAY_BUFFER, null);
        VkGlVertexArray.bufferDeleted(buffer);
        if (pixelPackBufferBound == buffer) bind(GL32.GL_PIXEL_PACK_BUFFER, null);
        if (pixelUnpackBufferBound == buffer) bind(GL32.GL_PIXEL_UNPACK_BUFFER, null);
        if (uniformBufferBound == buffer) bind(GL32.GL_UNIFORM_BUFFER, null);
        for (int i = 0; i < uniformBindings.length; i++)
            if (uniformBindings[i] != null && uniformBindings[i].buffer == buffer) uniformBindings[i] = null;
        buffer.deleted = true;
        if (buffer.vertexReferences == 0) buffer.freeData();
    }

    public static VkGlBuffer getBuffer(int id) { return map.get(id); }
    public static VkGlBuffer getPixelUnpackBufferBound() { return pixelUnpackBufferBound; }
    public static VkGlBuffer getPixelPackBufferBound() { return pixelPackBufferBound; }

    private static boolean validTarget(int target) {
        if (target == GL32.GL_ARRAY_BUFFER || target == GL32.GL_ELEMENT_ARRAY_BUFFER
                || target == GL32.GL_PIXEL_PACK_BUFFER || target == GL32.GL_PIXEL_UNPACK_BUFFER
                || target == GL32.GL_UNIFORM_BUFFER) return true;
        error(GlCompatErrors.GL_INVALID_ENUM); return false;
    }

    private static boolean validUsage(int usage) {
        return usage == GL32.GL_STREAM_DRAW || usage == GL32.GL_STREAM_READ || usage == GL32.GL_STREAM_COPY
                || usage == GL32.GL_STATIC_DRAW || usage == GL32.GL_STATIC_READ || usage == GL32.GL_STATIC_COPY
                || usage == GL32.GL_DYNAMIC_DRAW || usage == GL32.GL_DYNAMIC_READ || usage == GL32.GL_DYNAMIC_COPY;
    }

    private static VkGlBuffer getBoundBuffer(int target) {
        VkGlBuffer buffer = switch (target) {
            case GL32.GL_ARRAY_BUFFER -> arrayBufferBound;
            case GL32.GL_ELEMENT_ARRAY_BUFFER -> VkGlVertexArray.elementBuffer();
            case GL32.GL_PIXEL_PACK_BUFFER -> pixelPackBufferBound;
            case GL32.GL_PIXEL_UNPACK_BUFFER -> pixelUnpackBufferBound;
            case GL32.GL_UNIFORM_BUFFER -> uniformBufferBound;
            default -> null;
        };
        if (buffer == null) error(GlCompatErrors.GL_INVALID_OPERATION);
        return buffer;
    }

    public void retainVertexReference() { vertexReferences++; }
    public void releaseVertexReference() {
        if (--vertexReferences < 0) throw new IllegalStateException("unbalanced VAO buffer reference");
        if (deleted && vertexReferences == 0) freeData();
    }
    public int byteSize() { return size(); }
    public boolean isMapped() { return mapped; }
    /** Bounds checked read-only view; render-thread caller must not keep it across store changes. */
    public ByteBuffer vertexView(long offset, long length) {
        if (mapped || !within(offset, length, size())) { error(GlCompatErrors.GL_INVALID_OPERATION); return null; }
        ByteBuffer view = view(offset); view.limit((int) length);
        return view.asReadOnlyBuffer().order(ByteOrder.nativeOrder());
    }
    private int size() { return data == null ? 0 : data.capacity(); }
    private long address() { return MemoryUtil.memAddress0(data); }
    private ByteBuffer view(long offset) {
        if (data == null) return ByteBuffer.allocate(0).order(ByteOrder.nativeOrder());
        return data.duplicate().clear().position((int) offset).slice().order(ByteOrder.nativeOrder());
    }
    private static ByteBuffer allocate(int size) {
        try { return MemoryUtil.memAlloc(size).order(ByteOrder.nativeOrder()); }
        catch (OutOfMemoryError failure) { error(GL32.GL_OUT_OF_MEMORY); return null; }
    }
    private void replace(ByteBuffer replacement) {
        // BufferData deletes the previous store, including any mapping of that store.
        freeData(); data = replacement;
    }
    public ByteBuffer getData() { return data; }
    private void freeData() { MemoryUtil.memFree(data); data = null; mapped = false; }
    private static void error(int code) { VRenderSystem.getCompatState().errors().record(code); }
}
