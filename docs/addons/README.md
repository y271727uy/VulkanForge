# VulkanMod addon development

> **If you want to create a VulkanMod addon, start here.**

This guide describes the supported public extension API for VulkanMod Forge
1.20.1. The public namespace is `net.vulkanmod.api.*`. Addons should depend on
that namespace only; renderer, Vulkan implementation, mixin, and Minecraft
internals are not addon APIs.

## What this API provides

- `VulkanExtension` with a deliberately small initialize/shutdown lifecycle.
- `ExtensionContext` as the single entry point for logging, status queries,
  capabilities, resources, configuration paths, and events.
- Read-only Vulkan/device status through `VulkanAccess`.
- A Vulkan capability query for the implementation currently supported by
  VulkanMod.
- Client-ready, resource-reload, and opt-in render-stage notifications.
- Read-only frame, camera, world, target, and advanced device adapters.
- Declarative optional device requirements through Forge `modproperties`, with
  runtime-only capability/status observation after device creation.
- Optional Native Backend API access with explicit lifecycle and no native
  dependency in VulkanMod core.
- Owner-bound, fixed-size managed GPU buffers with core-managed upload
  completion and deferred destruction.
- Owner-bound, fixed-size managed RGBA8 images and a controlled world
  compositor that preserves hand and GUI overlays.
- Owner-bound standard Vulkan-native 2D HUD/screen overlays with instanced
  batches, rectangular scissoring, and asynchronous image-region uploads.
- Addon resource lookup and an addon-owned configuration directory.
- Immutable accepted 16x16 chunk surface snapshots for semantic terrain addons.

The current API version is **1.9.0**. API 1.9 adds the loader-independent
`shaderLoader()` ownership handoff for independent shader-loader addons. API
1.7 stabilizes the standard 2D
overlay instance layout with GPU rotation/pivot support. The API still does not
expose native Vulkan handles, command buffers, synchronization objects, memory
managers, shader compilation/dispatch, programmable pass insertion, G-buffer
or depth targets, shader replacement, or arbitrary command recording. The
shader-loader handoff is limited to owner-scoped managed-image composition and
render observation; those boundaries are intentional.

API 1.8 adds the optional `TerrainSurfaceAccess` service. It publishes semantic
surface data only after accepted Vulkan terrain builds; map tiles, colors,
persistence, and map UI remain separate addon responsibilities.

## Minimal workflow

1. Create a normal Forge 1.20.1 mod project.
2. Add the VulkanMod JAR as a compile-time dependency and declare a mandatory
   `vulkanmod` dependency in your `mods.toml`.
3. Implement `VulkanExtension`.
4. If the addon needs optional Vulkan device capabilities, declare them in
   `META-INF/mods.toml` using the documented `modproperties` table before
   registering the Java extension.
5. Register the extension from your addon `@Mod` constructor with
   `VulkanModAPI.register(...)`.
6. Use the supplied `ExtensionContext` to subscribe to events and query
   capabilities.
7. Build the addon and test it with VulkanMod installed in a normal Forge
   client.

See [getting-started.md](getting-started.md) for the complete copy-pasteable
example and [project-setup.md](project-setup.md) for dependency setup.

## Public versus internal code

Use imports beginning with `net.vulkanmod.api`. Do not import
`net.vulkanmod.vulkan`, `net.vulkanmod.render`, `net.vulkanmod.mixin`, or
`net.vulkanmod.internal`. Those packages can change without API compatibility
guarantees.

## Documentation map

- [getting-started.md](getting-started.md) — first addon and registration.
- [project-setup.md](project-setup.md) — Forge project and dependency setup.
- [extension-lifecycle.md](extension-lifecycle.md) — initialization and shutdown.
- [extension-context.md](extension-context.md) — services available from context.
- [events.md](events.md) — client-ready and world-render events.
- [rendering.md](rendering.md) — current rendering boundary.
- [rendering/README.md](rendering/README.md) — Phase 2 rendering API.
- [native-backend/README.md](native-backend/README.md) — Phase 2.5 Native Backend API.
- [device-negotiation.md](device-negotiation.md) — Phase 3A optional Vulkan device requirements and capability results.
- [gpu-resources.md](gpu-resources.md) — Phase 3B managed fixed-size GPU buffers.
- [overlay-rendering.md](overlay-rendering.md) — Phase 1 standard 2D HUD/screen batches.
- [terrain-surface.md](terrain-surface.md) — API 1.8 accepted semantic terrain surfaces.
- [compositor.md](compositor.md) — Phase 3D managed images and world replacement.
- [shader-loader.md](shader-loader.md) — independent shader-loader ownership and lifecycle.
- [coordinates.md](coordinates.md) — loader-independent orientation and upload contract.
- [../releases/VULKANMOD_0_8_RELEASE_NOTES.md](../releases/VULKANMOD_0_8_RELEASE_NOTES.md) — 0.8 scope and limitations.
- [../releases/VULKANMOD_0_8_VALIDATION_MATRIX.md](../releases/VULKANMOD_0_8_VALIDATION_MATRIX.md) — release evidence and gate status.
- [vulkan-access.md](vulkan-access.md) — safe Vulkan status access.
- [resources.md](resources.md) — resource lookup.
- [capabilities.md](capabilities.md) — supported capability queries.
- [compatibility.md](compatibility.md) — compatibility expectations.
- [api-versioning.md](api-versioning.md) — API version rules.
- [troubleshooting.md](troubleshooting.md) — common setup failures.
- [examples/ExampleAddon.java](examples/ExampleAddon.java) — complete minimal addon.
- [examples/OverlayAddon.java](examples/OverlayAddon.java) — stage observation without drawing.
- [examples/FrameCounterAddon.java](examples/FrameCounterAddon.java) — frame callback counting.
- [examples/CameraLoggerAddon.java](examples/CameraLoggerAddon.java) — camera snapshot logging.
- [examples/NativeBackendAddon.java](examples/NativeBackendAddon.java) — native backend contract mock.
- [examples/GpuResourcesAddon.java](examples/GpuResourcesAddon.java) — managed buffer lifecycle and capability-gated descriptor example.
