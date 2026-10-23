# Capabilities

Capabilities are immutable lowercase identifiers, for example:

    simd.sse4_2
    simd.avx
    simd.avx2
    simd.avx512f
    simd.neon

The identifier set is extensible without changing the Java enum surface.
Unknown identifiers are safe to ignore. A capability means the backend
actually provides that high-level facility; it does not grant Vulkan access.

The existing VulkanMod-Native capability bitmask maps naturally to the SIMD
identifiers above. Its compressed terrain packing is an implementation
workload, not a Phase 2.5 service. A future Native Terrain API may define the
input, output, buffer, and threading contract separately.

Phase 2.5 deliberately does not define ray tracing, GPU memory, Vulkan command
submission, native render passes, or persistent native allocations as
capabilities.
