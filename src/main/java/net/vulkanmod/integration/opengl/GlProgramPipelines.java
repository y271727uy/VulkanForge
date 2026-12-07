package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.vulkan.device.DeviceManager;
import net.vulkanmod.integration.opengl.shader.GlShaderProgramStore;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.SPIRVUtils;
import net.vulkanmod.vulkan.shader.VertexInputLayout;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkFormatProperties;
import net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor;
import net.vulkanmod.vulkan.shader.descriptor.UBO;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.vulkan.VK10.*;

/** Vulkan executables for the explicit compatibility-program owner only. */
final class GlProgramPipelines {
    private record Key(int program, long generation, Object inputLayout) { }
    private record Entry(GlShaderProgramStore.Executable executable, GraphicsPipeline pipeline) { }
    private final Map<Key, Entry> cache = new HashMap<>();
    private long created;

    GraphicsPipeline prepare(GlShaderProgramStore store, GlShaderProgramStore.Executable executable, VertexFormat format) {
        return prepare(store, executable, format, null);
    }

    GraphicsPipeline prepareNative(GlShaderProgramStore store, GlShaderProgramStore.Executable executable, VertexInputLayout layout) {
        if (!validVertexLayout(layout)) return null;
        // Unlike the legacy MC route, an unbound or unallocated texture cannot be a silent fallback.
        var state = VRenderSystem.getCompatState();
        for (var sampler : executable.samplers()) {
            int unit = executable.samplerUnit(sampler.name());
            var texture = unit >= 0 && unit < 32 ? VkGlTexture.getTexture(state.textureBinding2D(unit)) : null;
            if (texture == null || texture.getVulkanImage() == null) {
                state.errors().record(GlCompatErrors.GL_INVALID_OPERATION); return null;
            }
        }
        return prepare(store, executable, null, layout);
    }

    private GraphicsPipeline prepare(GlShaderProgramStore store, GlShaderProgramStore.Executable executable,
                                     VertexFormat format, VertexInputLayout layout) {
        cache.entrySet().removeIf(item -> {
            if (store.isExecutableLive(item.getValue().executable)) return false;
            item.getValue().pipeline.scheduleCleanUp();
            return true;
        });
        // Validate every draw, including cache hits: bindings and backing storage are mutable GL state.
        for (var block : executable.uniformBlocks()) {
            if (!VkGlBuffer.validateUniformBinding(executable.uniformBlockBinding(block.index()), block.size())) return null;
        }
        Key key = new Key(executable.program(), executable.generation(), layout == null ? format : layout);
        Entry entry = cache.get(key);
        if (entry == null) {
            if (!validDeviceLayout(executable)) return null;
            if (layout == null) validateInput(executable, format);
            List<UBO> blocks = new ArrayList<>();
            if (executable.uniformSize() > 0) blocks.add(new PackedBlock(executable));
            for (var block : executable.uniformBlocks()) {
                blocks.add(new GlBufferUniformBlock(block.name(), block.binding(), VK_SHADER_STAGE_ALL_GRAPHICS,
                        block.size(), () -> executable.uniformBlockBinding(block.index())));
            }
            List<ImageDescriptor> images = new ArrayList<>();
            for (var sampler : executable.samplers()) {
                images.add(new ImageDescriptor(sampler.binding(), "sampler2D", sampler.name(), sampler.slot()));
            }
            String name = "gl_program_" + executable.program() + "_" + executable.generation();
            Pipeline.Builder builder = layout == null ? new Pipeline.Builder(format, name)
                    : Pipeline.Builder.explicit(layout, name);
            builder.setUniforms(blocks, images);
            SPIRVUtils.SPIRV vertex = spirv(executable.vertexSpirv());
            SPIRVUtils.SPIRV fragment = null;
            try {
                fragment = spirv(executable.fragmentSpirv());
                builder.setSPIRVs(vertex, fragment);
                entry = new Entry(executable, builder.createGraphicsPipeline());
            } catch (RuntimeException | Error failure) {
                vertex.free();
                if (fragment != null) fragment.free();
                throw failure;
            }
            cache.put(key, entry);
            created++;
        }
        var state = VRenderSystem.getCompatState();
        for (var sampler : executable.samplers()) {
            int unit = executable.samplerUnit(sampler.name());
            if (unit < 0 || unit >= 32) throw new IllegalStateException("Invalid sampler texture unit " + unit);
            var texture = VkGlTexture.getTexture(state.textureBinding2D(unit));
            VTextureSelector.bindTexture(sampler.slot(), texture == null ? null : texture.getVulkanImage());
        }
        Renderer renderer = Renderer.getInstance();
        renderer.bindGraphicsPipeline(entry.pipeline);
        renderer.uploadAndBindUBOs(entry.pipeline);
        return entry.pipeline;
    }

    private static boolean validVertexLayout(VertexInputLayout layout) {
        if (DeviceManager.deviceProperties == null || DeviceManager.physicalDevice == null) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION); return false;
        }
        var limits = DeviceManager.deviceProperties.limits();
        boolean valid = layout.bindings().size() <= limits.maxVertexInputBindings()
                && layout.attributes().size() <= limits.maxVertexInputAttributes();
        for (var binding : layout.bindings()) valid &= binding.binding() < limits.maxVertexInputBindings()
                && binding.stride() <= limits.maxVertexInputBindingStride();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkFormatProperties properties = VkFormatProperties.calloc(stack);
            for (var attribute : layout.attributes()) {
                valid &= attribute.location() < limits.maxVertexInputAttributes()
                        && attribute.offset() <= limits.maxVertexInputAttributeOffset();
                vkGetPhysicalDeviceFormatProperties(DeviceManager.physicalDevice, attribute.format(), properties);
                valid &= (properties.bufferFeatures() & VK_FORMAT_FEATURE_VERTEX_BUFFER_BIT) != 0;
            }
        }
        if (!valid) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            if (!vertexLimitLogged) {
                vertexLimitLogged = true;
                net.vulkanmod.Initializer.LOGGER.warn("GL native vertex layout exceeds device limits or lacks vertex format support");
            }
        }
        return valid;
    }
    private static boolean vertexLimitLogged;

    private static boolean validDeviceLayout(GlShaderProgramStore.Executable executable) {
        if (DeviceManager.deviceProperties == null) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            return false;
        }
        var limits = DeviceManager.deviceProperties.limits();
        int count = executable.uniformBlocks().size() + (executable.uniformSize() > 0 ? 1 : 0);
        boolean valid = count <= limits.maxDescriptorSetUniformBuffersDynamic()
                && count <= limits.maxDescriptorSetUniformBuffers()
                && count <= limits.maxPerStageDescriptorUniformBuffers()
                && executable.uniformSize() <= limits.maxUniformBufferRange();
        for (var block : executable.uniformBlocks()) valid &= block.size() <= limits.maxUniformBufferRange();
        if (!valid) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            net.vulkanmod.Initializer.LOGGER.warn("GL compatibility program {} UBO layout exceeds Vulkan device limits (blocks={}, maxRange={})",
                    executable.program(), count, limits.maxUniformBufferRange());
        }
        return valid;
    }

    private static SPIRVUtils.SPIRV spirv(byte[] bytes) {
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
        data.put(bytes).flip();
        return new SPIRVUtils.SPIRV(data);
    }

    private static void validateInput(GlShaderProgramStore.Executable executable, VertexFormat format) {
        // The engine assigns vertex locations in non-padding element order; names are not MC aliases.
        List<com.mojang.blaze3d.vertex.VertexFormatElement> elements = new ArrayList<>();
        for (var element : format.getElements()) {
            if (element.getUsage() != com.mojang.blaze3d.vertex.VertexFormatElement.Usage.PADDING) elements.add(element);
        }
        for (var input : executable.inputs()) {
            if (input.location() < 0 || input.location() >= elements.size())
                throw new IllegalArgumentException("Program input " + input.name() + " missing from vertex format " + format);
            var element = elements.get(input.location());
            String type = input.type();
            int components = type.equals("float") || type.equals("int") ? 1
                    : type.matches("[iu]?vec[234]") ? type.charAt(type.length() - 1) - '0' : -1;
            if (components != element.getCount())
                throw new IllegalArgumentException("Program input " + input.name() + ':' + type + " disagrees with " + element);
            boolean integerInput = type.startsWith("ivec") || type.startsWith("uvec") || type.equals("int") || type.equals("uint");
            boolean integerElement = element.getUsage() == com.mojang.blaze3d.vertex.VertexFormatElement.Usage.UV
                    && element.getType() != com.mojang.blaze3d.vertex.VertexFormatElement.Type.FLOAT;
            if (integerInput != integerElement)
                throw new IllegalArgumentException("Program input numeric category mismatch: " + input.name());
        }
    }

    long created() { return created; }
    void close() {
        for (var value : cache.values()) value.pipeline.scheduleCleanUp();
        cache.clear();
    }

    /** Independent std140 packing from the program compiler; legacy field layout is untouched. */
    private static final class PackedBlock extends UBO {
        private final GlShaderProgramStore.Executable executable;
        PackedBlock(GlShaderProgramStore.Executable executable) {
            super("GL program " + executable.program(), 0, VK_SHADER_STAGE_ALL_GRAPHICS,
                    executable.uniformSize(), List.of());
            this.executable = executable;
        }
        @Override public void update(long ptr) {
            ByteBuffer data = executable.uniformData();
            if (!data.isDirect() || data.remaining() != getSize())
                throw new IllegalStateException("Invalid packed program uniform block");
            MemoryUtil.memCopy(MemoryUtil.memAddress(data), ptr, getSize());
        }
    }
}
