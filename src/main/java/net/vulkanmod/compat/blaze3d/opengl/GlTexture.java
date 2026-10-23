package net.vulkanmod.compat.blaze3d.opengl;

import net.vulkanmod.compat.blaze3d.textures.GpuTexture;
import net.vulkanmod.compat.blaze3d.textures.TextureFormat;

public abstract class GlTexture extends GpuTexture {
    private final int glId;

    protected GlTexture(int usage, String label, TextureFormat format, int width, int height, int layers, int mipLevels, int glId) {
        super(usage, label, format, width, height, layers, mipLevels);
        this.glId = glId;
    }

    public int glId() {
        return this.glId;
    }
}


