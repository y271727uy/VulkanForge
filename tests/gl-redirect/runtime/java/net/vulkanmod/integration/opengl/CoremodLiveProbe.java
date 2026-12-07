package net.vulkanmod.integration.opengl;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.vulkanmod.backend.BackendSelection;
import net.vulkanmod.gl.VkGlFramebuffer;
import net.vulkanmod.gl.VkGlTexture;
import net.vulkanmod.integration.render.RenderStateSnapshot;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import net.vulkanmod.vulkan.texture.VTextureSelector;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Opt-in development source-set driver. This is NOT LDLib integration or an image-correctness test. */
@Mod.EventBusSubscriber(modid = "vulkanmod", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CoremodLiveProbe {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirectProbe");
    private static final String FIXTURE = "dev.vulkanforge.fixture.GlRedirectFboCalls";
    private static boolean attempted;

    private CoremodLiveProbe() { }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || attempted || !Boolean.getBoolean("vulkanmod.coremodActiveProbe")) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof TitleScreen) || minecraft.getOverlay() != null || minecraft.level != null
                || !RenderSystem.isOnRenderThread() || Renderer.getInstance() == null
                || Renderer.getInstance().isRecreatingSwapChain()) return;
        attempted = true;
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("timestamp", Instant.now().toString());
        evidence.put("fixture", FIXTURE);
        evidence.put("scope", "real_forge_callsite_and_vulkan_backed_fbo_not_ldlib_or_visual_coverage");
        evidence.put("worldLoaded", false);
        Throwable failure = null;
        try {
            require(BackendSelection.isVulkan(), "Vulkan backend required");
            require(Boolean.getBoolean("vulkanmod.glRedirect.resolved")
                    && Boolean.getBoolean("vulkanmod.glRedirect.client")
                    && Boolean.getBoolean("vulkanmod.glRedirect.vulkanBackend"), "launch state is not resolved Vulkan client");
            run(evidence);
        } catch (Throwable throwable) {
            failure = throwable;
            evidence.put("error", throwable.toString());
            LOGGER.error("COREMOD_LIVE_PROBE_FAIL evidence={}", evidence, throwable);
        }
        evidence.put("pass", failure == null);
        Path output = minecraft.gameDirectory.toPath().resolve("coremod-live-probe.json");
        try {
            Files.createDirectories(output.getParent());
            Path temporary = output.resolveSibling("coremod-live-probe.json.tmp");
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(evidence));
            try {
                Files.move(temporary, output, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, output, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception writeFailure) {
            LOGGER.error("COREMOD_LIVE_PROBE_FAIL evidence-write path={}", output, writeFailure);
            return;
        }
        if (failure == null) LOGGER.info("COREMOD_LIVE_PROBE_PASS evidence={} path={}", evidence, output);
        // No automatic world load, game exit, retries or fallback to a manual dispatch call.
    }

    private static void run(Map<String, Object> evidence) throws Throwable {
        var state = VRenderSystem.getCompatState();
        var saved = RenderStateSnapshot.capture();
        var textures = VkGlTexture.captureTextureState();
        var selector0 = VTextureSelector.captureBinding(0);
        var selector1 = VTextureSelector.captureBinding(1);
        var selector2 = VTextureSelector.captureBinding(2);
        var renderer = Renderer.getInstance();
        var pipeline = renderer.getBoundPipeline();
        int draw = state.drawFramebuffer();
        int read = state.readFramebuffer();
        float red = state.clearColorRed(), green = state.clearColorGreen();
        float blue = state.clearColorBlue(), alpha = state.clearColorAlpha();
        double depth = state.clearDepth();
        int stencil = state.clearStencil();
        TextureTarget target = null;
        Throwable failure = null;
        evidence.put("recordingAtEntry", Renderer.isRecording());
        evidence.put("savedDrawFramebuffer", draw);
        evidence.put("savedReadFramebuffer", read);
        try {
            VkGlTexture.activeTexture(GL13.GL_TEXTURE0);
            target = new TextureTarget(16, 16, false, Minecraft.ON_OSX);
            require(target.frameBufferId > 0, "target does not have a real nonzero FBO identity");
            VkGlTexture color = VkGlTexture.getTexture(target.getColorTextureId());
            require(color != null && color.getVulkanImage() != null, "target color has no Vulkan image");
            require(VkGlFramebuffer.getFramebuffer(target.frameBufferId) != null, "target FBO not registered");
            evidence.put("framebuffer", target.frameBufferId);
            evidence.put("colorTexture", target.getColorTextureId());
            evidence.put("size", "16x16");
            evidence.put("realVulkanImage", true);

            // Load only now: the target must not be requested before the final cold-switch publication.
            var method = Class.forName(FIXTURE, true, CoremodLiveProbe.class.getClassLoader())
                    .getMethod("run", int.class, int.class);
            int restoreRead = state.readFramebuffer();
            var bindBefore = GlCallsiteDispatch.diagnostics("glBindFramebuffer");
            var statusBefore = GlCallsiteDispatch.diagnostics("glCheckFramebufferStatus");
            int[] results;
            try {
                results = (int[]) method.invoke(null, target.frameBufferId, restoreRead);
            } catch (InvocationTargetException wrapped) {
                throw wrapped.getCause();
            }
            var bindAfter = GlCallsiteDispatch.diagnostics("glBindFramebuffer");
            var statusAfter = GlCallsiteDispatch.diagnostics("glCheckFramebufferStatus");
            evidence.put("bindDelta", delta(bindBefore, bindAfter));
            evidence.put("statusDelta", delta(statusBefore, statusAfter));
            evidence.put("gl30Status", results[0]);
            evidence.put("gl30cStatus", results[1]);
            exact(bindBefore, bindAfter, 3, "bind");
            exact(statusBefore, statusAfter, 2, "status");
            require(results[0] == GL30.GL_FRAMEBUFFER_COMPLETE && results[1] == GL30.GL_FRAMEBUFFER_COMPLETE,
                    "real attached framebuffer was not complete");
            require(state.readFramebuffer() == restoreRead, "fixture did not restore READ framebuffer");
        } catch (Throwable throwable) {
            failure = throwable;
        } finally {
            final TextureTarget allocated = target;
            failure = cleanup(failure, () -> VkGlFramebuffer.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read));
            failure = cleanup(failure, () -> VkGlFramebuffer.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw));
            if (allocated != null) failure = cleanup(failure, allocated::destroyBuffers);
            failure = cleanup(failure, () -> VRenderSystem.setClearColor(red, green, blue, alpha));
            failure = cleanup(failure, () -> VRenderSystem.clearDepth(depth));
            failure = cleanup(failure, () -> VRenderSystem.clearStencil(stencil));
            failure = cleanup(failure, saved::restore);
            failure = cleanup(failure, textures::restore);
            failure = cleanup(failure, () -> selector0.restore(0));
            failure = cleanup(failure, () -> selector1.restore(1));
            failure = cleanup(failure, () -> selector2.restore(2));
            failure = cleanup(failure, () -> renderer.restoreGraphicsPipeline(pipeline));
        }
        if (failure != null) throw failure;
        require(state.readFramebuffer() == read && state.drawFramebuffer() == draw, "FBO restoration mismatch");
        require(saved.state().equals(RenderStateSnapshot.capture().state()), "draw-state restoration mismatch");
        require(textures.equals(VkGlTexture.captureTextureState()), "texture-state restoration mismatch");
        require(selector0.equals(VTextureSelector.captureBinding(0))
                && selector1.equals(VTextureSelector.captureBinding(1))
                && selector2.equals(VTextureSelector.captureBinding(2)), "texture-selector restoration mismatch");
        require(renderer.getBoundPipeline() == pipeline, "pipeline restoration mismatch");
        evidence.put("restoredAndCleaned", true);
    }

    private static Throwable cleanup(Throwable previous, Runnable operation) {
        try { operation.run(); }
        catch (Throwable failure) {
            if (previous == null) return failure;
            previous.addSuppressed(failure);
        }
        return previous;
    }

    private static Map<String, Long> delta(GlCallsiteDispatch.Snapshot before, GlCallsiteDispatch.Snapshot after) {
        return Map.of("entered", after.entered() - before.entered(),
                "delegatedReturned", after.delegatedReturned() - before.delegatedReturned(),
                "wrongThread", after.wrongThread() - before.wrongThread(),
                "rendererNotReady", after.rendererNotReady() - before.rendererNotReady(),
                "faults", after.faults() - before.faults());
    }

    private static void exact(GlCallsiteDispatch.Snapshot before, GlCallsiteDispatch.Snapshot after, long count, String function) {
        var change = delta(before, after);
        require(change.get("entered") == count && change.get("delegatedReturned") == count
                && change.get("wrongThread") == 0 && change.get("rendererNotReady") == 0 && change.get("faults") == 0,
                function + " dispatch delta mismatch: " + change);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
