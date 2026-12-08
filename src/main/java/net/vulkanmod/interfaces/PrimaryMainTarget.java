package net.vulkanmod.interfaces;

import com.mojang.blaze3d.pipeline.RenderTarget;

/**
 * Marks the one {@code MainTarget} Minecraft itself owns, which VulkanMod backs with the swapchain main pass.
 * Mods also construct their own {@code MainTarget}s as private offscreen canvases (e.g. WATUT); those are ordinary
 * offscreen targets, so "is the main pass" must never be decided by {@code instanceof MainTarget}.
 */
public interface PrimaryMainTarget {
    boolean vulkanmod$isPrimaryMain();

    void vulkanmod$markPrimaryMain();

    static boolean isPrimary(RenderTarget target) {
        return target instanceof PrimaryMainTarget marked && marked.vulkanmod$isPrimaryMain();
    }
}
