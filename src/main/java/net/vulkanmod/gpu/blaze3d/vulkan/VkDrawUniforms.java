package net.vulkanmod.gpu.blaze3d.vulkan;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.gpu.blaze3d.systems.DynamicTransforms;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.util.MappedBuffer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Swaps the pass's values into the VulkanMod state its uniform suppliers read, and puts the previous values back,
 * so legacy rendering after the draw sees exactly what it had set.
 */
final class VkDrawUniforms {
    private final byte[] modelView;
    private final byte[] projection;
    private final byte[] mvp;
    private final byte[] textureMatrix;
    private final byte[] color;
    private final byte[] modelOffset;
    private final float lineWidth;

    private VkDrawUniforms() {
        this.modelView = copy(VRenderSystem.getModelViewMatrix());
        this.projection = copy(VRenderSystem.getProjectionMatrix());
        this.mvp = copy(VRenderSystem.getMVP());
        this.textureMatrix = copy(VRenderSystem.getTextureMatrix());
        this.color = copy(VRenderSystem.getShaderColor());
        this.modelOffset = copy(VRenderSystem.modelOffset);
        this.lineWidth = RenderSystem.getShaderLineWidth();
    }

    static VkDrawUniforms apply(Matrix4fc projection, DynamicTransforms transforms) {
        VkDrawUniforms saved = new VkDrawUniforms();
        VRenderSystem.applyModelViewMatrix(new Matrix4f(transforms.modelView()));
        VRenderSystem.applyProjectionMatrix(new Matrix4f(projection));
        VRenderSystem.calculateMVP();
        VRenderSystem.setTextureMatrix(new Matrix4f(transforms.textureMatrix()));
        VRenderSystem.setShaderColor(transforms.colorModulator().x(), transforms.colorModulator().y(),
                transforms.colorModulator().z(), transforms.colorModulator().w());
        VRenderSystem.setModelOffset(transforms.modelOffset().x(), transforms.modelOffset().y(), transforms.modelOffset().z());
        RenderSystem.lineWidth(transforms.lineWidth());
        return saved;
    }

    void restore() {
        paste(VRenderSystem.getModelViewMatrix(), this.modelView);
        paste(VRenderSystem.getProjectionMatrix(), this.projection);
        paste(VRenderSystem.getMVP(), this.mvp);
        paste(VRenderSystem.getTextureMatrix(), this.textureMatrix);
        paste(VRenderSystem.getShaderColor(), this.color);
        paste(VRenderSystem.modelOffset, this.modelOffset);
        RenderSystem.lineWidth(this.lineWidth);
    }

    private static byte[] copy(MappedBuffer buffer) {
        byte[] bytes = new byte[buffer.buffer.capacity()];
        buffer.buffer.get(0, bytes);
        return bytes;
    }

    private static void paste(MappedBuffer buffer, byte[] bytes) {
        buffer.buffer.put(0, bytes);
    }
}
