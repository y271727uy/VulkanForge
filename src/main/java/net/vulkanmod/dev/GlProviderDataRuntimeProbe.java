package net.vulkanmod.dev;

import net.vulkanmod.Initializer;
import net.vulkanmod.integration.opengl.GlCompatErrors;
import net.vulkanmod.integration.opengl.GlCompatRuntime;
import net.vulkanmod.gl.VkGlBuffer;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.texture.ImageUtil;
import net.vulkanmod.vulkan.texture.VulkanImage;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Development-only raw-provider upload acceptance probe. Every GL operation
 * in this class is invoked through an address obtained from the semantic
 * provider; the readback uses the existing Vulkan-safe internal path.
 */
public final class GlProviderDataRuntimeProbe {
    private static final boolean ACTIVE = Boolean.getBoolean("vulkanmod.devGlProviderDataProbe");
    private static final int WIDTH = 2;
    private static final int HEIGHT = 2;
    private static final int BYTES_PER_PIXEL = 4;
    private static boolean complete;
    private static int attempts;

    private GlProviderDataRuntimeProbe() {
    }

    public static void tick() {
        if (!ACTIVE || complete) {
            return;
        }
        attempts++;
        Renderer renderer = Renderer.getInstance();
        if (GlCompatRuntime.provider() == null || renderer == null || !Renderer.isRecording()
                || renderer.getBoundRenderPass() == null) {
            if (attempts == 1 || attempts % 120 == 0) {
                Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_DATA_PROBE waiting_for_render_pass attempt={} recording={} boundRenderPass={}",
                        attempts, Renderer.isRecording(), renderer == null ? null : renderer.getBoundRenderPass());
            }
            return;
        }

        try {
            runProbe();
            complete = true;
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_DATA_PROBE_PASS");
            if (Boolean.getBoolean("vulkanmod.devGlProviderDataProbeExit")) {
                net.minecraft.client.Minecraft.getInstance().stop();
            }
        } catch (Throwable failure) {
            Initializer.LOGGER.error("VULKANMOD_GL_PROVIDER_DATA_PROBE FAIL", failure);
            throw new RuntimeException("Phase 4.5 provider data probe failed", failure);
        }
    }

    private static void runProbe() {
        int validationErrorsBefore = VulkanValidationProbe.errorCount();
        long callbackFaultsBefore = GlCompatRuntime.provider().diagnostics().callbackFaults();
        runTextureProbe();
        runBufferProbe();
        int validationDelta = VulkanValidationProbe.errorCountAtLeast(validationErrorsBefore);
        long callbackFaultDelta = GlCompatRuntime.provider().diagnostics().callbackFaults() - callbackFaultsBefore;
        require(validationDelta == 0, "provider data probe introduced Vulkan validation errors: " + validationDelta);
        require(callbackFaultDelta == 0, "provider data probe introduced callback faults: " + callbackFaultDelta);
        Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_DATA_PROBE_RESULT texture=PASS buffer=PASS callbackFaultDelta={} validationDeltaErrors={}",
                callbackFaultDelta, validationDelta);
    }

    private static void runTextureProbe() {
        long genTextures = address("glGenTextures");
        long bindTexture = address("glBindTexture");
        long pixelStore = address("glPixelStorei");
        long texImage = address("glTexImage2D");
        long texSubImage = address("glTexSubImage2D");
        long getLevel = address("glGetTexLevelParameteriv");
        long deleteTextures = address("glDeleteTextures");
        long genFramebuffers = address("glGenFramebuffers");
        long bindFramebuffer = address("glBindFramebuffer");
        long framebufferTexture = address("glFramebufferTexture2D");
        long checkFramebuffer = address("glCheckFramebufferStatus");
        long deleteFramebuffers = address("glDeleteFramebuffers");
        long getError = address("glGetError");

        int texture = 0;
        int framebuffer = 0;
        IntBuffer textureId = MemoryUtil.memAllocInt(1);
        IntBuffer framebufferId = MemoryUtil.memAllocInt(1);
        IntBuffer query = MemoryUtil.memAllocInt(1);
        ByteBuffer source = MemoryUtil.memAlloc(WIDTH * HEIGHT * BYTES_PER_PIXEL);
        ByteBuffer readback = MemoryUtil.memAlloc(WIDTH * HEIGHT * BYTES_PER_PIXEL);
        try {
            putPixels(source, false);
            JNI.callPV(1, MemoryUtil.memAddress(textureId), genTextures);
            texture = textureId.get(0);
            require(texture != 0, "provider glGenTextures returned zero");
            JNI.callV(GL11.GL_TEXTURE_2D, texture, bindTexture);
            JNI.callV(GL11.GL_UNPACK_ALIGNMENT, 1, pixelStore);
            clearError(getError, "texture setup");

            JNI.callPV(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA8, WIDTH, HEIGHT, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, MemoryUtil.memAddress(source), texImage);
            requireNoError(getError, "glTexImage2D");

            query.put(0, 0);
            JNI.callPV(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH, MemoryUtil.memAddress(query), getLevel);
            requireNoError(getError, "texture width query");
            require(query.get(0) == WIDTH, "texture width query mismatch: " + query.get(0));
            query.put(0, 0);
            JNI.callPV(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT, MemoryUtil.memAddress(query), getLevel);
            requireNoError(getError, "texture height query");
            require(query.get(0) == HEIGHT, "texture height query mismatch: " + query.get(0));

            JNI.callPV(1, MemoryUtil.memAddress(framebufferId), genFramebuffers);
            framebuffer = framebufferId.get(0);
            require(framebuffer != 0, "provider glGenFramebuffers returned zero");
            JNI.callV(GL30.GL_FRAMEBUFFER, framebuffer, bindFramebuffer);
            JNI.callV(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0,
                    framebufferTexture);
            requireNoError(getError, "framebuffer texture attachment");
            int status = JNI.callI(GL30.GL_FRAMEBUFFER, checkFramebuffer);
            require(status == GL30.GL_FRAMEBUFFER_COMPLETE, "provider texture framebuffer incomplete: " + status);
            VulkanImage attachedImage = VkGlFramebuffer.getReadColorAttachment();
            require(attachedImage != null, "provider framebuffer has no readable color attachment");
            require(attachedImage == VkGlTexture.getTexture(texture).getVulkanImage(),
                    "provider framebuffer attached an unexpected image");

            JNI.callV(GL30.GL_FRAMEBUFFER, 0, bindFramebuffer);
            flushForReadback();
            readTexture(attachedImage, readback);
            assertPixels(readback, false);
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_TEXTURE_PROBE generateBind=PASS upload=PASS width={} height={} framebuffer=PASS pixelRoundtrip=PASS",
                    WIDTH, HEIGHT);

            putPixels(source, true);
            JNI.callPV(GL11.GL_TEXTURE_2D, 0, 1, 0, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE,
                    MemoryUtil.memAddress(source), texSubImage);
            requireNoError(getError, "glTexSubImage2D");
            flushForReadback();
            readTexture(attachedImage, readback);
            assertPixels(readback, true);
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_TEXTURE_PROBE subimage=PASS unchangedPixels=PASS");

            JNI.callV(GL13.GL_TEXTURE_CUBE_MAP, texture, bindTexture);
            requireError(getError, GlCompatErrors.GL_INVALID_ENUM, "unsupported texture target");
            JNI.callV(GL11.GL_TEXTURE_2D, texture, bindTexture);
            JNI.callPV(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA8, -1, HEIGHT, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L, texImage);
            requireError(getError, GlCompatErrors.GL_INVALID_VALUE, "invalid texture dimensions");
        } finally {
            JNI.callV(GL30.GL_FRAMEBUFFER, 0, bindFramebuffer);
            flushForReadback();
            if (framebuffer != 0) {
                framebufferId.put(0, framebuffer);
                JNI.callPV(1, MemoryUtil.memAddress(framebufferId), deleteFramebuffers);
            }
            JNI.callV(GL11.GL_TEXTURE_2D, 0, bindTexture);
            if (texture != 0) {
                textureId.put(0, texture);
                JNI.callPV(1, MemoryUtil.memAddress(textureId), deleteTextures);
            }
            MemoryUtil.memFree(readback);
            MemoryUtil.memFree(source);
            MemoryUtil.memFree(query);
            MemoryUtil.memFree(framebufferId);
            MemoryUtil.memFree(textureId);
        }
    }

    private static void runBufferProbe() {
        long genBuffers = address("glGenBuffers");
        long bindBuffer = address("glBindBuffer");
        long bufferData = address("glBufferData");
        long deleteBuffers = address("glDeleteBuffers");
        long getError = address("glGetError");
        int buffer = 0;
        IntBuffer bufferId = MemoryUtil.memAllocInt(1);
        ByteBuffer source = MemoryUtil.memAlloc(16);
        try {
            for (int i = 0; i < 16; i++) {
                source.put(i, (byte) (i * 0x11));
            }
            JNI.callPV(1, MemoryUtil.memAddress(bufferId), genBuffers);
            buffer = bufferId.get(0);
            require(buffer != 0, "provider glGenBuffers returned zero");
            JNI.callV(GL15.GL_ARRAY_BUFFER, buffer, bindBuffer);
            JNI.callPPV(GL15.GL_ARRAY_BUFFER, 16L, MemoryUtil.memAddress(source), GL15.GL_STATIC_DRAW, bufferData);
            requireNoError(getError, "non-null glBufferData");
            VkGlBuffer backing = VkGlBuffer.getBuffer(buffer);
            require(backing != null && backing.getData() != null && backing.getData().capacity() == 16,
                    "non-null buffer backing allocation mismatch");
            for (int i = 0; i < 16; i++) {
                require(backing.getData().get(i) == source.get(i), "buffer byte mismatch at " + i);
            }
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_BUFFER_PROBE generateBind=PASS nonNullData=PASS byteComparison=PASS");

            JNI.callPPV(GL15.GL_ARRAY_BUFFER, 32L, 0L, GL15.GL_STATIC_DRAW, bufferData);
            requireNoError(getError, "null glBufferData allocation");
            require(backing.getData() != null && backing.getData().capacity() == 32,
                    "null buffer allocation size mismatch");
            Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_BUFFER_PROBE nullAllocation=PASS");

            JNI.callV(GL15.GL_ARRAY_BUFFER, 0, bindBuffer);
            JNI.callPPV(GL15.GL_ARRAY_BUFFER, 16L, 0L, GL15.GL_STATIC_DRAW, bufferData);
            requireError(getError, GlCompatErrors.GL_INVALID_OPERATION, "buffer data without bound buffer");
            JNI.callPPV(GL15.GL_ARRAY_BUFFER, -1L, 0L, GL15.GL_STATIC_DRAW, bufferData);
            requireError(getError, GlCompatErrors.GL_INVALID_VALUE, "negative buffer size");
        } finally {
            JNI.callV(GL15.GL_ARRAY_BUFFER, 0, bindBuffer);
            if (buffer != 0) {
                bufferId.put(0, buffer);
                JNI.callPV(1, MemoryUtil.memAddress(bufferId), deleteBuffers);
                require(VkGlBuffer.getBuffer(buffer) == null, "provider buffer delete retained backing object");
            }
            MemoryUtil.memFree(source);
            MemoryUtil.memFree(bufferId);
        }
        Initializer.LOGGER.info("VULKANMOD_GL_PROVIDER_BUFFER_PROBE delete=PASS backingReleased=PASS");
    }

    private static void readTexture(VulkanImage image, ByteBuffer destination) {
        destination.clear();
        ImageUtil.downloadTexture(image, MemoryUtil.memAddress(destination));
    }

    private static void putPixels(ByteBuffer target, boolean yellowSubimage) {
        target.clear();
        int[] pixels = yellowSubimage
                ? new int[] { 255, 255, 0, 255 }
                : new int[] { 255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 255 };
        for (int value : pixels) {
            target.put((byte) value);
        }
        target.flip();
    }

    private static void assertPixels(ByteBuffer pixels, boolean yellowSubimage) {
        int[] expected = yellowSubimage
                ? new int[] { 255, 0, 0, 255, 255, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 255 }
                : new int[] { 255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 255 };
        for (int i = 0; i < expected.length; i++) {
            require((pixels.get(i) & 0xFF) == expected[i], "texture pixel mismatch at byte " + i
                    + " expected=" + expected[i] + " actual=" + (pixels.get(i) & 0xFF));
        }
    }

    private static void flushForReadback() {
        Renderer renderer = Renderer.getInstance();
        if (renderer != null && Renderer.isRecording()) {
            renderer.flushCmds();
        }
    }

    private static long address(String name) {
        long address = GlCompatRuntime.provider().getFunctionAddress(name);
        require(address != 0L, "missing provider address: " + name);
        return address;
    }

    private static void clearError(long getError, String operation) {
        int error;
        do {
            error = JNI.callI(getError);
        } while (error != GL11.GL_NO_ERROR);
        Initializer.LOGGER.debug("Cleared pre-existing GL error before {}: {}", operation, error);
    }

    private static void requireNoError(long getError, String operation) {
        int error = JNI.callI(getError);
        require(error == GL11.GL_NO_ERROR, operation + " left GL error 0x" + Integer.toHexString(error));
    }

    private static void requireError(long getError, int expected, String operation) {
        int error = JNI.callI(getError);
        require(error == expected, operation + " expected GL error 0x" + Integer.toHexString(expected)
                + " actual=0x" + Integer.toHexString(error));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
