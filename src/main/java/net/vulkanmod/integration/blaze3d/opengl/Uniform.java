package net.vulkanmod.integration.blaze3d.opengl;

import net.vulkanmod.integration.blaze3d.textures.TextureFormat;

public sealed interface Uniform permits Uniform.Ubo, Uniform.Utb, Uniform.Sampler {
    record Ubo(int blockBinding) implements Uniform {
    }

    record Utb(int blockBinding, int offset, TextureFormat textureFormat) implements Uniform {
    }

    record Sampler(int binding, int textureIndex) implements Uniform {
    }
}


