package net.vulkanmod.gl;

import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

// NOTE: additional OpenGL-compat features are still pending.
//  This class is only used to emulate a CPU buffer for texture copying purposes
@SuppressWarnings("all")
public class VkGlBuffer {
    private static int ID_COUNTER = 1;
    private static final Int2ReferenceOpenHashMap<VkGlBuffer> map = new Int2ReferenceOpenHashMap<>();
    private static int boundId = 0;
    private static VkGlBuffer boundBuffer;

    private static VkGlBuffer arrayBufferBound;
    private static VkGlBuffer elementArrayBufferBound;
    private static VkGlBuffer pixelPackBufferBound;
    private static VkGlBuffer pixelUnpackBufferBound;

    public static int glGenBuffers() {
        int id = ID_COUNTER;
        map.put(id, new VkGlBuffer(id));
        ID_COUNTER++;
        return id;
    }

    public static void glBindBuffer(int target, int buffer) {
        boundId = buffer;
        VkGlBuffer glBuffer = map.get(buffer);

        if (buffer > 0 && glBuffer == null)
            throw new NullPointerException("bound texture is null");

        if (glBuffer != null) {
            glBuffer.target = target;
        }

        switch (target) {
            case GL32.GL_PIXEL_PACK_BUFFER -> pixelPackBufferBound = glBuffer;
            case GL32.GL_PIXEL_UNPACK_BUFFER -> pixelUnpackBufferBound = glBuffer;
            case GL32.GL_ARRAY_BUFFER -> {
                arrayBufferBound = glBuffer;
                VRenderSystem.getCompatState().bindArrayBuffer(buffer);
            }
            case GL32.GL_ELEMENT_ARRAY_BUFFER -> {
                elementArrayBufferBound = glBuffer;
                VRenderSystem.getCompatState().bindElementArrayBuffer(buffer);
            }
            default -> throw new IllegalStateException("Unexpected value: " + target);
        }
    }

    public static void glBufferData(int target, ByteBuffer byteBuffer, int usage) {
        VkGlBuffer buffer = getBoundBuffer(target);
        int size = byteBuffer.remaining();
        buffer.allocate(size);
        buffer.data.put(byteBuffer.duplicate());
        buffer.data.position(0);
    }

    public static void glBufferData(int target, long size, int usage) {
        VkGlBuffer buffer = getBoundBuffer(target);
        buffer.allocate((int) size);
    }

    public static ByteBuffer glMapBuffer(int target, int access) {
        VkGlBuffer buffer = getBoundBuffer(target);
        ByteBuffer mappedBuffer = buffer.data;
        mappedBuffer.position(0);
        return mappedBuffer;
    }

    public static boolean glUnmapBuffer(int i) {
        return true;
    }

    public static void glDeleteBuffers(IntBuffer intBuffer) {
        for (int i = intBuffer.position(); i < intBuffer.limit(); i++) {
            glDeleteBuffers(intBuffer.get(i));
        }
    }

    public static void glDeleteBuffers(int id) {
        var buffer = map.remove(id);

        if (buffer != null)
            buffer.freeData();
    }

    public static VkGlBuffer getBuffer(int id) {
        return map.get(id);
    }

    public static VkGlBuffer getPixelUnpackBufferBound() {
        return pixelUnpackBufferBound;
    }

    public static VkGlBuffer getPixelPackBufferBound() {
        return pixelPackBufferBound;
    }

    private static VkGlBuffer getBoundBuffer(int target) {
        VkGlBuffer buffer = switch (target) {
            case GL32.GL_PIXEL_UNPACK_BUFFER -> pixelUnpackBufferBound;
            case GL32.GL_PIXEL_PACK_BUFFER -> pixelPackBufferBound;
            case GL32.GL_ARRAY_BUFFER -> arrayBufferBound;
            case GL32.GL_ELEMENT_ARRAY_BUFFER -> elementArrayBufferBound;
            default -> throw new IllegalArgumentException("target %d not supported".formatted(target));
        };

        if (buffer == null) {
            throw new IllegalStateException("No buffer is bound for target %d".formatted(target));
        }

        return buffer;
    }

    int id;
    int target;

    ByteBuffer data;

    public VkGlBuffer(int id) {
        this.id = id;
    }

    private void allocate(int size) {
        if (this.data != null)
            this.freeData();

        this.data = MemoryUtil.memAlloc(size);
    }

    public ByteBuffer getData() {
        return this.data;
    }

    private void freeData() {
        MemoryUtil.memFree(data);
    }

}
