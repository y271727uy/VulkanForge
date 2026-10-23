# Deferred roadmap

The following phases are design notes only:

## Phase 3B — Managed GPU resources

Fixed-size owner-bound GPU buffers, controlled uploads, opaque completion
tokens, capability gating, and core-owned deferred destruction are implemented
in the additive 1.2.0 API. Images, command recording, acceleration structures,
and scene extraction remain deferred.

## Phase 3C — Scene & Chunk Extraction

Define a core-owned extraction contract for scene data without exposing raw
Vulkan handles or general command recording.

## Phase 4 — Custom render passes

Define pass scheduling and target transitions while keeping the core renderer
as owner. No custom pass insertion or post-processing API is implemented in
Phase 2.

## Phase 5 — VulkanRT addon

Build a separate addon around explicit chunk extraction, materials,
acceleration structures, ray tracing, and denoising contracts. Phase 2
contains no ray-tracing code.
