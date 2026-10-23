# Future API considerations

The following are deliberately not part of Phase 2.5:

- Native Terrain API.
- Native Mesh API.
- Native Compute API.
- Native profiling service.
- GPU resource ownership.
- Persistent native memory handles.
- Raw Vulkan handles.
- Command-buffer submission.
- Custom Vulkan render passes.
- Native Vulkan integration.
- VulkanRT or ray-tracing services.

Each future service needs its own immutable inputs, ownership, threading,
lifetime, capability, error, and versioning contract. None should be added to
NativeBackend as a large catch-all service interface.
