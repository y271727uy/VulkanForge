package net.vulkanmod.gpu.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import net.vulkanmod.gpu.AddressMode;
import net.vulkanmod.gpu.FilterMode;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.TextureFormat;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.nio.IntBuffer;

final class GlTexture extends GpuTexture {
    final int id;
    private final GlDeviceBackend device;
    private boolean closed;

    GlTexture(GlDeviceBackend device, String label, int usage, TextureFormat format, int width, int height) {
        super(label, usage, format, width, height);
        this.device = device;
        this.id = GlStateManager._genTexture();
        GlStateManager._bindTexture(this.id);
        this.setSamplerParameters();
        if (format == TextureFormat.DEPTH32F) {
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, width, height, 0,
                    GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (IntBuffer) null);
        } else {
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (IntBuffer) null);
        }
        GlStateManager._bindTexture(0);
    }

    @Override
    protected void applySampler() {
        GlStateManager._bindTexture(this.id);
        this.setSamplerParameters();
        GlStateManager._bindTexture(0);
    }

    /** For the texture bound to the active unit. */
    private void setSamplerParameters() {
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter(this.minFilter()));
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
            this.device.onTextureClosed(this);
            GlStateManager._deleteTexture(this.id);
        }
    }
}
