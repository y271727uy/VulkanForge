package net.vulkanmod.gpu;

/**
 * A 2D image owned through {@link GpuDevice}; backends subclass it. Rows are addressed from row 0 of the image
 * data (what {@link CommandEncoder#writeToTexture} writes first), in both backends. Sampling defaults to nearest
 * filtering and clamping.
 */
public abstract class GpuTexture implements AutoCloseable {
    public static final int USAGE_COPY_DST = 1;
    public static final int USAGE_TEXTURE_BINDING = 1 << 1;
    public static final int USAGE_RENDER_ATTACHMENT = 1 << 2;
    public static final int USAGE_COPY_SRC = 1 << 3;

    private final String label;
    private final int usage;
    private final TextureFormat format;
    private final int width;
    private final int height;
    private FilterMode minFilter = FilterMode.NEAREST;
    private FilterMode magFilter = FilterMode.NEAREST;
    private AddressMode addressModeU = AddressMode.CLAMP_TO_EDGE;
    private AddressMode addressModeV = AddressMode.CLAMP_TO_EDGE;

    protected GpuTexture(String label, int usage, TextureFormat format, int width, int height) {
        this.label = label;
        this.usage = usage;
        this.format = format;
        this.width = width;
        this.height = height;
    }

    public String label() {
        return this.label;
    }

    public int usage() {
        return this.usage;
    }

    public TextureFormat format() {
        return this.format;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    public void setTextureFilter(FilterMode minFilter, FilterMode magFilter) {
        this.checkOpen();
        this.minFilter = minFilter;
        this.magFilter = magFilter;
        this.applySampler();
    }

    public void setAddressMode(AddressMode u, AddressMode v) {
        this.checkOpen();
        this.addressModeU = u;
        this.addressModeV = v;
        this.applySampler();
    }

    public FilterMode minFilter() {
        return this.minFilter;
    }

    public FilterMode magFilter() {
        return this.magFilter;
    }

    public AddressMode addressModeU() {
        return this.addressModeU;
    }

    public AddressMode addressModeV() {
        return this.addressModeV;
    }

    private void checkOpen() {
        if (this.isClosed()) {
            throw new IllegalStateException("Texture is closed: " + this.label);
        }
    }

    /** Makes the backend sample with the current filter and address modes. */
    protected abstract void applySampler();

    public abstract boolean isClosed();

    @Override
    public abstract void close();
}
