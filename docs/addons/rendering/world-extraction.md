# World extraction boundary

ChunkInfo, EntityInfo, and BlockMaterialInfo are read-only metadata contracts
intended to give future extraction adapters a stable vocabulary. Phase 2 only
supplies the safe player/world metadata available in FrameContext; it does not
enumerate visible chunks or entities and does not build GPU structures.

Specifically, Phase 2 does not create BLAS, TLAS, acceleration structures,
storage buffers, or material GPU records. Addons must not reach into
net.vulkanmod.render, net.vulkanmod.vulkan, or net.vulkanmod.internal.

