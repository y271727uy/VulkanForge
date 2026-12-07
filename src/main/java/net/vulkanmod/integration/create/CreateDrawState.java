package net.vulkanmod.integration.create;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.DrawState;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.shader.GraphicsPipeline;
import net.vulkanmod.vulkan.shader.Pipeline;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import net.vulkanmod.vulkan.util.MappedBuffer;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Render-thread scope around solid setup/clear and a Create draw, not around mesh lookup/enqueue. */
final class CreateDrawState {
    private static final boolean VALIDATE = Boolean.getBoolean("vulkanmod.devCreateStateValidation");
    private static long checks;
    private static long leaks;

    static long checks() { return checks; }
    static long leaks() { return leaks; }
    private final DrawState fixed = DrawState.capture();
    // Copy bytes, including MVP independently: it need not equal a freshly multiplied P * MV.
    private final Map<MappedBuffer, byte[]> uniforms = new LinkedHashMap<>();
    private final boolean gui = VRenderSystem.isGuiRenderPass();
    private final ShaderInstance shader = RenderSystem.getShader();
    private final org.joml.Matrix4f textureMatrix = new org.joml.Matrix4f(RenderSystem.getTextureMatrix());
    private final VkGlTexture.TextureState legacyTextures = VkGlTexture.captureTextureState();
    private final Renderer renderer;
    private final Pipeline pipeline;
    private final Map<Integer, VTextureSelector.TextureBinding> textures = new LinkedHashMap<>();
    private final int[] shaderTextures = new int[3];

    private CreateDrawState(Renderer renderer, GraphicsPipeline drawingPipeline) {
        this.renderer = renderer;
        this.pipeline = renderer.getBoundPipeline();
        save(VRenderSystem.getModelViewMatrix());
        save(VRenderSystem.getProjectionMatrix());
        save(VRenderSystem.getMVP());
        save(VRenderSystem.getTextureMatrix());
        save(VRenderSystem.getShaderColor());
        save(VRenderSystem.lightDirection0);
        save(VRenderSystem.lightDirection1);
        // solid setup/clear touches the atlas and lightmap, even if not declared by this pipeline.
        for (int slot = 0; slot < shaderTextures.length; slot++) {
            shaderTextures[slot] = RenderSystem.getShaderTexture(slot);
            textures.put(slot, VTextureSelector.captureBinding(slot));
        }
        for (var sampler : drawingPipeline.getImageDescriptors()) {
            textures.computeIfAbsent(sampler.imageIdx, VTextureSelector::captureBinding);
        }
    }

    static CreateDrawState capture(Renderer renderer, GraphicsPipeline drawingPipeline) {
        return new CreateDrawState(renderer, drawingPipeline);
    }

    private void save(MappedBuffer buffer) {
        byte[] bytes = new byte[buffer.buffer.capacity()];
        buffer.buffer.get(0, bytes);
        uniforms.put(buffer, bytes);
    }

    /** Must run AFTER RenderType.clearRenderState(), including when setup or clear failed. */
    void restore() {
        try {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setTextureMatrix(textureMatrix);
            for (int slot = 0; slot < shaderTextures.length; slot++) {
                RenderSystem.setShaderTexture(slot, shaderTextures[slot]);
            }
        } finally {
            try {
                uniforms.forEach((buffer, bytes) -> buffer.buffer.put(0, bytes));
                VRenderSystem.setGuiRenderPass(gui);
                fixed.restore();
            } finally {
                try {
                    legacyTextures.restore();
                    textures.forEach((slot, binding) -> binding.restore(slot));
                } finally {
                    // Restore state first: bindGraphicsPipeline derives its variant from that state.
                    renderer.restoreGraphicsPipeline(pipeline);
                    if (VALIDATE) assertRestored();
                }
            }
        }
    }

    void assertRestored() {
        checks++;
        boolean matches = fixed.equals(DrawState.capture()) && gui == VRenderSystem.isGuiRenderPass()
                && shader == RenderSystem.getShader() && textureMatrix.equals(RenderSystem.getTextureMatrix())
                && renderer.getBoundPipeline() == pipeline
                && legacyTextures.equals(VkGlTexture.captureTextureState());
        for (var entry : uniforms.entrySet()) {
            byte[] actual = new byte[entry.getValue().length];
            entry.getKey().buffer.get(0, actual);
            matches &= Arrays.equals(entry.getValue(), actual);
        }
        for (int slot = 0; slot < shaderTextures.length; slot++) {
            matches &= shaderTextures[slot] == RenderSystem.getShaderTexture(slot);
        }
        for (var entry : textures.entrySet()) {
            matches &= entry.getValue().equals(VTextureSelector.captureBinding(entry.getKey()));
        }
        if (!matches) {
            leaks++;
            throw new IllegalStateException("Create draw state was not fully restored (check " + checks + ")");
        }
    }
}
