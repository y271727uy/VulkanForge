# GL redirect isolated regressions

## GL 3.3 consistency ledger (phase 1, work in progress)

The ledger enumerates the declared **public static** methods in the cached LWJGL 3.3.1 `GL11C` through `GL33C` class files without loading those classes. It retains all owner/name/descriptors, groups `ngl` variants with their GL function name, and reports mapping coverage separately from audited semantics. The original inventory is 904 signatures, 186 mapped and 718 unmapped; this is distinct from the service's total mapping-row count, which also contains other API surfaces.

From the repository root, using the existing Python installation:

```powershell
python tests/gl-redirect/generate_gl33_ledger.py . --audit tests/gl-redirect/gl33_semantics.baseline.json --mappings tests/gl-redirect/gl33_mappings.baseline.json --limits tests/gl-redirect/gl33_limits.baseline.json --output-prefix GL33_BASELINE
python tests/gl-redirect/generate_gl33_ledger.py . --baseline tests/gl-redirect/GL33_BASELINE.json
python tests/gl-redirect/generate_gl33_ledger.py . --baseline tests/gl-redirect/GL33_BASELINE.json --check
python tests/gl-redirect/test_gl33_ledger.py
```

The default jar discovery uses the established D-drive Gradle cache. Pass `--jar <existing lwjgl-opengl-3.3.1.jar>` for another local cache; missing or ambiguous jars fail and never trigger downloads. `--audit`, `--mappings`, `--limits`, and `--output-prefix` allow reconstruction of a historical snapshot without replacing production files. Run the baseline generation before current generation after changes to shared normative limit annotations.

- [Current ledger](GL33_LEDGER.md) and [machine-readable version](GL33_LEDGER.json): status/family comparisons, every function, raw signatures, shared-entry-point feature gaps and specification limits.
- [Baseline ledger](GL33_BASELINE.md), [baseline annotations](gl33_semantics.baseline.json) and [historical mappings](gl33_mappings.baseline.json): the pre-phase implementation, classified with the same audit vocabulary. Completing an audit is not an implementation gain.
- [Semantic annotations](gl33_semantics.json): the reviewable source of status, notes and evidence. Unreviewed functions default to `missing`; mapping alone never upgrades them. Non-missing entries require actual evidence paths; `implemented` also requires all inventoried ABI signatures to be mapped. Runtime/device correctness still needs semantic tests and separate GPU validation.
- [Milestones and phase-two estimates](GL33_MILESTONES.md): subsystem delivery gates, person-day planning ranges and GPU acceptance checklist. Phase-two families are not implemented here.
- [Normative decisions](GL33_SPEC_NOTES.md): exact GL 3.3 references, later-text differences and explicitly resolved original-text inconsistencies.
- [Normative limits](gl33_limits.json): GL 3.3 core table/body references and actual source-query values. An absent query is not an inferred zero; a device-dependent formula is not a measured pass.

The ledger currently documents phase-one progress, not completed GL 3.3 conformance. Capability and version declarations remain unchanged. Zero `spec-error` entries are expected in this core-only inventory unless an entire included function is normatively invalid; removed fixed-function APIs from compatibility classes must not inflate core coverage.

Run from the repository root on Windows, without Gradle or downloading dependencies:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tests\gl-redirect\run.ps1
```

`Bypass` applies only to this new PowerShell process. The runner does not change the user's or machine's execution policy. Optional `-Javac` / `-Java` parameters select existing JDK binaries; compilation targets Java 17. `-GradleUserHome` defaults to the established `D:\document\dev\gradle\.gradle` cache. The runner never invokes Gradle or a package manager.

## Real native program provider integration

The separate [program-provider runner](../gl-program-provider/run.ps1) executes the actual registry → libffi trampoline → shared Runtime/store → cached shaderc chain. It requires existing production classes from an offline `compileJava`; it never invokes Gradle or downloads dependencies itself. It uses fresh test classes and only external MC/GPU boundary stubs, with the real compatibility state.

```powershell
$env:GRADLE_USER_HOME='D:\document\dev\gradle\.gradle'
.\gradlew.bat --offline --no-daemon compileJava
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tests\gl-program-provider\run.ps1 -Javac D:\java\jdk17\bin\javac.exe -Java D:\java\jdk17\bin\java.exe
```

The persistent result is [abi-result.json](../../build/gl33-program-provider/abi-result.json); [abi-provider.log](../../build/gl33-program-provider/abi-provider.log) records actual callbacks, error/failed-state preservation and zero unexpected callback faults. This integration check is separate from the no-Gradle redirect runner and does not prove GPU rendering.

## Real production inputs and local dependencies

- Real `GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js` and its `vulkanmod_gl_redirect_mappings.json` resource, parsed by Nashorn (not a rewritten/copied transformer).
- Real production `GlCallsiteDispatch.java` and `GlRedirectLaunchState.java`, both from `GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/`.
- Cached runtime jars only: ASM **9.8** (`asm`, `asm-tree`, `asm-commons`, `asm-util`, `asm-analysis`) and Nashorn **15.4**. Sources/javadoc are excluded from runtime jar discovery; missing/ambiguous artifacts fail instead of downloading.
- Cached Forge coremods **5.2.4** sources supply `CoreModEngine.java`'s `ALLOWED_PACKAGES` / `ALLOWED_CLASSES`. The test reads those actual sets and applies the same class-or-immediate-package predicate to every real JS engine. It asserts that Handle/Type are permitted and ConstantDynamic is denied. It fails on an unrecognized source shape rather than quietly using an unrestricted engine.
- Forge's real ASMAPI is deliberately not on the runtime classpath: the isolated stub supplies resource loading, captured log events and the exact **5.2.4** flag expression, including both compatibility branches. State-publisher tests additionally verify **5.0.1** indirect-property semantics.

The version set is the local Forge 1.20.1-47.4.10 userdev `config.json` dependency set. Test stubs are outside production sourceSets and are never packaged in the mod jar. Each run creates a fresh `build/gl-redirect-tests/classes-<guid>` directory so stale fixture classes cannot hide compile errors. Bytecode fixtures stay in memory.

## Coverage

- All **34 audited source signatures / 31 fixed dispatch functions**: the existing FBO/scissor methods, GL20/GL43 shader-create aliases, GL20C pointer shader source, shader/program lifecycle/status/logs, exact MC GlStateManager attach/delete source aliases, scalar/matrix uniforms, viewport query and float depth readback. Every mapping is linked/executed through real JS and the real dispatcher as direct calls and LDC Handles; original-style shader-create indy handles are executed as well.
- Native-heavy GlProgramRuntime/GlDepthReadback are service-boundary stubs here, not copied production semantics. All 28 new dispatcher services are tested for same-argument delegation, normal zero/false results, explicit wrong-thread/unready rejection, and rethrowing the original service/native-linkage failure after fault accounting. The original three function policies are retained.
- Actual JVM execution of transformed direct calls, `invokeExact`, `LambdaMetafactory.metafactory` and `altMetafactory`, with `-Xverify:all` plus ASM verification. Original GL stubs throw if accidentally reached.
- Real public static dispatch target descriptors, argument/return preservation and idempotent second transformation.
- Wrong owner/name/descriptor, native-name variants, virtual/interface/constructor/field Handle tags and static interface references are not redirected. These deliberately invalid negative ASM trees are never represented as verified/executable classfiles.
- Bootstrap handles themselves stay unchanged. ConstantDynamic remains opaque (including nested Handles); a separate valid nested-condy fixture is serialized and resolved by the JVM without invoking its enclosed GL Handle.
- Opt-out (`vulkanmod.glRedirect.disabled`)/empty/invalid config, shipped and probe-only extra target profiles, mapping whitelist/schema validation, runtime class allowlist, unresolved/nonclient/OpenGL gates, and native-bridge ModernUI/Arc3D exclusions without globally disabling other targets.
- Real launch-state publication replaces stale `coremod.*=true` aliases with canonical property-name indirection and closes/opens real JS gates; both supported Forge flag expressions are checked.
- Default summaries, opt-in details, sixteen-distinct-signature class budgets, same-signature deduplication, and Type/normal-constant false-positive avoidance.
- Real dispatch snapshots compared by **before/after deltas**, with no reset API: success, provider absent, wrong thread, Renderer unavailable, faults, error recording and deduplicated fault logs.

- **All-or-nothing rule (JS fallback):** a class is rewritten only when every GL site in it is covered; one uncovered call, interface/virtual shape or opaque constant leaves the whole class byte-identical and logs `VULKANMOD_GL_REDIRECT_MISSING` with the blocking signatures. Unmapped `GlStateManager` calls are already Vulkan-backed and do not block. When the ModLauncher service is present (`vulkanmod.glRedirect.service`), the script leaves GL calls alone (`service-owned`) and keeps only its non-GL special rules.
- **ModLauncher service core** (`ServiceRegressionTest`): bundled mapping/exclusion tables load and reject malformed variants; the Java rewriter applies the same all-or-nothing rule to direct calls, LDC handles and indy arguments (ASM-verified), treats `GLCapabilities` fields and ConstantDynamic as blockers, and is idempotent; the scanner finds GL users from constant-pool text, skips plain/excluded/multi-release classes, and turns mixins with GL injection points into exclusions of their targets.

## ModLauncher service (automatic redirection)

`GLRedirectService/src/service/java` builds `VulkanMod-GLRedirectService-<version>.jar` (`gradlew :GLRedirectService:jar`). It is an `ITransformationService`, so it must be a **top-level jar in `mods/`** next to the mod jar (FML puts it in the SERVICE layer). At `transformers()` time FML has already discovered every mod file; the service scans them all and targets each class that references GL, minus built-in/table exclusions (`glredirect/vulkanmod_gl_redirect_exclusions.json`: a `mods` blacklist by mod ID — embeddium, oculus, irisflw, chloride, immediatelyfast, flerovium — whose classes are never candidates, plus package prefixes that are never rewritten wherever they come from) and targets of mixins with GL injection points (Mixin applies after ModLauncher transformers). It shares `vulkanmod_gl_redirect_mappings.json` with the JS coremod. Compatibility grows by adding mappings + dispatch implementations, not per-mod code.

Dev runs use it only with `-PglRedirectService=true` (adds the jar to the runtime classpath and appends it to userdev's `ignoreList`). **Neither the production placement nor the dev wiring has been verified in a real launch yet.**

Offline what-if report over real jars (no class is loaded), after `run.ps1` has compiled the core:

```powershell
java -cp "<classes dir>;<asm-9.8.jar>;<asm-tree-9.8.jar>" net.vulkanmod.glredirect.ServiceCoverageReport `
  GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json `
  GLRedirectService/src/service/resources/glredirect/vulkanmod_gl_redirect_exclusions.json libs\*.jar
```

Add `-Dglredirect.detail=com.lowdragmc,guideme` for per-class outcomes.

## Limits

This validates the production transformer and Java dispatch boundaries with deterministic stubs. **JVM execution, a delegated return, and a passing compilation are not GPU semantic correctness, reachability/frequency evidence, real mod integration or visual output acceptance.** No OpenGL/Vulkan native context, game client, MUI/Create behavior, LDLib shader implementation or UI-engine replacement is exercised. Resource staging/packaging and in-game FBO ownership/image correctness require separate verification.

## GL version family mappings and core adapters

- A mapping whose `source_owner` is `org/lwjgl/opengl/GL*` covers every LWJGL version class `GLxx`/`GLxxC`
  (`GL11`, `GL33C`, `GL45C`, ...): a GL function means the same thing whichever class it is called through.
  Extension classes (`ARB*`, `EXT*`), `GL` itself and the literal token are not members; descriptors stay exact.
  `GlStateManager` entries stay exact.
- `GlCoreFunctions` (main mod) holds LWJGL-shaped adapters with the exact name/descriptor of each LWJGL static and
  delegates to the shared semantics (`GlCompatFunctions`, `VkGl*`). The dispatch entries, the mapping rows, the
  JS audited whitelist and the test stub for these adapters are generated together from its signatures, so they
  cannot drift apart; any new adapter must go through the same generation.
- `glFinish` maps to real completion through `GlFrameSync`; see synchronisation below.

## Capability queries

- `GL.getCapabilities()` maps to the dispatch and returns LWJGL's own object unchanged (no fabricated capabilities).
- Every `GETFIELD GLCapabilities.<flag>:Z` in a redirected class becomes `POP; LDC "<flag>"; INVOKESTATIC
  GlCallsiteDispatch.capability(String)Z` (service and JS alike). The answer comes from `GlCompatCapabilities`,
  never from the native driver, whichever caps object the field was read from. Function-address (`J`) fields,
  writes and other capability classes stay gaps.
- `GlCompatCapabilities.SUPPORTED` is empty: no GL version or extension is fully implemented, so every flag is
  false and mods take their own fallbacks. `ServiceRegressionTest` reads the real `lwjgl-opengl-3.3.1.jar` (as data)
  and fails if a claimed `OpenGLxx` has any unmapped `GLxxC` function.
- KHR_debug entry points (`glPushDebugGroup`, `glPopDebugGroup`, `glDebugMessageCallback`) are mapped as
  unadvertised: a call records `GL_INVALID_OPERATION` and has no effect, as guarded code never reaches them.

## Buffer / std140 UBO semantic regressions

The same `run.ps1` now also compiles a separate, fresh `buffer-classes-<guid>` output. It tests the **real**
`VkGlBuffer`, `GlCompatErrors`, `GlBufferUniformBlock.update`, `GlBufferLimits` and `shader/GlUniformBlocks`
implementations, not dispatch service stubs. The minimal `buffer-stubs` supply only external container/state
and UBO descriptor shapes; they do not implement buffer transfers, layout, validation or uploads.
Cached LWJGL 3.3.1 core and Windows natives provide native-memory allocation/copy utilities. The OpenGL jar
supplies constants only: no GL native method, renderer, GL/Vulkan context, or game is initialized.
The std140 front-end test additionally runs with only its compiled classes on the classpath (no LWJGL/shaderc).

Coverage includes native-pointer/array/NIO transfers, immutable caller positions/limits, read-only outputs,
exact errors and failed-write preservation, Base versus fixed Range semantics, deletion/reallocation,
map/unmap checks, old PBO/ARRAY/ELEMENT targets, and **real UBO.update** observing data, binding-point and
CPU-address changes between uploads. The real front end validates offsets/strides, inline declarations,
array length one, matrix aliases, bounds and explicit rejection of unproven layouts and SSBO blocks.

Real shaderc compilation and generated SPIR-V offset/stride/binding inspection are also offline:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-program/run.ps1 `
  -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'
```

This checks block-name/index/GL-binding APIs, cross-stage matching, descriptor separation and relink state,
in addition to existing generic shader cases. Unlike the tests above, it uses cached shaderc natives, but
still needs no GL context, Vulkan renderer, or game. See [buffer/UBO delivery report](<tests/gl-redirect/BUFFER_UBO_REPORT.md>)
for the coverage comparison, remaining gaps, exact supported subset, and the GPU/game verification boundary.

## Synchronisation, identification and core-profile-removed commands

- `glFinish` really completes: `GlFrameSync.submitAndWait` submits and waits for every recorded command, then
  restores framebuffers, viewport, scissor, cull and pipeline (the same path depth readback uses). `glFlush` is a
  no-op because recorded work is always submitted by frame end. The dispatch adapters of `glGetTexImage` and
  `glCopyTexSubImage2D` synchronise the same way first, since their transfers are separate submissions that would
  otherwise miss the frame's earlier draws (VulkanMod's own GlStateManager path is unchanged).
- `glGetString` answers from `GlCompatStrings`, the single source also used by the semantic provider.
- `glBindSampler(unit, 0)` is accepted; any non-zero name is `GL_INVALID_OPERATION` (sampler objects do not exist).
- Fixed-function matrix commands (`glMatrixMode`, `glPush/PopMatrix`, `glLoadIdentity`, `glOrtho`, `glTranslate*`,
  `glScale*`, `glRotate*`, `glMultMatrixf`, `glLoadMatrixf`) behave as in Minecraft's own 3.2 core, forward-compatible
  context: `GL_INVALID_OPERATION`, no effect.
- The generator skips counter names that already have a hand-written counter (overloads share one counter).

## Native vertex specification and draw regressions

The same runner now compiles the real `VkGlVertexArray`, `GlVertexDraw`, buffer stores and immutable
`VertexInputLayout`. Cached LWJGL memory utilities and Vulkan **structs** verify CPU packing and the
actual vertex binding/attribute description fields, without creating a Vulkan device or GL context.
It also runs `tests/gl-sync/run.ps1` (real sync semantics and real libffi uint64 callback ABI) and
`tests/gl-native-draw/run.ps1` (real runtime, store, shaderc and packing; GPU/MC boundaries are stubs).

Native layouts use explicit Vulkan inputs, never synthetic Minecraft VertexFormats. Validation failures
stop submission; runtime tests count both native submissions and MC calls to prove there is no fallback.
Fence creation synchronously finishes preceding work before publishing an already-signaled handle;
this is deliberately blocking and does not provide asynchronous fence performance.

See [VAO/native draw delivery report](<VAO_NATIVE_DRAW_REPORT.md>) for exact supported types, limits,
coverage comparison, remaining gaps, and the GPU/game verification checklist.
