package net.vulkanmod.api.rendering;

/**
 * Stable, read-only world-render information. This API intentionally does not
 * expose Minecraft pose stacks, Vulkan command buffers, or renderer state.
 */
public interface WorldRenderContext {
    String stageId();

    float partialTick();
}
