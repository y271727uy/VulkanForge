package net.vulkanmod.gpu;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Optional;

/**
 * Immutable description of everything a draw needs besides its data: shader program, vertex layout, primitive mode
 * and fixed-function state. Resource pack reloads recompile changed custom shaders by location.
 * When recompilation fails, the last compiled program remains active.
 *
 * @param location     identity of this pipeline, for caching and debugging
 * @param shader       name of a core shader program known to the game renderer (e.g. {@code position_color})
 */
public record RenderPipeline(
        ResourceLocation location,
        String shader,
        VertexFormat vertexFormat,
        VertexFormat.Mode vertexFormatMode,
        Optional<BlendFunction> blendFunction,
        DepthTestFunction depthTestFunction,
        boolean writeDepth,
        boolean writeColor,
        boolean writeAlpha,
        boolean cull,
        ResourceLocation vertexShader,
        ResourceLocation fragmentShader,
        Map<String, UniformType> uniforms,
        Set<String> samplers
) {
    public RenderPipeline {
        Objects.requireNonNull(location, "location");
        if (shader == null ? vertexShader == null || fragmentShader == null
                : vertexShader != null || fragmentShader != null) {
            throw new IllegalArgumentException("Pipeline " + location + " requires either a core shader or both custom shader stages");
        }
        uniforms = Map.copyOf(uniforms);
        samplers = Set.copyOf(samplers);
        if (shader != null && (!uniforms.isEmpty() || !samplers.isEmpty())) {
            throw new IllegalArgumentException("Uniform and sampler declarations require custom shaders");
        }
        for (String name : samplers) {
            samplerIndex(name);
            if (uniforms.containsKey(name)) {
                throw new IllegalArgumentException("Name declared as both a uniform and a sampler: " + name);
            }
        }
        Objects.requireNonNull(vertexFormat, "vertexFormat");
        Objects.requireNonNull(vertexFormatMode, "vertexFormatMode");
        Objects.requireNonNull(blendFunction, "blendFunction");
        Objects.requireNonNull(depthTestFunction, "depthTestFunction");
    }

    public RenderPipeline(ResourceLocation location, String shader, VertexFormat vertexFormat,
                          VertexFormat.Mode vertexFormatMode, Optional<BlendFunction> blendFunction,
                          DepthTestFunction depthTestFunction, boolean writeDepth, boolean writeColor,
                          boolean writeAlpha, boolean cull) {
        this(location, shader, vertexFormat, vertexFormatMode, blendFunction, depthTestFunction,
                writeDepth, writeColor, writeAlpha, cull, null, null, Map.of(), Set.of());
    }

    public boolean isCustom() {
        return this.vertexShader != null;
    }

    public static int samplerIndex(String name) {
        if (name != null && name.matches("Sampler(?:[0-9]|1[01])")) {
            return Integer.parseInt(name.substring("Sampler".length()));
        }
        throw new IllegalArgumentException("Unknown sampler '" + name + "'; expected Sampler0..Sampler11");
    }

    public static Builder builder(ResourceLocation location) {
        return new Builder(location);
    }

    public static final class Builder {
        private final ResourceLocation location;
        private String shader;
        private ResourceLocation vertexShader;
        private ResourceLocation fragmentShader;
        private final Map<String, UniformType> uniforms = new HashMap<>();
        private final Set<String> samplers = new HashSet<>();
        private VertexFormat vertexFormat;
        private VertexFormat.Mode vertexFormatMode;
        private Optional<BlendFunction> blendFunction = Optional.empty();
        private DepthTestFunction depthTestFunction = DepthTestFunction.LEQUAL_DEPTH_TEST;
        private boolean writeDepth = true;
        private boolean writeColor = true;
        private boolean writeAlpha = true;
        private boolean cull = true;

        private Builder(ResourceLocation location) {
            this.location = location;
        }

        public Builder withShader(String shader) {
            this.shader = shader;
            return this;
        }

        public Builder withVertexShader(ResourceLocation shader) {
            this.vertexShader = Objects.requireNonNull(shader, "vertexShader");
            return this;
        }

        public Builder withFragmentShader(ResourceLocation shader) {
            this.fragmentShader = Objects.requireNonNull(shader, "fragmentShader");
            return this;
        }

        public Builder withUniform(String name, UniformType type) {
            this.uniforms.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(type, "type"));
            return this;
        }

        public Builder withSampler(String name) {
            samplerIndex(name);
            this.samplers.add(name);
            return this;
        }

        public Builder withVertexFormat(VertexFormat vertexFormat, VertexFormat.Mode mode) {
            this.vertexFormat = vertexFormat;
            this.vertexFormatMode = mode;
            return this;
        }

        public Builder withBlend(BlendFunction blendFunction) {
            this.blendFunction = Optional.of(blendFunction);
            return this;
        }

        public Builder withoutBlend() {
            this.blendFunction = Optional.empty();
            return this;
        }

        public Builder withDepthTestFunction(DepthTestFunction depthTestFunction) {
            this.depthTestFunction = depthTestFunction;
            return this;
        }

        public Builder withDepthWrite(boolean writeDepth) {
            this.writeDepth = writeDepth;
            return this;
        }

        public Builder withColorWrite(boolean writeColor, boolean writeAlpha) {
            this.writeColor = writeColor;
            this.writeAlpha = writeAlpha;
            return this;
        }

        public Builder withCull(boolean cull) {
            this.cull = cull;
            return this;
        }

        public RenderPipeline build() {
            return new RenderPipeline(this.location, this.shader, this.vertexFormat, this.vertexFormatMode,
                    this.blendFunction, this.depthTestFunction, this.writeDepth, this.writeColor, this.writeAlpha, this.cull,
                    this.vertexShader, this.fragmentShader, this.uniforms, this.samplers);
        }
    }
}
