package net.vulkanmod.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.api.gpu.pipeline.BlendFunction;
import net.vulkanmod.gpu.blaze3d.systems.CommandEncoder;
import net.vulkanmod.api.gpu.pipeline.DepthTestFunction;
import net.vulkanmod.gpu.blaze3d.systems.GpuDevice;
import net.vulkanmod.gpu.blaze3d.textures.GpuTexture;
import net.vulkanmod.api.gpu.texture.GpuTextureView;
import net.vulkanmod.api.gpu.pipeline.RenderPipeline;
import net.vulkanmod.api.gpu.texture.TextureFormat;
import net.vulkanmod.gpu.blaze3d.vulkan.VulkanTextures;
import net.vulkanmod.render.texture.ImageUploadHelper;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.Vulkan;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import static org.lwjgl.vulkan.VK10.VK_FORMAT_D32_SFLOAT;

/**
 * Routes Vulkan offscreen render targets through the GPU API. GL names remain available to vanilla and mods.
 * Unsupported attachments and operations can continue to use the compatibility implementation.
 */
public final class TargetGpuRouting {

    private static final int ATTACHMENT_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING
            | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST;
    private static CommandEncoder encoder;


    private TargetGpuRouting() {
    }

    private static boolean active() {
        return onRecordingThread();
    }

    private static boolean onRecordingThread() {
        return RenderSystem.isOnRenderThread() && Renderer.isRecording();
    }

    private static CommandEncoder encoder() {
        if (encoder == null) {
            encoder = GpuDevice.get().createCommandEncoder();
        }
        return encoder;
    }

    @Nullable
    private static GpuTexture texture(int glId, int usage) {
        VkGlTexture glTexture = VkGlTexture.getTexture(glId);
        VulkanImage image = glTexture != null ? glTexture.getVulkanImage() : null;
        return texture(image, usage);
    }

    private static @Nullable GpuTexture texture(@Nullable VulkanImage image, int usage) {
        if (image == null || !VulkanTextures.supports(image)) {
            return null;
        }
        GpuTexture texture = VulkanTextures.texture(image);
        return (texture.usage() & usage) == usage ? texture : null;
    }

    public static @Nullable Storage createStorage(int width, int height, boolean useDepth) {
        if (!RenderSystem.isOnRenderThread() || width <= 0 || height <= 0
                || width > RenderSystem.maxSupportedTextureSize() || height > RenderSystem.maxSupportedTextureSize()) {
            return null;
        }

        GpuDevice device = GpuDevice.get();
        GpuTexture color = null;
        GpuTexture depth = null;
        try {
            color = device.createTexture("Render target color", ATTACHMENT_USAGE, TextureFormat.RGBA8, width, height);
            if (useDepth && Vulkan.getDefaultDepthFormat() == VK_FORMAT_D32_SFLOAT) {
                depth = device.createTexture("Render target depth", ATTACHMENT_USAGE, TextureFormat.DEPTH32F, width, height);
            }
        } catch (IllegalArgumentException unsupported) {
            if (color != null) color.close();
            return null;
        }

        int colorId = register(color);
        int depthId = useDepth ? VkGlTexture.genTextureId() : -1;
        int framebuffer = VkGlFramebuffer.genInternalFramebufferId();
        Storage storage = new Storage(framebuffer, colorId, depthId, color, depth);
        boolean complete = false;
        try {
            if (depth != null) {
                VkGlTexture.bindBorrowedImage(depthId, VulkanTextures.image(depth));
            } else if (useDepth) {
                // Let the GL compatibility layer choose the legacy format when main depth is not D32.
                VkGlTexture.bindTexture(depthId);
                VkGlTexture.texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, width, height, 0,
                        GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (ByteBuffer) null);
            }
            VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            attach(GL30.GL_COLOR_ATTACHMENT0, colorId);
            if (useDepth) attach(GL30.GL_DEPTH_ATTACHMENT, depthId);
            complete = VkGlFramebuffer.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
            return complete ? storage : null;
        } finally {
            if (!complete) storage.close();
        }
    }

    private static int register(GpuTexture texture) {
        int id = VkGlTexture.genTextureId();
        VkGlTexture.bindBorrowedImage(id, VulkanTextures.image(texture));
        return id;
    }

    private static void attach(int attachment, int texture) {
        VkGlFramebuffer.framebufferTexture2D(GL30.GL_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, texture, 0);
    }

    public record Storage(int framebufferId, int colorId, int depthId, GpuTexture color,
                          @Nullable GpuTexture depth) implements AutoCloseable {
        @Override
        public void close() {
            VkGlTexture.bindTexture(0);
            VkGlFramebuffer framebuffer = VkGlFramebuffer.getFramebuffer(this.framebufferId);
            if (framebuffer != null) {
                if (VkGlFramebuffer.getBoundFramebuffer() == framebuffer) {
                    VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
                }
                VkGlFramebuffer.deleteFramebuffer(this.framebufferId);
            }
            VkGlTexture.glDeleteTextures(this.colorId);
            if (this.depthId > 0) VkGlTexture.glDeleteTextures(this.depthId);
            retire(this.color);
            if (this.depth != null) retire(this.depth);
        }

        private static void retire(GpuTexture owner) {
            VulkanImage image = VulkanTextures.image(owner);
            VkGlFramebuffer.releaseWhenDetached(image, () -> {
                VulkanTextures.closeWrapper(image);
                owner.close();
            });
        }
    }

    /** {@code RenderTarget.clear}: the colour (RGBA in 0..1) and, with {@code depthId} != 0, depth to 1. */
    public static boolean clear(int colorId, int depthId, float[] rgba) {
        if (!active()) {
            return false;
        }
        GpuTexture color = texture(colorId, GpuTexture.USAGE_RENDER_ATTACHMENT);
        GpuTexture depth = depthId != 0 ? texture(depthId, GpuTexture.USAGE_RENDER_ATTACHMENT) : null;
        if (color == null || color.format().isDepth() || (depthId != 0 && (depth == null || !depth.format().isDepth()))) {
            return false;
        }
        if (depth != null && (depth.width(0) != color.width(0) || depth.height(0) != color.height(0))) {
            return false;
        }
        GpuDevice device = GpuDevice.get();
        GpuTextureView colorView = device.createTextureView(color);
        GpuTextureView depthView = depth != null ? device.createTextureView(depth) : null;
        encoder().createRenderPass(() -> "Clear render target", colorView, OptionalInt.of(argb(rgba)),
                depthView, depth != null ? OptionalDouble.of(1.0) : OptionalDouble.empty()).close();
        return true;
    }

    /** {@code RenderTarget.copyDepthFrom}: the overlapping top-left region of two depth textures of one format. */
    public static boolean copyDepth(int sourceId, int destinationId, int width, int height, boolean sourceIsMain) {
        if (!onRecordingThread()) {
            return false;
        }
        GpuTexture source = texture(sourceId, GpuTexture.USAGE_COPY_SRC);
        GpuTexture destination = texture(destinationId, GpuTexture.USAGE_COPY_DST);
        if (source == null || destination == null || source == destination || source.format() != destination.format()
                || !source.format().isDepth()) {
            return false;
        }
        int w = Math.min(width, Math.min(source.width(0), destination.width(0)));
        int h = Math.min(height, Math.min(source.height(0), destination.height(0)));
        if (w <= 0 || h <= 0) {
            return true;
        }
        encoder().copyTextureToTexture(source, destination, 0, 0, 0, 0, w, h);
        return true;
    }

    /** Same-size GL framebuffer blits can be recorded alongside the draws that produced the source. */
    public static boolean copyFramebufferRegion(VulkanImage source, VulkanImage destination,
                                                int srcX, int srcY, int dstX, int dstY, int width, int height) {
        if (!active() || source == destination || source.format != destination.format || width <= 0 || height <= 0
                || srcX < 0 || srcY < 0 || dstX < 0 || dstY < 0 || width > source.width - srcX
                || height > source.height - srcY || width > destination.width - dstX
                || height > destination.height - dstY) {
            return false;
        }
        GpuTexture src = texture(source, GpuTexture.USAGE_COPY_SRC);
        GpuTexture dst = texture(destination, GpuTexture.USAGE_COPY_DST);
        if (src == null || dst == null) return false;
        encoder().copyTextureToTexture(src, dst, srcX, srcY, dstX, dstY, width, height);
        return true;
    }

    /** Composites the offscreen image upright with the main pass's viewport, whichever way up its rows are stored. */
    public static boolean blitToScreen(int colorId, int width, int height, boolean disableBlend) {
        return blitToScreen(colorId, width, height, disableBlend, storesTopRowFirst(colorId));
    }

    /**
     * Vanilla render targets hold their top row first, like the main target, and post passes keep the order of their
     * input. Only images a mod draws through its own GL framebuffer hold GL row order.
     */
    public static boolean storesTopRowFirst(int colorId) {
        VkGlTexture glTexture = VkGlTexture.getTexture(colorId);
        VulkanImage image = glTexture != null ? glTexture.getVulkanImage() : null;
        return image == null || VkGlFramebuffer.sampledRowOrder(image) != 0;
    }

    /** As {@link #blitToScreen(int, int, int, boolean)}, for an image whose row order the caller knows. */
    public static boolean blitToScreen(int colorId, int width, int height, boolean disableBlend, boolean topRowFirst) {
        if (!active()) return false;
        GpuTexture color = texture(colorId, GpuTexture.USAGE_TEXTURE_BINDING);
        if (color == null || color.format().isDepth()) return false;

        Renderer renderer = Renderer.getInstance();
        VulkanImage image = VulkanTextures.image(color);
        if (image == renderer.getSwapChain().getColorAttachment()) return false;

        GpuDevice device = GpuDevice.get();
        RenderPipeline pipeline = disableBlend ? ScreenBlit.OPAQUE : ScreenBlit.BLENDED;
        if (!device.preparePipeline(pipeline)) return false;

        renderer.endRenderPass();
        ImageUploadHelper.INSTANCE.submitCommands();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            image.readOnlyLayout(stack, Renderer.getCommandBuffer());
            renderer.getMainPass().rebindMainTarget();
            Renderer.resetScissor();
            GlStateManager._viewport(0, 0, width, height);

            ByteBuffer vertices = stack.malloc(3 * DefaultVertexFormat.POSITION_TEX.getVertexSize());
            float v0 = topRowFirst ? 1 : 0, v2 = topRowFirst ? -1 : 2;
            vertices.asFloatBuffer().put(new float[]{
                    -1, -1, 0, 0, v0,
                     3, -1, 0, 2, v0,
                    -1,  3, 0, 0, v2
            });
            try (var pass = encoder().createRenderPass(() -> "Render target to screen")) {
                pass.setPipeline(pipeline);
                pass.bindTexture("DiffuseSampler", device.createTextureView(color));
                pass.drawStreamed(vertices, 3, null, VertexFormat.IndexType.SHORT, 3);
            }
        }
        return true;
    }

    private static final class ScreenBlit {
        private static final RenderPipeline OPAQUE = create(false);
        private static final RenderPipeline BLENDED = create(true);

        private static RenderPipeline create(boolean blend) {
            ResourceLocation shader = ResourceLocation.tryParse("vulkanmod:basic/screen_target_blit");
            RenderPipeline.Builder builder = RenderPipeline.builder(ResourceLocation.tryBuild("vulkanmod",
                            blend ? "screen_target_blit_blended" : "screen_target_blit"))
                    .withVertexShader(shader).withFragmentShader(shader)
                    .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.TRIANGLES)
                    .withSampler("DiffuseSampler").withCull(false).withColorWrite(true, false)
                    .withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST);
            if (blend) builder.withBlend(new BlendFunction(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA));
            return builder.build();
        }
    }

    public static int argb(float[] rgba) {
        return channel(rgba[3]) << 24 | channel(rgba[0]) << 16 | channel(rgba[1]) << 8 | channel(rgba[2]);
    }

    private static int channel(float value) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 255.0F);
    }
}
