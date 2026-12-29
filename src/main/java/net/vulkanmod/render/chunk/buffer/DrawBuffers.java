package net.vulkanmod.render.chunk.buffer;

import net.minecraft.world.phys.Vec3;
import net.vulkanmod.Initializer;
import net.vulkanmod.render.chunk.ChunkAreaManager;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.build.UploadBuffer;
import net.vulkanmod.render.chunk.build.task.CompileResult;
import net.vulkanmod.render.chunk.cull.QuadFacing;
import net.vulkanmod.render.chunk.cull.TerrainOcclusion;
import net.vulkanmod.render.chunk.util.StaticQueue;
import net.vulkanmod.render.vertex.CustomVertexFormat;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.memory.buffer.IndexBuffer;
import net.vulkanmod.vulkan.memory.buffer.IndirectBuffer;
import net.vulkanmod.vulkan.memory.buffer.index.AutoIndexBuffer;
import net.vulkanmod.vulkan.shader.Pipeline;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3i;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.nio.ByteBuffer;
import java.util.EnumMap;

import static org.lwjgl.vulkan.VK10.VK_INDEX_TYPE_UINT16;
import static org.lwjgl.vulkan.VK10.VK_SHADER_STAGE_VERTEX_BIT;
import static org.lwjgl.vulkan.VK10.nvkCmdBindVertexBuffers;
import static org.lwjgl.vulkan.VK10.vkCmdBindIndexBuffer;
import static org.lwjgl.vulkan.VK10.vkCmdDrawIndexed;
import static org.lwjgl.vulkan.VK10.vkCmdDrawIndexedIndirect;
import static org.lwjgl.vulkan.VK10.vkCmdPushConstants;

public class DrawBuffers {
    public static final int INDEX_SIZE = Short.BYTES;
    public static final int UNDEFINED_FACING_IDX = QuadFacing.UNDEFINED.ordinal();
    public static final float POS_OFFSET = CustomVertexFormat.getPositionOffset();
    public static final int CMD_STRIDE = 32;
    private static final long CMD_BUFFER_PTR = MemoryUtil.nmemAlignedAlloc(
            CMD_STRIDE,
            (long) ChunkAreaManager.AREA_SIZE * QuadFacing.COUNT * CMD_STRIDE
    );
    /** Commands of sections that wait for the occlusion test. */
    private static final long CANDIDATE_BUFFER_PTR = MemoryUtil.nmemAlignedAlloc(
            CMD_STRIDE,
            (long) ChunkAreaManager.AREA_SIZE * QuadFacing.COUNT * CMD_STRIDE
    );

    private final Vector3i origin;
    private final int minHeight;

    private boolean allocated = false;
    AreaBuffer indexBuffer;
    private final EnumMap<TerrainRenderType, AreaBuffer> vertexBuffers = new EnumMap<>(TerrainRenderType.class);

    public DrawBuffers(int index, Vector3i origin, int minHeight) {
        this.origin = origin;
        this.minHeight = minHeight;
    }

    private long generation;

    /** An area can be recycled in place, keeping the same area object and index. */
    public long generation() {
        return generation;
    }

    /**
     * Record all copies before registering a single completion. A full staging buffer can flush
     * halfway through recording a section, so per-facing callbacks would expose a partial mesh.
     * The old segments stay owned by the visible mesh until a successful commit.
     */
    public PendingUpload stage(CompileResult result) {
        PendingUpload pending = new PendingUpload(result.renderSection, result.fullUpdate);
        try {
            for (var entry : result.renderedLayers.entrySet()) {
                UploadBuffer buffer = entry.getValue();
                TerrainRenderType type = entry.getKey();
                if (net.vulkanmod.dev.IceWaterProbe.ACTIVE) {
                    net.vulkanmod.dev.IceWaterProbe.upload(result.renderSection, buffer, type);
                }
                if (!buffer.hasGeometry()) continue;
                LayerUpload layer = new LayerUpload();
                pending.layers[type.ordinal()] = layer;
                layer.record(type, buffer);
            }
            return pending;
        } catch (RuntimeException | Error failure) {
            pending.discard();
            throw failure;
        }
    }

    public final class PendingUpload {
        private final RenderSection section;
        private final boolean full;
        private final LayerUpload[] layers = new LayerUpload[TerrainRenderType.VALUES.length];

        private PendingUpload(RenderSection section, boolean full) {
            this.section = section;
            this.full = full;
        }

        public void discard() {
            for (LayerUpload layer : layers) {
                if (layer != null) layer.discard();
            }
        }

        public void commit() {
            if (!full) {
                TerrainRenderType type = TerrainRenderType.TRANSLUCENT;
                LayerUpload layer = layers[type.ordinal()];
                if (layer == null) return;
                DrawParameters draw = section.getDrawParameters(type, UNDEFINED_FACING_IDX);
                indexBuffer.freeSegment(draw.firstIndex);
                draw.firstIndex = layer.firstIndex;
                return;
            }

            int baseInstance = encodeSectionOffset(section.xOffset(), section.yOffset(), section.zOffset());
            for (TerrainRenderType type : TerrainRenderType.VALUES) {
                resetLayer(section, type);
                LayerUpload layer = layers[type.ordinal()];
                if (layer == null) continue;
                section.setGeometryBounds(type, layer.bounds);
                int offset = layer.vertexOffset;
                for (int i = 0; i < QuadFacing.COUNT; i++) {
                    int count = layer.vertexCounts[i];
                    if (count == 0) continue;
                    int first = i == UNDEFINED_FACING_IDX ? layer.firstIndex : -1;
                    section.getDrawParameters(type, i).set(count / 4 * 6, first, offset, baseInstance);
                    offset += count;
                }
            }
        }
    }

    /** Retains only offsets and bounds after the CPU upload buffers are released. */
    private final class LayerUpload {
        private AreaBuffer vertices, indices;
        private int vertexOffset = -1, firstIndex = -1;
        private int[] vertexCounts;
        private short[] bounds;

        void record(TerrainRenderType type, UploadBuffer buffer) {
            if (!buffer.indexOnly) {
                int stride = buffer.vertexSize();
                ByteBuffer[] sources = buffer.getVertexBuffers();
                vertexCounts = new int[QuadFacing.COUNT];
                bounds = buffer.bounds();
                int bytes = 0;
                for (ByteBuffer source : sources) {
                    if (source != null) bytes += source.remaining();
                }
                vertices = getAreaBufferOrAlloc(type, stride);
                AreaBuffer.Segment segment = vertices.allocateSegment(bytes);
                vertexOffset = segment.offset / stride;
                Renderer.getDrawer().getQuadsIndexBuffer().checkCapacity(bytes / stride);
                int offset = 0;
                for (int i = 0; i < sources.length; i++) {
                    ByteBuffer source = sources[i];
                    if (source == null) continue;
                    vertexCounts[i] = source.remaining() / stride;
                    vertices.upload(segment, source, offset);
                    offset += source.remaining();
                }
            }
            if (!buffer.autoIndices) {
                if (indexBuffer == null) indexBuffer = new AreaBuffer(AreaBuffer.Usage.INDEX, 60000, INDEX_SIZE);
                indices = indexBuffer;
                ByteBuffer source = buffer.getIndexBuffer();
                AreaBuffer.Segment segment = indices.allocateSegment(source.remaining());
                firstIndex = segment.offset / INDEX_SIZE;
                indices.upload(segment, source, 0);
            }
        }

        void discard() {
            if (vertexOffset != -1) vertices.freeSegment(vertexOffset);
            if (firstIndex != -1) indices.freeSegment(firstIndex);
        }
    }

    /** The first nonempty facing owns the single contiguous vertex allocation for this layer. */
    public void resetLayer(RenderSection section, TerrainRenderType type) {
        int base = -1;
        for (int i = 0; i < QuadFacing.COUNT; i++) {
            DrawParameters draw = section.getDrawParameters(type, i);
            if (base == -1) base = draw.vertexOffset;
            if (draw.firstIndex != -1 && indexBuffer != null) indexBuffer.freeSegment(draw.firstIndex);
            draw.set(0, -1, -1, 0);
        }
        AreaBuffer vertices = getAreaBuffer(type);
        if (base != -1 && vertices != null) vertices.freeSegment(base);
        section.setGeometryBounds(type, null);
    }

    private AreaBuffer getAreaBufferOrAlloc(TerrainRenderType renderType, int stride) {
        this.allocated = true;

        int initialSize = switch (renderType) {
            case SOLID, CUTOUT -> 100000;
            case CUTOUT_MIPPED -> 250000;
            case TRANSLUCENT, WATER, TRIPWIRE -> 60000;
        };

        return this.vertexBuffers.computeIfAbsent(
                renderType, key -> new AreaBuffer(AreaBuffer.Usage.VERTEX, initialSize, stride)
        );
    }

    public AreaBuffer getAreaBuffer(TerrainRenderType renderType) {
        return this.vertexBuffers.get(renderType);
    }

    public Vector3i getPositionForProbe() {
        return this.origin;
    }

    private int encodeSectionOffset(int xOffset, int yOffset, int zOffset) {
        final int xOffset1 = (xOffset & 127);
        final int zOffset1 = (zOffset & 127);
        final int yOffset1 = (yOffset - this.minHeight & 127);
        return yOffset1 << 16 | zOffset1 << 8 | xOffset1;
    }

    private void updateChunkAreaOrigin(VkCommandBuffer commandBuffer, Pipeline pipeline, double camX, double camY, double camZ, MemoryStack stack) {
        float xOffset = (float) (this.origin.x + POS_OFFSET - camX);
        float yOffset = (float) (this.origin.y + POS_OFFSET - camY);
        float zOffset = (float) (this.origin.z + POS_OFFSET - camZ);

        ByteBuffer byteBuffer = stack.malloc(12);
        byteBuffer.putFloat(0, xOffset);
        byteBuffer.putFloat(4, yOffset);
        byteBuffer.putFloat(8, zOffset);

        net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.PUSH_CONSTANTS);
        { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_PUSH);
        try { if (net.vulkanmod.dev.Phase4Commands.ENABLED) net.vulkanmod.dev.Phase4Commands.vkCmdPushConstants(commandBuffer, pipeline.getLayout(), VK_SHADER_STAGE_VERTEX_BIT, 0, byteBuffer); else vkCmdPushConstants(commandBuffer, pipeline.getLayout(), VK_SHADER_STAGE_VERTEX_BIT, 0, byteBuffer); }
        finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_PUSH, commandStart); } }
    }

    public void buildDrawBatchesIndirect(Vec3 cameraPos, IndirectBuffer indirectBuffer, StaticQueue<RenderSection> queue, TerrainRenderType terrainRenderType) {
        long bufferPtr = CMD_BUFFER_PTR;

        boolean isTranslucent = terrainRenderType == TerrainRenderType.TRANSLUCENT
                || terrainRenderType == TerrainRenderType.WATER;
        // Drawing every directional bucket defeats the RenderType cull contract and lets
        // opposite faces overlap.  Keep the section visibility mask authoritative.
        boolean backFaceCulling = net.vulkanmod.config.SharedRenderSettings.backFaceCulling() && !isTranslucent;

        int drawCount = 0;

        if (backFaceCulling) {
            drawCount = this.writeDirectionalCommands(cameraPos, queue, terrainRenderType, "indirect_directional", null);
        } else {
            for (var iterator = queue.iterator(isTranslucent); iterator.hasNext(); ) {
                final RenderSection section = iterator.next();
                DrawParameters drawParameters = section.getDrawParameters(terrainRenderType, UNDEFINED_FACING_IDX);
                if (drawParameters.indexCount <= 0) {
                    continue;
                }

                net.vulkanmod.dev.IceWaterProbe.submission(section, terrainRenderType, drawCount,
                        isTranslucent, getMask(cameraPos, section), drawParameters,
                        this.getAreaBuffer(terrainRenderType), this.indexBuffer, "indirect_sorted");

                long ptr = bufferPtr + ((long) drawCount * CMD_STRIDE);
                MemoryUtil.memPutInt(ptr, drawParameters.indexCount);
                MemoryUtil.memPutInt(ptr + 4, 1);
                MemoryUtil.memPutInt(ptr + 8, drawParameters.firstIndex == -1 ? 0 : drawParameters.firstIndex);
                MemoryUtil.memPutInt(ptr + 12, drawParameters.vertexOffset);
                MemoryUtil.memPutInt(ptr + 16, drawParameters.baseInstance);

                drawCount++;
            }
        }

        this.submitCommands(indirectBuffer, drawCount);
    }

    /** Draws the sections last seen visible and leaves the others to {@code occlusion}. Opaque layers only. */
    public void buildDrawBatchesCulled(Vec3 cameraPos, IndirectBuffer indirectBuffer, StaticQueue<RenderSection> queue,
                                       TerrainRenderType terrainRenderType, TerrainOcclusion occlusion) {
        this.submitCommands(indirectBuffer,
                this.writeDirectionalCommands(cameraPos, queue, terrainRenderType, "indirect_culled", occlusion));
    }

    public static void drawIndirect(long commandBuffer, long offset, int drawCount) {
        net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.DRAWS);
        if (Renderer.isDrawReady()) {
            vkCmdDrawIndexedIndirect(Renderer.getCommandBuffer(), commandBuffer, offset, drawCount, CMD_STRIDE);
        }
    }

    private void submitCommands(IndirectBuffer indirectBuffer, int drawCount) {
        if (drawCount == 0) {
            return;
        }

        ByteBuffer byteBuffer = MemoryUtil.memByteBuffer(CMD_BUFFER_PTR, drawCount * CMD_STRIDE);
        indirectBuffer.recordCopyCmd(byteBuffer.position(0));
        net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.DRAWS);
        { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW);
        try { if (Renderer.isDrawReady()) vkCmdDrawIndexedIndirect(Renderer.getCommandBuffer(), indirectBuffer.getId(), indirectBuffer.getOffset(), drawCount, CMD_STRIDE); }
        finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW, commandStart); } }
    }

    public void buildDrawBatchesDirect(Vec3 cameraPos, StaticQueue<RenderSection> queue, TerrainRenderType terrainRenderType) {
        boolean isTranslucent = terrainRenderType == TerrainRenderType.TRANSLUCENT
                || terrainRenderType == TerrainRenderType.WATER;
        // Keep the directional-bucket visibility mask authoritative; translucent
        // WATER/TRANSLUCENT retains its sorted/undefined path below.
        boolean backFaceCulling = net.vulkanmod.config.SharedRenderSettings.backFaceCulling() && !isTranslucent;

        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
        int drawCount = 0;

        if (backFaceCulling) {
            drawCount = this.writeDirectionalCommands(cameraPos, queue, terrainRenderType, "direct_directional", null);

            for (int i = 0; i < drawCount; i++) {
                long ptr = CMD_BUFFER_PTR + (long) i * CMD_STRIDE;
                net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.DRAWS);
                { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW);
                try { if (Renderer.isDrawReady()) vkCmdDrawIndexed(commandBuffer, MemoryUtil.memGetInt(ptr), 1, MemoryUtil.memGetInt(ptr + 8), MemoryUtil.memGetInt(ptr + 12), MemoryUtil.memGetInt(ptr + 16)); }
                finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW, commandStart); } }
            }
        } else {
            for (var iterator = queue.iterator(isTranslucent); iterator.hasNext(); ) {
                final RenderSection section = iterator.next();
                DrawParameters drawParameters = section.getDrawParameters(terrainRenderType, UNDEFINED_FACING_IDX);
                if (drawParameters.indexCount <= 0) {
                    continue;
                }

                net.vulkanmod.dev.IceWaterProbe.submission(section, terrainRenderType, drawCount,
                        isTranslucent, getMask(cameraPos, section), drawParameters,
                        this.getAreaBuffer(terrainRenderType), this.indexBuffer, "direct_sorted");

                int firstIndex = drawParameters.firstIndex == -1 ? 0 : drawParameters.firstIndex;
                net.vulkanmod.dev.PerformanceProbe.count(net.vulkanmod.dev.PerformanceProbe.Count.DRAWS);
                { long commandStart = net.vulkanmod.dev.PerformanceProbe.start(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW);
                try { if (Renderer.isDrawReady()) vkCmdDrawIndexed(commandBuffer, drawParameters.indexCount, 1, firstIndex, drawParameters.vertexOffset, drawParameters.baseInstance); }
                finally { net.vulkanmod.dev.PerformanceProbe.stop(net.vulkanmod.dev.PerformanceProbe.Cpu.COMMAND_DRAW, commandStart); } }
                drawCount++;
            }
        }
    }

    /**
     * Writes one command per run of camera-facing buckets into the scratch command buffer. The buckets of a section
     * share one vertex segment in {@link QuadFacing} order, so visible neighbours need only a single draw.
     */
    private int writeDirectionalCommands(Vec3 cameraPos, StaticQueue<RenderSection> queue, TerrainRenderType renderType, String path,
                                         @Nullable TerrainOcclusion occlusion) {
        int drawCount = 0;
        int candidateCount = 0;

        for (var iterator = queue.iterator(false); iterator.hasNext(); ) {
            final RenderSection section = iterator.next();
            final int mask = getMask(cameraPos, section);

            // Last command written for this section, or 0 when there is none to extend.
            long runPtr = 0;
            // With occlusion culling, sections that were hidden go to a second list.
            final boolean candidate = occlusion != null && !section.occlusionVisible;
            int occlusionIndex = -1;
            int runIndexCount = 0;
            int runEndVertex = 0;

            for (int i = 0; i < QuadFacing.COUNT; i++) {
                if ((mask & (1 << i)) == 0) {
                    continue;
                }

                DrawParameters drawParameters = section.getDrawParameters(renderType, i);
                final int indexCount = drawParameters.indexCount;
                if (indexCount <= 0) {
                    continue;
                }

                net.vulkanmod.dev.IceWaterProbe.submission(section, renderType, drawCount,
                        false, mask, drawParameters, this.getAreaBuffer(renderType), this.indexBuffer, path);

                if (occlusion != null) {
                    if (occlusionIndex == -1) occlusionIndex = occlusion.addSection(section);
                    occlusion.countIndices(occlusionIndex, indexCount);
                }

                final boolean autoIndexed = drawParameters.firstIndex == -1;
                final int vertexOffset = drawParameters.vertexOffset;

                if (runPtr != 0 && autoIndexed && vertexOffset == runEndVertex) {
                    runIndexCount += indexCount;
                    MemoryUtil.memPutInt(runPtr, runIndexCount);
                } else {
                    long ptr = candidate ? CANDIDATE_BUFFER_PTR + (long) candidateCount++ * CMD_STRIDE
                            : CMD_BUFFER_PTR + (long) drawCount++ * CMD_STRIDE;
                    MemoryUtil.memPutInt(ptr, indexCount);
                    MemoryUtil.memPutInt(ptr + 4, 1);
                    MemoryUtil.memPutInt(ptr + 8, autoIndexed ? 0 : drawParameters.firstIndex);
                    MemoryUtil.memPutInt(ptr + 12, vertexOffset);
                    MemoryUtil.memPutInt(ptr + 16, drawParameters.baseInstance);
                    MemoryUtil.memPutInt(ptr + 20, occlusionIndex);

                    runPtr = autoIndexed ? ptr : 0;
                    runIndexCount = indexCount;
                }

                runEndVertex = vertexOffset + indexCount * 4 / 6;
            }
        }

        if (occlusion != null) {
            occlusion.addCandidates(this, renderType, CANDIDATE_BUFFER_PTR, candidateCount);
        }
        return drawCount;
    }

    private int getMask(Vec3 camera, RenderSection section) {
        final int secX = section.xOffset;
        final int secY = section.yOffset;
        final int secZ = section.zOffset;

        int mask = 1 << UNDEFINED_FACING_IDX;
        mask |= camera.x - secX >= 0 ? 1 << QuadFacing.X_POS.ordinal() : 0;
        mask |= camera.y - secY >= 0 ? 1 << QuadFacing.Y_POS.ordinal() : 0;
        mask |= camera.z - secZ >= 0 ? 1 << QuadFacing.Z_POS.ordinal() : 0;
        mask |= camera.x - (secX + 16) < 0 ? 1 << QuadFacing.X_NEG.ordinal() : 0;
        mask |= camera.y - (secY + 16) < 0 ? 1 << QuadFacing.Y_NEG.ordinal() : 0;
        mask |= camera.z - (secZ + 16) < 0 ? 1 << QuadFacing.Z_NEG.ordinal() : 0;

        return mask;
    }

    public void bindBuffers(VkCommandBuffer commandBuffer, Pipeline pipeline, TerrainRenderType terrainRenderType, double camX, double camY, double camZ) {
        if (net.vulkanmod.dev.IceWaterProbe.ACTIVE) {
            net.vulkanmod.dev.IceWaterProbe.areaOrigin(this, terrainRenderType, camX, camY, camZ);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            AreaBuffer vertexBuffer = getAreaBuffer(terrainRenderType);
            nvkCmdBindVertexBuffers(commandBuffer, 0, 1, stack.npointer(vertexBuffer.getId()), stack.npointer(0));
            updateChunkAreaOrigin(commandBuffer, pipeline, camX, camY, camZ, stack);
        }

        // Only TRANSLUCENT uploads sorted indices. WATER uses automatic quad indices,
        // even when ice/glass has allocated a sorted buffer in the same chunk area.
        if (terrainRenderType == TerrainRenderType.TRANSLUCENT && this.indexBuffer != null) {
            vkCmdBindIndexBuffer(commandBuffer, this.indexBuffer.getId(), 0, VK_INDEX_TYPE_UINT16);
            if (net.vulkanmod.dev.IceWaterProbe.ACTIVE) {
                net.vulkanmod.dev.IceWaterProbe.binding(this, terrainRenderType, this.indexBuffer.getId(), "sorted");
            }
        } else {
            AutoIndexBuffer autoIndexBuffer = Renderer.getDrawer().getQuadsIndexBuffer();
            IndexBuffer indexBuffer = autoIndexBuffer.getIndexBuffer();
            vkCmdBindIndexBuffer(commandBuffer, indexBuffer.getId(), indexBuffer.getOffset(), indexBuffer.indexType.value);
            if (net.vulkanmod.dev.IceWaterProbe.ACTIVE) {
                net.vulkanmod.dev.IceWaterProbe.binding(this, terrainRenderType, indexBuffer.getId(), "automatic");
            }
        }
    }

    public void releaseBuffers() {
        generation++;
        if (!this.allocated) {
            return;
        }

        this.vertexBuffers.values().forEach(AreaBuffer::freeBuffer);
        this.vertexBuffers.clear();

        if (this.indexBuffer != null) {
            this.indexBuffer.freeBuffer();
        }
        this.indexBuffer = null;

        this.allocated = false;
    }

    public void free() {
        this.releaseBuffers();
    }

    public boolean isAllocated() {
        return !this.vertexBuffers.isEmpty();
    }

    public EnumMap<TerrainRenderType, AreaBuffer> getVertexBuffers() {
        return this.vertexBuffers;
    }

    public AreaBuffer getIndexBuffer() {
        return this.indexBuffer;
    }

    public static class DrawParameters {
        int indexCount = 0;
        int firstIndex = -1;
        int vertexOffset = -1;
        int baseInstance;

        public int getIndexCount() {
            return indexCount;
        }

        public int getFirstIndex() {
            return firstIndex;
        }

        public int getVertexOffset() {
            return vertexOffset;
        }

        public int getBaseInstance() {
            return baseInstance;
        }

        void set(int indexCount, int firstIndex, int vertexOffset, int baseInstance) {
            this.indexCount = indexCount;
            this.firstIndex = firstIndex;
            this.vertexOffset = vertexOffset;
            this.baseInstance = baseInstance;
        }
    }
}
