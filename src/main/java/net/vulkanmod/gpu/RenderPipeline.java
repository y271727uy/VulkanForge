package net.vulkanmod.gpu;

import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable description of everything a draw needs besides its data: shader program, vertex layout, primitive mode
 * and fixed-function state. Backends cache whatever they derive from it.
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
        boolean cull
) {
    public RenderPipeline {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(shader, "shader");
        Objects.requireNonNull(vertexFormat, "vertexFormat");
        Objects.requireNonNull(vertexFormatMode, "vertexFormatMode");
        Objects.requireNonNull(blendFunction, "blendFunction");
        Objects.requireNonNull(depthTestFunction, "depthTestFunction");
    }

    public static Builder builder(ResourceLocation location) {
        return new Builder(location);
    }

    public static final class Builder {
        private final ResourceLocation location;
        private String shader;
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
                    this.blendFunction, this.depthTestFunction, this.writeDepth, this.writeColor, this.writeAlpha, this.cull);
        }
    }
}
