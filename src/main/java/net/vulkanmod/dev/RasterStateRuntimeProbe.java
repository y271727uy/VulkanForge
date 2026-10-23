package net.vulkanmod.dev;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.vulkanmod.Initializer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlRenderbuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** Development-only pixel probe for the GL-facing cull/front-face contract. */
public final class RasterStateRuntimeProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devRasterStateProbe");
    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;
    private static boolean complete;
    private static int attempts;

    private RasterStateRuntimeProbe() {
    }

    public static void tick() {
        if (!ACTIVE || complete) return;
        attempts++;
        Renderer renderer = Renderer.getInstance();
        if (renderer == null || !Renderer.isRecording() || renderer.getBoundRenderPass() == null) {
            if (attempts == 1 || attempts % 120 == 0) {
                Initializer.LOGGER.info("VULKANMOD_RASTER_STATE_PROBE waiting_for_render_pass attempt={} recording={} boundRenderPass={}",
                        attempts, Renderer.isRecording(), renderer == null ? null : renderer.getBoundRenderPass());
            }
            return;
        }

        try {
            runProbe();
            complete = true;
            Initializer.LOGGER.info("VULKANMOD_RASTER_STATE_PROBE_PASS validationDeltaErrors=0");
            if (Boolean.getBoolean("vulkanmod.devRasterStateProbeExit")) {
                Minecraft.getInstance().stop();
            }
        } catch (Throwable failure) {
            Initializer.LOGGER.error("VULKANMOD_RASTER_STATE_PROBE_FAIL", failure);
            throw new RuntimeException("Phase 3.5 raster state probe failed", failure);
        }
    }

    private static void runProbe() {
        int validationErrorsBefore = VulkanValidationProbe.errorCount();
        int colorTexture = 0;
        int depthStencil = 0;
        int framebuffer = 0;
        try {
            colorTexture = createColorTexture(WIDTH, HEIGHT);
            depthStencil = createDepthStencilRenderbuffer(WIDTH, HEIGHT);
            framebuffer = createFramebuffer(colorTexture, depthStencil);
            if (VkGlFramebuffer.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("raster probe framebuffer is incomplete");
            }

            prepareMatricesAndState();
            runCase("cull_disabled", false, GL11.GL_BACK, GL11.GL_CCW, true, true);
            runCase("back_ccw", true, GL11.GL_BACK, GL11.GL_CCW, true, false);
            runCase("front_ccw", true, GL11.GL_FRONT, GL11.GL_CCW, false, true);
            runCase("back_cw", true, GL11.GL_BACK, GL11.GL_CW, false, true);
            runCase("front_and_back", true, GL11.GL_FRONT_AND_BACK, GL11.GL_CCW, false, false);

            int validationDeltaErrors = VulkanValidationProbe.errorCountAtLeast(validationErrorsBefore);
            if (validationDeltaErrors != 0) {
                throw new IllegalStateException("raster probe added Vulkan validation errors: " + validationDeltaErrors);
            }
        } finally {
            VRenderSystem.setCullFace(GL11.GL_BACK);
            VRenderSystem.setFrontFace(GL11.GL_CCW);
            VRenderSystem.enableCull();
            VRenderSystem.disableCapability(GL11.GL_STENCIL_TEST);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (framebuffer != 0) {
                VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
                flushForReadback();
                VkGlFramebuffer.deleteFramebuffer(framebuffer);
            }
            if (depthStencil != 0) VkGlRenderbuffer.deleteRenderbuffer(depthStencil);
            if (colorTexture != 0) VkGlTexture.glDeleteTextures(colorTexture);
            restoreMatrices();
        }
    }

    private static void runCase(String name, boolean cullEnabled, int cullFace, int frontFace,
                                boolean expectedLeft, boolean expectedRight) {
        VRenderSystem.setCullFace(cullFace);
        VRenderSystem.setFrontFace(frontFace);
        if (cullEnabled) VRenderSystem.enableCull(); else VRenderSystem.disableCull();
        VRenderSystem.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
        VRenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        // The left triangle is GL-CCW; the right triangle is the same geometry reversed.
        drawTriangle(-0.95F, -0.75F, -0.15F, -0.75F, -0.55F, 0.55F, 1.0F, 0.0F, 0.0F, false);
        drawTriangle(0.15F, -0.75F, 0.95F, -0.75F, 0.55F, 0.55F, 0.0F, 1.0F, 0.0F, true);

        try (PixelReadback pixels = readback(colorTextureForCurrentFramebuffer())) {
            int leftPixels = countColor(pixels.pixels(), 0, WIDTH / 2, true);
            int rightPixels = countColor(pixels.pixels(), WIDTH / 2, WIDTH, false);
            boolean actualLeft = leftPixels > 8;
            boolean actualRight = rightPixels > 8;
            if (actualLeft != expectedLeft || actualRight != expectedRight) {
                throw new IllegalStateException(name + " expected left/right=" + expectedLeft + "/" + expectedRight
                        + " actual=" + actualLeft + "/" + actualRight
                        + " pixels=" + leftPixels + "/" + rightPixels);
            }
            Initializer.LOGGER.info("VULKANMOD_RASTER_STATE_PROBE case={} expected={}/{} actual={}/{} pixels={}/{}",
                    name, expectedLeft, expectedRight, actualLeft, actualRight, leftPixels, rightPixels);
        }
    }

    private static int colorTextureForCurrentFramebuffer() {
        // The active GL framebuffer owns the texture used by this probe. The helper
        // stores its name in the thread-local binding path and readback receives it
        // through the explicit field below.
        return activeColorTexture;
    }

    private static int activeColorTexture;
    private static int activeFramebuffer;

    private static int createColorTexture(int width, int height) {
        int texture = VkGlTexture.genTextureId();
        VkGlTexture.bindTexture(texture);
        VkGlTexture.texParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        VkGlTexture.texParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        VkGlTexture.texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA8, width, height, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        activeColorTexture = texture;
        return texture;
    }

    private static int createDepthStencilRenderbuffer(int width, int height) {
        int renderbuffer = VkGlRenderbuffer.genId();
        VkGlRenderbuffer.bindRenderbuffer(GL30.GL_RENDERBUFFER, renderbuffer);
        VkGlRenderbuffer.renderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, width, height);
        return renderbuffer;
    }

    private static int createFramebuffer(int colorTexture, int depthStencil) {
        int framebuffer = VkGlFramebuffer.genFramebufferId();
        activeFramebuffer = framebuffer;
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        VkGlFramebuffer.framebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, colorTexture, 0);
        VkGlFramebuffer.framebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT,
                GL30.GL_RENDERBUFFER, depthStencil);
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        return framebuffer;
    }

    private static void prepareMatricesAndState() {
        RenderSystem.setProjectionMatrix(new Matrix4f().identity(), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.getModelViewStack().pushPose();
        RenderSystem.getModelViewStack().last().pose().identity();
        RenderSystem.applyModelViewMatrix();
        VRenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        VRenderSystem.disableCapability(GL11.GL_STENCIL_TEST);
    }

    private static void restoreMatrices() {
        RenderSystem.getModelViewStack().popPose();
        RenderSystem.applyModelViewMatrix();
    }

    private static void drawTriangle(float ax, float ay, float bx, float by, float cx, float cy,
                                     float red, float green, float blue, boolean reverse) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        if (!reverse) {
            vertex(builder, ax, ay, red, green, blue);
            vertex(builder, bx, by, red, green, blue);
            vertex(builder, cx, cy, red, green, blue);
        } else {
            vertex(builder, ax, ay, red, green, blue);
            vertex(builder, cx, cy, red, green, blue);
            vertex(builder, bx, by, red, green, blue);
        }
        BufferUploader.drawWithShader(builder.end());
    }

    private static void vertex(BufferBuilder builder, float x, float y, float red, float green, float blue) {
        builder.vertex(x, y, 0.0F).color(red, green, blue, 1.0F).endVertex();
    }

    private static PixelReadback readback(int colorTexture) {
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        flushForReadback();
        VkGlTexture.bindTexture(colorTexture);
        ByteBuffer pixels = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4);
        VkGlTexture.getTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
                MemoryUtil.memAddress(pixels));
        return new PixelReadback(pixels);
    }

    private static int countColor(ByteBuffer pixels, int minX, int maxX, boolean red) {
        int count = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = minX; x < maxX; x++) {
                int offset = (y * WIDTH + x) * 4;
                int r = pixels.get(offset) & 0xFF;
                int g = pixels.get(offset + 1) & 0xFF;
                if (red ? r > 160 && g < 80 : g > 160 && r < 80) count++;
            }
        }
        return count;
    }

    private static void flushForReadback() {
        Renderer renderer = Renderer.getInstance();
        if (renderer != null && Renderer.isRecording()) renderer.flushCmds();
    }

    private record PixelReadback(ByteBuffer pixels) implements AutoCloseable {
        @Override
        public void close() {
            MemoryUtil.memFree(pixels);
            VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, activeFramebuffer);
        }
    }
}
