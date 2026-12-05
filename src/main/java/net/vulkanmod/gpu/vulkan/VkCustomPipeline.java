package net.vulkanmod.gpu.vulkan;

import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.ShaderSources;
import net.vulkanmod.gpu.UniformType;
import net.vulkanmod.gpu.UniformValue;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.shader.parser.GlslConverter;
import net.vulkanmod.vulkan.util.MappedBuffer;
import org.lwjgl.system.MemoryUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class VkCustomPipeline {
    final GraphicsPipeline graphicsPipeline;
    private final Map<String, MappedBuffer> buffers = new HashMap<>();

    VkCustomPipeline(RenderPipeline pipeline, ShaderSources sources) {
        String name = pipeline.location().toString().replace(':', '_').replace('/', '_');
        try {
            GlslConverter converter = new GlslConverter();
            converter.process(sources.vertex(), sources.fragment(), sampler -> {
                if (!pipeline.samplers().contains(sampler)) {
                    throw new IllegalArgumentException("Undeclared sampler '" + sampler + "'");
                }
                return RenderPipeline.samplerIndex(sampler);
            });
            var ubo = converter.getUBO();
            if (ubo != null) {
                for (var uniform : ubo.getUniforms()) {
                    String uniformName = uniform.getName();
                    UniformType type = pipeline.uniforms().get(uniformName);
                    if (type == null || !uniform.getInfo().type.equals(type.name().toLowerCase(Locale.ROOT))) {
                        throw new IllegalArgumentException("Missing or incompatible declaration for uniform '" + uniformName + "'");
                    }
                    MappedBuffer buffer = new MappedBuffer(uniform.getSize() * Integer.BYTES);
                    this.buffers.put(uniformName, buffer);
                    uniform.setSupplier(() -> buffer);
                }
            }
            Pipeline.Builder builder = new Pipeline.Builder(pipeline.vertexFormat(), name);
            builder.setUniforms(ubo == null ? List.of() : List.of(ubo), converter.getSamplerList());
            builder.compileShaders(name, converter.getVshConverted(), converter.getFshConverted());
            this.graphicsPipeline = builder.createGraphicsPipeline();
        } catch (RuntimeException | Error exception) {
            this.freeBuffers();
            if (exception instanceof RuntimeException) {
                throw new IllegalArgumentException("Vulkan pipeline " + pipeline.location() + ": " + exception.getMessage(), exception);
            }
            throw exception;
        }
    }

    void writeUniforms(Map<String, UniformValue> uniforms) {
        // VulkanMod copies these bytes into the current frame's UBO ring during uploadAndBindUBOs.
        this.buffers.forEach((name, buffer) -> uniforms.get(name).writeTo(buffer.buffer));
    }

    void retire() {
        this.graphicsPipeline.scheduleCleanUp();
        // The buffers are only CPU-side suppliers; recorded draws already copied their bytes into the UBO ring.
        this.freeBuffers();
    }

    void close() {
        try {
            this.graphicsPipeline.cleanUp();
        } finally {
            this.freeBuffers();
        }
    }

    private void freeBuffers() {
        this.buffers.values().forEach(buffer -> MemoryUtil.memFree(buffer.buffer));
        this.buffers.clear();
    }
}
