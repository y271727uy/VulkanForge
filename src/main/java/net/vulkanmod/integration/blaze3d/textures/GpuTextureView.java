package net.vulkanmod.integration.blaze3d.textures;

public abstract class GpuTextureView implements AutoCloseable {
    private final GpuTexture texture;
    private final int baseMipLevel;
    private final int mipLevels;

    protected GpuTextureView(GpuTexture texture, int baseMipLevel, int mipLevels) {
        this.texture = texture;
        this.baseMipLevel = baseMipLevel;
        this.mipLevels = mipLevels;
    }

    public GpuTexture texture() {
        return this.texture;
    }

    public int baseMipLevel() {
        return this.baseMipLevel;
    }

    public int mipLevels() {
        return this.mipLevels;
    }

    public int getWidth(int level) {
        return this.texture.getWidth(this.baseMipLevel + level);
    }

    public int getHeight(int level) {
        return this.texture.getHeight(this.baseMipLevel + level);
    }

    public abstract boolean isClosed();
}


