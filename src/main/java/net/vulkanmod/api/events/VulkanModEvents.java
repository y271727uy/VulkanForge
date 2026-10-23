package net.vulkanmod.api.events;

/** Supported event categories exposed by the first API version. */
public interface VulkanModEvents {
    ClientEvents client();

    WorldRenderEvents worldRender();

    /** Resource reload notifications; unavailable on legacy context implementations. */
    default ResourceReloadEvents resourceReload() {
        return ResourceReloadEvents.unavailable();
    }
}
