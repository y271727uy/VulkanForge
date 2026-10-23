# Native Backend API

Phase 2.5 defines the public contract for optional native backend addons. It
provides identity, API compatibility, capabilities, lifecycle, status, and
safe failure reporting.

The contract is intentionally above JNI, C++, library loading, and any
particular native ABI. VulkanMod core remains usable with zero native
backends, and registering a backend never loads a native library.

VulkanMod owns Vulkan. Phase 2.5 does not expose Vulkan handles, command
submission, GPU resources, synchronization objects, persistent native memory,
or custom render passes.

## Pages

- getting-started.md — registering and explicitly initializing a backend.
- architecture.md — public versus addon implementation boundaries.
- lifecycle.md — states, transitions, and shutdown behavior.
- capabilities.md — extensible capability identifiers.
- versioning.md — Extension API, Native Backend API, and native ABI layers.
- threading.md — synchronous lifecycle calls and thread ownership.
- ownership.md — Vulkan, Java buffer, and backend-private ownership rules.
- compatibility.md — mapping the existing VulkanMod-Native implementation.
- error-handling.md — stable failure categories.
- native-bridge.md — JNI and C++ placement inside an addon.
- future-api.md — deliberately deferred specialized services.
