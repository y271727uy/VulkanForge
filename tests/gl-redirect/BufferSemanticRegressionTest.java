package test.glredirect;

import net.vulkanmod.gl.GlBufferLimits;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.integration.opengl.GlBufferUniformBlock;
import net.vulkanmod.vulkan.VRenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

import static org.lwjgl.opengl.GL32.*;

/** Real CPU stores and real compatibility UBO.update; no game, GL context or GPU is created. */
public final class BufferSemanticRegressionTest {
    private static int assertions;
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static void error(int expected, String message) {
        int actual = VRenderSystem.getCompatState().errors().getAndClear();
        check(actual == expected, message + ": expected 0x" + Integer.toHexString(expected)
                + ", actual 0x" + Integer.toHexString(actual));
    }
    private static int store(int target, int size) {
        int id = VkGlBuffer.glGenBuffers();
        VkGlBuffer.glBindBuffer(target, id);
        VkGlBuffer.glBufferData(target, size, GL_DYNAMIC_DRAW);
        return id;
    }
    public static void main(String[] args) {
        testTransfersAndErrors();
        testIndexedBindingsAndUploads();
        testMapping();
        testLegacyTargets();
        testIdentificationStrings();
        error(GL_NO_ERROR, "no unexpected pending errors");
        System.out.println("PASS real buffer/UBO semantics assertions=" + assertions);
    }

    /** One answer for both paths (native provider and call-site dispatch); unknown names are rejected. */
    private static void testIdentificationStrings() {
        check(net.vulkanmod.integration.opengl.GlCompatStrings.get(0x1F02).equals("3.0 VulkanMod Compatibility"), "GL_VERSION");
        check(net.vulkanmod.integration.opengl.GlCompatStrings.get(0x1F00).equals("VulkanMod"), "GL_VENDOR");
        check(net.vulkanmod.integration.opengl.GlCompatStrings.get(0x1F01) != null, "GL_RENDERER");
        check(net.vulkanmod.integration.opengl.GlCompatStrings.get(0x8B8C).startsWith("1.50"), "GL_SHADING_LANGUAGE_VERSION");
        check(net.vulkanmod.integration.opengl.GlCompatStrings.get(0x1F03).isEmpty(), "no extension advertised");
        check(net.vulkanmod.integration.opengl.GlCompatStrings.get(0x1F04) == null
                && net.vulkanmod.integration.opengl.GlCompatStrings.get(0) == null, "unknown names rejected");
    }

    private static void testTransfersAndErrors() {
        VkGlBuffer.glBufferData(-1, 16, GL_STATIC_DRAW);
        error(GL_INVALID_ENUM, "invalid target");
        VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, -1, GL_STATIC_DRAW);
        error(GL_INVALID_VALUE, "negative allocation before binding");
        VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 8, GL_STATIC_DRAW);
        error(GL_INVALID_OPERATION, "missing binding");
        VkGlBuffer.glBindBuffer(GL_UNIFORM_BUFFER, -1);
        error(GL_INVALID_OPERATION, "unknown unsigned name");
        int id = store(GL_UNIFORM_BUFFER, 32);
        ByteBuffer source = MemoryUtil.memAlloc(40).order(ByteOrder.nativeOrder());
        ByteBuffer output = MemoryUtil.memAlloc(40).order(ByteOrder.nativeOrder());
        try {
            for (int i = 0; i < source.capacity(); i++) source.put(i, (byte) (i + 1));
            source.position(4).limit(36);
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, source, GL_STATIC_DRAW);
            check(source.position() == 4 && source.limit() == 36, "BufferData preserves source bounds");
            check(VkGlBuffer.getBuffer(id).getData().capacity() == 32, "BufferData uses remaining bytes");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, 32, MemoryUtil.memAddress(output));
            check(output.get(0) == 5 && output.get(31) == 36, "native-address readback");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 8, 4, MemoryUtil.memAddress(source));
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 8, 4, MemoryUtil.memAddress(output));
            check(output.get(0) == 5 && output.get(3) == 8, "pointer SubData writes exact requested slice");
            error(GL_NO_ERROR, "valid transfers");

            byte[] before = new byte[32]; VkGlBuffer.getBuffer(id).getData().duplicate().get(before);
            long[][] bad = {{-1, 1}, {31, 2}, {Long.MAX_VALUE, 8}, {1, Long.MAX_VALUE}, {0, -1}};
            for (long[] range : bad) {
                VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, range[0], range[1], MemoryUtil.memAddress(source));
                error(GL_INVALID_VALUE, "invalid SubData range " + Arrays.toString(range));
                byte[] after = new byte[32]; VkGlBuffer.getBuffer(id).getData().duplicate().get(after);
                check(Arrays.equals(before, after), "failed SubData does not reallocate or modify bytes");
            }
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 0, 4, 0);
            error(GL_INVALID_VALUE, "null nonempty client source rejected");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 31, 2, MemoryUtil.memAddress(output));
            error(GL_INVALID_VALUE, "readback range checked");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, 4, 0);
            error(GL_INVALID_VALUE, "null nonempty output rejected");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 32, 0, 0);
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 32, 0, 0);
            error(GL_NO_ERROR, "empty transfer at end is valid");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, (long) Integer.MAX_VALUE + 1, GL_STATIC_DRAW);
            error(GL_OUT_OF_MEMORY, "valid size beyond CPU store capacity is allocation failure, without truncation");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 48, -1);
            error(GL_INVALID_ENUM, "usage is an enum, not a value error");
            check(VkGlBuffer.getBuffer(id).getData().capacity() == 32, "failed allocation leaves store intact");

            float nan = Float.intBitsToFloat(0x7fc01234);
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, new float[]{1.25f, nan, -0.0f, 4.5f}, GL_DYNAMIC_DRAW);
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 12, new float[]{9.5f});
            float[] floats = new float[4]; VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, floats);
            check(floats[0] == 1.25f && Float.floatToRawIntBits(floats[1]) == 0x7fc01234
                    && Float.floatToRawIntBits(floats[2]) == 0x80000000 && floats[3] == 9.5f,
                    "float arrays preserve native bytes including NaN and signed zero");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, new int[]{11, 22, 33, 44}, GL_DYNAMIC_DRAW);
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 4, new int[]{55, 66});
            int[] ints = new int[4]; VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, ints);
            check(Arrays.equals(ints, new int[]{11, 55, 66, 44}), "int array data/subdata/readback");
            ByteBuffer bytes = ByteBuffer.allocate(24).order(ByteOrder.nativeOrder()); bytes.position(4).limit(20);
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, bytes);
            check(bytes.position() == 4 && bytes.limit() == 20 && bytes.getInt(4) == 11 && bytes.getInt(16) == 44,
                    "ByteBuffer readback respects and preserves destination remaining");
            IntBuffer intBuffer = IntBuffer.allocate(6); intBuffer.position(1).limit(5);
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, intBuffer);
            check(intBuffer.position() == 1 && intBuffer.get(1) == 11 && intBuffer.get(4) == 44, "IntBuffer readback");
            FloatBuffer floatBuffer = FloatBuffer.allocate(6); floatBuffer.position(1).limit(5);
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, floatBuffer);
            check(floatBuffer.position() == 1 && Float.floatToRawIntBits(floatBuffer.get(1)) == 11, "FloatBuffer readback");
            error(GL_NO_ERROR, "typed transfers");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, bytes.asReadOnlyBuffer());
            error(GL_INVALID_VALUE, "readonly ByteBuffer never written via address");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, floatBuffer.asReadOnlyBuffer());
            error(GL_INVALID_VALUE, "readonly FloatBuffer rejected");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, intBuffer.asReadOnlyBuffer());
            error(GL_INVALID_VALUE, "readonly IntBuffer rejected");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 0, (float[]) null);
            error(GL_INVALID_VALUE, "null array rejected");
            // Every GL usage enum is accepted even though this CPU implementation ignores the performance hint.
            for (int usage : new int[]{GL_STREAM_DRAW, GL_STREAM_READ, GL_STREAM_COPY, GL_STATIC_DRAW,
                    GL_STATIC_READ, GL_STATIC_COPY, GL_DYNAMIC_DRAW, GL_DYNAMIC_READ, GL_DYNAMIC_COPY}) {
                VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 0, usage);
                error(GL_NO_ERROR, "supported usage " + usage);
            }
        } finally {
            VkGlBuffer.glDeleteBuffers(id); MemoryUtil.memFree(source); MemoryUtil.memFree(output);
        }
    }

    private static void testIndexedBindingsAndUploads() {
        int first = store(GL_UNIFORM_BUFFER, 64);
        int second = store(GL_UNIFORM_BUFFER, 64);
        ByteBuffer output = MemoryUtil.memAlloc(32).order(ByteOrder.nativeOrder());
        int[] selected = {2};
        GlBufferUniformBlock block = new GlBufferUniformBlock("real-update", 4, 0, 16, () -> selected[0]);
        try {
            VkGlBuffer.glBindBuffer(GL_UNIFORM_BUFFER, first);
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 16, new int[]{101, 102, 103, 104});
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 2, first, 16, 16);
            check(VkGlBuffer.getUniformBufferBinding() == first, "indexed range updates generic target binding");
            check(block.validate(), "range binding provides proven block size");
            block.update(MemoryUtil.memAddress(output));
            check(output.getInt(0) == 101 && output.getInt(12) == 104, "real UBO.update starts at range offset");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 16, new int[]{201, 202, 203, 204});
            block.update(MemoryUtil.memAddress(output));
            check(output.getInt(0) == 201 && output.getInt(12) == 204, "second UBO.update sees latest SubData, not cached bytes");
            check(!VkGlBuffer.validateUniformBinding(2, 32), "range size restricts required data");
            error(GL_INVALID_OPERATION, "undersized range at draw");
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 2, first, 1, 16);
            error(GL_INVALID_VALUE, "range offset alignment");
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 2, first, 64, 16);
            error(GL_INVALID_VALUE, "range exceeds store");
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 2, first, 0, 0);
            error(GL_INVALID_VALUE, "nonzero buffer range must have positive size");
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 2, first, Long.MAX_VALUE - 15, 32);
            error(GL_INVALID_VALUE, "range addition cannot overflow");
            block.update(MemoryUtil.memAddress(output));
            check(output.getInt(0) == 201, "invalid range bind preserves previous binding");

            VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 3, second);
            check(VkGlBuffer.getUniformBufferBinding() == second, "base updates generic target binding");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, new int[]{301, 302, 303, 304}, GL_STATIC_DRAW);
            selected[0] = 3;
            block.update(MemoryUtil.memAddress(output));
            check(output.getInt(0) == 301, "same UBO resolves changed GL block binding point");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 8, GL_STATIC_DRAW);
            check(!block.validate(), "base follows shrink below block size"); error(GL_INVALID_OPERATION, "shrunk base");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, new int[]{401, 402, 403, 404, 405, 406, 407, 408}, GL_STATIC_DRAW);
            check(VkGlBuffer.validateUniformBinding(3, 32), "base follows enlarged store");
            block.update(MemoryUtil.memAddress(output));
            check(output.getInt(0) == 401, "same UBO resolves reallocated CPU address and bytes");
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 3, second, 16, 16);
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 64, GL_STATIC_DRAW);
            check(!VkGlBuffer.validateUniformBinding(3, 32), "range stays fixed after store growth");
            error(GL_INVALID_OPERATION, "range fixed size");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 16, new int[]{501, 502, 503, 504});
            // The texture pack path may change the backing buffer position; buffer semantics are capacity-based.
            VkGlBuffer.getBuffer(second).getData().position(48).limit(52);
            block.update(MemoryUtil.memAddress(output));
            check(output.getInt(0) == 501, "upload ignores legacy backing position/limit");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 16, GL_STATIC_DRAW);
            check(!block.validate(), "fixed range beyond replacement store is not readable");
            error(GL_INVALID_OPERATION, "range invalidated by storage shrink");

            VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 32, first); error(GL_INVALID_VALUE, "index upper bound");
            VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, -1, first); error(GL_INVALID_VALUE, "negative index");
            VkGlBuffer.glBindBufferBase(GL_ARRAY_BUFFER, 0, first); error(GL_INVALID_ENUM, "indexed target must be UBO");
            check(!VkGlBuffer.validateUniformBinding(0, GlBufferLimits.MAX_UNIFORM_BLOCK_SIZE + 1), "64KiB block bound");
            error(GL_INVALID_VALUE, "block bound error");
            VkGlBuffer.glBindBufferRange(GL_UNIFORM_BUFFER, 2, 0, -1, -1);
            check(VkGlBuffer.getUniformBufferBinding() == 0, "range zero unbind ignores range args and updates generic target");
            check(!VkGlBuffer.validateUniformBinding(2, 16), "unbound indexed range rejected");
            error(GL_INVALID_OPERATION, "unbound block error");
            VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 2, first);
            check(!VkGlBuffer.copyUniformBinding(2, 16, 0), "null copy destination rejected");
            error(GL_INVALID_VALUE, "null copy destination");
            VkGlBuffer.glDeleteBuffers(first);
            check(VkGlBuffer.getUniformBufferBinding() == 0 && VkGlBuffer.getBuffer(first) == null, "delete removes object and generic bind");
            check(!VkGlBuffer.validateUniformBinding(2, 16), "delete removes all indexed references");
            error(GL_INVALID_OPERATION, "deleted binding error");
            selected[0] = 2;
            output.putInt(0, 0x12345678);
            boolean uploadFailed = false;
            try { block.update(MemoryUtil.memAddress(output)); }
            catch (IllegalStateException expected) { uploadFailed = true; }
            check(uploadFailed && output.getInt(0) == 0x12345678, "real UBO.update rejects missing binding without fabricated bytes");
            error(GL_INVALID_OPERATION, "actual failed upload records GL error");
            int unallocated = VkGlBuffer.glGenBuffers();
            VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 0, unallocated);
            error(GL_NO_ERROR, "base bind is legal before store allocation");
            check(!VkGlBuffer.validateUniformBinding(0, 16), "unallocated base cannot satisfy a block");
            error(GL_INVALID_OPERATION, "unallocated draw binding");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 0, new int[0]);
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, new float[0]);
            error(GL_NO_ERROR, "zero array transfers on a zero-sized store are safe");
            VkGlBuffer.glDeleteBuffers(unallocated);
            VkGlBuffer.glDeleteBuffers(first); VkGlBuffer.glDeleteBuffers(0); VkGlBuffer.glDeleteBuffers(-1);
            error(GL_NO_ERROR, "deleting absent names is ignored");
        } finally { VkGlBuffer.glDeleteBuffers(first); VkGlBuffer.glDeleteBuffers(second); MemoryUtil.memFree(output); }
    }

    private static void testMapping() {
        int id = store(GL_UNIFORM_BUFFER, 16);
        VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 0, id);
        ByteBuffer output = MemoryUtil.memAlloc(16);
        try {
            check(VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, -1) == null, "invalid access returns null");
            error(GL_INVALID_ENUM, "invalid map access");
            check(VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_WRITE_ONLY, -1, null) == null, "negative map view length rejected");
            error(GL_INVALID_VALUE, "negative map length");
            check(VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_WRITE_ONLY, 17, null) == null, "oversize map view length rejected");
            error(GL_INVALID_VALUE, "oversize map length");
            ByteBuffer shortMap = VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_READ_WRITE, 8, ByteBuffer.allocate(1));
            check(shortMap.capacity() == 8 && shortMap.remaining() == 8, "length limits returned mapping view without oldBuffer reuse");
            check(VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "invalid length did not mark mapped and short view maps whole store");
            ByteBuffer emptyMap = VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_READ_WRITE, 0, null);
            check(emptyMap.capacity() == 0, "zero view length valid for nonempty mapped store");
            check(VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "zero view still maps whole store");
            ByteBuffer mapped = VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_WRITE_ONLY);
            mapped.putInt(0, 12345);
            check(VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_READ_WRITE) == null, "double map rejected");
            error(GL_INVALID_OPERATION, "double map error");
            VkGlBuffer.glBufferSubData(GL_UNIFORM_BUFFER, 0, new int[]{99}); error(GL_INVALID_OPERATION, "mapped SubData rejected");
            VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, 4, MemoryUtil.memAddress(output));
            error(GL_INVALID_OPERATION, "mapped readback rejected");
            check(!VkGlBuffer.copyUniformBinding(0, 16, MemoryUtil.memAddress(output)), "mapped UBO upload rejected");
            error(GL_INVALID_OPERATION, "mapped upload error");
            check(VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "valid unmap succeeds");
            int[] value = new int[1]; VkGlBuffer.glGetBufferSubData(GL_UNIFORM_BUFFER, 0, value);
            check(value[0] == 12345, "mapped write retained after unmap");
            check(!VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "unmap when not mapped rejected");
            error(GL_INVALID_OPERATION, "not mapped error");
            check(VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_READ_ONLY).isReadOnly(), "read-only mapping Java view is readonly");
            check(VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "read-only unmap succeeds");
            VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_READ_WRITE);
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 32, GL_STATIC_DRAW);
            check(!VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "store replacement implicitly ends old mapping");
            error(GL_INVALID_OPERATION, "replacement unmap state");
            check(VkGlBuffer.validateUniformBinding(0, 32), "replacement no longer marked mapped");
            VkGlBuffer.glBufferData(GL_UNIFORM_BUFFER, 0, GL_STATIC_DRAW);
            check(VkGlBuffer.glMapBuffer(GL_UNIFORM_BUFFER, GL_READ_WRITE) == null, "zero-sized store not mappable");
            error(GL_INVALID_OPERATION, "zero map error");
            VkGlBuffer.glDeleteBuffers(id);
            check(!VkGlBuffer.glUnmapBuffer(GL_UNIFORM_BUFFER), "unbound unmap returns false");
            error(GL_INVALID_OPERATION, "unbound unmap error");
            check(VkGlBuffer.glMapBuffer(-1, GL_READ_ONLY) == null, "invalid map target returns null");
            error(GL_INVALID_ENUM, "map target enum");
        } finally { VkGlBuffer.glDeleteBuffers(id); MemoryUtil.memFree(output); }
    }

    private static void testLegacyTargets() {
        net.vulkanmod.gl.VkGlVertexArray.bind(net.vulkanmod.gl.VkGlVertexArray.gen());
        int id = VkGlBuffer.glGenBuffers();
        for (int target : new int[]{GL_ARRAY_BUFFER, GL_ELEMENT_ARRAY_BUFFER, GL_PIXEL_PACK_BUFFER, GL_PIXEL_UNPACK_BUFFER}) {
            VkGlBuffer.glBindBuffer(target, id);
            VkGlBuffer.glBufferData(target, new int[]{17, 18}, GL_STREAM_DRAW);
            int[] read = new int[2]; VkGlBuffer.glGetBufferSubData(target, 0, read);
            check(Arrays.equals(read, new int[]{17, 18}), "legacy target store/readback " + target);
        }
        check(VkGlBuffer.getPixelPackBufferBound() == VkGlBuffer.getBuffer(id)
                && VkGlBuffer.getPixelUnpackBufferBound() == VkGlBuffer.getBuffer(id), "PBO getters preserved");
        check(VRenderSystem.getCompatState().arrayBuffer() == id && VRenderSystem.getCompatState().elementArrayBuffer() == id,
                "legacy compat state synchronized");
        VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 1, id);
        VkGlBuffer.glBindBufferBase(GL_UNIFORM_BUFFER, 31, id);
        VkGlBuffer.glDeleteBuffers(id);
        check(VkGlBuffer.getPixelPackBufferBound() == null && VkGlBuffer.getPixelUnpackBufferBound() == null
                && VRenderSystem.getCompatState().arrayBuffer() == 0 && VRenderSystem.getCompatState().elementArrayBuffer() == 0,
                "delete unbinds all legacy targets");
        check(!VkGlBuffer.validateUniformBinding(1, 4), "delete removes first indexed reference"); error(GL_INVALID_OPERATION, "index 1 removed");
        check(!VkGlBuffer.validateUniformBinding(31, 4), "delete removes last indexed reference"); error(GL_INVALID_OPERATION, "index 31 removed");
        for (int target : new int[]{GL_ARRAY_BUFFER, GL_ELEMENT_ARRAY_BUFFER, GL_PIXEL_PACK_BUFFER, GL_PIXEL_UNPACK_BUFFER}) {
            VkGlBuffer.glBufferSubData(target, 0, 0, 0); error(GL_INVALID_OPERATION, "all legacy unbound targets checked");
        }
    }
}
