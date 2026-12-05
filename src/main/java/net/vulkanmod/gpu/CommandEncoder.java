package net.vulkanmod.gpu;

import net.vulkanmod.gpu.backend.CommandEncoderBackend;
import net.vulkanmod.gpu.backend.GpuDeviceBackend;
import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Supplier;

/** Records GPU work. Only one render pass may be open at a time. */
public final class CommandEncoder {
    private final GpuDeviceBackend device;
    private final CommandEncoderBackend backend;
    private boolean inRenderPass;

    CommandEncoder(GpuDeviceBackend device, CommandEncoderBackend backend) {
        this.device = device;
        this.backend = backend;
    }

    /**
     * Writes tightly packed RGBA8 pixels ({@code width * height * 4} bytes from {@code pixels}' position) into a
     * region of an RGBA8 texture. Not allowed while a render pass is open.
     * <p>
     * On Vulkan the upload runs ahead of the frame's draws, as VulkanMod's texture uploads do, so write a texture
     * before drawing with it in a frame rather than between draws that sample it.
     */
    public void writeToTexture(GpuTexture texture, ByteBuffer pixels, int x, int y, int width, int height) {
        this.checkNoRenderPass();
        checkTexture(texture, GpuTexture.USAGE_COPY_DST, "USAGE_COPY_DST");
        if (texture.format() != TextureFormat.RGBA8) {
            throw new IllegalArgumentException("Only RGBA8 textures can be written, not " + texture.format());
        }
        checkRegion(texture, x, y, width, height);
        if (pixels.remaining() < width * height * 4) {
            throw new IllegalArgumentException("Expected " + width * height * 4 + " bytes of pixels, got " + pixels.remaining());
        }
        this.device.writeToTexture(texture, pixels, x, y, width, height);
    }

    /** Writes a whole RGBA {@link NativeImage} at (x, y). */
    public void writeToTexture(GpuTexture texture, NativeImage image, int x, int y) {
        if (image.format() != NativeImage.Format.RGBA) {
            throw new IllegalArgumentException("Only RGBA images can be written, not " + image.format());
        }
        int[] abgr = image.getPixelsRGBA();
        ByteBuffer pixels = MemoryUtil.memAlloc(abgr.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        try {
            // NativeImage packs RGBA bytes as little-endian ABGR ints.
            pixels.asIntBuffer().put(abgr);
            this.writeToTexture(texture, pixels, x, y, image.getWidth(), image.getHeight());
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    /**
     * Copies a region between two textures of the same format. Ordered with the draws around it: the
     * copy sees what earlier passes rendered into the source.
     */
    public void copyTextureToTexture(GpuTexture source, GpuTexture destination, int srcX, int srcY, int dstX, int dstY,
                                     int width, int height) {
        this.checkNoRenderPass();
        checkTexture(source, GpuTexture.USAGE_COPY_SRC, "USAGE_COPY_SRC");
        checkTexture(destination, GpuTexture.USAGE_COPY_DST, "USAGE_COPY_DST");
        if (source == destination) {
            throw new IllegalArgumentException("Source and destination are the same texture");
        }
        if (source.format() != destination.format()) {
            throw new IllegalArgumentException("Copies need textures of one format: "
                    + source.format() + " -> " + destination.format());
        }
        checkRegion(source, srcX, srcY, width, height);
        checkRegion(destination, dstX, dstY, width, height);
        this.device.copyTextureToTexture(source, destination, srcX, srcY, dstX, dstY, width, height);
    }

    /**
     * Asynchronously copies tightly packed rows in texture storage order, as RGBA8 bytes or native-order
     * 32-bit depth floats. The destination accepts one in-flight readback at a time. On completion,
     * {@code onDone} runs on the render thread and may read or reuse the buffer. Keep it open to read the result.
     * Call on the render thread, during a frame and between render passes.
     */
    public void copyTextureToBuffer(GpuTexture src, GpuBuffer dst, long offset, Runnable onDone,
                                    int x, int y, int width, int height) {
        RenderSystem.assertOnRenderThread();
        this.checkNoRenderPass();
        Objects.requireNonNull(onDone, "onDone");
        checkTexture(src, GpuTexture.USAGE_COPY_SRC, "USAGE_COPY_SRC");
        checkRegion(src, x, y, width, height);
        if (dst.isClosed() || (dst.usage() & (GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ))
                != (GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ)) {
            throw new IllegalArgumentException("Readback requires an open USAGE_COPY_DST | USAGE_MAP_READ buffer");
        }
        if (offset < 0 || (offset & 3L) != 0 || offset > dst.size()
                || (long) width * height > (dst.size() - offset) / Integer.BYTES) {
            throw new IllegalArgumentException("Readback needs a four-byte-aligned range inside the buffer");
        }
        dst.checkNoPendingReadback();
        dst.beginReadback();
        try {
            this.device.copyTextureToBuffer(src, dst, offset, () -> dst.notifyReadback(onDone),
                    dst::finishReadback, x, y, width, height);
        } catch (RuntimeException | Error exception) {
            dst.finishReadback();
            throw exception;
        }
    }

    private static void checkTexture(GpuTexture texture, int usage, String usageName) {
        if (texture.isClosed()) {
            throw new IllegalArgumentException("Texture is closed: " + texture.label());
        }
        if ((texture.usage() & usage) == 0) {
            throw new IllegalArgumentException("Texture was not created with " + usageName + ": " + texture.label());
        }
    }

    private static void checkRegion(GpuTexture texture, int x, int y, int width, int height) {
        if (x < 0 || y < 0 || width <= 0 || height <= 0 || x > texture.width() - width || y > texture.height() - height) {
            throw new IllegalArgumentException("Region " + x + "," + y + " " + width + "x" + height + " is outside "
                    + texture.label() + " (" + texture.width() + "x" + texture.height() + ")");
        }
    }

    private void checkNoRenderPass() {
        if (this.inRenderPass) {
            throw new IllegalStateException("Close the render pass first");
        }
    }

    /**
     * Replaces {@code data.remaining()} bytes of the buffer at {@code offset}. Not allowed while a render pass is
     * open; draws recorded earlier still see the old contents.
     */
    public void writeToBuffer(GpuBuffer buffer, long offset, ByteBuffer data) {
        this.checkNoRenderPass();
        if (buffer.isClosed()) {
            throw new IllegalArgumentException("Buffer is closed");
        }
        if ((buffer.usage() & GpuBuffer.USAGE_COPY_DST) == 0) {
            throw new IllegalArgumentException("Buffer was not created with USAGE_COPY_DST");
        }
        buffer.checkNoPendingReadback();
        if (offset < 0 || offset > buffer.size() - data.remaining()) {
            throw new IllegalArgumentException("Write of " + data.remaining() + " bytes at " + offset
                    + " is outside the buffer (" + buffer.size() + " bytes)");
        }
        if (data.hasRemaining()) {
            this.device.writeToBuffer(buffer, offset, data);
        }
    }

    /**
     * Opens a render pass drawing into the framebuffer that is currently bound, for drawing into vanilla's own
     * targets (main target, GUI) from legacy rendering code.
     */
    public RenderPass createRenderPass(Supplier<String> label) {
        return this.open(label, null, OptionalInt.empty(), null, OptionalDouble.empty());
    }

    public RenderPass createRenderPass(Supplier<String> label, GpuTextureView colorTexture, OptionalInt clearColor) {
        return this.createRenderPass(label, colorTexture, clearColor, null, OptionalDouble.empty());
    }

    /**
     * Opens a render pass drawing into the given textures. Clear values are ARGB colour and depth; attachments
     * without one keep their contents. The previously bound framebuffer is restored when the pass closes.
     */
    public RenderPass createRenderPass(Supplier<String> label, GpuTextureView colorTexture, OptionalInt clearColor,
                                       @Nullable GpuTextureView depthTexture, OptionalDouble clearDepth) {
        checkAttachment(colorTexture, false);
        if (depthTexture != null) {
            checkAttachment(depthTexture, true);
            if (depthTexture.texture().width() != colorTexture.texture().width()
                    || depthTexture.texture().height() != colorTexture.texture().height()) {
                throw new IllegalArgumentException("Colour and depth attachments differ in size");
            }
        } else if (clearDepth.isPresent()) {
            throw new IllegalArgumentException("Depth clear value given without a depth attachment");
        }
        return this.open(label, colorTexture, clearColor, depthTexture, clearDepth);
    }

    private RenderPass open(Supplier<String> label, @Nullable GpuTextureView color, OptionalInt clearColor,
                            @Nullable GpuTextureView depth, OptionalDouble clearDepth) {
        if (this.inRenderPass) {
            throw new IllegalStateException("Close the existing render pass before creating a new one");
        }
        this.inRenderPass = true;
        return new RenderPass(this.backend.createRenderPass(label, color, clearColor, depth, clearDepth),
                () -> this.inRenderPass = false);
    }

    private static void checkAttachment(GpuTextureView view, boolean depth) {
        GpuTexture texture = view.texture();
        if (texture.isClosed()) {
            throw new IllegalArgumentException("Attachment texture is closed: " + texture.label());
        }
        if ((texture.usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) == 0) {
            throw new IllegalArgumentException("Texture was not created with USAGE_RENDER_ATTACHMENT: " + texture.label());
        }
        if (texture.format().isDepth() != depth) {
            throw new IllegalArgumentException((depth ? "Depth" : "Colour") + " attachment has format " + texture.format());
        }
    }
}
