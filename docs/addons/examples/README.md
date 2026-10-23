# Example addon

[`ExampleAddon.java`](ExampleAddon.java) is a minimal Forge addon entrypoint.
It registers itself, logs initialization, subscribes to client-ready and
world-render events, queries the Vulkan capability, and checks a resource.
It does not draw, replace shaders, or modify renderer state.

`GpuResourcesAddon.java` demonstrates Phase 3B's render-thread availability
check, fixed-size storage buffer, opaque upload completion, safe close, and a
non-allocating RT build-input descriptor example.

`Phase3DCompositorAddon.java` demonstrates the additive Phase 3D public-only
image upload and exclusive world-source registration. It does not access
Vulkan handles, command buffers, or renderer internals.

`ExternalShaderLoaderImageExample.java` demonstrates the loader-independent
0.8 handoff: it claims exclusive loader ownership, creates an asymmetric
four-quadrant managed image through the public API, publishes it as the world
source before the hand/HUD boundary, and releases the registration and image
on shutdown. The example intentionally uses a CPU-produced image because the
0.8 public API does not expose programmable shader compilation or pass
submission; that missing capability is documented rather than implied.
