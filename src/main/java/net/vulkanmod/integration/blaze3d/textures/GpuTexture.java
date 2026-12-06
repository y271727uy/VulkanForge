package net.vulkanmod.integration.blaze3d.textures;

public abstract class GpuTexture implements AutoCloseable {
    public static final int USAGE_CUBEMAP_COMPATIBLE = 1 << 9;

    protected final int usage;
    protected final String label;
    protected final TextureFormat format;
    protected final int width;
    protected final int height;
    protected final int layers;
    protected final int mipLevels;
    protected boolean useMipmaps;
    protected FilterMode minFilter = FilterMode.NEAREST;
    protected FilterMode magFilter = FilterMode.NEAREST;
    protected AddressMode addressModeU = AddressMode.CLAMP_TO_EDGE;
    protected AddressMode addressModeV = AddressMode.CLAMP_TO_EDGE;
    protected int views;

    protected GpuTexture(int usage, String label, TextureFormat format, int width, int height, int layers, int mipLevels) {
        this.usage = usage;
        this.label = label;
        this.format = format;
        this.width = width;
        this.height = height;
        this.layers = layers;
        this.mipLevels = mipLevels;
    }

    public int usage() {
        return this.usage;
    }

    public String getLabel() {
        return this.label;
    }

    public TextureFormat getFormat() {
        return this.format;
    }

    public int getMipLevels() {
        return this.mipLevels;
    }

    public int getWidth(int level) {
        return Math.max(1, this.width >> level);
    }

    public int getHeight(int level) {
        return Math.max(1, this.height >> level);
    }

    public int getDepthOrLayers() {
        return this.layers;
    }

    public void setAddressMode(AddressMode addressModeU, AddressMode addressModeV) {
        this.addressModeU = addressModeU;
        this.addressModeV = addressModeV;
    }

    public void setTextureFilter(FilterMode filterMode, boolean useMipmaps) {
        this.setTextureFilter(filterMode, filterMode, useMipmaps);
    }

    public void setTextureFilter(FilterMode minFilter, FilterMode magFilter, boolean useMipmaps) {
        this.minFilter = minFilter;
        this.magFilter = magFilter;
        this.useMipmaps = useMipmaps;
    }

    public void setUseMipmaps(boolean useMipmaps) {
        this.useMipmaps = useMipmaps;
    }

    public void addViews() {
        this.views++;
    }

    public void removeViews() {
        if (this.views > 0) {
            this.views--;
        }
    }

    public abstract boolean isClosed();
}


