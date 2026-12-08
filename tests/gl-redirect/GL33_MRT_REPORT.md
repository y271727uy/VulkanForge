# GL 3.3 phase one — MRT, clear and multisample renderbuffer checkpoint

MRT batch verification passed. This is **not** full phase-one or GL3.3 acceptance: programs/uniform reflection, current vertex constants, complete state queries and small state are the next batch. Capability/version declarations remain unchanged. No game/GPU was run and no dependency was downloaded.

## Implemented production flow

[VkGlFramebuffer](../../src/main/java/net/vulkanmod/gl/VkGlFramebuffer.java) stores eight color slots, independent depth/stencil, FBO-owned draw/read routes, real texture mip/face/layer/layered metadata and object identities. Reserved names become objects on first bind; invalid core names generate errors. READ target mutation changes the read object, not the draw object. Default read FBO0 uses the actual default target rather than the nonzero draw FBO.

[GlFramebufferPlan](../../src/main/java/net/vulkanmod/integration/opengl/GlFramebufferPlan.java) separates physical attachment indices from output locations. Sparse routes preserve middle holes, while only trailing NONE locations are removed from Vulkan output arrays. Different attachment dimensions use the legal intersection rather than the obsolete EXT equal-dimensions rule. Whole-layered attachments retain full views/layers; ordinary no-geometry draws use layer0, clears cover supported full layer ranges, and read/blit select layer0.

[Framebuffer](../../src/main/java/net/vulkanmod/vulkan/framebuffer/Framebuffer.java), [RenderPass](../../src/main/java/net/vulkanmod/vulkan/framebuffer/RenderPass.java), [GraphicsPipeline](../../src/main/java/net/vulkanmod/vulkan/shader/GraphicsPipeline.java), [PipelineState](../../src/main/java/net/vulkanmod/vulkan/shader/PipelineState.java) and [ColorBlendAttachmentState](../../src/main/java/net/vulkanmod/vulkan/shader/ColorBlendAttachmentState.java) consume that plan for real views, routing, samples and immutable blend/mask cache keys. Legacy and dynamic rendering use the same location ordering. Unsupported independent blend combinations are checked on cache hits too and reject before a pipeline0 bind.

[GlCompatState](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatState.java) owns indexed blend enables/masks. Global setters update all indices; indexed setters update one. [DrawState](../../src/main/java/net/vulkanmod/vulkan/DrawState.java) and [RenderStateSnapshot](../../src/main/java/net/vulkanmod/integration/render/RenderStateSnapshot.java) capture and restore immutable complete indexed state, including derived builder overrides and index0 aliases. Device setup sets the actual output capacity to min(8, maxColorAttachments); storing eight slots never fabricates device capacity.

[GlClearPlan](../../src/main/java/net/vulkanmod/integration/opengl/GlClearPlan.java) and Renderer execute real typed clear values, routing, masks/no-ops, scissor and validated VkClearRect coordinates/layers. Generic glClear preflights all active color locations plus depth/stencil before execution. Existing direct MC VRenderSystem clear is retained separately.

[VkGlRenderbuffer](../../src/main/java/net/vulkanmod/gl/VkGlRenderbuffer.java), [VulkanImage](../../src/main/java/net/vulkanmod/vulkan/texture/VulkanImage.java), [MemoryManager](../../src/main/java/net/vulkanmod/vulkan/memory/MemoryManager.java) and [ImageSubresourcePlan](../../src/main/java/net/vulkanmod/vulkan/texture/ImageSubresourcePlan.java) propagate actual supported sample counts through allocation, render pass and pipeline. Existing callers default to one Vulkan sample. [GlBlitPlan](../../src/main/java/net/vulkanmod/integration/opengl/GlBlitPlan.java), [ImageBlitPlan](../../src/main/java/net/vulkanmod/vulkan/texture/ImageBlitPlan.java) and [ImageUtil](../../src/main/java/net/vulkanmod/vulkan/texture/ImageUtil.java) execute true copy, scale/flip blit and multisample-color resolve with exact mip/layer/aspect metadata, barriers, checked submissions and waits.

[GlFragmentOutputReflection](../../src/main/java/net/vulkanmod/integration/opengl/shader/GlFragmentOutputReflection.java), compiler/store/runtime implement real linked multiple outputs and bind/query locations. Activity follows actual SPIR-V writes and pointer origins, not merely an Output declaration. Final Location/Index/type/array metadata is checked after explicit legal GLSL location, API binding and automatic allocation priority. [GlFragmentOutputLimits](../../src/main/java/net/vulkanmod/integration/opengl/shader/GlFragmentOutputLimits.java) checks the actual output occupancy against physical limits before a draw. Geometry and dual-source output index remain deferred.

## Deletion and synchronization corrections

The [specification notes](GL33_SPEC_NOTES.md) cite original GL3.3 deletion rules: current draw/read FBOs detach the deleted texture/renderbuffer; unbound FBOs retain the underlying object. References now capture the actual typed owner, avoiding name-reuse metadata corruption and avoiding accidental detach of another borrowed name sharing the same Vulkan image. Synchronization captures the binding scope before frame flush resets it. Deleted FBO bindings restore to default rather than rebinding an invalid name. Failed waits preserve names, bindings and references.

Texture copy now consumes [the selected read attachment](../../src/main/java/net/vulkanmod/gl/VkGlTexture.java), retaining source mip, array layer or 3D Z slice and selected extent. A multisample read source cannot silently enter a single-sample texture copy. Existing default MC builder behavior remains separate from compatibility-plan builders.

## Limits (all new whole API families remain limited)

- Partial color/stencil masked clears need an actual masked clear shader and are refused rather than clearing disabled components. Ordinary float clear-color to integer attachments remains a separate limitation; typed integer clear paths preserve their values.
- Layered clear ranges larger than the framebuffer's minimum layer count require a separate attachment pass; this corner is explicitly rejected rather than truncated to layer0.
- Same-image/same-mip overlapping attachment ranges are GL-complete but backend-limited. Native creation/draw rejects them without dropping attachments or falsifying GL completeness. Different mips or disjoint layers are permitted.
- Legacy Vulkan separate depth/stencil attachment storage remains backend-limited; dynamic rendering and supported shared storage have explicit descriptions.
- Depth/stencil resolve, 1→N replication, multisample scaling/relative flipping and cross-2D/3D scale/flip remain refused. Exact unsupported clipping/scissor cases are not silently approximated.
- ClearBuffer typed conversions that the original GL3.3 PDF defines as undefined are refused without reading native pointers and without inventing a specification error. See the version-specific note; newer reference-page rules are not silently substituted.
- Shader output support is 32-bit float/int/uint scalars/vectors and one-dimensional arrays; matrix/struct/non32-bit outputs and dual-source output index are refused.
- Device feature/format/sample/independent-blend limits remain actual runtime constraints. MAX_DRAW_BUFFERS is min(8, device capability), MAX_COLOR_ATTACHMENTS is eight object slots, and per-format samples are checked at allocation. No actual GPU minimum compliance is claimed.
- Existing texture format/default-object/mipmap/sampler-array limits remain. There are no new per-mod adaptations.

## Final verification

| Suite | Assertions |
|---|---:|
| JS / dispatch / service | 1701 / 14352 / 802 |
| buffer/UBO | 684 |
| texture state / object / real runtime / wrappers | 95 / 75 / 168 / 2200 |
| indexed blend/mask state / real scope restore | 93 / 90 |
| FBO/clear/blit plans | 138 |
| compiled production blend helper mode | 148 |
| actual MSAA/blit structures | 82 |
| image transfer/view/block structures | 325 |
| real FBO/RBO objects / Java helper | 221 / 45 |
| real completion ordering/restore | 151 |
| sampler object / pointer / Vk sampler | 130 / 49 / 174 |
| selector / target compatibility / draw gate | 73 / 627 / 77 |
| std140 / VAO / sync / native sync ABI | 63 / 715 / 107 / 54 |
| native draw runtime | 120 |
| real shaderc | 547 |

[Complete redirect](../../build/gl33-mrt-batch/redirect-final.log) and [real shaderc](../../build/gl33-mrt-batch/program-final.log) exited **0**. [Final offline compile and service jar rerun](../../build/gl33-mrt-batch/compile-final-rerun.log) exited **0**. The first final compile failed on a missing VRenderSystem import in the registry; the import was fixed and the identical command rerun. [The failure log](../../build/gl33-mrt-batch/compile-final.log) is retained, not counted as success. Commands use the established D-drive Gradle home, --offline, and native cmd exit-code capture.

The compiled production blend helper test uses final build/classes/java/main plus the host-plan suite; no GPU or PipelineState outer initialization is required. Existing GUI tests also pass after scope changes (19 regressions /33 boundary checks /117 trace events).

All448 service mappings include actual jar ABI audits for70 buffer,40 sampler,127 texture and63 MRT-related signatures. Java mapping coverage does not constitute provider-specific libffi callback or GPU execution acceptance.

## Ledger and next work

Current same-vocabulary accounting:20 implemented /177 limited /192 missing, with426/904 core signatures mapped. Baseline:17/102/270 and186/904. MRT adds23 missing→limited function names, with no new implementation claim for an entire unrestricted FBO family. [The per-class coverage report](GL33_COVERAGE.md) gives76 convertible /12 incomplete out of the same88 candidates (baseline72/16); all class changes are listed explicitly.

Program/uniform completion and reflection, current vertex constants, shared typed/indexed queries and small state remain active work. Four existing static UBO limits remain below the complete GL3.3 minimum. Actual MRT pixels, clear scissor/layers, MSAA resolve, optional features, transitions/resource retirement and MC rendering/performance still require the [GPU/game checklist](GL33_MILESTONES.md). The full phase-one objective is not complete.
