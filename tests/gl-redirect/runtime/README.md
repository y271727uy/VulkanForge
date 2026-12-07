# Isolated real-Forge coremod probe

This opt-in init script adds the `coremodActiveProbe` sourceSet to the **development client's** `vulkanmod` mod sources. Java sources come from `tests/gl-redirect/runtime/java`; they are not added to `main`, its class output or a distributable jar. The real production GL dispatch remains in main. The probe classes themselves are maintained separately from this init script.

## Launch (only when explicitly authorized)

Run from the repository root in a dedicated PowerShell process:

```powershell
$env:JAVA_HOME = 'D:\java\jdk17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --offline --no-daemon `
  -I tests/gl-redirect/runtime/probe.init.gradle `
  '-PwithCreate=false' `
  runClient
```

The wrapper distribution and all dependencies must already be present in the D-drive cache. If anything is missing, stop; do not remove `--offline`, download Gradle, or migrate caches to C. Inspect inherited `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, `_JAVA_OPTIONS` and `GRADLE_OPTS` before launch; do not silently retain unrelated development automation flags. This document does not authorize changing machine/user environment settings.

The init script fixes the client working directory to **`run/coremod-active-probe/client`** and clears only this run's `developmentMods` dependency set (MUI/Embeddium/etc. are excluded from this minimal run). It does not install/remove mods, copy saves, read an original world, or change MUI/Create implementations. Use a fresh directory with no links to original saves. Do not manually open an existing world during this acceptance run.

It sets Vulkan, `modernUiBridge=false`, `devMode=false`, the coremod detail flag (redirection is on by default) and `vulkanmod.coremodActiveProbe=true`; it disables existing auto-world/auto-screen/camera/capture-exit switches and inherited `VULKANMOD_DEV_*` environment flags for the client. **It does not set `resolved`, `client`, `vulkanBackend` or `nativeBridge`: only the actual production Mixin plugin publishes those decisions.** The fixture class is admitted only by the probe-only `tests/gl-redirect/runtime/resources/coremods/vulkanmod_gl_redirect_profiles.extra.json` profile, which the probe sourceSet contributes to the dev mod; release jars never contain it (`verifyExternalArtifactPackaging` rejects it).

`runClient` depends on the probe's classes task. That sourceSet compiles against real main output and compile dependencies, targets Java 17, and is appended using `client.mods.getByName('vulkanmod').source(probe)`. No `jar.from(probe.output)` or `main.java.srcDir(...)` is used.

## Observable acceptance

1. Confirm only one game client and the isolated game directory; wait for TitleScreen and loading overlay completion. No world, devMode automation or automatic exit is needed; leave the window open.
2. Confirm real `VULKANMOD_GL_REDIRECT state=resolved` and registration logs. These alone are not a hit.
3. Confirm the exact `dev/vulkanforge/fixture/GlRedirectFboCalls` class has a processed transformation summary with nonzero direct/LDC/indy counters as exercised by the fixture; unresolved/allowlist skip is not success.
4. The separate Java driver `net.vulkanmod.integration.opengl.CoremodLiveProbe` creates a small real Minecraft TextureTarget, then invokes `dev.vulkanforge.fixture.GlRedirectFboCalls.run(int framebuffer, int restoreRead)`. The fixture exercises exactly **three bind calls and two status calls**, including its finally read-binding restoration. Require matching real dispatch Snapshot entered/delegatedReturned deltas (bind: 3, status: 2) and zero wrongThread/rendererNotReady/fault deltas. The driver restores/destroys its resources before accepting success.
5. Read `run/coremod-active-probe/client/coremod-live-probe.json`: the success field is **`pass`**, not `passed`. Require both `pass: true` and `restoredAndCleaned: true`; the driver only sets pass after successful restoration/cleanup. Also require the explicit PASS log and an intact visible title screen. The hook runs once at Forge `RenderTickEvent.END`, gated by TitleScreen, no overlay, render-thread and Renderer readiness. It does not open a world or automatically exit. A successful query or delegated return is not a claim of complete rendering semantics or GPU image correctness.

The binding phase must run at a safe rendering boundary and restore any affected read/draw framebuffer/viewport state. Enabled/registered logs, successful compilation and pure JVM fixture tests do not by themselves prove runtime execution. This probe does not establish LDLib shaders, SDM UI or any optional mod's full functionality.

No Gradle build or client launch is performed merely by adding these files; the Team Lead controls the authorized compilation and launch.
