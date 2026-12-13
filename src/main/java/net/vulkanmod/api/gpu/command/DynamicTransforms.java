package net.vulkanmod.api.gpu.command;

import org.jetbrains.annotations.ApiStatus;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Per-draw shader values, after 26.1's {@code DynamicTransforms} uniform block: {@code ModelViewMat},
 * {@code ColorModulator}, {@code ChunkOffset} (26.1: {@code ModelOffset}), {@code TextureMat} and
 * {@code LineWidth}. Values are copied, so later changes to the arguments do not affect a pass.
 */
@ApiStatus.Experimental
public record DynamicTransforms(Matrix4fc modelView, Vector4fc colorModulator, Vector3fc modelOffset,
                                Matrix4fc textureMatrix, float lineWidth) {
    private static final Matrix4fc IDENTITY = new Matrix4f();
    private static final Vector4fc WHITE = new Vector4f(1.0F, 1.0F, 1.0F, 1.0F);
    private static final Vector3fc ZERO = new Vector3f();

    public DynamicTransforms {
        modelView = new Matrix4f(modelView);
        colorModulator = new Vector4f(colorModulator);
        modelOffset = new Vector3f(modelOffset);
        textureMatrix = new Matrix4f(textureMatrix);
    }

    /** The given model-view matrix; white colour, no offset, identity texture matrix, line width 1. */
    public static DynamicTransforms of(Matrix4fc modelView) {
        return new DynamicTransforms(modelView, WHITE, ZERO, IDENTITY, 1.0F);
    }

    public DynamicTransforms withColorModulator(float r, float g, float b, float a) {
        return new DynamicTransforms(this.modelView, new Vector4f(r, g, b, a), this.modelOffset, this.textureMatrix, this.lineWidth);
    }

    public DynamicTransforms withModelOffset(float x, float y, float z) {
        return new DynamicTransforms(this.modelView, this.colorModulator, new Vector3f(x, y, z), this.textureMatrix, this.lineWidth);
    }

    public DynamicTransforms withTextureMatrix(Matrix4fc textureMatrix) {
        return new DynamicTransforms(this.modelView, this.colorModulator, this.modelOffset, textureMatrix, this.lineWidth);
    }

    public DynamicTransforms withLineWidth(float lineWidth) {
        return new DynamicTransforms(this.modelView, this.colorModulator, this.modelOffset, this.textureMatrix, lineWidth);
    }

    /** What legacy rendering would use right now: the RenderSystem values (no chunk offset). */
    public static DynamicTransforms fromRenderSystem() {
        float[] color = RenderSystem.getShaderColor();
        return new DynamicTransforms(RenderSystem.getModelViewMatrix(), new Vector4f(color[0], color[1], color[2], color[3]),
                ZERO, RenderSystem.getTextureMatrix(), RenderSystem.getShaderLineWidth());
    }
}
