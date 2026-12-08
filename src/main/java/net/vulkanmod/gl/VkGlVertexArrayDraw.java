package net.vulkanmod.gl;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.vulkanmod.Initializer;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.IndexBuffer;
import net.vulkanmod.vulkan.memory.buffer.VertexBuffer;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * {@code GlStateManager._drawElements} for Minecraft shaders: a mod-owned VAO (filled by
 * {@code VertexFormat.setupBufferState}) drawn with the pipeline that {@code ShaderInstance.apply()} bound.
 * Vanilla never reaches this (its VertexBuffer is replaced); mods that copy VertexBuffer do.
 *
 * <p>Vertex records are gathered from the VAO's attribute pointers into the pipeline's own vertex format and
 * the indices are copied as given. Both live in Vulkan buffers cached on the VAO and rebuilt only when a source
 * buffer's content generation, the pointers, the format or the index range change.
 */
public final class VkGlVertexArrayDraw {
    private VkGlVertexArrayDraw() { }

    private static final Set<String> reported = new HashSet<>();

    private static void reject(String reason) {
        if (reported.add(reason)) Initializer.LOGGER.warn("GlStateManager._drawElements skipped: {}", reason);
    }

    private record Source(VkGlBuffer buffer, long generation, long offset, int stride, int width) { }
    private record VertexKey(VertexFormat format, List<Source> sources) { }
    private record IndexKey(VkGlBuffer buffer, long generation, long offset, int count, int glType) { }

    /** Per-VAO GPU copies; freed when the VAO is deleted or the contents change. */
    static final class Cache implements VkGlVertexArray.Attachment {
        VertexKey vertexKey;
        VertexBuffer vertices;
        int vertexCount;
        IndexKey indexKey;
        IndexBuffer indices;
        long maxIndex;

        @Override public void free() {
            if (vertices != null) vertices.scheduleFree();
            if (indices != null) indices.scheduleFree();
            vertices = null; indices = null; vertexKey = null; indexKey = null;
        }
    }

    public static void drawElements(int mode, int count, int type, long offset) {
        if (count <= 0) return;
        Renderer renderer = Renderer.getInstance();
        if (renderer == null || !Renderer.isRecording() || renderer.getBoundRenderPass() == null
                || !renderer.getBoundRenderPass().isActive()) return;
        if (!(renderer.getBoundPipeline() instanceof GraphicsPipeline pipeline)) { reject("no Minecraft shader applied"); return; }
        VkGlVertexArray vao = VkGlVertexArray.current();
        if (vao == null) { reject("no vertex array bound"); return; }
        VertexFormat format = pipeline.getVertexFormat();
        if (format == null) { reject("pipeline " + pipeline.name + " has no vertex format"); return; }
        int indexBytes = switch (type) { case 0x1401 -> 1; case 0x1403 -> 2; case 0x1405 -> 4; default -> 0; };
        if (indexBytes == 0) { reject("index type " + type); return; }
        if (mode != 0x0001 && mode != 0x0004) { reject("primitive mode " + mode); return; }

        if (!(vao.drawCache instanceof Cache)) vao.drawCache = new Cache();
        Cache cache = (Cache) vao.drawCache;
        try {
            if (!prepareVertices(cache, vao, format)) return;
            if (!prepareIndices(cache, offset, count, type, indexBytes)) return;
        } catch (RuntimeException failure) {
            cache.free();
            reject("upload failed: " + failure);
            return;
        }
        if (cache.maxIndex >= cache.vertexCount) { reject("index " + cache.maxIndex + " beyond " + cache.vertexCount + " vertices"); return; }

        int previousTopology = VRenderSystem.topology;
        try {
            VRenderSystem.setPrimitiveTopologyGL(mode);
            renderer.uploadAndBindUBOs(pipeline);
            Renderer.getDrawer().drawIndexed(cache.vertices, cache.indices, count);
        } finally {
            VRenderSystem.restorePrimitiveTopology(previousTopology);
        }
    }

    private static boolean prepareVertices(Cache cache, VkGlVertexArray vao, VertexFormat format) {
        List<VertexFormatElement> elements = format.getElements();
        List<Source> sources = new ArrayList<>(elements.size());
        long records = Long.MAX_VALUE;
        // VertexFormat.setupBufferState uses the element index (padding included) as the attribute location.
        for (int i = 0; i < elements.size(); i++) {
            VertexFormatElement element = elements.get(i);
            if (element.getUsage() == VertexFormatElement.Usage.PADDING) continue;
            if (i >= VkGlVertexArray.MAX_ATTRIBUTES) { reject("format " + format + " exceeds attribute limit"); return false; }
            VkGlVertexArray.Attribute attribute = vao.attribute(i);
            int width = VkGlVertexArray.componentBytes(attribute.type) * attribute.size;
            if (!attribute.enabled || attribute.buffer == null || attribute.buffer.isMapped() || attribute.divisor != 0
                    || width != element.getByteSize()) {
                reject("attribute " + i + " does not match " + element + " of " + format);
                return false;
            }
            int stride = attribute.stride == 0 ? width : attribute.stride;
            long available = attribute.buffer.byteSize() - attribute.offset - width;
            records = Math.min(records, available < 0 ? 0 : available / stride + 1);
            sources.add(new Source(attribute.buffer, attribute.buffer.contentGeneration(), attribute.offset, stride, width));
        }
        if (sources.isEmpty() || records <= 0) return false;
        VertexKey key = new VertexKey(format, sources);
        if (key.equals(cache.vertexKey) && cache.vertices != null) return true;

        int vertexSize = format.getVertexSize();
        long total = records * vertexSize;
        if (total > Integer.MAX_VALUE) { reject("vertex data too large"); return false; }
        ByteBuffer gathered = MemoryUtil.memAlloc((int) total).order(ByteOrder.nativeOrder());
        try {
            int elementOffset = 0, sourceIndex = 0;
            for (VertexFormatElement element : elements) {
                if (element.getUsage() != VertexFormatElement.Usage.PADDING) {
                    Source source = sources.get(sourceIndex++);
                    long from = MemoryUtil.memAddress(source.buffer.vertexView(0, source.buffer.byteSize())) + source.offset;
                    long to = MemoryUtil.memAddress(gathered) + elementOffset;
                    if (source.stride == vertexSize && source.width == vertexSize) {
                        MemoryUtil.memCopy(from, to, total);
                    } else {
                        for (long r = 0; r < records; r++) MemoryUtil.memCopy(from + r * source.stride, to + r * vertexSize, source.width);
                    }
                } else {
                    for (long r = 0; r < records; r++) MemoryUtil.memSet(MemoryUtil.memAddress(gathered) + elementOffset + r * vertexSize, 0, element.getByteSize());
                }
                elementOffset += element.getByteSize();
            }
            if (cache.vertices != null) cache.vertices.scheduleFree();
            cache.vertices = null;
            VertexBuffer uploaded = new VertexBuffer((int) total, MemoryTypes.GPU_MEM);
            uploaded.copyBuffer(gathered, (int) total);
            cache.vertices = uploaded;
            cache.vertexCount = (int) records;
            cache.vertexKey = key;
            return true;
        } finally {
            MemoryUtil.memFree(gathered);
        }
    }

    private static boolean prepareIndices(Cache cache, long offset, int count, int type, int indexBytes) {
        VkGlBuffer element = VkGlVertexArray.elementBuffer();
        if (element == null || element.isMapped()) { reject("no element array buffer"); return false; }
        long length = (long) count * indexBytes;
        if (offset < 0 || offset > element.byteSize() || length > element.byteSize() - offset) { reject("index range outside element buffer"); return false; }
        IndexKey key = new IndexKey(element, element.contentGeneration(), offset, count, type);
        if (key.equals(cache.indexKey) && cache.indices != null) return true;

        ByteBuffer source = element.vertexView(offset, length);
        if (source == null) return false;
        source = source.order(ByteOrder.nativeOrder());
        boolean wide = indexBytes == 4;
        int outBytes = count * (wide ? 4 : 2);
        ByteBuffer out = MemoryUtil.memAlloc(outBytes).order(ByteOrder.nativeOrder());
        try {
            long max = 0;
            for (int i = 0; i < count; i++) {
                long value = switch (indexBytes) {
                    case 1 -> Byte.toUnsignedInt(source.get(i));
                    case 2 -> Short.toUnsignedInt(source.getShort(i * 2));
                    default -> Integer.toUnsignedLong(source.getInt(i * 4));
                };
                max = Math.max(max, value);
                if (wide) out.putInt(i * 4, (int) value); else out.putShort(i * 2, (short) value);
            }
            if (cache.indices != null) cache.indices.scheduleFree();
            cache.indices = null;
            IndexBuffer uploaded = new IndexBuffer(outBytes, MemoryTypes.GPU_MEM,
                    wide ? IndexBuffer.IndexType.UINT32 : IndexBuffer.IndexType.UINT16);
            uploaded.copyBuffer(out, outBytes);
            cache.indices = uploaded;
            cache.maxIndex = max;
            cache.indexKey = key;
            return true;
        } finally {
            MemoryUtil.memFree(out);
        }
    }
}
