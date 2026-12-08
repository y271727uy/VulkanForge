# GL 3.3 core milestones and delivery gates

This is a multi-phase compatibility project. Phase 1 is still in progress. A mapped entry point is not implementation completion, and passing offline tests is not GPU acceptance. The [ledger](GL33_LEDGER.md) and its [JSON](GL33_LEDGER.json) are the shared accounting surface for every phase; the [baseline](GL33_BASELINE.md) uses the same semantic audit vocabulary.

## Milestone sequence

| Milestone | Deliverable and completion gate |
|---|---|
| 0 — Reproducible accounting | Enumerate actual LWJGL 3.3.1 core class signatures; audit each function separately from mappings; classify implementation limits against cited GL 3.3 text; reproducible baseline/current totals and family comparisons. |
| 1 — Buffers | Range/explicit-flush/copy/query/object semantics, all relevant GL15C ABI forms and shared provider semantics; CPU authoritative store, state ownership and error cases tested. Deferred texture-buffer/TF targets stay limited. |
| 2 — Sampler objects | Complete object/parameter ABI and state, immutable Vulkan description/cache, per-unit override used by custom and MC draws, explicit rejection before submission for unrepresentable states. |
| 3 — Texture targets | Real array/cube/3D storage, upload/copy/read/query, sampler type/view matching, parameters and compressed formats backed by actual device support; no target silently treated as 2D. |
| 4 — MRT and clears | At least eight color attachment slots, sparse output routing, FBO-owned read/draw buffers, per-index masks/enables, typed clear, real layer attachment metadata, MSAA renderbuffers and blit resolve. |
| 5 — Programs and uniforms | Complete listed setters/getters/lifecycle and active resource queries from real shaderc/SPIR-V/link data; correct fragment-output locations and relink behavior. |
| 6 — Attribute constants and state | Context-owned constants with full ABI, shared typed/indexed query source, small raster/sample/primitive state actually reflected in backend execution or honestly limited. |
| 7 — Phase-one acceptance | All offline suites plus offline compile/service jar pass; reproducible ledger, per-class coverage comparison, limitation report and GPU-only checklist. Anything unfinished remains explicit. |

Every implementation batch must return to passing complete regression suites before moving into the next integration batch. Work can be prepared in disjoint files in parallel, but shared adapters, mappings and renderer hooks must be integrated and verified together. No automatic git commit is implied by a milestone.

The structural priorities are sampler objects, texture targets and MRT because their absence blocks broad GL 3.3 usage and requires common backend changes. Geometry shaders and transform feedback belong to phase two because they alter shader-stage interfaces and pipeline structure. Accounting is first so error-only mapped entry points cannot masquerade as progress.

## Stop after phase one

The user explicitly excludes all later-phase implementation and preparation. After this phase's acceptance, work stops. No estimates, implementation ordering, preparatory scaffolding or further automatic work are authorized here for 1D/rectangle/multisample textures, texture buffers, query objects, conditional rendering, geometry shaders, transform feedback, dual-source blending or MultiDraw. Their ledger gaps remain visible; they are not part of this delivery's claimed completeness.

## Declaration gate and invariants

`GlCompatCapabilities.SUPPORTED` remains empty. Compatibility version strings remain at their existing values. Finishing a batch, increasing mappings or observing a positive coverage delta never authorizes a capability flip. No mod-specific adapters, blacklist changes, game startup, dependency downloads or Gradle cache relocation are part of this work.

## GPU/game verification still required

- Actual sampler filtering, LOD/bias/compare/border output, parameter mutation and unit override on both custom-program and MC paths.
- Array/cube/3D view and subresource behavior, shadow/integer type matching, compressed upload and truthful format/size limits.
- Sparse/eight-output MRT, typed clear/masks, layer/face/depth-stencil attachment correctness, multisample resolve and read-buffer selection.
- Real shader executable/reflection agreement, vertex constant conversion and draw results across supported topology/state combinations.
- Vulkan validation-layer checks, pending command/resource lifetime and transitions after deletion/reallocation; texture/FBO and rendering regression checks on MC.
- Device-dependent implementation-limit values and optional-feature rejection. A source expression or host-side Vk struct assertion cannot establish these results.

This project does not start the game for any of the checks above. GPU and game acceptance remain explicitly outstanding until performed separately.
