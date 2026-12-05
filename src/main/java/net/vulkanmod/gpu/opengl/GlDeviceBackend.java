package net.vulkanmod.gpu.opengl;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.vulkanmod.gpu.GpuBuffer;
import net.vulkanmod.gpu.GpuTexture;
import net.vulkanmod.gpu.RenderPipeline;
import net.vulkanmod.gpu.TextureFormat;
import net.vulkanmod.gpu.backend.CommandEncoderBackend;
import net.vulkanmod.gpu.backend.GpuDeviceBackend;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** OpenGL backend: the game's own GL context, through GlStateManager so vanilla's state caches stay right. */
public final class GlDeviceBackend implements GpuDeviceBackend {
    private final Map<ResourceLocation, GlProgram> programs = new HashMap<>();
    private final Map<VertexFormat, Integer> vertexArrays = new IdentityHashMap<>();
    private final Map<Long, Integer> framebuffers = new HashMap<>();

    private static final int[] PACK_PARAMETERS = {GL11.GL_PACK_ALIGNMENT, GL11.GL_PACK_ROW_LENGTH,
            GL11.GL_PACK_SKIP_ROWS, GL11.GL_PACK_SKIP_PIXELS, GL11.GL_PACK_SWAP_BYTES};
    private final ArrayDeque<Readback> readbacks = new ArrayDeque<>();
    private final Consumer<TickEvent.RenderTickEvent> frameListener = this::onRenderTick;

    public GlDeviceBackend() {
        MinecraftForge.EVENT_BUS.addListener(this.frameListener);
    }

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
                (usage & GpuBuffer.USAGE_MAP_READ) != 0 ? GL15.GL_STREAM_READ
                        : (usage & GpuBuffer.USAGE_COPY_DST) != 0 ? GL15.GL_DYNAMIC_DRAW : GL15.GL_STATIC_DRAW);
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

    /** Copies a single attachment with a 1:1 framebuffer blit. */
    @Override
    public void copyTextureToTexture(GpuTexture source, GpuTexture destination, int srcX, int srcY, int dstX, int dstY,
                                     int width, int height) {
        int previousRead = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousDraw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int read = this.textureFramebuffer((GlTexture) source);
        int draw = this.textureFramebuffer((GlTexture) destination);
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            if (scissor) {
                RenderSystem.disableScissor();
            }
            int mask = source.format().isDepth() ? GL11.GL_DEPTH_BUFFER_BIT : GL11.GL_COLOR_BUFFER_BIT;
            GL30.glBlitFramebuffer(srcX, srcY, srcX + width, srcY + height, dstX, dstY, dstX + width, dstY + height,
                    mask, GL11.GL_NEAREST);
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            if (scissor) {
                GlStateManager._enableScissorTest();
            }
        }
    }

    @Override
    public void copyTextureToBuffer(GpuTexture source, GpuBuffer destination, long offset, Runnable onDone,
                                    Runnable onCancel, int x, int y, int width, int height) {
        int framebuffer = this.textureFramebuffer((GlTexture) source);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousPackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int[] previousPack = new int[PACK_PARAMETERS.length];
        for (int i = 0; i < PACK_PARAMETERS.length; i++) {
            previousPack[i] = GL11.glGetInteger(PACK_PARAMETERS[i]);
        }
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, ((GlBuffer) destination).id);
            for (int i = 0; i < PACK_PARAMETERS.length; i++) {
                GlStateManager._pixelStore(PACK_PARAMETERS[i], i == 0 ? 4 : 0);
            }
            boolean depth = source.format().isDepth();
            GL11.glReadPixels(x, y, width, height, depth ? GL11.GL_DEPTH_COMPONENT : GL11.GL_RGBA,
                    depth ? GL11.GL_FLOAT : GL11.GL_UNSIGNED_BYTE, offset);
            long sync = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (sync == 0L) {
                throw new IllegalStateException("Could not create a texture readback fence");
            }
            this.readbacks.addLast(new Readback(sync, onDone, onCancel));
        } finally {
            for (int i = 0; i < PACK_PARAMETERS.length; i++) {
                GlStateManager._pixelStore(PACK_PARAMETERS[i], previousPack[i]);
            }
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previousPackBuffer);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
        }
    }

    private void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        int count = this.readbacks.size();
        for (int i = 0; i < count && !this.readbacks.isEmpty(); i++) {
            Readback readback = this.readbacks.getFirst();
            int status = GL32.glClientWaitSync(readback.sync(), GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0L);
            if (status == GL32.GL_TIMEOUT_EXPIRED) {
                return;
            }
            this.readbacks.removeFirst();
            GL32.glDeleteSync(readback.sync());
            if (status == GL32.GL_WAIT_FAILED) {
                readback.onCancel().run();
                LogUtils.getLogger().error("OpenGL texture readback fence wait failed");
            } else {
                readback.onDone().run();
            }
        }
    }

    private record Readback(long sync, Runnable onDone, Runnable onCancel) {
    }

    private int textureFramebuffer(GlTexture texture) {
        return texture.format().isDepth() ? this.framebuffer(null, texture) : this.framebuffer(texture, null);
    }

    @Override
    public void writeToBuffer(GpuBuffer buffer, long offset, ByteBuffer data) {
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, ((GlBuffer) buffer).id);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, offset, data);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    GlProgram program(RenderPipeline pipeline) {
        return this.programs.computeIfAbsent(pipeline.location(), ignored -> new GlProgram(pipeline));
    }

    @Override
    public void close() {
        this.programs.values().forEach(GlProgram::close);
        this.programs.clear();
        MinecraftForge.EVENT_BUS.unregister(this.frameListener);
        for (Readback readback : this.readbacks) {
            GL32.glDeleteSync(readback.sync());
            readback.onCancel().run();
        }
        this.readbacks.clear();
        this.framebuffers.values().forEach(GlStateManager::_glDeleteFramebuffers);
        this.framebuffers.clear();
        this.vertexArrays.values().forEach(GlStateManager::_glDeleteVertexArrays);
        this.vertexArrays.clear();
    }

    /** One vertex array object per vertex format; the attribute layout is set up when a buffer is bound to it. */
    int vertexArray(VertexFormat format) {
        return this.vertexArrays.computeIfAbsent(format, f -> GlStateManager._glGenVertexArrays());
    }

    /** Framebuffer for a colour attachment, a depth attachment, or both. */
    int framebuffer(@Nullable GlTexture color, @Nullable GlTexture depth) {
        return this.framebuffers.computeIfAbsent(key(color, depth), k -> {
            int previousRead = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int previousDraw = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int id = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, id);
            if (color == null) {
                GL11.glDrawBuffer(GL11.GL_NONE);
                GL11.glReadBuffer(GL11.GL_NONE);
            } else {
                GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color.id, 0);
            }
            if (depth != null) {
                GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depth.id, 0);
            }
            int status = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                GlStateManager._glDeleteFramebuffers(id);
                GlTexture attachment = color != null ? color : depth;
                throw new IllegalStateException("Incomplete framebuffer for " + attachment.label() + ": 0x"
                        + Integer.toHexString(status));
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

    private static long key(@Nullable GlTexture color, @Nullable GlTexture depth) {
        return (color == null ? 0L : (long) color.id << 32) | (depth == null ? 0L : depth.id & 0xFFFFFFFFL);
    }
}
