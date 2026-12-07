package test.glredirect;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlVertexArray;
import net.vulkanmod.integration.opengl.GlVertexDraw;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.VertexInputLayout;
import org.lwjgl.vulkan.VkVertexInputAttributeDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDescription;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL32.*;
import static org.lwjgl.vulkan.VK10.*;

/** Real VAO/CPU stores, draw packing and native layout structs; no game, GL context or GPU.
 * Compile with buffer-stubs, real VkGlBuffer/GlBufferLimits/VkGlVertexArray/GlCompatErrors/
 * GlVertexDraw/VertexInputLayout and cached lwjgl, lwjgl-opengl, lwjgl-vulkan 3.3.1 jars.
 * Run test.glredirect.VertexSemanticRegressionTest with the cached LWJGL Windows natives jar.
 */
public final class VertexSemanticRegressionTest {
    private static int assertions;
    private static final List<GlVertexDraw.Input> POSITION = List.of(new GlVertexDraw.Input(0, "vec4"));

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static void error(int expected, String message) {
        int actual = VRenderSystem.getCompatState().errors().getAndClear();
        check(actual == expected, message + ": expected GL error 0x" + Integer.toHexString(expected)
                + ", got 0x" + Integer.toHexString(actual));
    }
    private static ByteBuffer data(int size) { return ByteBuffer.allocate(size).order(ByteOrder.nativeOrder()); }
    private static ByteBuffer floats(float... values) {
        ByteBuffer bytes = data(values.length * 4);
        for (int i = 0; i < values.length; i++) bytes.putFloat(i * 4, values[i]);
        return bytes;
    }
    /** Scope owns names, not implementation internals; duplicate deletion is deliberately legal. */
    private static final class Scope implements AutoCloseable {
        final List<Integer> vaos = new ArrayList<>(), buffers = new ArrayList<>();
        int vao() { int id = VkGlVertexArray.gen(); vaos.add(id); VkGlVertexArray.bind(id); return id; }
        int buffer(int target, ByteBuffer bytes) {
            int id = VkGlBuffer.glGenBuffers(); buffers.add(id);
            VkGlBuffer.glBindBuffer(target, id); VkGlBuffer.glBufferData(target, bytes, GL_STATIC_DRAW);
            return id;
        }
        int attribute(int location, int size, int type, boolean normalized, boolean integer,
                      int stride, long offset, ByteBuffer bytes) {
            int id = buffer(GL_ARRAY_BUFFER, bytes);
            VkGlVertexArray.pointer(location, size, type, normalized, integer, stride, offset);
            VkGlVertexArray.enable(location, true);
            return id;
        }
        @Override public void close() {
            for (int id : vaos) VkGlVertexArray.delete(id);
            for (int id : buffers) VkGlBuffer.glDeleteBuffers(id);
            VkGlVertexArray.bind(0); VkGlBuffer.glBindBuffer(GL_ARRAY_BUFFER, 0);
        }
    }
    private static GlVertexDraw.Packet draw(List<GlVertexDraw.Input> inputs, int mode, int first, int count,
                                            boolean indexed, int type, long offset, int instances, int base) {
        return GlVertexDraw.prepare(inputs, true, mode, first, count, indexed, type, offset, instances, base);
    }
    private static GlVertexDraw.Packet arrays(List<GlVertexDraw.Input> inputs, int first, int count, int instances) {
        return draw(inputs, GL_POINTS, first, count, false, 0, 0, instances, 0);
    }
    private static GlVertexDraw.Packet valid(GlVertexDraw.Packet packet, String message) {
        check(packet != null, message + ": packet must exist"); error(GL_NO_ERROR, message); return packet;
    }
    private static void rejected(GlVertexDraw.Packet packet, int code, String message) {
        if (packet != null) packet.close();
        check(packet == null, message + ": no packet may escape"); error(code, message);
    }
    private static void vector(ByteBuffer bytes, int offset, String message, float... expected) {
        for (int i = 0; i < expected.length; i++) {
            float actual = bytes.getFloat(offset + i * 4);
            check(Float.floatToIntBits(actual) == Float.floatToIntBits(expected[i])
                    || (Float.isFinite(actual) && Float.isFinite(expected[i]) && expected[i] != 0
                    && Math.abs(actual - expected[i]) <= Math.abs(expected[i]) * 0.000001f),
                    message + " component " + i + ": expected " + expected[i] + ", got " + actual);
        }
    }
    private static void integers(ByteBuffer bytes, int offset, String message, int... expected) {
        for (int i = 0; i < expected.length; i++) check(bytes.getInt(offset + i * 4) == expected[i],
                message + " component " + i + ": exact integer bit pattern");
    }
    private static void indices(GlVertexDraw.Packet packet, String message, int... expected) {
        check(packet.indexCount == expected.length, message + ": index count");
        int width = packet.indexType == VK_INDEX_TYPE_UINT16 ? 2 : 4;
        check(packet.indices != null && packet.indices.remaining() == width * expected.length, message + ": index bytes");
        for (int i = 0; i < expected.length; i++) {
            int actual = width == 2 ? Short.toUnsignedInt(packet.indices.getShort(i * 2)) : packet.indices.getInt(i * 4);
            check(actual == expected[i], message + " index " + i + ": expected " + expected[i] + ", got " + actual);
        }
    }
    public static void main(String[] args) {
        testVaoOwnershipAndLifetime();
        testInvalidStateIsAtomic();
        testDefaultElementSlot();
        testInterleavedAndFreshStores();
        testScalarConversions();
        testInstancesAndNativeLayout();
        testIndicesAndTopology();
        testDisabledDefaults();
        testDrawValidation();
        testLayoutValueSemantics();
        error(GL_NO_ERROR, "no unexpected pending errors after cleanup");
        System.out.println("PASS real vertex/VAO/layout semantics assertions=" + assertions);
    }

    private static void testVaoOwnershipAndLifetime() {
        try (Scope s = new Scope()) {
            int a = s.vao(); VkGlVertexArray objectA = VkGlVertexArray.current();
            int vertex = s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(7, 8, 9));
            VkGlBuffer retained = VkGlBuffer.getBuffer(vertex);
            int elementA = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(3).put(0, (byte) 2).put(1, (byte) 1).put(2, (byte) 0));
            VkGlBuffer retainedElement = VkGlBuffer.getBuffer(elementA);
            int b = s.vao();
            check(VkGlVertexArray.elementBuffer() == null && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                    "new VAO does not inherit ELEMENT binding");
            int other = s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(40, 50, 60));
            int elementB = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(2));
            VkGlVertexArray.bind(a);
            check(VkGlVertexArray.current() == objectA && objectA.attribute(0).buffer == retained,
                    "switch restores attribute object identity");
            check(VRenderSystem.getCompatState().arrayBuffer() == other, "ARRAY binding is global, not restored by VAO");
            check(VkGlVertexArray.elementBuffer() == retainedElement
                    && VRenderSystem.getCompatState().elementArrayBuffer() == elementA, "switch restores VAO-owned ELEMENT binding");
            VkGlVertexArray.bind(b);
            check(VRenderSystem.getCompatState().elementArrayBuffer() == elementB, "second VAO owns independent ELEMENT");
            VkGlBuffer.glDeleteBuffers(vertex); VkGlBuffer.glDeleteBuffers(elementA);
            check(VkGlBuffer.getBuffer(vertex) == null && VkGlBuffer.getBuffer(elementA) == null, "deleted names disappear immediately");
            check(retained.byteSize() == 12 && retainedElement.byteSize() == 3, "unbound VAO retains deleted stores");
            VkGlVertexArray.bind(a);
            try (var p = valid(draw(POSITION, GL_TRIANGLES, 0, 3, true, GL_UNSIGNED_BYTE, 0, 1, 0), "draw with retained deleted objects")) {
                vector(p.vertices, 32, "retained CPU vertex data", 9, 0, 0, 1);
                indices(p, "retained ELEMENT data and provoking vertex", 0, 2, 1);
            }
            VkGlVertexArray.delete(a);
            check(VkGlVertexArray.current() == null && VRenderSystem.getCompatState().vertexArray() == 0
                    && VRenderSystem.getCompatState().elementArrayBuffer() == 0, "delete current VAO binds zero");
            check(retained.byteSize() == 0 && retained.getData() == null && retainedElement.getData() == null,
                    "VAO deletion releases final references to deleted stores");
            VkGlVertexArray.bind(b);
            VkGlBuffer currentStore = VkGlBuffer.getBuffer(other);
            VkGlBuffer.glDeleteBuffers(other); VkGlBuffer.glDeleteBuffers(elementB);
            check(VkGlVertexArray.current().attribute(0).buffer == null && VkGlVertexArray.elementBuffer() == null,
                    "buffer deletion detaches attributes and ELEMENT from current VAO");
            check(currentStore.getData() == null && VRenderSystem.getCompatState().arrayBuffer() == 0
                    && VRenderSystem.getCompatState().elementArrayBuffer() == 0, "current deletion unbinds generic state and frees unreferenced store");
            rejected(arrays(POSITION, 0, 1, 1), GL_INVALID_OPERATION, "detached enabled attribute cannot draw");
        }
        try (Scope s = new Scope()) {
            int a = s.vao();
            int name = s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(123));
            VkGlBuffer shared = VkGlBuffer.getBuffer(name);
            int b = s.vao();
            VkGlVertexArray.pointer(0, 1, GL_FLOAT, false, false, 0, 0); VkGlVertexArray.enable(0, true);
            s.vao(); // Neither owner is current when the buffer name is deleted.
            VkGlBuffer.glDeleteBuffers(name);
            VkGlVertexArray.delete(a);
            check(shared.byteSize() == 4, "deleting one VAO does not free another VAO's shared deleted buffer");
            VkGlVertexArray.bind(b);
            try (var p = valid(arrays(POSITION, 0, 1, 1), "second VAO retains shared deleted buffer")) {
                vector(p.vertices, 0, "last shared reference remains readable", 123, 0, 0, 1);
            }
            VkGlVertexArray.delete(b);
            check(shared.getData() == null, "last shared VAO deletion frees deleted buffer");
        }
        error(GL_NO_ERROR, "VAO ownership cleanup");
    }

    private static void testInvalidStateIsAtomic() {
        try (Scope s = new Scope()) {
            int vao = s.vao();
            s.attribute(0, 2, GL_FLOAT, false, false, 8, 0, floats(3, 4));
            VkGlVertexArray.Attribute a = VkGlVertexArray.current().attribute(0);
            VkGlBuffer source = a.buffer;
            VkGlBuffer.glBindBuffer(GL_ARRAY_BUFFER, 0);
            VkGlVertexArray.pointer(0, 4, GL_UNSIGNED_BYTE, true, false, 4, 1);
            error(GL_INVALID_OPERATION, "Pointer without ARRAY buffer");
            check(a.buffer == source && a.size == 2 && a.type == GL_FLOAT && a.stride == 8
                    && a.offset == 0 && !a.normalized && !a.integer && a.enabled, "failed Pointer preserves all captured fields");
            VkGlVertexArray.bind(Integer.MAX_VALUE); error(GL_INVALID_OPERATION, "unknown VAO name");
            check(VRenderSystem.getCompatState().vertexArray() == vao, "failed VAO bind preserves selection");
            VkGlVertexArray.bind(0);
            VkGlVertexArray.enable(0, false); error(GL_INVALID_OPERATION, "Enable with VAO zero");
            VkGlVertexArray.divisor(0, 2); error(GL_INVALID_OPERATION, "Divisor with VAO zero");
            VkGlVertexArray.pointer(0, 1, GL_FLOAT, false, false, 0, 0); error(GL_INVALID_OPERATION, "Pointer with VAO zero");
            int element = s.buffer(GL_ARRAY_BUFFER, data(4));
            VkGlBuffer.glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, element); error(GL_NO_ERROR, "ELEMENT binding with VAO zero");
            check(VRenderSystem.getCompatState().elementArrayBuffer() == element, "default ELEMENT bind updates effective state");
            rejected(arrays(POSITION, 0, 1, 1), GL_INVALID_OPERATION, "draw with VAO zero");
            VkGlVertexArray.bind(vao);
            check(a.enabled && a.divisor == 0 && a.buffer == source, "VAO-zero operations do not mutate saved VAO");
            int[][] invalid = {{0, GL_FLOAT, -1}, {5, GL_FLOAT, 0}, {2, GL_FLOAT, -1}, {2, 0x7fffffff, 0}};
            for (int[] spec : invalid) {
                VkGlVertexArray.pointer(0, spec[0], spec[1], true, false, spec[2], 0);
                error(spec[1] == GL_FLOAT ? GL_INVALID_VALUE : GL_INVALID_ENUM, "invalid pointer size/type/stride");
                check(a.buffer == source && a.size == 2 && a.type == GL_FLOAT && a.stride == 8 && !a.normalized,
                        "invalid pointer declaration leaves previous description intact");
            }
            VkGlVertexArray.pointer(0, 2, GL_FLOAT, false, false, 0, -1); error(GL_INVALID_VALUE, "negative pointer offset");
            VkGlVertexArray.pointer(0, 2, GL_FLOAT, false, true, 0, 0); error(GL_INVALID_ENUM, "IPointer rejects floating source type");
            VkGlVertexArray.enable(16, true); error(GL_INVALID_VALUE, "attribute upper bound");
            VkGlVertexArray.divisor(-1, 1); error(GL_INVALID_VALUE, "negative attribute location");
        }
    }

    /** The default slot is a buffer binding, not a drawable VAO or an inherited VAO field. */
    private static void testDefaultElementSlot() {
        try (Scope s = new Scope()) {
            VkGlVertexArray.bind(0);
            int name = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(8).putInt(0, 17).putInt(4, 29));
            VkGlBuffer object = VkGlBuffer.getBuffer(name);
            VkGlBuffer.glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, name); // Same object must not retain twice.
            int[] read = new int[2];
            VkGlBuffer.glGetBufferSubData(GL_ELEMENT_ARRAY_BUFFER, 0, read);
            check(read[0] == 17 && read[1] == 29, "default ELEMENT upload and readback without VAO");
            check(VRenderSystem.getCompatState().elementArrayBuffer() == name && VkGlVertexArray.elementBuffer() == object,
                    "default effective query and buffer resolver agree");
            VkGlBuffer.glBufferSubData(GL_ELEMENT_ARRAY_BUFFER, 4, new int[]{41});
            ByteBuffer mapped = VkGlBuffer.glMapBuffer(GL_ELEMENT_ARRAY_BUFFER, GL_READ_WRITE);
            check(mapped != null && mapped.getInt(4) == 41, "default ELEMENT SubData and Map resolve same store");
            mapped.putInt(0, 53);
            check(VkGlBuffer.glUnmapBuffer(GL_ELEMENT_ARRAY_BUFFER), "default ELEMENT unmap");
            VkGlBuffer.glGetBufferSubData(GL_ELEMENT_ARRAY_BUFFER, 0, read);
            check(read[0] == 53 && read[1] == 41, "default mapped writes visible to readback");
            error(GL_NO_ERROR, "default buffer operations accepted");
            rejected(arrays(List.of(), 0, 1, 1), GL_INVALID_OPERATION, "VAO zero cannot draw arrays with default slot");
            rejected(draw(List.of(), GL_POINTS, 0, 1, true, GL_UNSIGNED_BYTE, 0, 1, 0), GL_INVALID_OPERATION,
                    "VAO zero cannot draw elements from valid default store");
            int vao = s.vao();
            check(VkGlVertexArray.elementBuffer() == null && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                    "new VAO does not inherit default ELEMENT");
            int own = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(4).putInt(0, 67));
            VkGlVertexArray.bind(0);
            check(VRenderSystem.getCompatState().elementArrayBuffer() == name, "VAO to zero restores default query");
            VkGlVertexArray.bind(vao);
            check(VRenderSystem.getCompatState().elementArrayBuffer() == own, "zero to VAO restores own query");
            VkGlBuffer.glDeleteBuffers(name); // Default is hidden by a different current VAO binding.
            check(object.getData() == null, "hidden default deletion releases repeated binding exactly once");
            check(VRenderSystem.getCompatState().elementArrayBuffer() == own && VkGlVertexArray.elementBuffer() == VkGlBuffer.getBuffer(own),
                    "hidden default deletion does not change current VAO binding");
            VkGlVertexArray.bind(0);
            check(VkGlVertexArray.elementBuffer() == null && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                    "hidden default deletion persists when zero rebound");
            int sharedName = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(4).putInt(0, 79));
            VkGlBuffer shared = VkGlBuffer.getBuffer(sharedName);
            VkGlVertexArray.bind(vao); VkGlBuffer.glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, sharedName);
            VkGlVertexArray.bind(0); VkGlBuffer.glDeleteBuffers(sharedName);
            check(VkGlVertexArray.elementBuffer() == null && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                    "deleting active default clears default query");
            check(shared.byteSize() == 4, "unbound VAO retains shared deleted default object");
            VkGlVertexArray.bind(vao);
            check(VkGlVertexArray.elementBuffer() == shared && VRenderSystem.getCompatState().elementArrayBuffer() == sharedName,
                    "unbound VAO retained identity is not default slot");
            VkGlVertexArray.delete(vao);
            check(shared.getData() == null, "last VAO reference release frees deleted shared store");
            int replacement = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(4));
            VkGlBuffer replaced = VkGlBuffer.getBuffer(replacement);
            int finalDefault = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(4));
            VkGlBuffer.glDeleteBuffers(replacement);
            check(replaced.getData() == null, "replacing default binding releases previous reference");
            int temporaryVao = s.vao();
            VkGlVertexArray.delete(temporaryVao);
            check(VRenderSystem.getCompatState().elementArrayBuffer() == finalDefault,
                    "deleting current VAO restores nonzero default slot");
            VkGlBuffer.glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
            VkGlBuffer finalObject = VkGlBuffer.getBuffer(finalDefault);
            VkGlBuffer.glDeleteBuffers(finalDefault);
            check(finalObject.getData() == null && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                    "default unbind releases its reference before name deletion");
            int both = s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(4));
            VkGlBuffer bothObject = VkGlBuffer.getBuffer(both);
            s.vao(); VkGlBuffer.glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, both);
            VkGlBuffer.glDeleteBuffers(both);
            check(bothObject.getData() == null && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                    "deletion clears shared default and current VAO without duplicate reference leaks");
            VkGlVertexArray.bind(0);
            check(VRenderSystem.getCompatState().elementArrayBuffer() == 0, "deleted shared default cannot reappear");
            error(GL_NO_ERROR, "default binding lifecycle cleanup");
        }
    }

    private static void testInterleavedAndFreshStores() {
        try (Scope s = new Scope()) {
            s.vao();
            ByteBuffer records = data(40);
            records.putFloat(4, 1).putFloat(8, 2).put(12, (byte) 0).put(13, (byte) 127).put(14, (byte) 255);
            records.putFloat(20, 3).putFloat(24, 4).put(28, (byte) 255).put(29, (byte) 0).put(30, (byte) 64);
            int id = s.attribute(0, 2, GL_FLOAT, false, false, 16, 4, records);
            VkGlVertexArray.pointer(2, 3, GL_UNSIGNED_BYTE, true, false, 16, 12); VkGlVertexArray.enable(2, true);
            s.attribute(5, 1, GL_SHORT, false, true, 0, 0, data(4).putShort(0, (short) -123).putShort(2, (short) 456));
            List<GlVertexDraw.Input> inputs = List.of(new GlVertexDraw.Input(0, "vec2"), new GlVertexDraw.Input(2, "vec3"), new GlVertexDraw.Input(5, "int"));
            try (var p = valid(arrays(inputs, 0, 2, 1), "interleaved, offset and separate-buffer packing")) {
                check(p.vertices.remaining() == 96 && p.firstVertex == 0 && p.vertexCount == 2, "two vertices contain three expanded vec4 records");
                vector(p.vertices, 0, "first position", 1, 2, 0, 1);
                vector(p.vertices, 48, "second position", 3, 4, 0, 1);
                vector(p.vertices, 16, "normalized RGB", 0, 127f / 255, 1, 1);
                vector(p.vertices, 64, "second normalized RGB", 1, 0, 64f / 255, 1);
                integers(p.vertices, 32, "integer scalar defaults", -123, 0, 0, 1);
                integers(p.vertices, 80, "stride-zero advances by scalar width", 456, 0, 0, 1);
            }
            VkGlBuffer.glBindBuffer(GL_ARRAY_BUFFER, id);
            VkGlBuffer.glBufferSubData(GL_ARRAY_BUFFER, 4, new float[]{91, 92});
            try (var p = valid(arrays(inputs, 0, 1, 1), "draw resolves latest SubData")) { vector(p.vertices, 0, "updated position", 91, 92, 0, 1); }
            records.putFloat(4, -7).putFloat(8, -8);
            VkGlBuffer.glBufferData(GL_ARRAY_BUFFER, records, GL_DYNAMIC_DRAW);
            VkGlBuffer.getBuffer(id).getData().position(36).limit(40);
            try (var p = valid(arrays(inputs, 0, 1, 1), "draw resolves replacement store independently of backing bounds")) {
                vector(p.vertices, 0, "replacement position", -7, -8, 0, 1);
            }
        }
    }

    private static void testScalarConversions() {
        // Fixed GL conversion answers, not a second implementation of the packing algorithm.
        scalar(GL_BYTE, false, data(2).put(0, (byte) -128).put(1, (byte) 127), -128, 127);
        scalar(GL_BYTE, true, data(2).put(0, (byte) -128).put(1, (byte) 127), -1, 1);
        scalar(GL_UNSIGNED_BYTE, false, data(2).put(0, (byte) 0).put(1, (byte) 255), 0, 255);
        scalar(GL_UNSIGNED_BYTE, true, data(2).put(0, (byte) 0).put(1, (byte) 255), 0, 1);
        scalar(GL_SHORT, true, data(4).putShort(0, Short.MIN_VALUE).putShort(2, Short.MAX_VALUE), -1, 1);
        scalar(GL_UNSIGNED_SHORT, true, data(4).putShort(0, (short) 0).putShort(2, (short) -1), 0, 1);
        scalar(GL_INT, true, data(8).putInt(0, Integer.MIN_VALUE).putInt(4, Integer.MAX_VALUE), -1, 1);
        scalar(GL_UNSIGNED_INT, true, data(8).putInt(0, 0).putInt(4, -1), 0, 1);
        scalar(GL_INT, false, data(8).putInt(0, -123456).putInt(4, 123456), -123456, 123456);
        scalar(GL_UNSIGNED_INT, false, data(8).putInt(0, -1).putInt(4, 17), 4294967296f, 17);
        scalar(GL_FLOAT, false, floats(-0.5f, 2.25f), -0.5f, 2.25f);
        scalar(GL_DOUBLE, false, data(16).putDouble(0, 1.25).putDouble(8, -2.5), 1.25f, -2.5f);
        scalar(GL_HALF_FLOAT, false, data(4).putShort(0, (short) 0x3c00).putShort(2, (short) 0xc000), 1, -2);
        scalar(GL_HALF_FLOAT, false, data(4).putShort(0, (short) 1).putShort(2, (short) 0x8001), Math.scalb(1f, -24), -Math.scalb(1f, -24));
        scalar(GL_HALF_FLOAT, false, data(4).putShort(0, (short) 0x8000).putShort(2, (short) 0x7c00), -0.0f, Float.POSITIVE_INFINITY);
        scalar(GL_HALF_FLOAT, false, data(4).putShort(0, (short) 0xfc00).putShort(2, (short) 0x7e00), Float.NEGATIVE_INFINITY, Float.NaN);
        scalar(GL_FLOAT, false, floats(-0.0f, Float.NaN), -0.0f, Float.NaN);
        integerSourceCase(GL_BYTE, "int", data(1).put(0, (byte) -1), -1);
        integerSourceCase(GL_BYTE, "uint", data(1).put(0, (byte) -1), -1);
        integerSourceCase(GL_UNSIGNED_BYTE, "int", data(1).put(0, (byte) 255), 255);
        integerSourceCase(GL_UNSIGNED_BYTE, "uint", data(1).put(0, (byte) 255), 255);
        integerSourceCase(GL_SHORT, "int", data(2).putShort(0, (short) -1), -1);
        integerSourceCase(GL_SHORT, "uint", data(2).putShort(0, (short) -1), -1);
        integerSourceCase(GL_UNSIGNED_SHORT, "int", data(2).putShort(0, (short) 65535), 65535);
        integerSourceCase(GL_UNSIGNED_SHORT, "uint", data(2).putShort(0, (short) 65535), 65535);
        integerSourceCase(GL_INT, "int", data(4).putInt(0, -1), -1);
        integerSourceCase(GL_INT, "uint", data(4).putInt(0, -1), -1);
        integerSourceCase(GL_UNSIGNED_INT, "int", data(4).putInt(0, -1), -1);
        integerSourceCase(GL_UNSIGNED_INT, "uint", data(4).putInt(0, -1), -1);
    }
    private static void integerSourceCase(int type, String shaderType, ByteBuffer source, int expected) {
        try (Scope s = new Scope()) {
            s.vao(); s.attribute(0, 1, type, false, true, 0, 0, source);
            try (var p = valid(arrays(List.of(new GlVertexDraw.Input(0, shaderType)), 0, 1, 1),
                    "integer source " + type + " to " + shaderType)) {
                integers(p.vertices, 0, "integer source bit pattern", expected, 0, 0, 1);
                int expectedFormat = shaderType.equals("uint") ? VK_FORMAT_R32G32B32A32_UINT : VK_FORMAT_R32G32B32A32_SINT;
                check(p.layout.attributes().get(0).format() == expectedFormat, "integer shader format follows destination category");
            }
        }
    }
    private static void scalar(int type, boolean normalized, ByteBuffer source, float first, float second) {
        try (Scope s = new Scope()) {
            s.vao(); s.attribute(0, 1, type, normalized, false, 0, 0, source);
            try (var p = valid(arrays(POSITION, 0, 2, 1), "scalar conversion type=" + type + " normalized=" + normalized)) {
                vector(p.vertices, 0, "scalar first record", first, 0, 0, 1);
                vector(p.vertices, 16, "scalar second record", second, 0, 0, 1);
            }
        }
    }

    private static void testInstancesAndNativeLayout() {
        try (Scope s = new Scope()) {
            s.vao(); s.attribute(3, 1, GL_FLOAT, false, false, 0, 0, floats(2, 4));
            s.attribute(4, 1, GL_FLOAT, false, false, 0, 0, floats(10, 20, 30, 40, 50)); VkGlVertexArray.divisor(4, 1);
            s.attribute(7, 1, GL_FLOAT, false, false, 0, 0, floats(100, 200, 300)); VkGlVertexArray.divisor(7, 2);
            s.attribute(9, 1, GL_FLOAT, false, false, 0, 0, floats(999)); VkGlVertexArray.divisor(9, -1);
            List<GlVertexDraw.Input> inputs = List.of(new GlVertexDraw.Input(4, "float"), new GlVertexDraw.Input(3, "float"),
                    new GlVertexDraw.Input(7, "float"), new GlVertexDraw.Input(9, "float"));
            try (var p = valid(arrays(inputs, 0, 2, 5), "divisors one, two and unsigned 0xffffffff")) {
                check(p.instanceCount == 5 && p.instances.remaining() == 240 && p.vertices.remaining() == 32, "split vertex/instance streams");
                float[] repeated = {100, 100, 200, 200, 300};
                for (int i = 0; i < 5; i++) {
                    vector(p.instances, i * 48, "divisor one instance " + i, 10 * (i + 1), 0, 0, 1);
                    vector(p.instances, i * 48 + 16, "divisor two instance " + i, repeated[i], 0, 0, 1);
                    vector(p.instances, i * 48 + 32, "unsigned-large divisor instance " + i, 999, 0, 0, 1);
                }
                check(p.layout.bindings().equals(List.of(new VertexInputLayout.Binding(0, 16, VK_VERTEX_INPUT_RATE_VERTEX),
                        new VertexInputLayout.Binding(1, 48, VK_VERTEX_INPUT_RATE_INSTANCE))), "layout splits binding rates with packed strides");
                check(p.layout.attributes().equals(List.of(new VertexInputLayout.Attribute(4, 1, VK_FORMAT_R32G32B32A32_SFLOAT, 0),
                        new VertexInputLayout.Attribute(3, 0, VK_FORMAT_R32G32B32A32_SFLOAT, 0),
                        new VertexInputLayout.Attribute(7, 1, VK_FORMAT_R32G32B32A32_SFLOAT, 16),
                        new VertexInputLayout.Attribute(9, 1, VK_FORMAT_R32G32B32A32_SFLOAT, 32))), "shader locations remain independent of buffer bindings");
                nativeLayout(p.layout);
            }
        }
    }
    private static void nativeLayout(VertexInputLayout layout) {
        try (var bindings = VkVertexInputBindingDescription.calloc(layout.bindings().size() + 2);
             var attributes = VkVertexInputAttributeDescription.calloc(layout.attributes().size() + 2)) {
            bindings.get(0).stride(12345); attributes.get(0).location(12345);
            bindings.position(1).limit(1 + layout.bindings().size());
            attributes.position(1).limit(1 + layout.attributes().size());
            layout.fillBindings(bindings); layout.fillAttributes(attributes);
            check(bindings.position() == 1 && bindings.remaining() == layout.bindings().size(), "fillBindings preserves caller bounds");
            check(attributes.position() == 1 && attributes.remaining() == layout.attributes().size(), "fillAttributes preserves caller bounds");
            for (int i = 0; i < layout.bindings().size(); i++) {
                var expected = layout.bindings().get(i); var actual = bindings.get(i + 1);
                check(actual.binding() == expected.binding() && actual.stride() == expected.stride()
                        && actual.inputRate() == expected.inputRate(), "native binding fields " + i);
            }
            for (int i = 0; i < layout.attributes().size(); i++) {
                var expected = layout.attributes().get(i); var actual = attributes.get(i + 1);
                check(actual.location() == expected.location() && actual.binding() == expected.binding()
                        && actual.format() == expected.format() && actual.offset() == expected.offset(), "native attribute fields " + i);
            }
            bindings.clear(); attributes.clear();
            check(bindings.get(0).stride() == 12345 && attributes.get(0).location() == 12345, "native fills do not overwrite before target position");
            check(bindings.get(bindings.capacity() - 1).stride() == 0 && attributes.get(attributes.capacity() - 1).location() == 0,
                    "native fills do not overwrite after target limit");
            expectIllegal(() -> layout.fillBindings(bindings), "mismatched native binding count rejected");
            expectIllegal(() -> layout.fillAttributes(attributes), "mismatched native attribute count rejected");
        }
    }

    private static void testIndicesAndTopology() {
        try (Scope s = new Scope()) {
            s.vao(); s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(0, 10, 20, 30, 40, 50, 60, 70));
            s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(5).put(0, (byte) 99).put(1, (byte) 2).put(2, (byte) 0).put(3, (byte) 1));
            try (var p = valid(draw(POSITION, GL_TRIANGLES, 0, 3, true, GL_UNSIGNED_BYTE, 1, 1, 2), "u8 plus positive baseVertex")) {
                check(p.indexType == VK_INDEX_TYPE_UINT16, "u8 indices promoted to Vulkan u16"); indices(p, "positive signed baseVertex and last provoking vertex", 3, 4, 2);
                vector(p.vertices, 64, "baseVertex fetches actual vertex", 40, 0, 0, 1);
            }
            VkGlBuffer.glBufferData(GL_ELEMENT_ARRAY_BUFFER, data(6).putShort(0, (short) 4).putShort(2, (short) 2).putShort(4, (short) 3), GL_STATIC_DRAW);
            try (var p = valid(draw(POSITION, GL_TRIANGLES, 0, 3, true, GL_UNSIGNED_SHORT, 0, 1, -2), "u16 plus negative baseVertex")) {
                indices(p, "negative signed baseVertex and last provoking vertex", 1, 2, 0);
            }
            VkGlBuffer.glBufferData(GL_ELEMENT_ARRAY_BUFFER, new int[]{2, 0, 1}, GL_STATIC_DRAW);
            try (var p = valid(draw(POSITION, GL_TRIANGLES, 0, 3, true, GL_UNSIGNED_INT, 0, 1, 0), "u32 source type retained")) {
                check(p.indexType == VK_INDEX_TYPE_UINT32, "u32 draw is not silently narrowed"); indices(p, "u32 triangle cyclic order", 1, 2, 0);
            }
            try (var p = valid(draw(POSITION, GL_TRIANGLE_STRIP, 2, 5, false, 0, 0, 1, 0), "triangle strip with nonzero first")) {
                indices(p, "strip preserves GL alternating winding and last provoking vertex", 4, 2, 3, 5, 4, 3, 6, 4, 5);
                check(p.firstVertex == 0 && p.topology == VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, "converted strip uses explicit indices and triangle list");
                vector(p.vertices, 64, "absolute indices preserve first and gl_VertexID", 40, 0, 0, 1);
            }
            try (var p = valid(draw(POSITION, GL_TRIANGLE_FAN, 2, 5, false, 0, 0, 1, 0), "triangle fan with nonzero first")) {
                indices(p, "fan anchor, winding and last provoking vertex", 4, 2, 3, 5, 2, 4, 6, 2, 5);
            }
            try (var p = valid(draw(POSITION, GL_LINE_STRIP, 2, 4, false, 0, 0, 1, 0), "line strip")) {
                indices(p, "line strip adjacency and last provoking vertex", 3, 2, 4, 3, 5, 4);
                check(p.topology == VK_PRIMITIVE_TOPOLOGY_LINE_LIST, "line strip lowered to line list");
            }
            VkGlBuffer.glBufferData(GL_ELEMENT_ARRAY_BUFFER, new int[]{6, 2, 5, 3, 4}, GL_STATIC_DRAW);
            try (var p = valid(draw(POSITION, GL_TRIANGLE_STRIP, 0, 5, true, GL_UNSIGNED_INT, 0, 1, -1), "indexed strip and signed base")) {
                indices(p, "indexed strip winding and provoking vertex use source order", 4, 5, 1, 2, 4, 1, 3, 4, 2);
            }
            try (var p = valid(draw(POSITION, GL_POINTS, 2, 3, false, 0, 0, 1, 0), "direct points")) {
                check(p.indices == null && p.firstVertex == 2 && p.vertexCount == 3, "points preserve first/count without inventing indices");
                check(p.topology == VK_PRIMITIVE_TOPOLOGY_POINT_LIST, "points topology");
            }
            try (var p = valid(draw(POSITION, GL_LINES, 2, 5, false, 0, 0, 1, 0), "line list with incomplete tail")) {
                indices(p, "line list reverses endpoints for flat shading and discards odd tail", 3, 2, 5, 4);
                check(p.firstVertex == 0, "converted line list uses absolute vertex IDs");
            }
            try (var p = valid(draw(POSITION, GL_TRIANGLES, 2, 5, false, 0, 0, 1, 0), "triangle list with incomplete tail")) {
                indices(p, "triangle list rotates last to first without changing winding and discards tail", 4, 2, 3);
                check(p.firstVertex == 0, "converted triangle list uses absolute vertex IDs");
            }
            for (int mode : new int[]{GL_TRIANGLE_STRIP, GL_TRIANGLE_FAN}) {
                try (var p = valid(draw(POSITION, mode, 0, 2, false, 0, 0, 1, 0), "incomplete primitive")) {
                    check(p.indexCount == 0 && p.empty(), "fewer than three vertices produce no triangle");
                }
            }
        }
        try (Scope s = new Scope()) {
            s.vao(); s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(1).put(0, (byte) 255));
            try (var p = valid(draw(List.of(), GL_POINTS, 0, 1, true, GL_UNSIGNED_BYTE, 0, 1, 65281), "baseVertex crosses u16 boundary")) {
                check(p.indexType == VK_INDEX_TYPE_UINT32, "adjusted value 65536 requires u32"); indices(p, "no truncation after u8 plus base", 65536);
            }
        }
    }

    private static void testDisabledDefaults() {
        try (Scope s = new Scope()) {
            s.vao();
            List<GlVertexDraw.Input> inputs = List.of(new GlVertexDraw.Input(0, "vec4"), new GlVertexDraw.Input(1, "ivec4"), new GlVertexDraw.Input(2, "uvec4"));
            try (var p = valid(arrays(inputs, 0, 2, 1), "disabled attributes use initial current values without ARRAY buffers")) {
                for (int i = 0; i < 2; i++) {
                    vector(p.vertices, i * 48, "disabled float default", 0, 0, 0, 1);
                    integers(p.vertices, i * 48 + 16, "disabled signed default", 0, 0, 0, 1);
                    integers(p.vertices, i * 48 + 32, "disabled unsigned default", 0, 0, 0, 1);
                }
                check(p.layout.attributes().get(1).format() == VK_FORMAT_R32G32B32A32_SINT
                        && p.layout.attributes().get(2).format() == VK_FORMAT_R32G32B32A32_UINT, "integer shader defaults use integer Vulkan formats");
                nativeLayout(p.layout);
            }
            s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(77)); VkGlVertexArray.enable(0, false); VkGlVertexArray.divisor(0, 2);
            try (var p = valid(arrays(POSITION, 0, 1, 3), "disabled array ignores stored pointer and divisor")) {
                vector(p.vertices, 0, "disabled pointer is not fetched", 0, 0, 0, 1);
                check(p.layout.bindings().size() == 1 && p.layout.bindings().get(0).inputRate() == VK_VERTEX_INPUT_RATE_VERTEX,
                        "disabled divisor must not create instance binding");
            }
        }
    }

    private static void testDrawValidation() {
        try (Scope s = new Scope()) {
            s.vao(); int source = s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(1, 2, 3));
            rejected(GlVertexDraw.prepare(POSITION, false, GL_TRIANGLES, 0, 1, false, 0, 0, 1, 0), GL_INVALID_OPERATION, "missing linked program");
            for (int mode : new int[]{GL_LINE_LOOP, GL_QUADS, GL_POLYGON, -1})
                rejected(draw(POSITION, mode, 0, 1, false, 0, 0, 1, 0), GL_INVALID_ENUM, "unsupported mode " + mode);
            rejected(arrays(POSITION, -1, 1, 1), GL_INVALID_VALUE, "negative first");
            rejected(arrays(POSITION, 0, -1, 1), GL_INVALID_VALUE, "negative count");
            rejected(arrays(POSITION, 0, 1, -1), GL_INVALID_VALUE, "negative instances");
            rejected(arrays(POSITION, 2, 2, 1), GL_INVALID_OPERATION, "vertex range exceeds store");
            rejected(arrays(POSITION, Integer.MAX_VALUE, 2, 1), GL_INVALID_OPERATION, "first plus count must not overflow");
            VkGlBuffer.glMapBuffer(GL_ARRAY_BUFFER, GL_READ_ONLY);
            rejected(arrays(POSITION, 0, 1, 1), GL_INVALID_OPERATION, "mapped vertex source");
            check(VkGlBuffer.glUnmapBuffer(GL_ARRAY_BUFFER), "vertex map cleanup");
            s.attribute(12, 1, GL_FLOAT, false, false, 0, 0, floats(1));
            rejected(arrays(POSITION, 0, 2, 1), GL_INVALID_OPERATION, "all enabled arrays checked even when shader does not consume them");
            VkGlVertexArray.enable(12, false);
            VkGlBuffer.glBindBuffer(GL_ARRAY_BUFFER, source);
            VkGlVertexArray.pointer(0, 1, GL_FLOAT, false, false, Integer.MAX_VALUE, Long.MAX_VALUE - 4);
            rejected(arrays(POSITION, 0, 2, 1), GL_INVALID_OPERATION, "offset plus stride overflow rejected");
            VkGlVertexArray.pointer(0, 1, GL_FLOAT, false, false, 0, 0);
            rejected(arrays(List.of(new GlVertexDraw.Input(0, "ivec4")), 0, 1, 1), GL_INVALID_OPERATION, "float Pointer cannot feed ivec input");
            rejected(arrays(List.of(new GlVertexDraw.Input(0, "vec4"), new GlVertexDraw.Input(0, "float")), 0, 1, 1), GL_INVALID_OPERATION, "duplicate shader location");
            rejected(arrays(List.of(new GlVertexDraw.Input(16, "vec4")), 0, 1, 1), GL_INVALID_OPERATION, "shader location outside VAO limit");
            rejected(arrays(List.of(new GlVertexDraw.Input(0, "mat4")), 0, 1, 1), GL_INVALID_OPERATION, "unexpanded matrix shader input");
            VkGlVertexArray.pointer(0, 1, GL_INT, false, true, 0, 0);
            rejected(arrays(POSITION, 0, 1, 1), GL_INVALID_OPERATION, "IPointer cannot feed float input");
            try (var p = valid(arrays(List.of(new GlVertexDraw.Input(0, "uint")), 0, 1, 1), "signed integer source feeds unsigned shader input")) {
                integers(p.vertices, 0, "signed source raw bits retained", Float.floatToRawIntBits(1), 0, 0, 1);
            }
            VkGlVertexArray.pointer(0, 1, GL_FLOAT, false, false, 0, 0);
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_SHORT, 0, 1, 0), GL_INVALID_OPERATION, "indexed draw without ELEMENT");
            s.buffer(GL_ELEMENT_ARRAY_BUFFER, data(4).putInt(0, -1));
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_FLOAT, 0, 1, 0), GL_INVALID_ENUM, "unsupported index type");
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_BYTE, -1, 1, 0), GL_INVALID_VALUE, "negative index offset");
            rejected(draw(POSITION, GL_TRIANGLES, 0, 2, true, GL_UNSIGNED_SHORT, 1, 1, 0), GL_INVALID_OPERATION, "ELEMENT byte range exceeds store");
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_SHORT, Long.MAX_VALUE, 1, 0), GL_INVALID_OPERATION, "ELEMENT offset cannot wrap");
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_INT, 0, 1, 0), GL_INVALID_OPERATION, "unsigned u32 index cannot become negative Java vertex");
            VkGlBuffer.glBufferData(GL_ELEMENT_ARRAY_BUFFER, new int[]{0}, GL_STATIC_DRAW);
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_INT, 0, 1, -1), GL_INVALID_OPERATION, "negative adjusted baseVertex");
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_INT, 0, 1, Integer.MAX_VALUE), GL_INVALID_OPERATION, "adjusted baseVertex cannot overflow vertex domain");
            VkGlBuffer.glBufferData(GL_ELEMENT_ARRAY_BUFFER, new int[]{3}, GL_STATIC_DRAW);
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_INT, 0, 1, 0), GL_INVALID_OPERATION, "valid ELEMENT read but referenced vertex out of bounds");
            VkGlBuffer.glMapBuffer(GL_ELEMENT_ARRAY_BUFFER, GL_READ_ONLY);
            rejected(draw(POSITION, GL_TRIANGLES, 0, 1, true, GL_UNSIGNED_INT, 0, 1, 0), GL_INVALID_OPERATION, "mapped ELEMENT source");
            check(VkGlBuffer.glUnmapBuffer(GL_ELEMENT_ARRAY_BUFFER), "ELEMENT map cleanup");
            try (var p = valid(arrays(POSITION, 0, 0, 1), "zero count")) { check(p.empty() && p.vertices == null, "zero count creates empty allocation-free packet"); }
            try (var p = valid(arrays(POSITION, 0, 3, 0), "zero instances")) { check(p.empty() && p.instances == null, "zero instances creates empty allocation-free packet"); }
            try (var p = valid(arrays(POSITION, 0, 1, 1), "valid draw after every rejected call")) {
                vector(p.vertices, 0, "rejected draws preserve source state", 1, 0, 0, 1);
            }
        }
        try (Scope s = new Scope()) {
            s.vao();
            check(GlVertexDraw.MAX_PACKET_BYTES == 256L * 1024 * 1024, "packet resource limit is exactly 256 MiB");
            rejected(arrays(List.of(), 0, (int) (GlVertexDraw.MAX_PACKET_BYTES / 4) + 1, 1), GL_OUT_OF_MEMORY, "index workspace budget guarded before allocating huge arrays");
            // Disabled defaults need no source allocation: ask for one vec4 beyond the packet budget.
            rejected(arrays(POSITION, 0, (int) (GlVertexDraw.MAX_PACKET_BYTES / 16) + 1, 1), GL_OUT_OF_MEMORY, "expanded vertex budget rejected before native allocation");
            s.attribute(0, 1, GL_FLOAT, false, false, 0, 0, floats(1)); VkGlVertexArray.divisor(0, -1);
            rejected(arrays(POSITION, 0, 1, (int) (GlVertexDraw.MAX_PACKET_BYTES / 16) + 1), GL_OUT_OF_MEMORY, "expanded instance budget rejected before allocation");
            VkGlVertexArray.divisor(0, 2);
            rejected(arrays(POSITION, 0, 1, 3), GL_INVALID_OPERATION, "instance divisor range checked at last fetched record");
        }
    }

    private static void expectIllegal(Runnable action, String message) {
        boolean thrown = false;
        try { action.run(); } catch (IllegalArgumentException expected) { thrown = true; }
        check(thrown, message);
    }
    private static void testLayoutValueSemantics() {
        var bindings = new ArrayList<>(List.of(new VertexInputLayout.Binding(2, 32, VK_VERTEX_INPUT_RATE_VERTEX)));
        var attrs = new ArrayList<>(List.of(new VertexInputLayout.Attribute(5, 2, VK_FORMAT_R32G32B32A32_SFLOAT, 16)));
        var layout = new VertexInputLayout(bindings, attrs); bindings.clear(); attrs.clear();
        check(layout.bindings().size() == 1 && layout.attributes().size() == 1, "layout snapshots mutable input lists");
        check(layout.equals(new VertexInputLayout(List.of(new VertexInputLayout.Binding(2, 32, 0)),
                List.of(new VertexInputLayout.Attribute(5, 2, VK_FORMAT_R32G32B32A32_SFLOAT, 16)))), "equivalent layout is a value key");
        boolean immutable = false;
        try { layout.bindings().clear(); } catch (UnsupportedOperationException expected) { immutable = true; }
        check(immutable, "layout exposes immutable binding list");
        expectIllegal(() -> new VertexInputLayout(List.of(new VertexInputLayout.Binding(0, 16, 0), new VertexInputLayout.Binding(0, 32, 1)), List.of()), "duplicate layout binding");
        expectIllegal(() -> new VertexInputLayout(List.of(), List.of(new VertexInputLayout.Attribute(0, 1, VK_FORMAT_R32_SFLOAT, 0))), "attribute references missing binding");
        expectIllegal(() -> new VertexInputLayout(List.of(new VertexInputLayout.Binding(0, 16, 0)),
                List.of(new VertexInputLayout.Attribute(0, 0, VK_FORMAT_R32_SFLOAT, 0), new VertexInputLayout.Attribute(0, 0, VK_FORMAT_R32_SFLOAT, 4))), "duplicate layout location");
        expectIllegal(() -> new VertexInputLayout.Binding(0, -1, 0), "negative binding stride");
        expectIllegal(() -> new VertexInputLayout.Binding(0, 16, 2), "unsupported binding rate");
        expectIllegal(() -> new VertexInputLayout.Attribute(0, 0, VK_FORMAT_R32_SFLOAT, -1), "negative attribute offset");
        nativeLayout(layout);
    }
}
