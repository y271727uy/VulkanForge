# Standalone shader apply / immediate draw regressions

Run from the repository root with an installed JDK 17 or newer:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tests/shader-apply/run.ps1
```

The process-local execution policy flag is useful on hosts requiring signed scripts. It does not change the system execution policy. If your policy already permits local scripts, `./tests/shader-apply/run.ps1` also works. Select an existing JDK explicitly when needed:

```powershell
./tests/shader-apply/run.ps1 -Javac 'D:/jdk/bin/javac.exe' -Java 'D:/jdk/bin/java.exe'
```

No Gradle, dependency downloads, game startup, GL context, Vulkan context, or native libraries are required. The runner invokes `javac --release 17` and `java -ea`. All generated artifacts go under `build/shader-apply-tests/`: each invocation uses a fresh `classes-<id>/` directory and writes the latest successful test output to `results.log`.

## Real production code compiled

The runner explicitly compiles these files from `src/main/java`, without copying or preprocessing them:

- `net/vulkanmod/mixin/render/ShaderInstanceM.java`
- `net/vulkanmod/mixin/render/vertex/BufferUploaderM.java`
- `net/vulkanmod/gpu/VanillaShaders.java`
- `net/vulkanmod/vulkan/texture/VTextureSelector.java`
- `net/vulkanmod/interfaces/ShaderMixed.java`

The fixture `net.minecraft.client.renderer.ShaderInstance` extends the real `ShaderInstanceM`. Its constructor reflects the test pipeline, blend mode, sampler map, uniform map, sampler names and shader name into the private mixin fields. It does not override `apply`, `clear`, `close` or `getPipeline`. Tests call the inherited real `apply()` and the real static `BufferUploaderM.draw()` / `drawWithShader()` methods. Mixin annotations are inert compile-time stubs; the suite does not run the mixin transformation engine.

`stubs/` contains minimal dependency API shapes, value storage and call recording. `Renderer` records bind/upload/draw ordering and can throw at these boundaries. `Uniform` stores assigned values and counts writes. `RenderSystem` has exactly 12 readable texture slots; its setter ignores out-of-range writes, matching the boundary needed to distinguish high-slot direct texture resolution from an invalid array read. `VkGlTexture` holds an id-to-image registry. Real `VTextureSelector` performs descriptor selection, fallback, sampled-view clearing and slot binding.

## Coverage

The suite prints named regression groups covering:

- Stale `RenderSystem` shader A with explicit B `apply()` followed by plain `draw()`: B stays selected while RenderSystem still holds A; `apply()` emits no UBO upload.
- Explicit model/projection/texture matrices, color, alpha, fog and a custom uniform survive `apply()` and `draw()` without additional writes.
- Samplers supplied as `RenderTarget`, `AbstractTexture` and integer ids bind at pipeline descriptor slots and in descriptor order, even when JSON sampler order differs.
- Explicit descriptor slots 12 and 15 bind through real `VTextureSelector` without reading beyond RenderSystem's 12-slot array.
- Zero, negative, unsupported and unregistered texture values replace historical images with the real white fallback; explicit invalid values clear historical sampled views and mirror texture id zero.
- A missing sampler map entry reads the current RenderSystem slot; real GUI lightmap fallback changes back to the explicit image for a world pass.
- Plain `draw()` orders topology, pipeline bind, UBO upload and draw, and passes explicit index data only when appropriate.
- A direct post-effect pipeline preserves its selector image, sampled view and high-slot texture despite stale RenderSystem texture and shader state.
- Failed `apply()` clears the stale bound pipeline; plain draws without a pipeline release once without drawing.
- Empty and exceptional state/bind/UBO/draw paths release the rendered buffer exactly once.
- Ordinary `drawWithShader()` refreshes all standard RenderSystem uniforms and twelve numbered samplers, preserves custom uniforms and retains topology/bind/UBO/draw order. Its explicit high-slot named sampler remains bound, and GUI fog keeps the no-fog range after the standard-uniform migration.
- `drawWithShader()` handles missing shader/pipeline, immediate and GL-program fallback pipelines, and injected failures with one release.
- Legacy immediate dispatch releases once, and real shader close schedules pipeline cleanup once.
- Reflection invokes the real private static `vulkanmod$legacyFragCoordSupplier`. The same supplier is checked against different bound framebuffers, resize and `glRowOrder` changes: normal targets produce `(height,-1)`, GL row-order targets produce `(0,1)`. Null targets and zero/negative heights reject, including on the GL row-order path; a later valid target recovers with fresh values.
- Reflection invokes real `vulkanmod$setUniformSuppliers(UBO,String)` and checks exact generated-name matching, ordinary uniform separation, unknown uniform non-binding and null-name opt-out. The bound supplier remains dynamic after assignment.

## Boundaries

This suite validates Java-side production control flow and observable state changes. It does not validate mixin weaving, shader resource parsing, GLSL conversion, native pipeline compilation, GPU descriptor writes, real UBO byte contents, command submission or rendered pixels. Loading/compilation fixture methods throw if accidentally exercised. `Renderer` is an observation fixture, so the suite verifies calls and their order rather than the internal native renderer implementation. Legacy routing is recorded only; its backend is not compiled. The real post-effect render-pass backend and VBO are outside this suite's explicit production compilation set.

For high slots the supported regression is an explicitly supplied sampler value. An absent sampler at slot >=12 would fall back to RenderSystem's bounded array and is intentionally not claimed as supported by this test.

## Real Ponder validation

The standalone suite is supplemented by a real-client smoke run using local Create 6.0.8, nested Ponder 1.0.91 and Flywheel 1.0.6 on the Vulkan backend, with Modern UI also loaded. Use a **new isolated run directory and a copy of a disposable test save**, never an existing player save: the `stencil_ui` development probe temporarily places fixture blocks and writes a schematic. Retain an independent snapshot before running it.

Use the existing Gradle installation and cache on D:, without installing another distribution:

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava
```

For the real client, use `--offline -PwithCreate=true -PflywheelVersion=1.0.6 -I tests/gui-render/probe.init.gradle runClient` with the following process-local properties (all `vulkanmod.*` properties are forwarded by the build):

```text
vulkanmod.guiProbe.withDevelopmentMods=true
vulkanmod.guiProbe.runDir=<absolute isolated runtime directory>
vulkanmod.backend=vulkan
vulkanmod.devMode=true
vulkanmod.devAutoLoadDemoWorld=true
vulkanmod.devAutoLoadWorld=<copied test save directory name>
vulkanmod.devWorldSnapshot=<absolute independent snapshot directory>
vulkanmod.devCreateSchematicProbe=true
vulkanmod.devCreateSchematicScenario=stencil_ui
vulkanmod.devScreenCapture=true
vulkanmod.devScreenCaptureSource=swapchain
vulkanmod.devScreenCaptureTarget=PonderUI
vulkanmod.devScreenCaptureDir=<absolute evidence directory>
vulkanmod.devScreenCaptureName=<unique name per run>
vulkanmod.devScreenCaptureFrameDelay=120
vulkanmod.devScreenCaptureExit=true
```

Repeat with `vulkanmod.legacyGpuApi=true` to exercise the optional GPU API BOUND route. Check the `VULKANMOD_CREATE_STENCIL_UI_OPEN`, `VULKANMOD_CREATE_STENCIL_UI_PASS`, `VULKANMOD_CREATE_STENCIL_TARGET_PASS` and `VULKANMOD_SAFE_CAPTURE_PASS` log markers, and inspect the captured image for the actual scene, controls, text and blurred background composite. Check shader compilation logs too: a successful UI marker alone is not proof of correct pixels or use of the converted blit shader.

The target probe checks a custom render target's resize/destruction; it does not simulate resizing the game window. Single-scene captures do not establish all animation frames, alpha values, scene navigation, resource reload, exit/re-entry behavior or OpenGL parity. A `validationDeltaErrors=0` capture marker is not a substitute for an enabled native Vulkan validation layer.
