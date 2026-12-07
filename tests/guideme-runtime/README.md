# GuideME 20.1.15 coremod compatibility

The production coremod keeps built-in, on-demand per-mod profiles. `guideme` contains the original `GuideMEClient` and `DocumentScreen`; no generated class list or explicit enabled flag is required. `vulkanmod.glRedirect.disabled=true` remains the kill switch.

## Exact config repair
Only the original five no-argument boolean getters in `guideme.internal.GuideMEClient` have their non-interface `INVOKEVIRTUAL ForgeConfigSpec$BooleanValue.get()Object` replaced with `INVOKESTATIC GuideMeConfigBridge.read(BooleanValue)Object`. The receiver is evaluated once and remains the static argument. This is separate from GL signature mappings and does not change all Forge configuration reads.

The bridge locates the registered GuideME CLIENT spec through Forge's public registry. Before it is loaded, it returns the value's declared default; afterward it calls the real `get()`. No config file is written, default is not cached, and missing/ambiguous registration or unrelated errors are not swallowed. Current production gating remains Vulkan/client/resolved, so this is not a claim that the separate OpenGL backend's early-read problem is also fixed.

The GL20-owner enable/disable/logicOp calls used by GuideME's optional debug hover overlay are exact static GL mappings into existing Vulkan state services. They do not imply arbitrary GL20 support.

## Real original-screen run
```powershell
$env:JAVA_HOME = 'D:\java\jdk17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --offline --no-daemon -I tests/guideme-runtime/probe.init.gradle runClient
```

This opt-in sourceSet leaves normal development mods in place and uses only `run/guideme-vulkan/client`. It never loads a world or opens original saves. GuideME has no bundled Markdown pages, so the driver writes a development document in this dedicated game directory and uses the original Guide builder, parser, layout and GuideScreen. It asserts the page exists, renders 300 frames, requests scrolling and page reload, then writes `guideme-runtime.json` and `guideme-page.png`. No replacement UI renderer is used. It leaves the screen open.

Evidence must include `VULKANMOD_GUIDEME_CONFIG_REDIRECT ... reads=5`, real bridge execution and the original GuideScreen screenshot. Enabled/profile registration and pure JVM tests alone are not integration acceptance. Debug-hover visuals, all extensions/recipe rendering, config unload races and the separate OpenGL backend are additional validation items unless explicitly exercised.
