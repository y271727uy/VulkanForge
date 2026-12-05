package net.vulkanmod.gpu.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.TextureFormat;
import net.vulkanmod.gpu.backend.CommandEncoderBackend;
import net.vulkanmod.gpu.backend.GpuDeviceBackend;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** OpenGL backend: the game's own GL context, through GlStateManager so vanilla's state caches stay right. */
public final class GlDeviceBackend implements GpuDeviceBackend {
    private final Map<VertexFormat, Integer> vertexArrays = new IdentityHashMap<>();
    private final Map<Long, Integer> framebuffers = new HashMap<>();

    @Override
    public String getBackendName() {
        return "OpenGL";
    }

    @Override
    public CommandEncoderBackend createCommandEncoder() {
        return (label, color, clearColor, depth, clearDepth) -> new GlRenderPass(this,
                color == null ? null : (GlTexture) color.texture(), clearColor,
                depth == null ? null : (GlTexture) depth.texture(), clearDepth);
    }

    @Override
    public GpuTexture createTexture(String label, int usage, TextureFormat format, int width, int height) {
        return new GlTexture(this, label, usage, format, width, height);
    }

    @Override
    public GpuBuffer createBuffer(@Nullable Supplier<String> label, int usage, ByteBuffer data) {
        int id = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, id);
        GlStateManager._glBufferData(GL15.GL_ARRAY_BUFFER, data,
                (usage & GpuBuffer.USAGE_COPY_DST) != 0 ? GL15.GL_DYNAMIC_DRAW : GL15.GL_STATIC_DRAW);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return new GlBuffer(usage, data.remaining(), id);
    }

    @Override
    public void writeToTexture(GpuTexture texture, ByteBuffer pixels, int x, int y, int width, int height) {
        GlStateManager._bindTexture(((GlTexture) texture).id);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        GlStateManager._bindTexture(0);
    }

    /** GL 3.2 has no image copy; a framebuffer blit at 1:1 scale does the same for colour textures. */
    @Override
    public void copyTextureToTexture(GpuTexture source, GpuTexture destination, int srcX, int srcY, int dstX, int dstY,
                                     int width, int height) {
        int previousRead = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousDraw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = this.framebuffer((GlTexture) source, null);
        int draw = this.framebuffer((GlTexture) destination, null);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        GL30.glBlitFramebuffer(srcX, srcY, srcX + width, srcY + height, dstX, dstY, dstX + width, dstY + height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
    }

    @Override
    public void writeToBuffer(GpuBuffer buffer, long offset, ByteBuffer data) {
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, ((GlBuffer) buffer).id);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, offset, data);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    @Override
    public void close() {
        this.framebuffers.values().forEach(GlStateManager::_glDeleteFramebuffers);
        this.framebuffers.clear();
        this.vertexArrays.values().forEach(GlStateManager::_glDeleteVertexArrays);
        this.vertexArrays.clear();
    }

    /** One vertex array object per vertex format; the attribute layout is set up when a buffer is bound to it. */
    int vertexArray(VertexFormat format) {
        return this.vertexArrays.computeIfAbsent(format, f -> GlStateManager._glGenVertexArrays());
    }

    /** Framebuffer object for a colour (+ optional depth) attachment pair, created on first use. */
    int framebuffer(GlTexture color, @Nullable GlTexture depth) {
        return this.framebuffers.computeIfAbsent(key(color, depth), k -> {
            int previousRead = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int previousDraw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int id = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, id);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color.id, 0);
            if (depth != null) {
                GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth.id, 0);
            }
            int status = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete framebuffer for " + color.label() + ": 0x" + Integer.toHexString(status));
            }
            return id;
        });
    }

    void onTextureClosed(GlTexture texture) {
        this.framebuffers.entrySet().removeIf(entry -> {
            long key = entry.getKey();
            boolean uses = (int) (key >>> 32) == texture.id || (int) key == texture.id;
            if (uses) {
                GlStateManager._glDeleteFramebuffers(entry.getValue());
            }
            return uses;
        });
    }

    private static long key(GlTexture color, @Nullable GlTexture depth) {
        return ((long) color.id << 32) | (depth == null ? 0L : depth.id & 0xFFFFFFFFL);
    }
}
