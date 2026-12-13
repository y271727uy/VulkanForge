package net.vulkanmod.gpu.blaze3d.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import net.vulkanmod.api.gpu.texture.AddressMode;
import net.vulkanmod.api.gpu.texture.FilterMode;
import net.vulkanmod.gpu.blaze3d.textures.GpuTexture;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import net.vulkanmod.api.gpu.texture.TextureFormat;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;

import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;

final class GlTexture extends GpuTexture {
    final int id;
    private final GlDeviceBackend device;
    private final Map<MipRange, MipCopy> mipCopies = new HashMap<>();
    private long revision;
    private boolean closed;
    /** Borrowed from its owner (the main RenderTarget): attachments only, never deleted here. */
    private final boolean borrowed;

    /** Wraps a texture owned elsewhere as a render attachment. */
    GlTexture(GlDeviceBackend device, String label, int id, TextureFormat format, int width, int height) {
        super(label, USAGE_RENDER_ATTACHMENT, format, width, height, 1);
        this.device = device;
        this.id = id;
        this.borrowed = true;
    }

    GlTexture(GlDeviceBackend device, String label, int usage, TextureFormat format, int width, int height, int mipLevels) {
        super(label, usage, format, width, height, mipLevels);
        this.device = device;
        this.borrowed = false;
        this.id = GlStateManager._genTexture();
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int unpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        try {
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GlStateManager._bindTexture(this.id);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, mipLevels - 1);
            this.setSamplerParameters();
            GlTextureFormat glFormat = GlTextureFormat.of(format);
            for (int level = 0; level < mipLevels; level++) {
                GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, level, glFormat.internalFormat(),
                        this.width(level), this.height(level), 0, glFormat.pixelFormat(), glFormat.pixelType(), (IntBuffer) null);
            }
        } finally {
            GlStateManager._bindTexture(previous);
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        }
    }

    @Override
    protected void applySampler() {
        if (this.borrowed) {
            throw new UnsupportedOperationException("Sampling of borrowed texture " + this.label() + " belongs to its owner");
        }
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(this.id);
            this.setSamplerParameters();
        } finally {
            GlStateManager._bindTexture(previous);
        }
        for (MipCopy copy : this.mipCopies.values()) {
            this.configureCopy(copy.texture);
        }
    }

    void markWritten() {
        this.revision++;
    }

    int samplingId(GpuTextureView view) {
        if (view.baseMipLevel() == 0 && view.mipLevelCount() == this.mipLevels()) {
            return this.id;
        }
        // GL 3.2 has no texture views. Independent copies allow overlapping ranges to be sampled simultaneously.
        MipRange range = new MipRange(view.baseMipLevel(), view.mipLevelCount());
        MipCopy copy = this.mipCopies.computeIfAbsent(range, key -> {
            GlTexture texture = new GlTexture(this.device, this.label() + " mip view", this.usage(), this.format(),
                    view.width(), view.height(), key.count());
            this.configureCopy(texture);
            return new MipCopy(texture);
        });
        if (copy.revision != this.revision) {
            for (int level = 0; level < range.count(); level++) {
                int sourceLevel = range.base() + level;
                this.device.copyTextureToTexture(this, copy.texture, sourceLevel, level, 0, 0, 0, 0,
                        this.width(sourceLevel), this.height(sourceLevel));
            }
            copy.revision = this.revision;
        }
        return copy.texture.id;
    }

    private void configureCopy(GlTexture copy) {
        copy.setTextureFilter(this.minFilter(), this.magFilter(), this.useMipmaps());
        copy.setAddressMode(this.addressModeU(), this.addressModeV());
    }

    private void setSamplerParameters() {
        int min = filter(this.minFilter());
        if (this.useMipmaps() && this.mipLevels() > 1) {
            min = this.minFilter() == FilterMode.LINEAR ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_NEAREST_MIPMAP_NEAREST;
        }
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter(this.magFilter()));
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap(this.addressModeU()));
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap(this.addressModeV()));
    }

    private static int filter(FilterMode mode) {
        return mode == FilterMode.LINEAR ? GL11.GL_LINEAR : GL11.GL_NEAREST;
    }

    private static int wrap(AddressMode mode) {
        return mode == AddressMode.REPEAT ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE;
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.mipCopies.values().forEach(copy -> copy.texture.close());
            this.mipCopies.clear();
            this.device.onTextureClosed(this);
            if (!this.borrowed) {
                GlStateManager._deleteTexture(this.id);
            }
        }
    }

    private record MipRange(int base, int count) {}

    private static final class MipCopy {
        final GlTexture texture;
        long revision = -1;

        MipCopy(GlTexture texture) {
            this.texture = texture;
        }
    }
}
