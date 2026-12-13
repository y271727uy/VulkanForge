/**
 * Backend-neutral GPU API: one call site, two engines (OpenGL and Vulkan).
 * <p>
 * Shaped after Minecraft 26.1's blaze3d device API (device, command encoder, render pass, immutable pipeline
 * description), written for 1.20.1. The public classes here are thin facades that validate usage and forward to a
 * {@link net.vulkanmod.gpu.blaze3d.backend backend}; the backend is picked once per launch from the cold backend switch.
 * <p>
 * Implementation only. Addons use the public, experimental API in {@code net.vulkanmod.api.gpu}: the facade
 * {@code api.gpu.device.VulkanGpu}, the interfaces these classes implement and the shared value types.
 * <p>
 * First stage: pipelines name an existing vanilla/modded core shader program instead of carrying shader sources,
 * render passes draw into the currently bound framebuffer, and uniforms come from vanilla's RenderSystem state.
 */
package net.vulkanmod.gpu.blaze3d;
