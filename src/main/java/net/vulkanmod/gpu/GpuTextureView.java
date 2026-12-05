package net.vulkanmod.gpu;

/** How a texture is read or rendered to. Stage one covers the whole texture (all of its single mip level). */
public final class GpuTextureView {
    private final GpuTexture texture;

    GpuTextureView(GpuTexture texture) {
        this.texture = texture;
    }

    public GpuTexture texture() {
        return this.texture;
    }

    public boolean isClosed() {
        return this.texture.isClosed();
    }
}
