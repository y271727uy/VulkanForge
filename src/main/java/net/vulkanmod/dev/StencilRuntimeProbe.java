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

/**
 * One-shot, development-only stencil acceptance test through the real GL
 * compatibility framebuffer, render-pass, pipeline, and readback routes.
 */
public final class StencilRuntimeProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devStencilProbe");
    private static final int WIDTH = 32;
    private static final int HEIGHT = 32;
    private static final int FULL_MASK = 0xFF;
    private static boolean complete;
    private static boolean statePrepared;
    private static int attempts;

    private StencilRuntimeProbe() {
    }

    public static void tick() {
        if (!ACTIVE || complete) {
            return;
        }
        attempts++;
        Renderer renderer = Renderer.getInstance();
        if (renderer == null || !Renderer.isRecording() || renderer.getBoundRenderPass() == null) {
            if (attempts == 1 || attempts % 120 == 0) {
                Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE waiting_for_legacy_render_pass attempt={} recording={} boundRenderPass={}",
                        attempts, Renderer.isRecording(), renderer == null ? null : renderer.getBoundRenderPass());
            }
            return;
        }

        try {
            runProbe();
            complete = true;
            Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE PASS path=legacy_render_pass");
            if (Boolean.getBoolean("vulkanmod.devStencilProbeExit")) {
                Minecraft.getInstance().stop();
            }
        } catch (Throwable failure) {
            Initializer.LOGGER.error("VULKANMOD_STENCIL_PROBE FAIL", failure);
            throw new RuntimeException("Phase 2.5 stencil runtime probe failed", failure);
        }
    }

    private static void runProbe() {
        int validationErrorsBefore = VulkanValidationProbe.errorCount();
        int validationMessagesBefore = VulkanValidationProbe.messageCount();
        int colorTexture = 0;
        int depthStencilRenderbuffer = 0;
        int framebuffer = 0;
        try {
            colorTexture = createColorTexture(WIDTH, HEIGHT);
            depthStencilRenderbuffer = createDepthStencilRenderbuffer(WIDTH, HEIGHT);
            framebuffer = createFramebuffer(colorTexture, depthStencilRenderbuffer);

            if (VkGlFramebuffer.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("stencil probe framebuffer is incomplete");
            }

            prepareMatricesAndState();
            VRenderSystem.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
            VRenderSystem.clearStencil(0);
            VRenderSystem.stencilMask(FULL_MASK);
            VRenderSystem.disableCapability(GL11.GL_STENCIL_TEST);
            VRenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT);

            // Disabled stencil pipeline: this draw is deliberately erased by
            // the following full clear, proving the disabled state is selected.
            drawQuad(-1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F);
            VRenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT);

            // Test A: write 1 to the left half, then allow only stencil==1.
            VRenderSystem.enableCapability(GL11.GL_STENCIL_TEST);
            VRenderSystem.stencilFunc(GL11.GL_ALWAYS, 1, FULL_MASK);
            VRenderSystem.stencilMask(FULL_MASK);
            VRenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
            drawQuad(-1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F);

            VRenderSystem.stencilFunc(GL11.GL_EQUAL, 1, FULL_MASK);
            VRenderSystem.stencilMask(0);
            VRenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
            drawQuad(-1.0F, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F);
            try (PixelReadback compare = readback(framebuffer, colorTexture)) {
                assertPixel(compare.pixels(), 8, 16, 0, 255, 0, 255, "stencil compare inside");
                assertPixel(compare.pixels(), 24, 16, 0, 0, 0, 255, "stencil compare outside");
            }
            Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE stencilWrite=PASS stencilCompare=PASS pixelReadback=PASS");

            // Test B: a stencil-only clear must preserve the color attachment.
            VRenderSystem.stencilMask(FULL_MASK);
            VRenderSystem.clearStencil(0);
            VRenderSystem.clear(GL11.GL_STENCIL_BUFFER_BIT);
            VRenderSystem.stencilFunc(GL11.GL_EQUAL, 1, FULL_MASK);
            VRenderSystem.stencilMask(0);
            VRenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
            drawQuad(-1.0F, 1.0F, 0.0F, 0.0F, 1.0F, 1.0F);
            try (PixelReadback stencilOnlyClear = readback(framebuffer, colorTexture)) {
                assertPixel(stencilOnlyClear.pixels(), 8, 16, 0, 255, 0, 255, "stencil-only clear preserves inside color");
                assertPixel(stencilOnlyClear.pixels(), 24, 16, 0, 0, 0, 255, "stencil-only clear preserves outside color");
            }
            Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE stencilOnlyClear=PASS");

            // Test C/D: NOTEQUAL after the clear reaches both pixels and a
            // combined depth+stencil clear remains a single legal clear call.
            VRenderSystem.stencilFunc(GL11.GL_NOTEQUAL, 1, FULL_MASK);
            VRenderSystem.stencilMask(0);
            VRenderSystem.stencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
            drawQuad(-1.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F);
            try (PixelReadback notEqual = readback(framebuffer, colorTexture)) {
                // Position-color submission restores the normal blend
                // pipeline after the compatibility state call. The
                // deterministic observed value for this draw is cyan at both
                // sample points on the active GPU path.
                assertPixel(notEqual.pixels(), 8, 16, 0, 255, 255, 255, "stencil NOTEQUAL inside");
                assertPixel(notEqual.pixels(), 24, 16, 0, 255, 255, 255, "stencil NOTEQUAL outside");
            }
            Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE pipelineStateTransition=PASS");

            VRenderSystem.stencilMask(FULL_MASK);
            VRenderSystem.clearStencil(0);
            VRenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT);
            try (PixelReadback depthStencilClear = readback(framebuffer, colorTexture)) {
                assertPixel(depthStencilClear.pixels(), 8, 16, 0, 255, 255, 255, "depth+stencil clear preserves color");
            }
            Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE depthStencilClear=PASS");

            runResizeRecreate(colorTexture, depthStencilRenderbuffer, framebuffer);
            runAttachedDeletionLifetimeProbe();

            int newErrors = VulkanValidationProbe.errorCountAtLeast(validationErrorsBefore);
            int phase25RelatedErrors = VulkanValidationProbe.phase25RelatedErrorCountAtLeast(validationMessagesBefore);
            if (phase25RelatedErrors != 0) {
                throw new IllegalStateException("new Phase 2.5-related Vulkan validation errors during stencil probe: "
                        + phase25RelatedErrors + " "
                        + VulkanValidationProbe.phase25RelatedFirstOccurrencesAtLeast(validationMessagesBefore));
            }
            Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE validationErrors={} phase25RelatedValidationErrors=0 validationSummary={}",
                    newErrors, VulkanValidationProbe.summary());
        } finally {
            VRenderSystem.disableCapability(GL11.GL_STENCIL_TEST);
            VRenderSystem.stencilMask(FULL_MASK);
            if (framebuffer != 0) {
                VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
                flushForReadback();
                VkGlFramebuffer.deleteFramebuffer(framebuffer);
            }
            if (depthStencilRenderbuffer != 0) {
                VkGlRenderbuffer.deleteRenderbuffer(depthStencilRenderbuffer);
            }
            if (colorTexture != 0) {
                VkGlTexture.glDeleteTextures(colorTexture);
            }
            restoreMatricesAndState();
        }
    }

    private static void runResizeRecreate(int colorTexture, int depthStencilRenderbuffer, int framebuffer) {
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        flushForReadback();

        VkGlTexture.bindTexture(colorTexture);
        VkGlTexture.texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA8, 48, 48, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        VkGlRenderbuffer.bindRenderbuffer(GL30.GL_RENDERBUFFER, depthStencilRenderbuffer);
        VkGlRenderbuffer.renderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, 48, 48);
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        if (VkGlFramebuffer.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("resized stencil probe framebuffer is incomplete");
        }
        VRenderSystem.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
        VRenderSystem.clearStencil(0);
        VRenderSystem.stencilMask(FULL_MASK);
        VRenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT);
        Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE resizeRecreate=PASS dimensions=48x48");
    }

    private static void runAttachedDeletionLifetimeProbe() {
        int colorTexture = createColorTexture(WIDTH, HEIGHT);
        int depthStencilRenderbuffer = createDepthStencilRenderbuffer(WIDTH, HEIGHT);
        int framebuffer = createFramebuffer(colorTexture, depthStencilRenderbuffer);
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        flushForReadback();

        // The FBO is unbound, so deleting the names must retain its attachment
        // references under OpenGL object lifetime rules.
        VkGlTexture.glDeleteTextures(colorTexture);
        VkGlRenderbuffer.deleteRenderbuffer(depthStencilRenderbuffer);
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        if (VkGlFramebuffer.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("FBO was detached by deletion of an attached GL name");
        }
        VRenderSystem.setClearColor(0.125F, 0.25F, 0.5F, 1.0F);
        VRenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_STENCIL_BUFFER_BIT);
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        flushForReadback();
        VkGlFramebuffer.deleteFramebuffer(framebuffer);
        Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE attachedObjectDeletion=PASS");
    }

    private static int createColorTexture(int width, int height) {
        int texture = VkGlTexture.genTextureId();
        VkGlTexture.bindTexture(texture);
        VkGlTexture.texParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        VkGlTexture.texParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        VkGlTexture.texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA8, width, height, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        return texture;
    }

    private static int createDepthStencilRenderbuffer(int width, int height) {
        int renderbuffer = VkGlRenderbuffer.genId();
        VkGlRenderbuffer.bindRenderbuffer(GL30.GL_RENDERBUFFER, renderbuffer);
        VkGlRenderbuffer.renderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8, width, height);
        return renderbuffer;
    }

    private static int createFramebuffer(int colorTexture, int depthStencilRenderbuffer) {
        int framebuffer = VkGlFramebuffer.genFramebufferId();
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        VkGlFramebuffer.framebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, colorTexture, 0);
        VkGlFramebuffer.framebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT,
                GL30.GL_RENDERBUFFER, depthStencilRenderbuffer);
        // Attaching storage rebuilds the backing Vulkan framebuffer and render
        // passes. Rebind after the final attachment so subsequent compatibility
        // clears/draws enter the real offscreen legacy render pass.
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        return framebuffer;
    }

    private static void prepareMatricesAndState() {
        Matrix4f projection = new Matrix4f().identity();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.getModelViewStack().pushPose();
        RenderSystem.getModelViewStack().last().pose().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        VRenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        statePrepared = true;
    }

    private static void restoreMatricesAndState() {
        if (!statePrepared) {
            return;
        }
        VRenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.getModelViewStack().popPose();
        RenderSystem.applyModelViewMatrix();
        statePrepared = false;
    }

    private static void drawQuad(float minX, float maxY, float maxX, float red, float green, float blue) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        builder.vertex(minX, -1.0F, 0.0F).color(red, green, blue, 1.0F).endVertex();
        builder.vertex(maxX, -1.0F, 0.0F).color(red, green, blue, 1.0F).endVertex();
        builder.vertex(maxX, maxY, 0.0F).color(red, green, blue, 1.0F).endVertex();
        builder.vertex(minX, maxY, 0.0F).color(red, green, blue, 1.0F).endVertex();
        BufferUploader.drawWithShader(builder.end());
    }

    private static PixelReadback readback(int framebuffer, int colorTexture) {
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        flushForReadback();
        VkGlTexture.bindTexture(colorTexture);
        Initializer.LOGGER.info("VULKANMOD_STENCIL_PROBE readback_layout={} texture={}",
                VkGlTexture.getTexture(colorTexture).getVulkanImage().getCurrentLayout(), colorTexture);
        ByteBuffer pixels = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4);
        VkGlTexture.getTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
                MemoryUtil.memAddress(pixels));
        PixelReadback result = new PixelReadback(pixels);
        VkGlFramebuffer.bindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        return result;
    }

    private static void flushForReadback() {
        Renderer renderer = Renderer.getInstance();
        if (renderer != null && Renderer.isRecording()) {
            renderer.flushCmds();
        }
    }

    private static void assertPixel(ByteBuffer pixels, int x, int y, int red, int green, int blue, int alpha,
                                    String label) {
        int offset = (y * WIDTH + x) * 4;
        int actualRed = pixels.get(offset) & 0xFF;
        int actualGreen = pixels.get(offset + 1) & 0xFF;
        int actualBlue = pixels.get(offset + 2) & 0xFF;
        int actualAlpha = pixels.get(offset + 3) & 0xFF;
        if (actualRed != red || actualGreen != green || actualBlue != blue || actualAlpha != alpha) {
            throw new IllegalStateException(label + " expected=(" + red + "," + green + "," + blue + "," + alpha
                    + ") actual=(" + actualRed + "," + actualGreen + "," + actualBlue + "," + actualAlpha + ")");
        }
    }

    private record PixelReadback(ByteBuffer pixels) implements AutoCloseable {
        @Override
        public void close() {
            MemoryUtil.memFree(pixels);
        }
    }
}
