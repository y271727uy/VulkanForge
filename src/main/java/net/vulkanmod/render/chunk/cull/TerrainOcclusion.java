package net.vulkanmod.render.chunk.cull;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.opengl.GlFrameSync;
import net.vulkanmod.render.chunk.RenderSection;
import net.vulkanmod.render.chunk.buffer.DrawBuffers;
import net.vulkanmod.render.vertex.TerrainRenderType;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.framebuffer.Framebuffer;
import net.vulkanmod.vulkan.memory.MemoryManager;
import net.vulkanmod.vulkan.memory.MemoryType;
import net.vulkanmod.vulkan.memory.MemoryTypes;
import net.vulkanmod.vulkan.memory.buffer.Buffer;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.SPIRVUtils;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.io.IOException;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.lwjgl.vulkan.VK10.*;

/**
 * Two-phase occlusion culling of the opaque terrain.
 * <p>Phase 1 draws the sections found visible a few frames ago. A depth pyramid is built from the result, every queued
 * section's geometry box is tested against it on the GPU, and phase 2 draws the visible sections phase 1 left out.
 * Every section is therefore either drawn in phase 1 or tested against this frame's own depth: the visible set read
 * back from the GPU only decides how much work goes where, and nothing can be missing when the camera moves.
 */
public final class TerrainOcclusion {
    private static final String SHADER = "/assets/vulkanmod/shaders/compute/occlusion.comp";
    private static final String[] PASSES = {"PASS_DEPTH", "PASS_REDUCE", "PASS_SECTIONS", "PASS_COMMANDS"};
    private static final int DEPTH = 0, REDUCE = 1, SECTIONS = 2, COMMANDS = 3;
    private static final int STORAGE_BUFFERS = 6;
    private static final int CELL = 8;
    private static final int HEADER_SIZE = 112;
    private static final int BOX_SIZE = 32;
    private static final int COMMAND_SIZE = DrawBuffers.CMD_STRIDE;

    /**
     * The test costs a fixed 0.1 ms or so. Culling pauses while it hides fewer indices than are worth that (measured
     * on an integrated GPU: drawing 200k to 250k hidden indices takes as long), and tries again after a while.
     */
    private static final int MIN_HIDDEN_INDICES = 250_000;
    private static final int POOR_FRAMES = 4;
    private static final long PAUSE_NANOS = 1_000_000_000L;
    private static final boolean ADAPTIVE = !Boolean.getBoolean("vulkanmod.occlusion.always");

    // After the constants it is built from.
    public static final TerrainOcclusion INSTANCE = new TerrainOcclusion();

    private long setLayout, pipelineLayout, descriptorPool;
    private final long[] pipelines = new long[PASSES.length];
    private Slot[] slots;
    private boolean failed;

    private boolean active;
    private long usedSerial = -1;
    private int stamp;
    private int poorFrames;
    private boolean paused;
    private long pausedSince;
    private Slot slot;
    private double camX, camY, camZ;
    private final Matrix4f mvp = new Matrix4f();

    // Draw batches of phase 2, one per chunk area and layer.
    private DrawBuffers[] batchArea = new DrawBuffers[64];
    private TerrainRenderType[] batchLayer = new TerrainRenderType[64];
    private int[] batchFirst = new int[64];
    private int[] batchSize = new int[64];
    private int batches;

    // Results of the last completed test.
    private int testedSections, hiddenSections;

    private TerrainOcclusion() {
    }

    /** Starts culling for a level render into the bound target. False when this one has to be drawn normally. */
    public boolean begin(double camX, double camY, double camZ, Matrix4f modelView, Matrix4f projection) {
        this.active = false;
        if (this.failed || !Initializer.CONFIG.occlusionCulling || !Initializer.CONFIG.indirectDraw) return false;

        Renderer renderer = Renderer.getInstance();
        long serial = renderer.getFrameSerial();
        if (serial == this.usedSerial || !Renderer.isRecording() || !supports(renderer.getBoundFramebuffer())) return false;

        if (this.paused) {
            if (System.nanoTime() - this.pausedSince < PAUSE_NANOS) return false;
            this.paused = false;
        }

        try {
            if (this.setLayout == 0L) createPipelines();
            if (this.slots == null || this.slots.length != Renderer.getFramesNum()) createSlots();
        } catch (RuntimeException e) {
            this.failed = true;
            Initializer.LOGGER.error("Terrain occlusion culling is unavailable; it stays off for this session", e);
            return false;
        }

        this.usedSerial = serial;
        this.slot = this.slots[Renderer.getCurrentFrame()];
        this.slot.readBack();
        this.slot.serial = (int) serial | 1;
        this.stamp++;
        this.batches = 0;
        this.camX = camX;
        this.camY = camY;
        this.camZ = camZ;
        this.mvp.set(projection).mul(modelView);
        this.active = true;
        return true;
    }

    public boolean isActive() {
        return this.active;
    }

    private static boolean supports(Framebuffer framebuffer) {
        if (framebuffer == null || framebuffer.getLayers() != 1 || framebuffer.getDepthAttachmentLevel() != 0) return false;
        VulkanImage depth = framebuffer.getDepthAttachment();
        return depth != null && depth.samples == VK_SAMPLE_COUNT_1_BIT && depth.arrayLayers == 1 && depth.mipLevels == 1
                && VulkanImage.isDepthFormat(depth.format) && (depth.usage & VK_IMAGE_USAGE_SAMPLED_BIT) != 0;
    }

    /** Registers a section that has something to draw; returns its index in this frame's test. */
    public int addSection(RenderSection section) {
        if (section.occlusionStamp == this.stamp) return section.occlusionIndex;

        Slot slot = this.slot;
        int index = slot.sectionCount++;
        slot.ensureSections(slot.sectionCount);
        section.occlusionStamp = this.stamp;
        section.occlusionIndex = index;
        slot.sections[index] = section;
        slot.indices[index] = 0;

        long ptr = slot.frame.getDataPtr() + HEADER_SIZE + (long) index * BOX_SIZE;
        section.writeOpaqueBounds(ptr, section.xOffset - this.camX, section.yOffset - this.camY, section.zOffset - this.camZ);
        return index;
    }

    /** Adds {@code count} commands (section index in the sixth word) of one area to phase 2. */
    public void addCandidates(DrawBuffers area, TerrainRenderType layer, long commands, int count) {
        if (count == 0) return;
        Slot slot = this.slot;
        slot.ensureCommands(slot.commandCount + count);
        MemoryUtil.memCopy(commands, slot.candidates.getDataPtr() + (long) slot.commandCount * COMMAND_SIZE, (long) count * COMMAND_SIZE);

        if (this.batches == this.batchArea.length) {
            int capacity = this.batches * 2;
            this.batchArea = Arrays.copyOf(this.batchArea, capacity);
            this.batchLayer = Arrays.copyOf(this.batchLayer, capacity);
            this.batchFirst = Arrays.copyOf(this.batchFirst, capacity);
            this.batchSize = Arrays.copyOf(this.batchSize, capacity);
        }
        this.batchArea[this.batches] = area;
        this.batchLayer[this.batches] = layer;
        this.batchFirst[this.batches] = slot.commandCount;
        this.batchSize[this.batches] = count;
        this.batches++;
        slot.commandCount += count;
    }

    public void countIndices(int section, int indexCount) {
        this.slot.indices[section] += indexCount;
    }

    public interface BatchDrawer {
        void draw(TerrainRenderType layer, DrawBuffers area, long commandBuffer, long offset, int count);
    }

    /** Ends phase 1: tests the sections, then hands the batches of phase 2 to {@code drawer} in recording order. */
    public void finish(BatchDrawer drawer) {
        if (!this.active) return;
        this.active = false;

        Slot slot = this.slot;
        if (slot.sectionCount == 0) return;

        Renderer renderer = Renderer.getInstance();
        Framebuffer framebuffer = renderer.getBoundFramebuffer();
        boolean tested = Renderer.isRecording() && supports(framebuffer);
        if (tested) {
            float[] viewport = renderer.getPhysicalViewport();
            GlFrameSync.outsideRenderPass(() -> record(slot, framebuffer, viewport));
        }

        // Untested commands draw every section, as they were written.
        long commandBuffer = (tested ? slot.commands : slot.candidates).getId();
        for (int i = 0; i < this.batches; i++) {
            drawer.draw(this.batchLayer[i], this.batchArea[i], commandBuffer,
                    (long) this.batchFirst[i] * COMMAND_SIZE, this.batchSize[i]);
        }
        Arrays.fill(this.batchArea, 0, this.batches, null);
        this.batches = 0;
    }

    private void record(Slot slot, Framebuffer framebuffer, float[] viewport) {
        VkCommandBuffer commandBuffer = Renderer.getCommandBuffer();
        VulkanImage depth = framebuffer.getDepthAttachment();
        int width = framebuffer.getWidth(), height = framebuffer.getHeight();

        int levels = 1, cells = 0;
        for (int w = cells(width, 0), h = cells(height, 0); ; w = (w + 1) / 2, h = (h + 1) / 2, levels++) {
            cells += w * h;
            if (w == 1 && h == 1) break;
        }
        slot.ensurePyramid(cells);
        slot.ensureResults();

        long header = slot.frame.getDataPtr();
        this.mvp.getToAddress(header);
        for (int i = 0; i < 4; i++) MemoryUtil.memPutFloat(header + 64 + i * 4L, viewport[i]);
        MemoryUtil.memPutInt(header + 80, width);
        MemoryUtil.memPutInt(header + 84, height);
        MemoryUtil.memPutInt(header + 88, slot.sectionCount);
        MemoryUtil.memPutInt(header + 92, slot.commandCount);
        MemoryUtil.memPutInt(header + 96, levels);
        MemoryUtil.memPutInt(header + 100, DeviceManager.depthClipControlEnabled ? 1 : 0);
        MemoryUtil.memPutInt(header + 104, slot.serial);
        MemoryUtil.memPutInt(header + 108, 0);
        MemoryUtil.memPutInt(slot.readback.getDataPtr(), 0);
        slot.pending = true;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            depth.transitionImageLayout(stack, commandBuffer, VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL);
            slot.updateDescriptors(stack, depth);
            vkCmdBindDescriptorSets(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipelineLayout, 0,
                    stack.longs(slot.descriptorSet), null);

            vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipelines[DEPTH]);
            vkCmdDispatch(commandBuffer, groups(cells(width, 0), 8), groups(cells(height, 0), 8), 1);
            shaderBarrier(stack, commandBuffer);

            vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipelines[REDUCE]);
            for (int level = 1; level < levels; level++) {
                vkCmdPushConstants(commandBuffer, this.pipelineLayout, VK_SHADER_STAGE_COMPUTE_BIT, 0, stack.ints(level));
                vkCmdDispatch(commandBuffer, groups(cells(width, level), 8), groups(cells(height, level), 8), 1);
                shaderBarrier(stack, commandBuffer);
            }

            vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipelines[SECTIONS]);
            vkCmdDispatch(commandBuffer, groups(slot.sectionCount, 32), 1, 1);

            if (slot.commandCount > 0) {
                shaderBarrier(stack, commandBuffer);
                vkCmdBindPipeline(commandBuffer, VK_PIPELINE_BIND_POINT_COMPUTE, this.pipelines[COMMANDS]);
                vkCmdDispatch(commandBuffer, groups(slot.commandCount, 64), 1, 1);
            }
            barrier(stack, commandBuffer, VK_PIPELINE_STAGE_DRAW_INDIRECT_BIT | VK_PIPELINE_STAGE_HOST_BIT,
                    VK_ACCESS_INDIRECT_COMMAND_READ_BIT | VK_ACCESS_HOST_READ_BIT);
        }
    }

    private static int cells(int pixels, int level) {
        int span = CELL << level;
        return (pixels + span - 1) / span;
    }

    private static int groups(int count, int size) {
        return (count + size - 1) / size;
    }

    private static void shaderBarrier(MemoryStack stack, VkCommandBuffer commandBuffer) {
        barrier(stack, commandBuffer, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_ACCESS_SHADER_READ_BIT);
    }

    private static void barrier(MemoryStack stack, VkCommandBuffer commandBuffer, int dstStage, int dstAccess) {
        VkMemoryBarrier.Buffer barrier = VkMemoryBarrier.calloc(1, stack);
        barrier.sType$Default().srcAccessMask(VK_ACCESS_SHADER_WRITE_BIT).dstAccessMask(dstAccess);
        vkCmdPipelineBarrier(commandBuffer, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, dstStage, 0, barrier, null, null);
    }

    /** Text for the debug screen. */
    public String statistics() {
        if (!Initializer.CONFIG.occlusionCulling || !Initializer.CONFIG.indirectDraw || this.failed) return "off";
        return this.paused ? "paused" : this.hiddenSections + "/" + this.testedSections + " hidden";
    }

    private void createPipelines() {
        VkDevice device = DeviceManager.vkDevice;
        String source;
        try (var stream = TerrainOcclusion.class.getResourceAsStream(SHADER)) {
            if (stream == null) throw new IllegalStateException("Missing " + SHADER);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + SHADER, e);
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var bindings = VkDescriptorSetLayoutBinding.calloc(STORAGE_BUFFERS + 1, stack);
            for (int i = 0; i <= STORAGE_BUFFERS; i++) {
                bindings.get(i).binding(i).descriptorCount(1).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT)
                        .descriptorType(i < STORAGE_BUFFERS ? VK_DESCRIPTOR_TYPE_STORAGE_BUFFER : VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE);
            }
            LongBuffer handle = stack.mallocLong(1);
            Vulkan.checkResult(vkCreateDescriptorSetLayout(device, VkDescriptorSetLayoutCreateInfo.calloc(stack)
                    .sType$Default().pBindings(bindings), null, handle), "Failed to create occlusion descriptor layout");
            long layout = handle.get(0);

            var push = VkPushConstantRange.calloc(1, stack).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT).size(4);
            Vulkan.checkResult(vkCreatePipelineLayout(device, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(stack.longs(layout)).pPushConstantRanges(push), null, handle), "Failed to create occlusion pipeline layout");
            this.pipelineLayout = handle.get(0);

            int versionEnd = source.indexOf('\n') + 1;
            for (int i = 0; i < PASSES.length; i++) {
                String pass = source.substring(0, versionEnd) + "#define " + PASSES[i] + "\n" + source.substring(versionEnd);
                SPIRVUtils.SPIRV spirv = SPIRVUtils.compileShader("occlusion_" + PASSES[i], pass, SPIRVUtils.ShaderKind.COMPUTE_SHADER);
                try {
                    Vulkan.checkResult(vkCreateShaderModule(device, VkShaderModuleCreateInfo.calloc(stack).sType$Default()
                            .pCode(spirv.bytecode()), null, handle), "Failed to create occlusion shader module");
                } finally {
                    spirv.free();
                }
                long module = handle.get(0);
                try {
                    var info = VkComputePipelineCreateInfo.calloc(1, stack);
                    info.sType$Default().layout(this.pipelineLayout).basePipelineIndex(-1);
                    info.stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(module).pName(stack.UTF8("main"));
                    Vulkan.checkResult(vkCreateComputePipelines(device, Pipeline.pipelineCache(), info, null, handle),
                            "Failed to create occlusion pipeline " + PASSES[i]);
                    this.pipelines[i] = handle.get(0);
                } finally {
                    vkDestroyShaderModule(device, module, null);
                }
            }
            this.setLayout = layout;
        }
    }

    private void createSlots() {
        freeSlots();
        int frames = Renderer.getFramesNum();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var sizes = VkDescriptorPoolSize.calloc(2, stack);
            sizes.get(0).type(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(STORAGE_BUFFERS * frames);
            sizes.get(1).type(VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE).descriptorCount(frames);
            LongBuffer handle = stack.mallocLong(1);
            Vulkan.checkResult(vkCreateDescriptorPool(DeviceManager.vkDevice, VkDescriptorPoolCreateInfo.calloc(stack)
                    .sType$Default().maxSets(frames).pPoolSizes(sizes), null, handle), "Failed to create occlusion descriptor pool");
            this.descriptorPool = handle.get(0);

            Slot[] created = new Slot[frames];
            for (int i = 0; i < frames; i++) {
                Vulkan.checkResult(vkAllocateDescriptorSets(DeviceManager.vkDevice, VkDescriptorSetAllocateInfo.calloc(stack)
                        .sType$Default().descriptorPool(this.descriptorPool).pSetLayouts(stack.longs(this.setLayout)), handle),
                        "Failed to allocate occlusion descriptor set");
                created[i] = new Slot(handle.get(0));
            }
            this.slots = created;
        }
    }

    private void freeSlots() {
        if (this.slots != null) {
            for (Slot slot : this.slots) slot.free();
            this.slots = null;
        }
        if (this.descriptorPool != 0L) {
            long pool = this.descriptorPool;
            this.descriptorPool = 0L;
            MemoryManager.getInstance().addFrameOp(() -> vkDestroyDescriptorPool(DeviceManager.vkDevice, pool, null));
        }
    }

    /** Drops references to the sections of the previous world. */
    public void forgetSections() {
        this.active = false;
        this.poorFrames = 0;
        this.paused = false;
        if (this.slots != null) {
            for (Slot slot : this.slots) {
                Arrays.fill(slot.sections, null);
                slot.sectionCount = 0;
                slot.pending = false;
            }
        }
    }

    /** Called with the device idle. */
    public void cleanUp() {
        this.active = false;
        freeSlots();
        if (this.pipelineLayout != 0L) {
            for (int i = 0; i < this.pipelines.length; i++) {
                if (this.pipelines[i] != 0L) vkDestroyPipeline(DeviceManager.vkDevice, this.pipelines[i], null);
                this.pipelines[i] = 0L;
            }
            vkDestroyPipelineLayout(DeviceManager.vkDevice, this.pipelineLayout, null);
            this.pipelineLayout = 0L;
        }
        if (this.setLayout != 0L) {
            vkDestroyDescriptorSetLayout(DeviceManager.vkDevice, this.setLayout, null);
            this.setLayout = 0L;
        }
    }

    /** Storage of one frame in flight. */
    private final class Slot {
        final long descriptorSet;
        final Buffer frame = buffer(MemoryTypes.HOST_MEM, 0, HEADER_SIZE + 1024 * BOX_SIZE);
        final Buffer candidates = buffer(MemoryTypes.HOST_MEM, VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT, 1024 * COMMAND_SIZE);
        final Buffer commands = buffer(MemoryTypes.GPU_MEM, VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT, 1024 * COMMAND_SIZE);
        final Buffer visibility = buffer(MemoryTypes.GPU_MEM, 0, 256);
        final Buffer pyramid = buffer(MemoryTypes.GPU_MEM, 0, 4096);
        final Buffer readback = buffer(MemoryTypes.HOST_MEM, 0, 256);
        RenderSection[] sections = new RenderSection[1024];
        int[] indices = new int[1024];
        int sectionCount, commandCount, serial;
        boolean pending;

        Slot(long descriptorSet) {
            this.descriptorSet = descriptorSet;
        }

        private static Buffer buffer(MemoryType type, int usage, int size) {
            Buffer buffer = new Buffer(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | usage, type);
            buffer.createBuffer(size);
            return buffer;
        }

        /** The frame that last used this slot has completed: takes over its visible set and empties the slot. */
        void readBack() {
            long results = this.readback.getDataPtr();
            if (this.pending && MemoryUtil.memGetInt(results) == this.serial) {
                long hidden = 0;
                int hiddenCount = 0;
                int visibleBits = 0;
                for (int i = 0; i < this.sectionCount; i++) {
                    // The buffer is not cached by the CPU: fetch each word only once.
                    if ((i & 31) == 0) visibleBits = MemoryUtil.memGetInt(results + 4 + (i >> 5) * 4L);
                    boolean visible = (visibleBits >>> (i & 31) & 1) != 0;
                    this.sections[i].occlusionVisible = visible;
                    if (!visible) {
                        hidden += this.indices[i];
                        hiddenCount++;
                    }
                }
                TerrainOcclusion.this.testedSections = this.sectionCount;
                TerrainOcclusion.this.hiddenSections = hiddenCount;
                if (ADAPTIVE) {
                    if (hidden >= MIN_HIDDEN_INDICES) {
                        TerrainOcclusion.this.poorFrames = 0;
                    } else if (++TerrainOcclusion.this.poorFrames >= POOR_FRAMES) {
                        TerrainOcclusion.this.poorFrames = 0;
                        TerrainOcclusion.this.paused = true;
                        TerrainOcclusion.this.pausedSince = System.nanoTime();
                    }
                }
            }
            Arrays.fill(this.sections, 0, this.sectionCount, null);
            this.pending = false;
            this.sectionCount = 0;
            this.commandCount = 0;
        }

        void ensureSections(int count) {
            if (count > this.sections.length) {
                this.sections = Arrays.copyOf(this.sections, count * 2);
                this.indices = Arrays.copyOf(this.indices, count * 2);
            }
            growKeeping(this.frame, HEADER_SIZE + (long) count * BOX_SIZE, HEADER_SIZE + (long) (count - 1) * BOX_SIZE);
        }

        void ensureCommands(int count) {
            growKeeping(this.candidates, (long) count * COMMAND_SIZE, (long) this.commandCount * COMMAND_SIZE);
        }

        void ensurePyramid(int cells) {
            grow(this.pyramid, cells * 4L);
        }

        void ensureResults() {
            grow(this.commands, (long) this.commandCount * COMMAND_SIZE);
            grow(this.visibility, groups(this.sectionCount, 32) * 4L);
            grow(this.readback, 4 + groups(this.sectionCount, 32) * 4L);
        }

        private static void grow(Buffer buffer, long size) {
            if (size > buffer.getBufferSize()) buffer.resizeBuffer(size * 2);
        }

        private static void growKeeping(Buffer buffer, long size, long used) {
            if (size <= buffer.getBufferSize()) return;
            long old = buffer.getDataPtr();
            // The old allocation is released later, once this frame has completed.
            buffer.resizeBuffer(size * 2);
            MemoryUtil.memCopy(old, buffer.getDataPtr(), used);
        }

        void updateDescriptors(MemoryStack stack, VulkanImage depth) {
            Buffer[] buffers = {this.frame, this.candidates, this.commands, this.visibility, this.pyramid, this.readback};
            var writes = VkWriteDescriptorSet.calloc(STORAGE_BUFFERS + 1, stack);
            for (int i = 0; i < STORAGE_BUFFERS; i++) {
                writes.get(i).sType$Default().dstSet(this.descriptorSet).dstBinding(i).descriptorCount(1)
                        .descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
                        .pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack).buffer(buffers[i].getId()).range(VK_WHOLE_SIZE));
            }
            writes.get(STORAGE_BUFFERS).sType$Default().dstSet(this.descriptorSet).dstBinding(STORAGE_BUFFERS).descriptorCount(1)
                    .descriptorType(VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE)
                    .pImageInfo(VkDescriptorImageInfo.calloc(1, stack).imageView(depth.getDepthSampleImageView())
                            .imageLayout(VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL));
            vkUpdateDescriptorSets(DeviceManager.vkDevice, writes, null);
        }

        void free() {
            for (Buffer buffer : new Buffer[]{this.frame, this.candidates, this.commands, this.visibility, this.pyramid, this.readback})
                buffer.scheduleFree();
        }
    }
}
