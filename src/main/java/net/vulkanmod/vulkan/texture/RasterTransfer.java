package net.vulkanmod.vulkan.texture;

import net.vulkanmod.integration.opengl.GlBlitPlan;
import net.vulkanmod.integration.opengl.GlFramebufferPlan;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.vulkan.queue.CommandPool;
import net.vulkanmod.vulkan.shader.SPIRVUtils;
import net.vulkanmod.vulkan.util.VUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * GL framebuffer transfers and clears that no Vulkan transfer command expresses, drawn instead: depth/stencil resolves,
 * single to multisample blits, blits cut by the scissor or an image edge, and clears under a partial write mask.
 * <p>
 * The source is first copied to an image of its own, which makes it sampleable whatever its usage and layout are. Like
 * the other transfers of {@link ImageUtil} this submits and waits; the caller has completed all recorded work.
 */
public final class RasterTransfer {
    private enum Output {
        FLOAT("", "vec4"), SIGNED("i", "ivec4"), UNSIGNED("u", "uvec4"), DEPTH("", "float"), STENCIL("u", null);
        final String prefix, type;
        Output(String prefix, String type) { this.prefix = prefix; this.type = type; }
        boolean color() { return ordinal() <= UNSIGNED.ordinal(); }
    }
    /** {@code sourceSamples}: 0 for a clear. */
    private record Key(Output output, int sourceSamples, int samples, int format, int colorMask) {}
    private static final int PUSH_BYTES = 64;
    private static final Map<Key, Long> PIPELINES = new HashMap<>();
    private static final Map<Long, Long> RENDER_PASSES = new HashMap<>();
    private static long setLayout, layout, descriptorPool, descriptorSet;

    private RasterTransfer() {}

    // --- shaders ------------------------------------------------------------------------------------------------------

    static final String VERTEX = """
            #version 450
            void main() { gl_Position = vec4(vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2) * 2.0 - 1.0, 0.0, 1.0); }
            """;

    /** Public to the offline check, which compiles every variant. */
    public static String fragment(String output, int sourceSamples, boolean multisampleTarget) {
        return fragment(Output.valueOf(output), sourceSamples, multisampleTarget);
    }

    private static String fragment(Output output, int sourceSamples, boolean multisampleTarget) {
        StringBuilder source = new StringBuilder("#version 450\n");
        if (output.color()) source.append("layout(location = 0) out ").append(output.type).append(" result;\n");
        if (sourceSamples == 0) {
            return source.append(output.color() ? "layout(push_constant) uniform P { " + output.type + " value; };\nvoid main() { result = value; }\n"
                    : "void main() {}\n").toString();
        }
        boolean multisample = sourceSamples > 1;
        String texel = output == Output.DEPTH ? "vec4" : output.prefix + "vec4";
        source.append("layout(set = 0, binding = 0) uniform ").append(output.prefix).append(multisample ? "sampler2DMS" : "sampler2D").append(" image;\n")
              .append("""
                      layout(push_constant) uniform P { vec2 scale; vec2 origin; ivec4 region; ivec2 size; int linear; uint bit; };
                      """)
              .append(texel).append(" fetch(ivec2 p) {\n");
        if (!multisample) source.append("return texelFetch(image, p, 0);\n");
        else if (multisampleTarget) source.append("return texelFetch(image, p, gl_SampleID);\n");
        else if (output == Output.FLOAT) source.append("vec4 sum = vec4(0); for (int i = 0; i < ").append(sourceSamples)
                .append("; i++) sum += texelFetch(image, p, i); return sum / float(").append(sourceSamples).append(");\n");
        else source.append("return texelFetch(image, p, 0);\n"); // GL lets any sample stand for the pixel
        source.append("}\nvoid main() {\nvec2 s = origin + gl_FragCoord.xy * scale;\n")
              .append("ivec2 p = clamp(ivec2(floor(s)), region.xy, region.zw);\n")
              .append("if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, size))) discard;\n");
        switch (output) {
            case FLOAT -> source.append("""
                    if (linear == 0) { result = fetch(p); return; }
                    ivec2 low = max(region.xy, ivec2(0)), high = min(region.zw, size - 1), q = ivec2(floor(s - 0.5));
                    vec2 f = fract(s - 0.5);
                    result = mix(mix(fetch(clamp(q, low, high)), fetch(clamp(q + ivec2(1, 0), low, high)), f.x),
                                 mix(fetch(clamp(q + ivec2(0, 1), low, high)), fetch(clamp(q + 1, low, high)), f.x), f.y);
                    """);
            case SIGNED, UNSIGNED -> source.append("result = fetch(p);\n");
            case DEPTH -> source.append("gl_FragDepth = fetch(p).r;\n");
            // Without VK_EXT_shader_stencil_export a shader can only choose whether the reference value is written.
            case STENCIL -> source.append("if (bit != 0u && (fetch(p).r & bit) == 0u) discard;\n");
        }
        return source.append("}\n").toString();
    }

    // --- blit ---------------------------------------------------------------------------------------------------------

    private static Output output(GlFramebufferPlan.Attachment attachment, int aspect) {
        if (aspect == VK_IMAGE_ASPECT_DEPTH_BIT) return Output.DEPTH;
        if (aspect == VK_IMAGE_ASPECT_STENCIL_BIT) return Output.STENCIL;
        return switch (attachment.category()) { case SINT -> Output.SIGNED; case UINT -> Output.UNSIGNED; default -> Output.FLOAT; };
    }

    private static int copyUsage() { return VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT; }

    /** What prevents this device from drawing the transfer, or null. */
    static String limitation(GlBlitPlan.Transfer transfer, VulkanImage source, VulkanImage destination) {
        if ((source.usage & VK_IMAGE_USAGE_TRANSFER_SRC_BIT) == 0) return "Source lacks transfer usage";
        if (source.description().type() == VK_IMAGE_TYPE_1D) return "1D sources cannot be copied to a sampleable 2D image";
        if (transfer.destination().view() == 0) return "Destination has no attachment view";
        if (source.samples > 1 && destination.samples > 1 && !DeviceManager.sampleRateShadingEnabled())
            return "Copying single samples requires sampleRateShading";
        return (VulkanImage.supportedSampleCounts(source.format, copyUsage()) & source.samples) == 0 ? "Source format cannot be sampled" : null;
    }

    static void blit(GlBlitPlan.Transfer transfer, VulkanImage source, VulkanImage destination) {
        var from = transfer.from();
        var to = transfer.to();
        int x = Math.max(0, from.left()), y = Math.max(0, from.bottom());
        int width = Math.min(transfer.source().width(), Math.max(from.x0(), from.x1())) - x;
        int height = Math.min(transfer.source().height(), Math.max(from.y0(), from.y1())) - y;
        if (width <= 0 || height <= 0) return; // nothing of the source exists
        Output output = output(transfer.destination(), transfer.aspect());
        VulkanImage copy = new VulkanImage.Builder(width, height).setFormat(source.format).setMipLevels(1).setSamples(source.samples)
                .setUsage(copyUsage()).setName("GlRasterTransferSource").createVulkanImage();
        try {
            long view = copy.getSubresourceView(VK_IMAGE_VIEW_TYPE_2D, transfer.aspect(), 0, 1, 0, 1, VK_COMPONENT_SWIZZLE_IDENTITY,
                    VK_COMPONENT_SWIZZLE_IDENTITY, VK_COMPONENT_SWIZZLE_IDENTITY, VK_COMPONENT_SWIZZLE_IDENTITY);
            record(source, transfer.source().mip(), destination, transfer.destination().mip(), (stack, commands) -> {
                source.transitionImageLayout(stack, commands, transfer.source().mip(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
                copy.transitionImageLayout(stack, commands, 0, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
                VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
                transfer.describeSourceCopy(region.get(0), x, y, width, height);
                vkCmdCopyImage(commands, source.getId(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, copy.getId(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
                int sampled = ImageSubresourcePlan.restingLayout(copy.aspect, copy.usage);
                copy.transitionImageLayout(stack, commands, 0, sampled);
                bindSource(stack, commands, view, sampled);

                double scaleX = (double) ((long) from.x1() - from.x0()) / ((long) to.x1() - to.x0());
                double scaleY = (double) ((long) from.y1() - from.y0()) / ((long) to.y1() - to.y0());
                ByteBuffer push = stack.calloc(PUSH_BYTES);
                push.putFloat(0, (float) scaleX).putFloat(4, (float) scaleY)
                    .putFloat(8, (float) (from.x0() - (double) x - to.x0() * scaleX)).putFloat(12, (float) (from.y0() - (double) y - to.y0() * scaleY))
                    .putInt(16, from.left() - x).putInt(20, from.bottom() - y)
                    .putInt(24, Math.max(from.x0(), from.x1()) - 1 - x).putInt(28, Math.max(from.y0(), from.y1()) - 1 - y)
                    .putInt(32, width).putInt(36, height).putInt(40, transfer.filter() == GlBlitPlan.LINEAR ? 1 : 0);
                var target = transfer.destination();
                long pipeline = pipeline(new Key(output, source.samples, destination.samples, destination.format, destination.opaque ? 7 : 15));
                return pass(stack, commands, destination, target, target.view(), transfer.clip(), pipeline, () -> {
                    if (output != Output.STENCIL) { draw(commands, push); return; }
                    // Zero everywhere the source exists, then one draw per bit.
                    stencil(commands, 0xFF, 0);
                    draw(commands, push);
                    for (int bit = 1; bit <= 0x80; bit <<= 1) {
                        stencil(commands, bit, 0xFF);
                        draw(commands, push.putInt(44, bit));
                    }
                });
            });
        } finally {
            copy.free();
        }
    }

    // --- masked clear -------------------------------------------------------------------------------------------------

    /** {@code value}: four 32-bit colour components in the attachment's own type. */
    public static void clearColor(GlFramebufferPlan.Attachment target, GlBlitPlan.Rect area, int mask, int[] value) {
        clear(target, area, output(target, VK_IMAGE_ASPECT_COLOR_BIT), mask, value, 0, 0);
    }

    public static void clearStencil(GlFramebufferPlan.Attachment target, GlBlitPlan.Rect area, int mask, int value) {
        clear(target, area, Output.STENCIL, 15, new int[4], mask, value);
    }

    private static void clear(GlFramebufferPlan.Attachment target, GlBlitPlan.Rect area, Output output, int colorMask, int[] value,
                              int stencilMask, int stencilValue) {
        VulkanImage image = (VulkanImage) target.identity();
        record(null, 0, image, target.mip(), (stack, commands) -> {
            ByteBuffer push = stack.calloc(PUSH_BYTES);
            for (int i = 0; i < 4; i++) push.putInt(i * 4, value[i]);
            long pipeline = pipeline(new Key(output, 0, image.samples, image.format, colorMask));
            long[] framebuffers = new long[target.layerCount()];
            for (int layer = 0; layer < framebuffers.length; layer++) {
                long view = !target.layered() ? target.view() : image.getSubresourceView(
                        image.description().type() == VK_IMAGE_TYPE_1D ? VK_IMAGE_VIEW_TYPE_1D : VK_IMAGE_VIEW_TYPE_2D, image.aspect, target.mip(), 1, layer, 1,
                        VK_COMPONENT_SWIZZLE_IDENTITY, VK_COMPONENT_SWIZZLE_IDENTITY, VK_COMPONENT_SWIZZLE_IDENTITY, VK_COMPONENT_SWIZZLE_IDENTITY);
                framebuffers[layer] = pass(stack, commands, image, target, view, area, pipeline, () -> {
                    stencil(commands, stencilMask, stencilValue);
                    draw(commands, push);
                })[0];
            }
            return framebuffers;
        });
    }

    // --- recording ----------------------------------------------------------------------------------------------------

    private interface Recorder {
        /** Returns the framebuffers to destroy once the commands have completed. */
        long[] record(MemoryStack stack, VkCommandBuffer commands);
    }

    private static int resting(VulkanImage image, int mip) {
        int current = image.getCurrentLayout(mip);
        return current == VK_IMAGE_LAYOUT_UNDEFINED ? ImageSubresourcePlan.restingLayout(image.aspect, image.usage) : current;
    }

    private static void record(VulkanImage source, int sourceMip, VulkanImage destination, int destinationMip, Recorder recorder) {
        int oldSource = source == null ? 0 : source.getCurrentLayout(sourceMip), oldDestination = destination.getCurrentLayout(destinationMip);
        int restSource = source == null ? 0 : resting(source, sourceMip), restDestination = resting(destination, destinationMip);
        CommandPool.CommandBuffer commands = null;
        long[] framebuffers = {};
        boolean submitted = false, completed = false;
        try (MemoryStack stack = stackPush()) {
            commands = DeviceManager.getGraphicsQueue().beginCommands();
            VkCommandBuffer handle = commands.getHandle();
            // Covers images that already are in the layout a transition would bring them to.
            barrier(stack, handle);
            framebuffers = recorder.record(stack, handle);
            barrier(stack, handle);
            if (source != null) source.transitionImageLayout(stack, handle, sourceMip, restSource);
            destination.transitionImageLayout(stack, handle, destinationMip, restDestination);
            ImageUtil.submitChecked(stack, commands);
            submitted = true;
            check(vkWaitForFences(DeviceManager.vkDevice, commands.getFence(), true, VUtil.UINT64_MAX), "wait");
            completed = true;
        } finally {
            if (!submitted) {
                if (source != null) source.setCurrentLayout(sourceMip, oldSource);
                destination.setCurrentLayout(destinationMip, oldDestination);
            }
            if (!submitted || completed) {
                ImageUtil.recycle(commands);
                for (long framebuffer : framebuffers) vkDestroyFramebuffer(DeviceManager.vkDevice, framebuffer, null);
            }
        }
    }

    private static void barrier(MemoryStack stack, VkCommandBuffer commands) {
        VkMemoryBarrier.Buffer all = VkMemoryBarrier.calloc(1, stack).sType$Default()
                .srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT).dstAccessMask(VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT);
        vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, all, null, null);
    }

    private static long[] pass(MemoryStack stack, VkCommandBuffer commands, VulkanImage image, GlFramebufferPlan.Attachment target, long view,
                               GlBlitPlan.Rect area, long pipeline, Runnable draws) {
        boolean color = image.aspect == VK_IMAGE_ASPECT_COLOR_BIT;
        image.transitionImageLayout(stack, commands, target.mip(),
                color ? VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL : VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);
        long renderPass = renderPass(image.format, image.samples);
        LongBuffer handle = stack.mallocLong(1);
        check(vkCreateFramebuffer(DeviceManager.vkDevice, VkFramebufferCreateInfo.calloc(stack).sType$Default().renderPass(renderPass)
                .pAttachments(stack.longs(view)).width(target.width()).height(target.height()).layers(1), null, handle), "create framebuffer");
        VkRenderPassBeginInfo begin = VkRenderPassBeginInfo.calloc(stack).sType$Default().renderPass(renderPass).framebuffer(handle.get(0));
        begin.renderArea().extent().set(target.width(), target.height());
        vkCmdBeginRenderPass(commands, begin, VK_SUBPASS_CONTENTS_INLINE);
        vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        vkCmdSetViewport(commands, 0, VkViewport.calloc(1, stack).width(target.width()).height(target.height()).maxDepth(1));
        VkRect2D.Buffer scissor = VkRect2D.calloc(1, stack);
        scissor.offset().set(area.left(), area.bottom());
        scissor.extent().set((int) area.width(), (int) area.height());
        vkCmdSetScissor(commands, 0, scissor);
        stencil(commands, 0xFF, 0);
        draws.run();
        vkCmdEndRenderPass(commands);
        return new long[]{handle.get(0)};
    }

    private static void draw(VkCommandBuffer commands, ByteBuffer push) {
        vkCmdPushConstants(commands, layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, push);
        vkCmdDraw(commands, 3, 1, 0, 0);
    }

    private static void stencil(VkCommandBuffer commands, int mask, int reference) {
        vkCmdSetStencilWriteMask(commands, VK_STENCIL_FACE_FRONT_AND_BACK, mask);
        vkCmdSetStencilReference(commands, VK_STENCIL_FACE_FRONT_AND_BACK, reference);
    }

    // --- objects, kept until shutdown ---------------------------------------------------------------------------------

    private static void createLayout() {
        if (layout != 0) return;
        try (MemoryStack stack = stackPush()) {
            LongBuffer handle = stack.mallocLong(1);
            var binding = VkDescriptorSetLayoutBinding.calloc(1, stack).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER)
                    .descriptorCount(1).stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT);
            check(vkCreateDescriptorSetLayout(DeviceManager.vkDevice, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(binding), null, handle), "create set layout");
            setLayout = handle.get(0);
            var size = VkDescriptorPoolSize.calloc(1, stack).type(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(1);
            check(vkCreateDescriptorPool(DeviceManager.vkDevice, VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().pPoolSizes(size).maxSets(1), null, handle), "create descriptor pool");
            descriptorPool = handle.get(0);
            check(vkAllocateDescriptorSets(DeviceManager.vkDevice, VkDescriptorSetAllocateInfo.calloc(stack).sType$Default()
                    .descriptorPool(descriptorPool).pSetLayouts(stack.longs(setLayout)), handle), "allocate descriptor set");
            descriptorSet = handle.get(0);
            var range = VkPushConstantRange.calloc(1, stack).stageFlags(VK_SHADER_STAGE_FRAGMENT_BIT).size(PUSH_BYTES);
            check(vkCreatePipelineLayout(DeviceManager.vkDevice, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default()
                    .pSetLayouts(stack.longs(setLayout)).pPushConstantRanges(range), null, handle), "create pipeline layout");
            layout = handle.get(0);
        }
    }

    /** One set is enough: every transfer is waited for before the next one starts. */
    private static void bindSource(MemoryStack stack, VkCommandBuffer commands, long view, int imageLayout) {
        createLayout();
        var info = VkDescriptorImageInfo.calloc(1, stack).imageView(view).imageLayout(imageLayout).sampler(SamplerManager.getSampler(true, false, 0));
        var write = VkWriteDescriptorSet.calloc(1, stack).sType$Default().dstSet(descriptorSet).descriptorCount(1)
                .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).pImageInfo(info);
        vkUpdateDescriptorSets(DeviceManager.vkDevice, write, null);
        vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, 0, stack.longs(descriptorSet), null);
    }

    private static long renderPass(int format, int samples) {
        return RENDER_PASSES.computeIfAbsent((long) format << 32 | samples, key -> {
            boolean color = VulkanImage.getAspect(format) == VK_IMAGE_ASPECT_COLOR_BIT;
            int attached = color ? VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL : VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;
            try (MemoryStack stack = stackPush()) {
                var attachment = VkAttachmentDescription.calloc(1, stack).format(format).samples(samples)
                        .loadOp(VK_ATTACHMENT_LOAD_OP_LOAD).storeOp(VK_ATTACHMENT_STORE_OP_STORE)
                        .stencilLoadOp(VK_ATTACHMENT_LOAD_OP_LOAD).stencilStoreOp(VK_ATTACHMENT_STORE_OP_STORE)
                        .initialLayout(attached).finalLayout(attached);
                var subpass = VkSubpassDescription.calloc(1, stack).pipelineBindPoint(VK_PIPELINE_BIND_POINT_GRAPHICS);
                if (color) subpass.colorAttachmentCount(1).pColorAttachments(VkAttachmentReference.calloc(1, stack).layout(attached));
                else subpass.pDepthStencilAttachment(VkAttachmentReference.calloc(stack).layout(attached));
                LongBuffer handle = stack.mallocLong(1);
                check(vkCreateRenderPass(DeviceManager.vkDevice, VkRenderPassCreateInfo.calloc(stack).sType$Default()
                        .pAttachments(attachment).pSubpasses(subpass), null, handle), "create render pass");
                return handle.get(0);
            }
        });
    }

    private static long module(MemoryStack stack, String name, String source, SPIRVUtils.ShaderKind kind) {
        var code = SPIRVUtils.compileShader(name, source, kind);
        try {
            LongBuffer handle = stack.mallocLong(1);
            check(vkCreateShaderModule(DeviceManager.vkDevice, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code.bytecode()), null, handle), "create shader module");
            return handle.get(0);
        } finally {
            code.free();
        }
    }

    private static long pipeline(Key key) {
        Long known = PIPELINES.get(key);
        if (known != null) return known;
        createLayout();
        long vertex = 0, fragment = 0;
        try (MemoryStack stack = stackPush()) {
            vertex = module(stack, "gl_raster_transfer", VERTEX, SPIRVUtils.ShaderKind.VERTEX_SHADER);
            fragment = module(stack, "gl_raster_transfer", fragment(key.output, key.sourceSamples, key.samples > 1), SPIRVUtils.ShaderKind.FRAGMENT_SHADER);
            var stages = VkPipelineShaderStageCreateInfo.calloc(2, stack);
            stages.get(0).sType$Default().stage(VK_SHADER_STAGE_VERTEX_BIT).module(vertex).pName(stack.UTF8("main"));
            stages.get(1).sType$Default().stage(VK_SHADER_STAGE_FRAGMENT_BIT).module(fragment).pName(stack.UTF8("main"));
            var depth = VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default().depthCompareOp(VK_COMPARE_OP_ALWAYS)
                    .depthTestEnable(key.output == Output.DEPTH).depthWriteEnable(key.output == Output.DEPTH).stencilTestEnable(key.output == Output.STENCIL);
            for (var face : new VkStencilOpState[]{depth.front(), depth.back()})
                face.compareOp(VK_COMPARE_OP_ALWAYS).failOp(VK_STENCIL_OP_KEEP).depthFailOp(VK_STENCIL_OP_REPLACE).passOp(VK_STENCIL_OP_REPLACE).compareMask(0xFF);
            var blend = VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default();
            if (key.output.color()) blend.pAttachments(VkPipelineColorBlendAttachmentState.calloc(1, stack).colorWriteMask(key.colorMask));
            var info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default().pStages(stages)
                    .pVertexInputState(VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default())
                    .pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST))
                    .pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
                    .pRasterizationState(VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default().polygonMode(VK_POLYGON_MODE_FILL).cullMode(VK_CULL_MODE_NONE).lineWidth(1))
                    .pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(key.samples))
                    .pDepthStencilState(depth).pColorBlendState(blend)
                    .pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default().pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT,
                            VK_DYNAMIC_STATE_SCISSOR, VK_DYNAMIC_STATE_STENCIL_WRITE_MASK, VK_DYNAMIC_STATE_STENCIL_REFERENCE)))
                    .layout(layout).renderPass(renderPass(key.format, key.samples)).basePipelineIndex(-1);
            LongBuffer handle = stack.mallocLong(1);
            check(vkCreateGraphicsPipelines(DeviceManager.vkDevice, VK_NULL_HANDLE, info, null, handle), "create pipeline");
            PIPELINES.put(key, handle.get(0));
            return handle.get(0);
        } finally {
            if (vertex != 0) vkDestroyShaderModule(DeviceManager.vkDevice, vertex, null);
            if (fragment != 0) vkDestroyShaderModule(DeviceManager.vkDevice, fragment, null);
        }
    }

    /** At shutdown, with the device idle. */
    public static void destroy() {
        PIPELINES.values().forEach(pipeline -> vkDestroyPipeline(DeviceManager.vkDevice, pipeline, null));
        RENDER_PASSES.values().forEach(renderPass -> vkDestroyRenderPass(DeviceManager.vkDevice, renderPass, null));
        PIPELINES.clear();
        RENDER_PASSES.clear();
        if (layout != 0) vkDestroyPipelineLayout(DeviceManager.vkDevice, layout, null);
        if (descriptorPool != 0) vkDestroyDescriptorPool(DeviceManager.vkDevice, descriptorPool, null);
        if (setLayout != 0) vkDestroyDescriptorSetLayout(DeviceManager.vkDevice, setLayout, null);
        layout = descriptorPool = setLayout = descriptorSet = 0;
    }

    private static void check(int result, String operation) {
        if (result != VK_SUCCESS) throw new IllegalStateException("Raster transfer: " + operation + " failed with VkResult " + result);
    }
}
