package net.vulkanmod.integration.blaze3d.opengl;

import net.vulkanmod.integration.blaze3d.shaders.ShaderType;
import net.minecraft.resources.ResourceLocation;

public class GlShaderModule implements AutoCloseable {
    public static final GlShaderModule INVALID_SHADER = new GlShaderModule(-1, null, ShaderType.VERTEX);

    public GlShaderModule(int id, ResourceLocation location, ShaderType shaderType) {
    }

    @Override
    public void close() {
    }
}


