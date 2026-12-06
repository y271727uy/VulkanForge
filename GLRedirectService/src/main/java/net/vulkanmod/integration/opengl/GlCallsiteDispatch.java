package net.vulkanmod.integration.opengl;

import com.mojang.blaze3d.systems.RenderSystem;
import net.vulkanmod.vulkan.Renderer;
import net.vulkanmod.vulkan.VRenderSystem;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Java entry points used by the Forge GL call-site coremod. */
public final class GlCallsiteDispatch {
    private static final Logger LOGGER = LogManager.getLogger("VulkanModGLRedirect");
    private static final Set<String> REPORTED_FAULTS = ConcurrentHashMap.newKeySet();

    private GlCallsiteDispatch() {
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        if (canDispatch()) {
            try {
                GlCompatFunctions.bindFramebuffer(target, framebuffer);
            } catch (RuntimeException e) {
                recordFault("glBindFramebuffer", e);
            }
        }
    }

    public static int glCheckFramebufferStatus(int target) {
        if (canDispatch()) {
            try {
                return GlCompatFunctions.checkFramebufferStatus(target);
            } catch (RuntimeException e) {
                recordFault("glCheckFramebufferStatus", e);
            }
        }
        return 0;
    }

    private static boolean canDispatch() {
        if (!RenderSystem.isOnRenderThread()) {
            var provider = GlCompatRuntime.provider();
            if (provider != null) {
                provider.diagnostics().wrongThreadCall();
                provider.diagnostics().recordThreadError(GlCompatErrors.GL_INVALID_OPERATION);
            }
            return false;
        }
        if (Renderer.getInstance() == null) {
            VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
            return false;
        }
        return true;
    }

    private static void recordFault(String function, RuntimeException exception) {
        if (REPORTED_FAULTS.add(function)) {
            LOGGER.error("VULKANMOD_GL_REDIRECT dispatch failed in {}", function, exception);
        }
        VRenderSystem.getCompatState().errors().record(GlCompatErrors.GL_INVALID_OPERATION);
    }
}
