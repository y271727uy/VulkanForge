package net.vulkanmod.gpu.blaze3d.textures;

public enum TextureFormat {
    RGBA8(false, 4),
    DEPTH32F(true, 4),
    RED8(false, 1),
    RGBA16F(false, 8);

    private final boolean depth;

    private final int bytesPerPixel;

    TextureFormat(boolean depth, int bytesPerPixel) {
        this.depth = depth;
        this.bytesPerPixel = bytesPerPixel;
    }

    public int bytesPerPixel() {
        return this.bytesPerPixel;
    }

    public boolean isDepth() {
        return this.depth;
    }
}
