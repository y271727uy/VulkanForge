package net.vulkanmod.integration.blaze3d.textures;

public enum TextureFormat {
    RGBA8(4, 4),
    RED8(1, 1),
    RED8I(1, 1),
    DEPTH32(4, 1);

    private final int pixelSize;
    private final int components;

    TextureFormat(int pixelSize, int components) {
        this.pixelSize = pixelSize;
        this.components = components;
    }

    public int pixelSize() {
        return this.pixelSize;
    }

    public int components() {
        return this.components;
    }
}


