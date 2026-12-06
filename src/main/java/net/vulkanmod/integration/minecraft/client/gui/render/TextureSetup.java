package net.vulkanmod.integration.minecraft.client.gui.render;

public final class TextureSetup {
    private static final TextureSetup NO_TEXTURE = new TextureSetup();

    private TextureSetup() {
    }

    public static TextureSetup noTexture() {
        return NO_TEXTURE;
    }
}
