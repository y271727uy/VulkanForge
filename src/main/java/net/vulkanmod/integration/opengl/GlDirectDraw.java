package net.vulkanmod.integration.opengl;

import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlVertexArray;
import net.vulkanmod.integration.opengl.shader.GlGeometryLayout;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.shader.VertexInputLayout;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Draws whose GL buffers Vulkan can read as they are: list primitives in GL's own vertex order, attribute formats the
 * device fetches with GL's conversion rules, and stores that did not change lately ({@link GlStaticBuffer}). Nothing
 * is repacked, so the cost of such a draw does not depend on its vertex count.
 * <p>
 * Everything else, including every draw GL has to reject, returns null and takes {@link GlVertexDraw}'s general path.
 */
final class GlDirectDraw {
    /** Vulkan's guaranteed maxVertexInputAttributeOffset, maxVertexInputBindingStride and maxVertexInputBindings. */
    private static final int MAX_ATTRIBUTE_OFFSET = 2047, MAX_STRIDE = 2048, MAX_BINDINGS = 16;

    /** Vertex streams by binding number, then the constants of disabled arrays (if any) as the last binding. */
    record Streams(long[] buffers, long[] offsets, ByteBuffer constants, long indexBuffer, long indexOffset, int baseVertex) { }

    private static final class Stream {
        final VkGlBuffer buffer;
        final int stride;
        final boolean instanced;
        long base;
        Stream(VkGlBuffer buffer, int stride, boolean instanced, long base) {
            this.buffer = buffer; this.stride = stride; this.instanced = instanced; this.base = base;
        }
    }

    private GlDirectDraw() { }

    static GlVertexDraw.Packet prepare(List<GlVertexDraw.Input> inputs, VkGlVertexArray vao, int mode, int topology,
                                       int first, int count, boolean indexed, int indexType, long offset,
                                       int instanceCount, int baseVertex, int baseInstance, GlGeometryLayout geometry) {
        if (mode != 0 && mode != 1 && mode != 4 || Renderer.getInstance() == null || !Renderer.isRecording()) return null;
        var state = VRenderSystem.getCompatState();
        // Without Vulkan's last-vertex convention the general path has to reorder the vertices of each primitive.
        if (mode != 0 && geometry == null && state.provokingVertex() == 0x8E4E && !DeviceManager.provokingVertexLastEnabled) return null;
        int used = count - count % (mode == 0 ? 1 : mode == 1 ? 2 : 3);
        if (used == 0) return null;

        int indexBytes = indexType == 0x1403 ? 2 : 4;
        VkGlBuffer element = null;
        if (indexed) {
            element = VkGlVertexArray.elementBuffer();
            if (indexType == 0x1401 || baseVertex < 0 || offset % indexBytes != 0
                    || offset > element.byteSize() || (long) count * indexBytes > element.byteSize() - offset) return null;
        }

        int size = inputs.size();
        int[] formats = new int[size];
        Stream[] sources = new Stream[size];
        List<Stream> streams = new ArrayList<>();
        int constants = 0;
        boolean[] seen = new boolean[VkGlVertexArray.MAX_ATTRIBUTES];
        for (int i = 0; i < size; i++) {
            var input = inputs.get(i);
            if (input.location() < 0 || input.location() >= seen.length || seen[input.location()]) return null;
            seen[input.location()] = true;
            var a = vao.attribute(input.location());
            int category = GlVertexDraw.category(input.type());
            if (!a.enabled) {
                formats[i] = category == 0 ? VK_FORMAT_R32G32B32A32_SFLOAT
                        : category == 1 ? VK_FORMAT_R32G32B32A32_SINT : VK_FORMAT_R32G32B32A32_UINT;
                constants++;
                continue;
            }
            // Core Vulkan advances instanced streams by one element per instance only.
            boolean instanced = a.divisor != 0;
            if (instanced && a.divisor != 1 || a.integer != (category != 0) || a.stride < 0 || a.stride > MAX_STRIDE) return null;
            int component = VkGlVertexArray.componentBytes(a.type);
            formats[i] = format(a, category);
            if (formats[i] == 0 || a.offset % component != 0 || a.stride % component != 0
                    || !GlProgramPipelines.vertexFormatSupported(formats[i])) return null;
            for (Stream stream : streams) {
                if (stream.buffer == a.buffer && stream.stride == a.stride && stream.instanced == instanced
                        && (stream.base == a.offset || Math.abs(stream.base - a.offset) < a.stride)) {
                    stream.base = Math.min(stream.base, a.offset);
                    sources[i] = stream;
                    break;
                }
            }
            if (sources[i] == null) streams.add(sources[i] = new Stream(a.buffer, a.stride, instanced, a.offset));
        }
        int bindingCount = streams.size() + (constants > 0 ? 1 : 0);
        if (bindingCount > MAX_BINDINGS) return null;

        // Note every buffer's state even when one of them is not ready, so that all of them age together.
        boolean stable = element == null || element.staticCopy().stable();
        for (Stream stream : streams) stable &= stream.buffer.staticCopy().stable();
        if (!stable) return null;

        long max = (long) first + count - 1;
        if (indexed) {
            max = element.staticCopy().maxIndex(offset, count, indexBytes);
            if (state.primitiveRestartEnabled() && max >= Integer.toUnsignedLong(state.primitiveRestartIndex())) return null;
            max += baseVertex;
        }
        if (max >= Integer.MAX_VALUE) return null;
        for (int i = 0; i < VkGlVertexArray.MAX_ATTRIBUTES; i++) {
            var a = vao.attribute(i);
            if (!a.enabled) continue;
            long last = a.divisor == 0 ? max : Integer.toUnsignedLong(baseInstance) + (instanceCount - 1L) / Integer.toUnsignedLong(a.divisor);
            long end = a.offset + last * a.stride + (long) VkGlVertexArray.componentBytes(a.type) * a.size;
            if (a.offset < 0 || end < a.offset || end > a.buffer.byteSize()) return null;
        }

        List<VertexInputLayout.Attribute> attributes = new ArrayList<>(size);
        for (int i = 0, constant = 0; i < size; i++) {
            long relative = sources[i] == null ? 16L * constant++ : vao.attribute(inputs.get(i).location()).offset - sources[i].base;
            if (relative > MAX_ATTRIBUTE_OFFSET) return null;
            int binding = sources[i] == null ? streams.size() : streams.indexOf(sources[i]);
            attributes.add(new VertexInputLayout.Attribute(inputs.get(i).location(), binding, formats[i], (int) relative));
        }
        List<VertexInputLayout.Binding> bindings = new ArrayList<>(bindingCount);
        long[] buffers = new long[streams.size()], offsets = new long[streams.size()];
        for (int i = 0; i < buffers.length; i++) {
            Stream stream = streams.get(i);
            bindings.add(new VertexInputLayout.Binding(i, stream.stride,
                    stream.instanced ? VK_VERTEX_INPUT_RATE_INSTANCE : VK_VERTEX_INPUT_RATE_VERTEX));
            buffers[i] = stream.buffer.staticCopy().device().getId();
            // baseInstance moves instanced fetches only; gl_InstanceID still starts at zero.
            offsets[i] = stream.base + (stream.instanced ? Integer.toUnsignedLong(baseInstance) * stream.stride : 0L);
        }
        long indexBuffer = indexed ? element.staticCopy().device().getId() : 0L;
        VertexInputLayout layout;
        ByteBuffer values = null;
        if (constants > 0) bindings.add(new VertexInputLayout.Binding(buffers.length, 0, VK_VERTEX_INPUT_RATE_VERTEX));
        layout = new VertexInputLayout(bindings, attributes);
        if (constants > 0) {
            values = MemoryUtil.memAlloc(16 * constants).order(ByteOrder.nativeOrder());
            var current = state.vertexAttributes();
            for (int i = 0, position = 0; i < size; i++) {
                if (sources[i] != null) continue;
                int location = inputs.get(i).location();
                for (int c = 0; c < 4; c++, position += 4) {
                    if (formats[i] == VK_FORMAT_R32G32B32A32_SFLOAT) values.putFloat(position, current.floatValue(location, c));
                    else values.putInt(position, current.integerValue(location, c, formats[i] == VK_FORMAT_R32G32B32A32_UINT));
                }
            }
        }
        return new GlVertexDraw.Packet(new Streams(buffers, offsets, values, indexBuffer, offset, baseVertex), layout,
                used, first, indexed, indexBytes == 2 ? VK_INDEX_TYPE_UINT16 : VK_INDEX_TYPE_UINT32, instanceCount, topology);
    }

    /** The Vulkan format that fetches exactly what GL 3.3 does, or 0. Missing components read (0, 0, 1) in both. */
    private static int format(VkGlVertexArray.Attribute a, int category) {
        if (a.size < 1 || a.size > 4) return 0;
        int n = a.size;
        if (category == 0) return switch (a.type) {
            case 0x1406 -> pick(n, VK_FORMAT_R32_SFLOAT, VK_FORMAT_R32G32_SFLOAT, VK_FORMAT_R32G32B32_SFLOAT, VK_FORMAT_R32G32B32A32_SFLOAT);
            case 0x140B -> pick(n, VK_FORMAT_R16_SFLOAT, VK_FORMAT_R16G16_SFLOAT, VK_FORMAT_R16G16B16_SFLOAT, VK_FORMAT_R16G16B16A16_SFLOAT);
            case 0x1401 -> a.normalized
                    ? pick(n, VK_FORMAT_R8_UNORM, VK_FORMAT_R8G8_UNORM, VK_FORMAT_R8G8B8_UNORM, VK_FORMAT_R8G8B8A8_UNORM)
                    : pick(n, VK_FORMAT_R8_USCALED, VK_FORMAT_R8G8_USCALED, VK_FORMAT_R8G8B8_USCALED, VK_FORMAT_R8G8B8A8_USCALED);
            case 0x1403 -> a.normalized
                    ? pick(n, VK_FORMAT_R16_UNORM, VK_FORMAT_R16G16_UNORM, VK_FORMAT_R16G16B16_UNORM, VK_FORMAT_R16G16B16A16_UNORM)
                    : pick(n, VK_FORMAT_R16_USCALED, VK_FORMAT_R16G16_USCALED, VK_FORMAT_R16G16B16_USCALED, VK_FORMAT_R16G16B16A16_USCALED);
            // GL 3.3 maps signed normalized values with (2c + 1) / (2^b - 1), Vulkan's SNORM with c / (2^(b-1) - 1).
            case 0x1400 -> a.normalized ? 0
                    : pick(n, VK_FORMAT_R8_SSCALED, VK_FORMAT_R8G8_SSCALED, VK_FORMAT_R8G8B8_SSCALED, VK_FORMAT_R8G8B8A8_SSCALED);
            case 0x1402 -> a.normalized ? 0
                    : pick(n, VK_FORMAT_R16_SSCALED, VK_FORMAT_R16G16_SSCALED, VK_FORMAT_R16G16B16_SSCALED, VK_FORMAT_R16G16B16A16_SSCALED);
            default -> 0;
        };
        // The format's sign has to match the shader input; at 32 bits both signs have the same bits.
        boolean signed = category == 1;
        return switch (a.type) {
            case 0x1400 -> signed ? pick(n, VK_FORMAT_R8_SINT, VK_FORMAT_R8G8_SINT, VK_FORMAT_R8G8B8_SINT, VK_FORMAT_R8G8B8A8_SINT) : 0;
            case 0x1401 -> signed ? 0 : pick(n, VK_FORMAT_R8_UINT, VK_FORMAT_R8G8_UINT, VK_FORMAT_R8G8B8_UINT, VK_FORMAT_R8G8B8A8_UINT);
            case 0x1402 -> signed ? pick(n, VK_FORMAT_R16_SINT, VK_FORMAT_R16G16_SINT, VK_FORMAT_R16G16B16_SINT, VK_FORMAT_R16G16B16A16_SINT) : 0;
            case 0x1403 -> signed ? 0 : pick(n, VK_FORMAT_R16_UINT, VK_FORMAT_R16G16_UINT, VK_FORMAT_R16G16B16_UINT, VK_FORMAT_R16G16B16A16_UINT);
            case 0x1404, 0x1405 -> signed
                    ? pick(n, VK_FORMAT_R32_SINT, VK_FORMAT_R32G32_SINT, VK_FORMAT_R32G32B32_SINT, VK_FORMAT_R32G32B32A32_SINT)
                    : pick(n, VK_FORMAT_R32_UINT, VK_FORMAT_R32G32_UINT, VK_FORMAT_R32G32B32_UINT, VK_FORMAT_R32G32B32A32_UINT);
            default -> 0;
        };
    }

    private static int pick(int size, int one, int two, int three, int four) {
        return size == 1 ? one : size == 2 ? two : size == 3 ? three : four;
    }
}
