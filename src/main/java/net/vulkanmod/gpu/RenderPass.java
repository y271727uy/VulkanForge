package net.vulkanmod.gpu;

import net.minecraft.client.Minecraft;
import net.vulkanmod.gpu.backend.DrawUniforms;
import net.vulkanmod.gpu.backend.GpuDeviceBackend;
import net.vulkanmod.gpu.backend.RenderPassBackend;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Supplier;
import java.util.Map;
import java.util.Objects;

/**
 * A sequence of draws into one framebuffer. Each draw uses the full state of the current {@link RenderPipeline};
 * state set by a pass is left in place when it closes, as later legacy rendering sets its own.
 * <p>
 * Shader values: the projection ({@link #setProjection}) and the {@link DynamicTransforms} belong to the pass and
 * are not shared with legacy rendering. Unset, a draw takes them from RenderSystem as it is at that draw.
 */
public final class RenderPass implements AutoCloseable {
    private final RenderPassBackend backend;
    private final Runnable onClose;
    private final GpuDeviceBackend device;
    private final DebugGroups.Scope debugGroups = new DebugGroups.Scope();
    private RenderPipeline pipeline;
    private GpuBuffer vertexBuffer;
    private GpuBuffer indexBuffer;
    private VertexFormat.IndexType indexType;
    @Nullable private Matrix4fc projection;
    @Nullable private DynamicTransforms transforms;
    private final Map<String, UniformValue> uniformOverrides = new HashMap<>();
    private boolean closed;

    RenderPass(RenderPassBackend backend, GpuDeviceBackend device, Runnable onClose) {
        this.backend = backend;
        this.device = device;
        this.onClose = onClose;
    }

    /**
     * Clips subsequent draws to a rectangle in target pixels, measured from the lower left.
     * A zero width or height clips all draws.
     */
    public void enableScissor(int x, int y, int width, int height) {
        this.checkOpen();
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Scissor dimensions must be nonnegative");
        }
        this.backend.enableScissor(x, y, width, height);
    }

    /** Draws across the full target until another scissor is set. */
    public void disableScissor() {
        this.checkOpen();
        this.backend.disableScissor();
    }

    public void pushDebugGroup(Supplier<String> label) {
        this.checkOpen();
        this.debugGroups.push(this.device, DebugGroups.label(label));
    }

    public void popDebugGroup() {
        this.checkOpen();
        this.debugGroups.pop();
    }

    public void setPipeline(RenderPipeline pipeline) {
        this.checkOpen();
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.backend.setPipeline(pipeline);
    }

    /**
     * Binds a texture to one of the core shader samplers ({@code Sampler0}..{@code Sampler11}), overriding the
     * RenderSystem texture for draws in this pass; {@code null} goes back to the RenderSystem texture.
     */
    public void bindTexture(String samplerName, @Nullable GpuTextureView view) {
        this.checkOpen();
        int index = RenderPipeline.samplerIndex(samplerName);
        if (view != null) {
            if (view.isClosed()) {
                throw new IllegalArgumentException("Texture is closed: " + view.texture().label());
            }
            if ((view.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) == 0) {
                throw new IllegalArgumentException("Texture was not created with USAGE_TEXTURE_BINDING: " + view.texture().label());
            }
        }
        this.backend.bindTexture(index, view);
    }

    /** Overrides a custom uniform for subsequent draws in this pass. Matrix components are column-major. */
    public void setUniform(String name, float... values) {
        this.checkOpen();
        this.uniformOverrides.put(Objects.requireNonNull(name, "name"), UniformValue.of(values));
    }

    public void setUniform(String name, int value) {
        this.checkOpen();
        this.uniformOverrides.put(Objects.requireNonNull(name, "name"), UniformValue.of(value));
    }

    public void setUniform(String name, Matrix4fc value) {
        this.checkOpen();
        this.uniformOverrides.put(Objects.requireNonNull(name, "name"), UniformValue.of(value));
    }

    /** Projection for later draws in this pass ({@code ProjMat}); {@code null} goes back to RenderSystem's. */
    public void setProjection(@Nullable Matrix4fc projection) {
        this.checkOpen();
        this.projection = projection == null ? null : new Matrix4f(projection);
    }

    /** Per-draw values for later draws in this pass; {@code null} goes back to RenderSystem's. */
    public void setTransforms(@Nullable DynamicTransforms transforms) {
        this.checkOpen();
        this.transforms = transforms;
    }

    public void setVertexBuffer(GpuBuffer buffer) {
        this.checkOpen();
        checkDrawBuffer(buffer, GpuBuffer.USAGE_VERTEX, "VERTEX");
        this.backend.setVertexBuffer(buffer);
        this.vertexBuffer = buffer;
    }

    /** Index buffer for {@link #drawIndexed}. */
    public void setIndexBuffer(GpuBuffer buffer, VertexFormat.IndexType indexType) {
        this.checkOpen();
        Objects.requireNonNull(indexType, "indexType");
        checkDrawBuffer(buffer, GpuBuffer.USAGE_INDEX, "INDEX");
        this.backend.setIndexBuffer(buffer, indexType);
        this.indexBuffer = buffer;
        this.indexType = indexType;
    }

    private static void checkDrawBuffer(GpuBuffer buffer, int usage, String label) {
        if (buffer.isClosed()) {
            throw new IllegalArgumentException(label + " buffer is closed");
        }
        if ((buffer.usage() & usage) == 0) {
            throw new IllegalArgumentException("Buffer was not created with USAGE_" + label);
        }
    }

    /**
     * Draws {@code indexCount} indices from {@code firstIndex}, each offset by {@code baseVertex}. Indices address
     * the primitives the mode is drawn as ({@code QUADS} draw as triangles, like vanilla's own index buffers).
     */
    public void drawIndexed(int baseVertex, int firstIndex, int indexCount) {
        this.checkDrawable();
        if (this.indexBuffer == null || this.indexBuffer.isClosed()) {
            throw new IllegalStateException("No usable index buffer set");
        }
        checkIndexRange(this.indexBuffer, this.indexType, baseVertex, firstIndex, indexCount);
        this.backend.drawIndexed(baseVertex, firstIndex, indexCount, this.drawUniforms(this.transforms(), Map.of()));
    }

    /**
     * Draws each entry in order with the current pipeline and textures. Entry transforms and custom uniform
     * overrides apply only to their draw. The pass's buffer bindings are restored afterwards.
     */
    public void drawMultipleIndexed(List<IndexedDraw> draws) {
        this.checkPipeline();
        List<IndexedDraw> entries = List.copyOf(draws);
        if (entries.isEmpty()) {
            return;
        }
        List<DrawUniforms> uniformValues = new ArrayList<>(entries.size());
        for (IndexedDraw draw : entries) {
            checkDrawBuffer(draw.vertexBuffer(), GpuBuffer.USAGE_VERTEX, "VERTEX");
            checkDrawBuffer(draw.indexBuffer(), GpuBuffer.USAGE_INDEX, "INDEX");
            checkIndexRange(draw.indexBuffer(), draw.indexType(), draw.baseVertex(), draw.firstIndex(), draw.indexCount());
            uniformValues.add(this.drawUniforms(draw.transforms() == null ? this.transforms() : draw.transforms(),
                    this.pipeline.isCustom() ? draw.uniforms() : Map.of()));
        }
        try {
            for (int i = 0; i < entries.size(); i++) {
                IndexedDraw draw = entries.get(i);
                this.backend.setVertexBuffer(draw.vertexBuffer());
                this.backend.setIndexBuffer(draw.indexBuffer(), draw.indexType());
                this.backend.drawIndexed(draw.baseVertex(), draw.firstIndex(), draw.indexCount(), uniformValues.get(i));
            }
        } finally {
            this.backend.setVertexBuffer(this.vertexBuffer);
            this.backend.setIndexBuffer(this.indexBuffer, this.indexType);
        }
    }

    private static void checkIndexRange(GpuBuffer buffer, VertexFormat.IndexType indexType, int baseVertex,
                                        int firstIndex, int indexCount) {
        long end = ((long) firstIndex + indexCount) * indexType.bytes;
        if (baseVertex < 0 || firstIndex < 0 || indexCount <= 0 || end > buffer.size()) {
            throw new IllegalArgumentException("Index range " + firstIndex + "+" + indexCount + " is outside the index buffer");
        }
    }

    private void checkPipeline() {
        this.checkOpen();
        if (this.pipeline == null) {
            throw new IllegalStateException("No pipeline set");
        }
    }

    private void checkDrawable() {
        this.checkPipeline();
        if (this.vertexBuffer == null || this.vertexBuffer.isClosed()) {
            throw new IllegalStateException("No usable vertex buffer set");
        }
    }

    private Matrix4fc projection() {
        return this.projection != null ? this.projection : new Matrix4f(RenderSystem.getProjectionMatrix());
    }

    private DynamicTransforms transforms() {
        return this.transforms != null ? this.transforms : DynamicTransforms.fromRenderSystem();
    }

    /** Draws vertices in order; modes without a native primitive (quads...) use generated indices. */
    public void draw(int firstVertex, int vertexCount) {
        this.checkDrawable();
        long end = ((long) firstVertex + vertexCount) * this.pipeline.vertexFormat().getVertexSize();
        if (firstVertex < 0 || vertexCount <= 0 || end > this.vertexBuffer.size()) {
            throw new IllegalArgumentException("Draw range " + firstVertex + "+" + vertexCount + " is outside the vertex buffer");
        }
        this.backend.draw(firstVertex, vertexCount, this.drawUniforms(this.transforms(), Map.of()));
    }

    private DrawUniforms drawUniforms(DynamicTransforms transforms, Map<String, UniformValue> overrides) {
        Matrix4fc projection = this.projection();
        for (String name : overrides.keySet()) {
            if (!this.pipeline.uniforms().containsKey(name)) {
                throw new IllegalArgumentException("Undeclared draw uniform '" + name + "' for " + this.pipeline.location());
            }
        }
        if (this.pipeline.uniforms().isEmpty()) {
            return new DrawUniforms(projection, transforms, Map.of());
        }
        Map<String, UniformValue> resolved = new HashMap<>();
        this.pipeline.uniforms().forEach((name, type) -> {
            UniformValue value = overrides.getOrDefault(name, this.uniformOverrides.get(name));
            if (value == null) {
                value = standardUniform(name, projection, transforms);
            }
            String label = "Uniform '" + name + "' for pipeline " + this.pipeline.location();
            if (value == null) {
                throw new IllegalStateException(label + " has no value; call setUniform before drawing");
            }
            if (value.type() != type) {
                throw new IllegalStateException(label + " expects " + type + ", got " + value.type());
            }
            resolved.put(name, value);
        });
        return new DrawUniforms(projection, transforms, Map.copyOf(resolved));
    }

    private static UniformValue standardUniform(String name, Matrix4fc projection, DynamicTransforms transforms) {
        return switch (name) {
            case "ProjMat" -> UniformValue.of(projection);
            case "ModelViewMat" -> UniformValue.of(transforms.modelView());
            case "TextureMat" -> UniformValue.of(transforms.textureMatrix());
            case "ColorModulator" -> {
                var color = transforms.colorModulator();
                yield UniformValue.of(color.x(), color.y(), color.z(), color.w());
            }
            case "ChunkOffset", "ModelOffset" -> {
                var offset = transforms.modelOffset();
                yield UniformValue.of(offset.x(), offset.y(), offset.z());
            }
            case "LineWidth" -> UniformValue.of(transforms.lineWidth());
            case "GameTime" -> UniformValue.of(RenderSystem.getShaderGameTime());
            case "FogStart" -> UniformValue.of(RenderSystem.getShaderFogStart());
            case "FogEnd" -> UniformValue.of(RenderSystem.getShaderFogEnd());
            case "GlintAlpha" -> UniformValue.of(RenderSystem.getShaderGlintAlpha());
            case "FogColor" -> UniformValue.of(RenderSystem.getShaderFogColor());
            case "FogShape" -> UniformValue.of(RenderSystem.getShaderFogShape().getIndex());
            case "ScreenSize" -> {
                var window = Minecraft.getInstance().getWindow();
                yield UniformValue.of((float) window.getWidth(), (float) window.getHeight());
            }
            default -> null;
        };
    }

    private void checkOpen() {
        if (this.closed) {
            throw new IllegalStateException("Render pass is closed");
        }
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            boolean balanced = this.debugGroups.isEmpty();
            try {
                try {
                    this.debugGroups.close();
                } finally {
                    this.backend.close();
                }
            } finally {
                this.onClose.run();
            }
            if (!balanced) {
                throw new IllegalStateException("Render pass closed with unpopped debug groups");
            }
        }
    }
}
