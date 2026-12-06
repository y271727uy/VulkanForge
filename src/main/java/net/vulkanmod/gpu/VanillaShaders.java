package net.vulkanmod.gpu;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import com.mojang.blaze3d.platform.Window;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Stage-one shader resolution shared by both backends: a pipeline names a core shader program the game renderer
 * already loaded, and its standard uniforms are fed from RenderSystem, as vanilla's own draws do.
 */
public final class VanillaShaders {
    private VanillaShaders() {
    }

    public static ShaderInstance resolve(RenderPipeline pipeline) {
        if (pipeline.shaderInstance() != null) {
            return pipeline.shaderInstance();
        }
        ShaderInstance shader = Minecraft.getInstance().gameRenderer.getShader(pipeline.shader());
        if (shader == null) {
            throw new IllegalStateException("Unknown core shader '" + pipeline.shader() + "' for pipeline " + pipeline.location());
        }
        return shader;
    }

    /**
     * Points the shader's samplers at the RenderSystem textures, as vanilla does before each draw. OpenGL only:
     * the shader instance is shared with vanilla, and VulkanMod copies its sampler map into RenderSystem on
     * {@code apply()}, so a value left there would override the textures of later vanilla draws.
     */
    public static void applyRenderSystemSamplers(ShaderInstance shader) {
        for (int i = 0; i < 12; i++) {
            shader.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
        }
    }

    /**
     * Writes the standard uniforms into the shader instance: the pass's projection and {@link DynamicTransforms},
     * the rest (fog, lights, time...) from RenderSystem. Vanilla rewrites all of these before each of its draws,
     * except {@code ChunkOffset}, which callers reset with {@link #resetChunkOffset} after drawing.
     */
    public static void applyStandardUniforms(ShaderInstance shader, VertexFormat.Mode mode, Matrix4fc projection, DynamicTransforms transforms) {
        if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(new Matrix4f(transforms.modelView()));
        if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(new Matrix4f(projection));
        if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(transforms.modelOffset().x(), transforms.modelOffset().y(), transforms.modelOffset().z());
        if (shader.INVERSE_VIEW_ROTATION_MATRIX != null) shader.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
        if (shader.COLOR_MODULATOR != null) {
            shader.COLOR_MODULATOR.set(transforms.colorModulator().x(), transforms.colorModulator().y(),
                    transforms.colorModulator().z(), transforms.colorModulator().w());
        }
        if (shader.GLINT_ALPHA != null) shader.GLINT_ALPHA.set(RenderSystem.getShaderGlintAlpha());
        if (shader.FOG_START != null) shader.FOG_START.set(RenderSystem.getShaderFogStart());
        if (shader.FOG_END != null) shader.FOG_END.set(RenderSystem.getShaderFogEnd());
        if (shader.FOG_COLOR != null) shader.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        if (shader.FOG_SHAPE != null) shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
        if (shader.TEXTURE_MATRIX != null) shader.TEXTURE_MATRIX.set(new Matrix4f(transforms.textureMatrix()));
        if (shader.GAME_TIME != null) shader.GAME_TIME.set(RenderSystem.getShaderGameTime());
        if (shader.SCREEN_SIZE != null) {
            Window window = Minecraft.getInstance().getWindow();
            shader.SCREEN_SIZE.set((float) window.getWidth(), (float) window.getHeight());
        }
        if (shader.LINE_WIDTH != null && (mode == VertexFormat.Mode.LINES || mode == VertexFormat.Mode.LINE_STRIP)) {
            shader.LINE_WIDTH.set(transforms.lineWidth());
        }
        RenderSystem.setupShaderLights(shader);
    }

    /** Puts {@code ChunkOffset} back to the zero vanilla's chunk renderer leaves it at. */
    public static void resetChunkOffset(ShaderInstance shader) {
        if (shader.CHUNK_OFFSET != null) {
            shader.CHUNK_OFFSET.set(0.0F, 0.0F, 0.0F);
        }
    }
}
