package net.vulkanmod.api.gpu.texture;

import org.jetbrains.annotations.ApiStatus;

/**
 * A 2D image created through {@link net.vulkanmod.api.gpu.device.VulkanGpu}; the creator owns it and must close it.
 * Rows are addressed from row 0 of the image data on both backends. Sampling defaults to nearest filtering and
 * clamping.
 */
@ApiStatus.Experimental
public interface GpuTexture extends AutoCloseable {
    int USAGE_COPY_DST = 1;
    int USAGE_TEXTURE_BINDING = 1 << 1;
    int USAGE_RENDER_ATTACHMENT = 1 << 2;
    int USAGE_COPY_SRC = 1 << 3;
    /** Written by shaders as a storage image. Vulkan only: OpenGL reports it unsupported. */
    int USAGE_STORAGE = 1 << 4;

    String label();

    int usage();

    TextureFormat format();

    int width();

    int height();

    int mipLevels();

    int width(int mipLevel);

    int height(int mipLevel);

    void setTextureFilter(FilterMode minFilter, FilterMode magFilter);

    void setTextureFilter(FilterMode minFilter, FilterMode magFilter, boolean useMipmaps);

    boolean useMipmaps();

    void setAddressMode(AddressMode u, AddressMode v);

    FilterMode minFilter();

    FilterMode magFilter();

    AddressMode addressModeU();

    AddressMode addressModeV();

    boolean isClosed();

    @Override
    void close();
}
