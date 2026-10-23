package net.vulkanmod.api.events;

/** Read-only notification that the VulkanMod client API is ready. */
public record ClientReadyEvent(String apiVersion) {
}
