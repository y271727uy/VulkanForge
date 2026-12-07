# GL redirect isolated regressions

Run from the repository root on Windows, without Gradle or downloading dependencies:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tests\gl-redirect\run.ps1
```

`Bypass` applies only to this new PowerShell process. The runner does not change the user's or machine's execution policy. Optional `-Javac` / `-Java` parameters select existing JDK binaries; compilation targets Java 17. `-GradleUserHome` defaults to the established `D:\document\dev\gradle\.gradle` cache. The runner never invokes Gradle or a package manager.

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
