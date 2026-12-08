# GL 3.3 phase one — texture-target batch checkpoint

This batch extends the passing accounting/buffer/sampler checkpoint. It is **not complete GL3.3 conformance or full phase-one acceptance**. MRT and the remaining families continue separately. No game or GPU was run; capability/version declarations remain unchanged.

## Implemented paths

- Shared texture names now distinguish reservation and first binding, fix the target on creation, and store context bindings per GL unit and per 2D/array/cube/3D target. The MC object map is reused.
- Generic GL calls support real 2D array layers, six cube faces and 3D depth, including image/subimage, checked readback, same-format framebuffer copy, texture parameters and level queries. Byte packing includes row alignment, image height, skip images and checked PBO offsets. Non-2D operations preserve unrelated MC 2D selector state.
- Effective sampler state selects real typed views with base/max mip ranges and swizzle. Optimized SPIR-V proves activity, image dimension/array/depth/numeric type and shader stages for fifteen real sampler types. There is no invented sampler3DShadow.
- Compressed image operations use exact block bytes. A format is listed only when its mapping, enabled logical-device BC/ETC2 feature and actual image-format support agree. No CPU decoder or unsupported-format substitution exists.
- Image allocation/view/transfer descriptions distinguish array layers from volume depth. Views are image-owned, cached and retired with the image. Staging copies own caller data before returning; copy/download operations validate synchronization and restore legal layouts.
- Shared completion boundaries submit pending image uploads before waiting and before copying, reading or retiring replaced/deleted images. Renderer-not-yet-created completion uses an existing device/graphics queue rather than pretending a wait on unsubmitted commands is sufficient.

The exact generic implementation lives in [VkGlTexture](../../src/main/java/net/vulkanmod/gl/VkGlTexture.java) and [GlTextureObjectState](../../src/main/java/net/vulkanmod/gl/GlTextureObjectState.java); container wrappers in [GlTextureFunctions](../../src/main/java/net/vulkanmod/integration/opengl/GlTextureFunctions.java). [GlCoreFunctions](../../src/main/java/net/vulkanmod/integration/opengl/GlCoreFunctions.java), [GlCompatFunctions](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatFunctions.java), [GlCompatQueries](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatQueries.java), and [GlFunctionRegistry](../../src/main/java/net/vulkanmod/integration/opengl/GlFunctionRegistry.java) share that same semantic implementation.

Image backend changes are in [VulkanImage](../../src/main/java/net/vulkanmod/vulkan/texture/VulkanImage.java), [ImageUtil](../../src/main/java/net/vulkanmod/vulkan/texture/ImageUtil.java), [MemoryManager](../../src/main/java/net/vulkanmod/vulkan/memory/MemoryManager.java), and three production host descriptions: [ImageSubresourcePlan](../../src/main/java/net/vulkanmod/vulkan/texture/ImageSubresourcePlan.java), [ImageTransferPlan](../../src/main/java/net/vulkanmod/vulkan/texture/ImageTransferPlan.java), [GlCompressedFormats](../../src/main/java/net/vulkanmod/vulkan/texture/GlCompressedFormats.java). [DeviceManager](../../src/main/java/net/vulkanmod/vulkan/device/DeviceManager.java) enables only physically supported BC/ETC2 compression features and exposes successfully enabled logical-device state.

Shader changes are in [GlProgramCompiler](../../src/main/java/net/vulkanmod/integration/opengl/shader/GlProgramCompiler.java), [GlShaderProgramStore](../../src/main/java/net/vulkanmod/integration/opengl/shader/GlShaderProgramStore.java), [GlSamplerType](../../src/main/java/net/vulkanmod/integration/opengl/shader/GlSamplerType.java) and [GlSamplerReflection](../../src/main/java/net/vulkanmod/integration/opengl/shader/GlSamplerReflection.java). [GlProgramPipelines](../../src/main/java/net/vulkanmod/integration/opengl/GlProgramPipelines.java), [ImageDescriptor](../../src/main/java/net/vulkanmod/vulkan/shader/descriptor/ImageDescriptor.java), [GlSamplerBindings](../../src/main/java/net/vulkanmod/integration/opengl/GlSamplerBindings.java), [VTextureSelector](../../src/main/java/net/vulkanmod/vulkan/texture/VTextureSelector.java) and the two Renderer snapshot calls consume the actual target/type and seamless state.

## Honest limits

All41 covered texture canonical names remain **limited**, despite all127 relevant LWJGL signatures being mapped.

- Editing the default object0 is not implemented.
- Pixel format conversion remains a byte-exact subset, not every GL3.3 transfer/internal-format combination. Unsupported conversion is rejected; it is not reinterpreted.
- Defining an incompatible nonzero mip that cannot be represented by the current common backing-image strategy is rejected. Base-zero mipmap generation is implemented for supported uncompressed formats; nonzero-base generation and compressed mip generation remain limited.
- Combined depth/stencil packed transfer conversion is not implemented; depth-only sampling views use the depth aspect.
- Generic operations currently use blocking completion boundaries for correctness. Performance requires actual-device measurement.
- Sampler arrays, including length one, remain an explicit linker limitation. Linear cube sampling requires the real seamless-cube state; nonseamless linear cube sampling is rejected. Nearest cube sampling is supported.
- Arbitrary active border color, unsupported border numeric domain/swizzle, out-of-device bias and other unrepresentable sampler states retain explicit rejection paths.
- 1D, rectangle, multisample texture objects and texture buffers remain deferred; no corresponding capability is claimed. MSAA renderbuffer work belongs to the next MRT checkpoint.
- No new texture-provider-specific libffi callback execution suite was added. Native registration shares the checked semantics, and Java dispatch ABI is audited, but this does not replace callback/GPU validation.

## Necessary changes to shared MC paths

Original MC 2D upload and sampler defaults remain in their existing entry points. Generic GL calls use separate semantic methods over the same object namespace.

- [GlCompatState](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatState.java) and [VRenderSystem](../../src/main/java/net/vulkanmod/vulkan/VRenderSystem.java) add per-target bindings, 3D pixel layout and real seamless-cube state. Existing 2D accessors use the same state.
- [GlFrameSync](../../src/main/java/net/vulkanmod/integration/opengl/GlFrameSync.java) now safely completes uploads before Renderer construction, when a real device and graphics queue already exist.
- Texture deletion and image replacement now complete pending work before retirement, including the shared MC deletion/replacement entry points. This fixes first-frame pending-upload lifetime hazards but may add blocking work; it is a material shared-path change.
- Generic non-2D binding/allocation/deletion cannot overwrite or clear an unrelated MC 2D selector. Selector source capture/restore retains explicit sampled views and GL unit identity.
- Image transfer visibility covers vertex/fragment/compute shader reads and repeated transfer writes. Legacy image entry points retain single-sample/default behavior.

## Final checkpoint evidence

The complete regression log includes the final selector/query fixes, not just the earlier intermediate pass:

| Suite | Assertions |
|---|---:|
| JS / strict dispatch / service core | 1545 / 12680 / 674 |
| buffer/UBO | 684 |
| texture context / pure object / real runtime | 95 / 75 / 152 |
| image allocation/view/block/transfer structs | 325 |
| texture raw wrappers | 2200 |
| real frame completion ordering/restoration | 84 |
| sampler objects / pointer wrappers / Vulkan descriptor | 130 / 49 / 174 |
| selector binding / target matching / draw gate | 73 / 627 / 77 |
| std140 / VAO / sync / native sync ABI / native draw | 63 / 715 / 107 / 54 / 93 |
| real shaderc program | 492 |

[Final redirect log](../../build/gl33-texture-batch/redirect-final.log), [real shaderc log](../../build/gl33-texture-batch/program.log), and [final offline compile/service-jar log](../../build/gl33-texture-batch/compile-final.log) each have native exit code **0**. Gradle used the established D-drive home and `--offline`. Later MRT changes do not inherit this checkpoint's pass until their own final validation.

Review caught and fixed heap/native readback ownership mismatch, upload-before-copy ordering, UNDEFINED mip preservation, failed replacement cleanup, first-frame retirement ordering, missing attachment usage, non-2D selector pollution and native query target validation. The final tests exercise these boundaries with real object/state code and external GPU recording spies. Host structures and spies do not prove actual pixels or driver execution.

## Progress and conversion accounting

Same-vocabulary baseline:17 implemented /102 limited /270 missing. This checkpoint:20 implemented /154 limited /215 missing, with374/904 core signatures mapped (baseline186/904). Service mappings are396 because their inventory also includes other owners/API surfaces. Twenty-seven texture function names move missing→limited; none moves to implemented.

Coverage over the same88 candidates changes72→75 convertible and16→13 incomplete. [All class rows](GL33_COVERAGE.md) retain the evidence:

- `guideme.internal.siteexport.SiteExporter`, `xaero.map.file.export.PNGExporter`, and `xaero.map.graphics.TextureUpload$Compressed` become convertible.
- `icyllis.arc3d.opengl.GLCaps_GL` and `icyllis.modernui.mc.forge.UIManagerForge` have fewer blockers but remain incomplete.
- Every other candidate record is unchanged. This is bytecode conversion evidence, not per-mod integration or visual acceptance.

The [ledger](GL33_LEDGER.md), [machine-readable ledger](GL33_LEDGER.json), and [separate historical limit input](gl33_limits.baseline.json) preserve the distinction between mapped ABI, real partial semantics, historical queries and current queries. The four static UBO minima shortfalls remain unchanged.

Actual array/cube/3D/shadow/compressed pixel output, layout correctness under load, device-supported formats/limits, MC rendering regressions and synchronization/performance require GPU/game verification. No such verification was performed here.
