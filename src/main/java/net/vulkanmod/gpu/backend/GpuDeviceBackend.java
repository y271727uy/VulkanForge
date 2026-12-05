package net.vulkanmod.gpu.backend;

import net.minecraft.server.packs.resources.ResourceProvider;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.TextureFormat;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.function.Supplier;

/** What a rendering engine implements to back {@link net.vulkanmod.gpu.GpuDevice}. Arguments are pre-validated. */
public interface GpuDeviceBackend {
    String getBackendName();

    CommandEncoderBackend createCommandEncoder();

    void reloadShaders(ResourceProvider resources);

    boolean supportsTexture(TextureFormat format, int usage, int width, int height, int mipLevels);

    GpuTexture createTexture(String label, int usage, TextureFormat format, int width, int height, int mipLevels);

    boolean supportsDebugGroups();

    /** Starts a native debug label and returns its matching end action. */
    Runnable beginDebugGroup(String label);

    GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, ByteBuffer data);

    /** Tightly packed rows in the destination texture format. */
    void writeToTexture(GpuTexture texture, ByteBuffer pixels, int mipLevel, int x, int y, int width, int height);

    void copyTextureToTexture(GpuTexture source, GpuTexture destination, int sourceMipLevel, int destinationMipLevel,
                              int srcX, int srcY, int dstX, int dstY, int width, int height);

    void copyTextureToBuffer(GpuTexture source, GpuBuffer destination, long offset, Runnable onDone,
                             Runnable onCancel, int mipLevel, int x, int y, int width, int height);

    /** Draws recorded before the write must keep seeing the previous contents. */
    void writeToBuffer(GpuBuffer buffer, long offset, ByteBuffer data);

    /** Frees what the backend created on its own (framebuffers, render passes, vertex arrays). */
    void close();
}
