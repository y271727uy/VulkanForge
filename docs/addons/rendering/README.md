# Rendering extension API

The Phase 2 rendering API prepares VulkanMod for advanced addons such as
VulkanVisuals, VulkanRT, custom post-processing, overlays, and GPU effects.
It does not modify the renderer. VulkanMod remains the owner of rendering
order, resources, synchronization, and submission; addons are guests that
observe safe adapters.

The current API version is 1.9.0. Render-stage callbacks remain read-only; the controlled
world compositor is a separate service:

    context.render().registerStage(RenderStage.AFTER_WORLD, event -> {
        // Observe the current frame. Do not draw or mutate renderer state.
    });

No render hook is installed until an addon registers a stage callback. With no
addon callback, there is no render-stage dispatch path.

`FINAL_COMPOSITE` is the one real VulkanMod world-finalization notification. It
is delivered after the core compositor and before first-person/UI overlays;
the callback remains observational and cannot record GPU commands.

## Pages

- stages.md — stable stages and their current Forge mappings.
- frame-context.md — frame, camera, world, target, and capability snapshots.
- reloads.md — resource reload completion notifications.
- world-extraction.md — metadata-only extraction interfaces reserved for future consumers.
- advanced-vulkan.md — safe device and capability queries with no native handles.
- roadmap.md — explicitly deferred GPU and ray-tracing phases.
