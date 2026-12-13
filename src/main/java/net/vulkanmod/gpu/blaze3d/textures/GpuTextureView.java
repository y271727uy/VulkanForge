package net.vulkanmod.gpu.blaze3d.textures;

import java.util.Objects;

/** A contiguous mip range. Render attachments use the view's base level. */
public record GpuTextureView(GpuTexture texture, int baseMipLevel, int mipLevelCount) {
    public GpuTextureView {
        Objects.requireNonNull(texture, "texture");
        if (texture.isClosed()) {
            throw new IllegalArgumentException("Texture is closed: " + texture.label());
        }
        if (baseMipLevel < 0 || mipLevelCount <= 0 || baseMipLevel > texture.mipLevels() - mipLevelCount) {
            throw new IllegalArgumentException("Mip range " + baseMipLevel + "+" + mipLevelCount
                    + " is outside " + texture.label() + " (" + texture.mipLevels() + " levels)");
        }
    }

    public int width() {
        return this.texture.width(this.baseMipLevel);
    }

    public int height() {
        return this.texture.height(this.baseMipLevel);
    }

    public boolean isClosed() {
        return this.texture.isClosed();
    }
}
