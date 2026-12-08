# 机械动力升级测试：裸 OpenGL 调用冲突审计

扫描时间：2026-12-07T22:05:26.662677（主机本地时间）。

扫描对象：[实例目录](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试>/)。

**结论：按“涉及裸 GL 调用即冲突”的规则，当前 271 个启用 JAR 中，23 个第三方模组 JAR 判定为冲突；VulkanMod 本体另列。**

扫描了 484 个归档（含内嵌 JAR）、101,371 个 Java 类，归档与类解析错误为 0。12 个 `.disabled` 文件未扫描其内容、不计入启用冲突数。每个命中对象均选一条实际 GL 调用用 JDK 17 javap 独立反汇编核对，共 24/24 通过。

## 判定方式

读取 Java class 常量池、Code 指令和 BootstrapMethods，检查直接调用 LWJGL OpenGL/OpenGL ES 的指令和 GL 方法句柄，同时记录上下文辅助 API。下表每个第三方模组均有实际 gl* 调用证据；不是仅凭类名、常量或字符串判定。即使相关功能可选、默认关闭，或 VulkanMod 有重定向/回退，仍按用户规则判为冲突。

这是静态冲突筛选，不代表 23 项都已启动实测崩溃。递归扫描的内嵌库按存在即计入，不模拟 Forge Jar-in-Jar 版本选择；例如 Photon 的旧 LDLib 在运行时可能由独立新版替代。多版本归档中的类也均计入。任意 JNI、本地 DLL 内部、动态拼接的反射调用，不能凭 Java 字节码扫描保证穷尽。未命中仅表示本次未发现直接接口调用，不能保证完整 Vulkan 兼容。

## 冲突名单

| # | 模组 / 实际版本 | 实际 JAR | 代表证据 |
|---:|---|---|---|
| 1 | Accelerated Rendering 1.0.14 alpha | [acceleratedrendering-1.0.14-1.20.1-alpha.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/acceleratedrendering-1.0.14-1.20.1-alpha.jar>) | `ComputeProgram.dispatch` → `GL46.glDispatchCompute` |
| 2 | AsyncParticles 20.1.4.6 | [AsyncParticles-20.1.4.6-1.20.1.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/AsyncParticles-20.1.4.6-1.20.1.jar>) | `ShaderCompiler.createShaderProgram` → `GL20C.glCreateShader` |
| 3 | 机械动力 Create 6.0.8（内嵌 Flywheel、Ponder） | [create-1.20.1-6.0.8.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/create-1.20.1-6.0.8.jar>) | `DepthPyramid.generate` → `GL46.glDispatchCompute` |
| 4 | Embeddium 0.3.31 | [embeddium-0.3.31+mc1.20.1.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/embeddium-0.3.31+mc1.20.1.jar>) | `GlShader.<init>` → `GL20C.glCreateShader` |
| 5 | EntityCulling 1.11.3（内嵌 TRender） | [entityculling-forge-1.11.3-mc1.20.1.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/entityculling-forge-1.11.3-mc1.20.1.jar>) | `Scissors.refreshScissors` → `GL11.glScissor` |
| 6 | FancyMenu 3.9.12 | [fancymenu_forge_3.9.12_MC_1.20.1.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/fancymenu_forge_3.9.12_MC_1.20.1.jar>) | `GlslShaderRuntime.compileShader` → `GL20.glCreateShader` |
| 7 | Farmer's Ranch Mixin Core / FRMC 1.0.0 | [frmc-1.0.0.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/frmc-1.0.0.jar>) | `ArModelMeshUpload.dispatch` → `GL45C.glDispatchCompute` |
| 8 | FTB Library 2001.2.13 | [ftb-library-forge-2001.2.13.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/ftb-library-forge-2001.2.13.jar>) | `GuiHelper$Scissor.scissor` → `GL11.glScissor` |
| 9 | GuideME 20.1.15 | [guideme-20.1.15.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/guideme-20.1.15.jar>) | `DocumentScreen.renderHoverOutline` → `GL20.glLogicOp` |
| 10 | ImmediatelyFast 1.5.5 | [ImmediatelyFast-Forge-1.5.5+1.20.4.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/ImmediatelyFast-Forge-1.5.5+1.20.4.jar>) | `SignAtlasFramebuffer$Slot.markFree` → `GL11C.glScissor` |
| 11 | Lava Fishing 1.2.1 | [lavafishing-1.20.1-1.2.1-all.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/lavafishing-1.20.1-1.2.1-all.jar>) | `ItemPromethiumArmor$Companion.onRenderBlockScreen` → `GL11.glGetInteger` |
| 12 | LDLib 1.0.52.a | [ldlib-forge-1.20.1-1.0.52.a.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/ldlib-forge-1.20.1-1.0.52.a.jar>) | `WorldSceneRenderer.unProject` → `GL11.glReadPixels` |
| 13 | Library Ferret 4.0.0 | [libraryferret-forge-1.20.1-4.0.0.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/libraryferret-forge-1.20.1-4.0.0.jar>) | `ScrollableTextUI.m_88315_` → `GL11.glScissor` |
| 14 | Modern UI 3.12.0.1 | [ModernUI-Forge-1.20.1-3.12.0.1-universal.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/ModernUI-Forge-1.20.1-3.12.0.1-universal.jar>) | `GLCaps_GL.glDrawElementsInstanced` → `GL31C.glDrawElementsInstanced` |
| 15 | Oculus Flywheel Compat 2.0.3 | [oculus-flywheel-compat-Forge-2.0.3.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/oculus-flywheel-compat-Forge-2.0.3.jar>) | `IrisProgramLinker.linkInternal` → `GL20.glCreateProgram` |
| 16 | Oculus 1.8.0 | [oculus-mc1.20.1-1.8.0.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/oculus-mc1.20.1-1.8.0.jar>) | `IrisRenderSystem.dispatchCompute` → `GL45C.glDispatchCompute` |
| 17 | Photon 1.1.17（另内嵌 LDLib） | [photon-forge-1.20.1-1.1.17.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/photon-forge-1.20.1-1.1.17.jar>) | `TrailParticle.generateSmoothPathFromShader` → `GL43.glDispatchCompute` |
| 18 | SDM Core 2001.3.0（另内嵌 ImGui） | [sdm-core-forge-2001.3.0.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/sdm-core-forge-2001.3.0.jar>) | `ImGuiImplGl3.renderDrawData` → `GL32.glDrawElements` |
| 19 | 3D Skin Layers 1.11.3（内嵌 TRender） | [skinlayers3d-forge-1.11.3-mc1.20.1.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/skinlayers3d-forge-1.11.3-mc1.20.1.jar>) | `Scissors.refreshScissors` → `GL11.glScissor` |
| 20 | Stellar View 0.5.3 | [Stellar.View-1.20.1-0.5.3-Forge.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/Stellar.View-1.20.1-0.5.3-Forge.jar>) | `CelestialInstancedBuffer.draw` → `GL31C.glDrawElementsInstanced` |
| 21 | WATUT 1.2.3 | [watut-forge-1.20.1-1.2.3.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/watut-forge-1.20.1-1.2.3.jar>) | `RenderHelper.getPixelDataFromFrameBuffer` → `GL11.glReadPixels` |
| 22 | Xaero 小地图 26.6.0 | [xaerominimap-forge-1.20.1-26.6.0.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/xaerominimap-forge-1.20.1-26.6.0.jar>) | `PixelBuffers.glBindBuffer` → `GL15.glBindBuffer` |
| 23 | Xaero 世界地图 1.47.0 | [xaeroworldmap-forge-1.20.1-1.47.0.jar](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/xaeroworldmap-forge-1.20.1-1.47.0.jar>) | `PixelBuffers.glBindBuffer` → `GL15.glBindBuffer` |

## 需要注意的归属

- Create：顶层本体未检出直接调用，内嵌 Flywheel 1.0.5 和 Ponder 1.0.91 均命中，整体按冲突处理。
- EntityCulling、3D Skin Layers：裸 GL 来自两者打包的 TRender 1.0.17，涉及界面裁剪，不应描述成实体遮挡算法或皮肤几何本身必然使用裸 GL。
- GuideME：除了 SiteExporter 的导出功能，DocumentScreen.renderHoverOutline 也有 glLogicOp/glEnable 调用，不能仅归为离线导出风险。
- Photon：本体粒子计算着色器即已命中，此外内嵌 LDLib 1.0.42；独立 LDLib 是 1.0.52.a。
- SDM Core：本体 ImGuiExtension 和内嵌 imgui-java-lwjgl3 1.88.0 均命中。
- Xaero 两个地图：各自本体和内嵌 XaeroLib 1.7.3 均命中。

## 间接依赖与渲染器本体

Chloride 1.8.1、Flerovium 1.2.19 自身在本次扫描中未命中直接 GL 调用，但其 mods.toml 分别声明强制依赖 Embeddium [0,) 和 [0.3.25,)；排除 Embeddium 时也需处理这两个附属模组。它们没有计入上面的 23 项。

VulkanMod Forge 0.8 本体也命中 GL 调用，包括 OpenGL 后端及 Forge 启动画面桥接。外层 all.jar 还含一份内层主 JAR，扫描时两份均被读取。本体不计入第三方冲突数；仅凭这些调用不能判定 Vulkan 路径实际执行了它们。

## 每项代表调用的完整证据

### 1. Accelerated Rendering 1.0.14 alpha

实际 GL 函数调用/句柄记录数：75；含辅助 API 的 GL 相关记录数：76；命中类数：20（按归档路径区分）。

```text
Class: com/github/argon4w/acceleratedrendering/core/backends/programs/ComputeProgram
Method: dispatch(III)V
Bytecode offset: 3
Target: org/lwjgl/opengl/GL46.glDispatchCompute(III)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/1.txt>)（已核对目标方法签名）。

命中归档：

- `acceleratedrendering-1.0.14-1.20.1-alpha.jar`

### 2. AsyncParticles 20.1.4.6

实际 GL 函数调用/句柄记录数：264；含辅助 API 的 GL 相关记录数：270；命中类数：26（按归档路径区分）。

```text
Class: fabric/fun/qu_an/minecraft/asyncparticles/client/core/particle/gpu_acceleration/opengl/ShaderCompiler
Method: createShaderProgram(ILjava/lang/String;Ljava/util/function/IntConsumer;)I
Bytecode offset: 86
Target: org/lwjgl/opengl/GL20C.glCreateShader(I)I
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/2.txt>)（已核对目标方法签名）。

命中归档：

- `AsyncParticles-20.1.4.6-1.20.1.jar`

### 3. 机械动力 Create 6.0.8（内嵌 Flywheel、Ponder）

实际 GL 函数调用/句柄记录数：199；含辅助 API 的 GL 相关记录数：200；命中类数：30（按归档路径区分）。

```text
Class: dev/engine_room/flywheel/backend/engine/indirect/DepthPyramid
Method: generate()V
Bytecode offset: 107
Target: org/lwjgl/opengl/GL46.glDispatchCompute(III)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/3.txt>)（已核对目标方法签名）。

命中归档：

- `create-1.20.1-6.0.8.jar!/META-INF/jarjar/Ponder-Forge-1.20.1-1.0.91.jar`
- `create-1.20.1-6.0.8.jar!/META-INF/jarjar/flywheel-forge-1.20.1-1.0.5.jar`

### 4. Embeddium 0.3.31

实际 GL 函数调用/句柄记录数：56；含辅助 API 的 GL 相关记录数：59；命中类数：24（按归档路径区分）。

```text
Class: me/jellysquid/mods/sodium/client/gl/shader/GlShader
Method: <init>(Lme/jellysquid/mods/sodium/client/gl/shader/ShaderType;Lnet/minecraft/resources/ResourceLocation;Ljava/lang/String;)V
Bytecode offset: 13
Target: org/lwjgl/opengl/GL20C.glCreateShader(I)I
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/4.txt>)（已核对目标方法签名）。

命中归档：

- `embeddium-0.3.31+mc1.20.1.jar`

### 5. EntityCulling 1.11.3（内嵌 TRender）

实际 GL 函数调用/句柄记录数：4；含辅助 API 的 GL 相关记录数：4；命中类数：2（按归档路径区分）。

```text
Class: dev/tr7zw/trender/gui/client/Scissors
Method: refreshScissors()V
Bytecode offset: 29
Target: org/lwjgl/opengl/GL11.glScissor(IIII)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/5.txt>)（已核对目标方法签名）。

命中归档：

- `entityculling-forge-1.11.3-mc1.20.1.jar!/META-INF/jars/TRender-1.0.17-1.20.1-forge-SNAPSHOT.jar`

### 6. FancyMenu 3.9.12

实际 GL 函数调用/句柄记录数：134；含辅助 API 的 GL 相关记录数：134；命中类数：2（按归档路径区分）。

```text
Class: de/keksuccino/fancymenu/util/rendering/glsl/GlslShaderRuntime
Method: compileShader(ILjava/lang/String;)I
Bytecode offset: 1
Target: org/lwjgl/opengl/GL20.glCreateShader(I)I
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/6.txt>)（已核对目标方法签名）。

命中归档：

- `fancymenu_forge_3.9.12_MC_1.20.1.jar`

### 7. Farmer's Ranch Mixin Core / FRMC 1.0.0

实际 GL 函数调用/句柄记录数：164；含辅助 API 的 GL 相关记录数：170；命中类数：12（按归档路径区分）。

```text
Class: com/y271727uy/FRMC/integration/acceleratedrendering/ArModelMeshUpload
Method: dispatch(Lcom/github/argon4w/acceleratedrendering/core/meshes/ServerMesh;III)I
Bytecode offset: 60
Target: org/lwjgl/opengl/GL45C.glDispatchCompute(III)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/7.txt>)（已核对目标方法签名）。

命中归档：

- `frmc-1.0.0.jar`

### 8. FTB Library 2001.2.13

实际 GL 函数调用/句柄记录数：3；含辅助 API 的 GL 相关记录数：3；命中类数：2（按归档路径区分）。

```text
Class: dev/ftb/mods/ftblibrary/ui/GuiHelper$Scissor
Method: scissor(Lcom/mojang/blaze3d/platform/Window;)V
Bytecode offset: 63
Target: org/lwjgl/opengl/GL11.glScissor(IIII)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/8.txt>)（已核对目标方法签名）。

命中归档：

- `ftb-library-forge-2001.2.13.jar`

### 9. GuideME 20.1.15

实际 GL 函数调用/句柄记录数：6；含辅助 API 的 GL 相关记录数：6；命中类数：2（按归档路径区分）。

```text
Class: guideme/internal/screen/DocumentScreen
Method: renderHoverOutline(Lguideme/document/block/LytDocument;Lguideme/render/RenderContext;)V
Bytecode offset: 36
Target: org/lwjgl/opengl/GL20.glLogicOp(I)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/9.txt>)（已核对目标方法签名）。

命中归档：

- `guideme-20.1.15.jar`

### 10. ImmediatelyFast 1.5.5

实际 GL 函数调用/句柄记录数：9；含辅助 API 的 GL 相关记录数：9；命中类数：4（按归档路径区分）。

```text
Class: net/raphimc/immediatelyfast/feature/sign_text_buffering/SignAtlasFramebuffer$Slot
Method: markFree()V
Bytecode offset: 75
Target: org/lwjgl/opengl/GL11C.glScissor(IIII)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/10.txt>)（已核对目标方法签名）。

命中归档：

- `ImmediatelyFast-Forge-1.5.5+1.20.4.jar`

### 11. Lava Fishing 1.2.1

实际 GL 函数调用/句柄记录数：11；含辅助 API 的 GL 相关记录数：11；命中类数：1（按归档路径区分）。

```text
Class: club/redux/sunset/lavafishing/item/ItemPromethiumArmor$Companion
Method: onRenderBlockScreen(Lnet/minecraftforge/client/event/RenderBlockScreenEffectEvent;)V
Bytecode offset: 209
Target: org/lwjgl/opengl/GL11.glGetInteger(I)I
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/11.txt>)（已核对目标方法签名）。

命中归档：

- `lavafishing-1.20.1-1.2.1-all.jar`

### 12. LDLib 1.0.52.a

实际 GL 函数调用/句柄记录数：86；含辅助 API 的 GL 相关记录数：89；命中类数：14（按归档路径区分）。

```text
Class: com/lowdragmc/lowdraglib/client/scene/WorldSceneRenderer
Method: unProject(IIZ)Lorg/joml/Vector3f;
Bytecode offset: 22
Target: org/lwjgl/opengl/GL11.glReadPixels(IIIIIILjava/nio/FloatBuffer;)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/12.txt>)（已核对目标方法签名）。

命中归档：

- `ldlib-forge-1.20.1-1.0.52.a.jar`

### 13. Library Ferret 4.0.0

实际 GL 函数调用/句柄记录数：3；含辅助 API 的 GL 相关记录数：3；命中类数：1（按归档路径区分）。

```text
Class: com/jtorleonstudios/libraryferret/gui/ScrollableTextUI
Method: m_88315_(Lnet/minecraft/client/gui/GuiGraphics;IIF)V
Bytecode offset: 86
Target: org/lwjgl/opengl/GL11.glScissor(IIII)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/13.txt>)（已核对目标方法签名）。

命中归档：

- `libraryferret-forge-1.20.1-4.0.0.jar`

### 14. Modern UI 3.12.0.1

实际 GL 函数调用/句柄记录数：397；含辅助 API 的 GL 相关记录数：403；命中类数：32（按归档路径区分）。

```text
Class: icyllis/arc3d/opengl/GLCaps_GL
Method: glDrawElementsInstanced(IIIJI)V
Bytecode offset: 7
Target: org/lwjgl/opengl/GL31C.glDrawElementsInstanced(IIIJI)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/14.txt>)（已核对目标方法签名）。

命中归档：

- `ModernUI-Forge-1.20.1-3.12.0.1-universal.jar`

### 15. Oculus Flywheel Compat 2.0.3

实际 GL 函数调用/句柄记录数：11；含辅助 API 的 GL 相关记录数：11；命中类数：4（按归档路径区分）。

```text
Class: top/leonx/irisflw/backend/IrisProgramLinker
Method: linkInternal(Ljava/util/List;Ljava/util/function/Consumer;)Ldev/engine_room/flywheel/backend/compile/core/LinkResult;
Bytecode offset: 0
Target: org/lwjgl/opengl/GL20.glCreateProgram()I
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/15.txt>)（已核对目标方法签名）。

命中归档：

- `oculus-flywheel-compat-Forge-2.0.3.jar`

### 16. Oculus 1.8.0

实际 GL 函数调用/句柄记录数：176；含辅助 API 的 GL 相关记录数：204；命中类数：28（按归档路径区分）。

```text
Class: net/irisshaders/iris/gl/IrisRenderSystem
Method: dispatchCompute(III)V
Bytecode offset: 3
Target: org/lwjgl/opengl/GL45C.glDispatchCompute(III)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/16.txt>)（已核对目标方法签名）。

命中归档：

- `oculus-mc1.20.1-1.8.0.jar`

### 17. Photon 1.1.17（另内嵌 LDLib）

实际 GL 函数调用/句柄记录数：107；含辅助 API 的 GL 相关记录数：110；命中类数：19（按归档路径区分）。

```text
Class: com/lowdragmc/photon/client/gameobject/particle/TrailParticle
Method: generateSmoothPathFromShader(Ljava/util/LinkedList;F)Ljava/util/LinkedList;
Bytecode offset: 444
Target: org/lwjgl/opengl/GL43.glDispatchCompute(III)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/17.txt>)（已核对目标方法签名）。

命中归档：

- `photon-forge-1.20.1-1.1.17.jar`
- `photon-forge-1.20.1-1.1.17.jar!/META-INF/jars/ldlib-forge-1.20.1-1.0.42.jar`

### 18. SDM Core 2001.3.0（另内嵌 ImGui）

实际 GL 函数调用/句柄记录数：163；含辅助 API 的 GL 相关记录数：163；命中类数：3（按归档路径区分）。

```text
Class: imgui/gl3/ImGuiImplGl3
Method: renderDrawData(Limgui/ImDrawData;)V
Bytecode offset: 681
Target: org/lwjgl/opengl/GL32.glDrawElements(IIIJ)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/18.txt>)（已核对目标方法签名）。

命中归档：

- `sdm-core-forge-2001.3.0.jar`
- `sdm-core-forge-2001.3.0.jar!/META-INF/jars/imgui-java-lwjgl3-1.88.0.jar`

### 19. 3D Skin Layers 1.11.3（内嵌 TRender）

实际 GL 函数调用/句柄记录数：4；含辅助 API 的 GL 相关记录数：4；命中类数：2（按归档路径区分）。

```text
Class: dev/tr7zw/trender/gui/client/Scissors
Method: refreshScissors()V
Bytecode offset: 29
Target: org/lwjgl/opengl/GL11.glScissor(IIII)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/19.txt>)（已核对目标方法签名）。

命中归档：

- `skinlayers3d-forge-1.11.3-mc1.20.1.jar!/META-INF/jars/TRender-1.0.17-1.20.1-forge-SNAPSHOT.jar`

### 20. Stellar View 0.5.3

实际 GL 函数调用/句柄记录数：20；含辅助 API 的 GL 相关记录数：22；命中类数：1（按归档路径区分）。

```text
Class: net/povstalec/stellarview/client/util/CelestialInstancedBuffer
Method: draw(I)V
Bytecode offset: 8
Target: org/lwjgl/opengl/GL31C.glDrawElementsInstanced(IIIJI)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/20.txt>)（已核对目标方法签名）。

命中归档：

- `Stellar.View-1.20.1-0.5.3-Forge.jar`

### 21. WATUT 1.2.3

实际 GL 函数调用/句柄记录数：1；含辅助 API 的 GL 相关记录数：1；命中类数：1（按归档路径区分）。

```text
Class: com/corosus/watut/client/screen/RenderHelper
Method: getPixelDataFromFrameBuffer()Ljava/nio/ByteBuffer;
Bytecode offset: 36
Target: org/lwjgl/opengl/GL11.glReadPixels(IIIIIILjava/nio/ByteBuffer;)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/22.txt>)（已核对目标方法签名）。

命中归档：

- `watut-forge-1.20.1-1.2.3.jar`

### 22. Xaero 小地图 26.6.0

实际 GL 函数调用/句柄记录数：92；含辅助 API 的 GL 相关记录数：92；命中类数：17（按归档路径区分）。

```text
Class: xaero/common/graphics/PixelBuffers
Method: glBindBuffer(II)V
Bytecode offset: 22
Target: org/lwjgl/opengl/GL15.glBindBuffer(II)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/23.txt>)（已核对目标方法签名）。

命中归档：

- `xaerominimap-forge-1.20.1-26.6.0.jar`
- `xaerominimap-forge-1.20.1-26.6.0.jar!/META-INF/jarjar/xaerolib-forge-1.20.1-1.7.3.jar`

### 23. Xaero 世界地图 1.47.0

实际 GL 函数调用/句柄记录数：81；含辅助 API 的 GL 相关记录数：83；命中类数：21（按归档路径区分）。

```text
Class: xaero/map/graphics/PixelBuffers
Method: glBindBuffer(II)V
Bytecode offset: 22
Target: org/lwjgl/opengl/GL15.glBindBuffer(II)V
```

[JDK javap 反汇编证据](<D:/document/dev/GitHub/VulkanForge/audit-gl/javap/24.txt>)（已核对目标方法签名）。

命中归档：

- `xaeroworldmap-forge-1.20.1-1.47.0.jar`
- `xaeroworldmap-forge-1.20.1-1.47.0.jar!/META-INF/jarjar/xaerolib-forge-1.20.1-1.7.3.jar`

## 机器可读证据及范围

[完整扫描 JSON](<scan.json>) 保存所有归档、模组元数据、实际调用类/方法/偏移/目标、错误及反射线索。[汇总 JSON](<summary.json>) 保存按顶层 JAR 归属的命中和独立验证结果。

本次唯一的“有 GL 引用且反射调用但无直接 GL 调用”线索来自 VulkanMod 内层 JAR 的 CreateDynamicObjectContract；未发现需另列第三方确定冲突的新对象。这类线索不等于已证实执行裸 GL。

所有操作仅读取实例，没有删除、移动、禁用、替换任何模组，没有启动游戏或下载依赖。
