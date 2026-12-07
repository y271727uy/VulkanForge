# Native draw runtime integration regression

Run with cached dependencies only:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tests\gl-native-draw\run.ps1 `
  -Java 'D:\java\jdk17\bin\java.exe' `
  -Javac 'D:\java\jdk17\bin\javac.exe' `
  -GradleUserHome 'D:\document\dev\gradle\.gradle'
```

The runner compiles the **real production** `GlProgramRuntime`, `GlVertexDraw`,
`VkGlVertexArray`, `VkGlBuffer`, `VertexInputLayout`, shader store/compiler and
uniform-block parser. Shader source enters through real `nglShaderSource`, is
compiled by real cached shaderc natives, and is linked by the real store. Nothing
copies or replaces the production native-draw gate or CPU packing semantics.

Only environment/device boundaries are stubs: Minecraft input/render-thread
classes, logger, unused query access, `VRenderSystem` state storage,
`GlProgramPipelines`, and `Renderer`/Drawer. Backend stubs capture actual packet
bytes or inject null/exception failures. Assertions cover native acceptance and
rejection paths, no Minecraft fallback, first/baseVertex/instance values,
canonical streams, indexed data, divisor packing, builtin-only shader input, and
the separate old MC `drawIfSelected` route.

This test does **not** create a GL context, Vulkan device, game, or window. It does
not execute the real Drawer/Vulkan pipeline or certify GPU rendering. It invokes
no Gradle, package manager or downloader; missing cached jars fail immediately.
Class files remain under the dedicated ignored `output/` directory.
