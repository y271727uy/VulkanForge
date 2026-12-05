package net.vulkanmod.gpu;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.gpu.backend.GpuDeviceBackend;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Entry point of the backend-neutral GPU API. The backend follows the cold backend switch and is fixed for the
 * session; call {@link #get()} on the render thread once the renderer is initialised.
 */
public final class GpuDevice {
    private static GpuDevice instance;

    private final GpuDeviceBackend backend;

    private GpuDevice(GpuDeviceBackend backend) {
        this.backend = backend;
    }

    public static GpuDevice get() {
        RenderSystem.assertOnRenderThread();
        if (instance == null) {
            instance = new GpuDevice(BackendSelection.isVulkan()
                    ? new net.vulkanmod.gpu.vulkan.VkDeviceBackend()
                    : new net.vulkanmod.gpu.opengl.GlDeviceBackend());
        }
        return instance;
    }

    /**
     * Releases the backend's own objects at renderer shutdown. Textures and buffers belong to whoever created
     * them and should be closed by them before this.
     */
    public static void shutdown() {
        if (instance != null) {
            instance.backend.close();
            instance = null;
        }
    }

    public String getBackendName() {
        return this.backend.getBackendName();
    }

    public CommandEncoder createCommandEncoder() {
        return new CommandEncoder(this.backend, this.backend.createCommandEncoder());
    }

    public GpuTexture createTexture(@Nullable String label, int usage, TextureFormat format, int width, int height) {
        Objects.requireNonNull(format, "format");
        if (usage == 0) {
            throw new IllegalArgumentException("Texture usage must not be empty");
        }
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Texture size must be positive: " + width + "x" + height);
        }
        return this.backend.createTexture(label != null ? label : "unnamed", usage, format, width, height);
    }

    public GpuTextureView createTextureView(GpuTexture texture) {
        if (texture.isClosed()) {
            throw new IllegalArgumentException("Texture is closed");
        }
        return new GpuTextureView(texture);
    }

    public GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, ByteBuffer data) {
        if (usage == 0) {
            throw new IllegalArgumentException("Buffer usage must not be empty");
        }
        if ((usage & GpuBuffer.USAGE_MAP_READ) != 0
                && (usage & (GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_INDEX)) != 0) {
            throw new IllegalArgumentException("USAGE_MAP_READ buffers cannot be used for drawing");
        }
        if (!data.hasRemaining()) {
            throw new IllegalArgumentException("Buffer data must not be empty");
        }
        return this.backend.createBuffer(label, usage, data);
    }

    /** A zero-filled buffer, typically filled later with {@link CommandEncoder#writeToBuffer}. */
    public GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("Buffer size must be positive: " + size);
        }
        ByteBuffer zeroes = MemoryUtil.memCalloc(size);
        try {
            return this.createBuffer(label, usage, zeroes);
        } finally {
            MemoryUtil.memFree(zeroes);
        }
    }
}
