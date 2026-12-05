package net.vulkanmod.gpu;

public enum TextureFormat {
    RGBA8(false),
    DEPTH32F(true);

    private final boolean depth;

    TextureFormat(boolean depth) {
        this.depth = depth;
    }

    public boolean isDepth() {
        return this.depth;
    }
}
