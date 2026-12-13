package net.vulkanmod.gpu.blaze3d.opengl;

import net.vulkanmod.gpu.blaze3d.textures.TextureFormat;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

record GlTextureFormat(int internalFormat, int pixelFormat, int pixelType) {
    private static final GlTextureFormat RGBA8 = new GlTextureFormat(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE);
    private static final GlTextureFormat RED8 = new GlTextureFormat(GL30.GL_R8, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE);
    private static final GlTextureFormat RGBA16F = new GlTextureFormat(GL30.GL_RGBA16F, GL11.GL_RGBA, GL30.GL_HALF_FLOAT);
    private static final GlTextureFormat DEPTH32F = new GlTextureFormat(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT);

    static GlTextureFormat of(TextureFormat format) {
        return switch (format) {
            case RGBA8 -> RGBA8;
            case RED8 -> RED8;
            case RGBA16F -> RGBA16F;
            case DEPTH32F -> DEPTH32F;
        };
    }
}
