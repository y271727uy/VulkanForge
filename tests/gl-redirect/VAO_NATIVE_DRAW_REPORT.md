# VulkanForge GL VAO / 原生绘制 / fence 交付报告

## 结果与验收边界

本轮实现 A 的 VAO、属性指针、输入 location、原生非间接绘制，并实现 B 的同步创建 fence。C 的 DSA 顶点数组保持缺口。所有实现均为通用兼容层功能；未修改模组黑名单、Arc3D/Flywheel 集成或能力宣告，未启动游戏，未下载 Gradle/JDK/依赖。Gradle 继续使用 D 盘缓存。

两条重点审查结论：

1. **任意 GL 属性布局没有装进 MC VertexFormat。** 新入口使用独立不可变 [VertexInputLayout](<src/main/java/net/vulkanmod/vulkan/shader/VertexInputLayout.java>)，由 [Pipeline.Builder.explicit](<src/main/java/net/vulkanmod/vulkan/shader/Pipeline.java>) 构建。管线缓存 key 包含 program、链接 generation 和实际提交的完整显式布局。规范化后等价的布局可以共享管线。
2. **失败的原生绘制直接拒绝。** [drawNative](<src/main/java/net/vulkanmod/integration/opengl/GlProgramRuntime.java>) 在完整 CPU packet 准备成功后才接触 GPU 边界，失败不调用 MC 路径。真实运行时离线测试同时统计 native 与 MC 两种提交。原有 `drawIfSelected(RenderedBuffer)` 仍使用原来的 MC 格式入口。

本报告不将 CPU 测试、编译成功或字节码转换成功解释为 GPU 画面验收。

## 验证结果

最终源码的两个验收套件全部通过，真实退出码均为 0。最终结果：

| 检查 | 基线 | 当前结果 |
|---|---:|---:|
| 真实 JS / ASM / JVM | 801 断言 | 981 断言 |
| 真实派发 | 4686 断言 | 6620 断言 |
| 服务核心 / 能力政策 | 194 断言 | 194 断言 |
| 真实 CPU buffer / UBO | 140 断言 | 140 断言 |
| 真实 std140 前端 | 63 断言 | 63 断言 |
| 真实 VAO / packing / Vulkan structs | 新增 | 637 断言 |
| 同步对象语义 | 新增 | 107 断言 |
| 真实 libffi uint64 callback ABI | 新增 | 54 断言 |
| 真实 shaderc / SPIR-V / 链接 | 191 断言 | 240 断言，通过 |
| 真实 drawNative / MC 路径边界 | 新增 | 93 断言，通过 |
| compileJava / 服务 jar | — | BUILD SUCCESSFUL，真实退出码 0 |
| 生成器幂等 | — | 四份输出 SHA-256 一致 |
| 服务产物 | 148 映射 | 208 映射，资源逐字节一致，服务注册存在 |

验收命令：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-redirect/run.ps1 -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-program/run.ps1 -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
$env:JAVA_HOME = 'D:\java\jdk17'
cmd /d /c '.\gradlew.bat --offline --no-daemon -Dorg.gradle.java.installations.auto-download=false compileJava :GLRedirectService:jar 2>&1'
```

主重定向套件已经串联同步对象、真实 libffi 和原生绘制运行时套件。测试只使用缓存的 LWJGL/shaderc/native memory/libffi；不创建 GL context 或 Vulkan device。Gradle 使用 `--offline`，任务名 `downloadMcpConfig` 不代表发生联网下载。

证据：[重定向及语义日志](<build/gl-redirect-tests/vao-regression-final.txt>)、[shaderc 日志](<build/gl-redirect-tests/vao-shaderc-final.txt>)、[Gradle 日志](<build/gl-redirect-tests/vao-gradle-final.txt>)、[生成器检查](<build/gl-redirect-tests/vao-generator-check.txt>)、[服务产物检查](<build/gl-redirect-tests/vao-packaging-check.txt>)。服务 jar 内共享资源路径是 `glredirect/vulkanmod_gl_redirect_mappings.json`。

## 转换覆盖率：如实不变

扫描同一批本地 libs jar（含嵌套 jar），使用同一排除规则和真实服务 scanner/rewriter，不启用额外 source-covered what-if。

```text
前：TOTAL candidates=88 convert=72 incomplete=16 mappings=148
后：TOTAL candidates=88 convert=72 incomplete=16 mappings=208
变化：新增 60 个精确 LWJGL 签名；可转换类 +0；不完整类 -0。
```

逐类证据：[改动前](<build/gl-redirect-tests/vao-coverage-before-detail.txt>)、[改动后](<build/gl-redirect-tests/vao-coverage-after-detail.txt>)。共有 87 个唯一候选类；同名的 xaerolib 类分别出现在两个 jar 中，因此报告合计 88。逐类状态没有变化。

用户指定的 Pointer/IPointer、enable、BaseVertex 和 fence 缺口在这批 jar 中全部集中于 `icyllis.arc3d.opengl.GLCaps_GL`。它仍是 INCOMPLETE；本轮没有修改其集成代码，只是通用映射覆盖增加。下列 13 个旧阻塞签名已消除：

| 原精确签名 | 结果 |
|---|---|
| `GL11C.glDrawArrays(III)V` | 已映射，类仍 INCOMPLETE |
| `GL11C.nglDrawElements(IIIJ)V` | 已映射，类仍 INCOMPLETE |
| `GL20C.glEnableVertexAttribArray(I)V` | 已映射，类仍 INCOMPLETE |
| `GL20C.glVertexAttribPointer(IIIZIJ)V` | 已映射，类仍 INCOMPLETE |
| `GL30C.glVertexAttribIPointer(IIIIJ)V` | 已映射，类仍 INCOMPLETE |
| `GL31C.glDrawArraysInstanced(IIII)V` | 已映射，类仍 INCOMPLETE |
| `GL31C.glDrawElementsInstanced(IIIJI)V` | 已映射，类仍 INCOMPLETE |
| `GL32C.glFenceSync(II)J` | 已映射，类仍 INCOMPLETE |
| `GL32C.nglClientWaitSync(JIJ)I` | 已映射，类仍 INCOMPLETE |
| `GL32C.nglDeleteSync(J)V` | 已映射，类仍 INCOMPLETE |
| `GL32C.nglDrawElementsBaseVertex(IIIJI)V` | 已映射，类仍 INCOMPLETE |
| `GL32C.nglDrawElementsInstancedBaseVertex(IIIJII)V` | 已映射，类仍 INCOMPLETE |
| `GL33C.glVertexAttribDivisor(II)V` | 已映射，类仍 INCOMPLETE |

该类仍有 MapBufferRange、采样器对象、shader binary、base-instance、分离顶点绑定等范围外调用。报告每类缺口有输出上限，移除前面的缺口后会露出后面的旧缺口，不能把这些解释为本轮引入的新缺失。

可选 C 未做，因此 `icyllis.modernui.mc.testforge.trash.GLVertexFormat` 和 `GLVertexAttrib` 仍因 DSA 顶点数组函数保持 INCOMPLETE。其他候选类和黑名单结果均未变化。

新的缺口前 10（均阻塞 1 个类，同次数沿用报告输出次序）：

| 排名 | 缺口签名（owner 均以 org/lwjgl/opengl/ 开头） |
|---:|---|
| 1 | `GL41C.glShaderBinary(Ljava/nio/IntBuffer;ILjava/nio/ByteBuffer;)V` |
| 2 | `GL.getFunctionProvider()Lorg/lwjgl/system/FunctionProvider;` |
| 3 | `GLDebugMessageAMDCallback.<init>()V` |
| 4 | `GL45C.glIsTexture(I)Z` |
| 5 | `GL33C.glSamplerParameterf(IIF)V` |
| 6 | `GL42C.glDrawArraysInstancedBaseInstance(IIIII)V` |
| 7 | `GL45C.glVertexArrayAttribFormat(IIIIZI)V` |
| 8 | `GL30C.glClearBufferiv(IILjava/nio/IntBuffer;)V` |
| 9 | `GL45C.glReadBuffer(I)V` |
| 10 | `GL45C.glGenerateTextureMipmap(I)V` |

## 语义和数据流

### VAO 与生命周期

每个 VAO 保存属性 enable、size/type、normalized/integer、stride、offset、来源 buffer 对象和 unsigned divisor，以及自己的 ELEMENT_ARRAY_BUFFER。ARRAY_BUFFER 仍是全局绑定，Pointer 捕获调用当时的来源对象。生成名字和第一次绑定创建状态分开，未知名字不能绑定。

返工修正：VAO 0 时 ELEMENT_ARRAY_BUFFER 使用独立、带引用计数的默认槽位，允许上传、SubData、Map/Unmap 和读回；新 VAO 不继承它，绑定 VAO 遮蔽它，切回 0（包括删除当前 VAO）恢复它。查询始终同步当前生效槽位。删除 buffer 总会解除默认槽位引用，即使它被 VAO 遮蔽；不修改不同对象的当前 VAO 绑定。VAO 0 的属性修改与绘制仍拒绝，默认槽位不是可绘制 VAO。

删除 buffer 清除普通绑定，并从**当前绑定 VAO**自动解除引用；未绑定 VAO 按 GL 容器规则保留对象，CPU 数据延迟到最后一个引用释放时才销毁。删除名字后不能按原名字重新绑定。删除 VAO 释放全部引用，删除当前 VAO 恢复绑定 0。测试覆盖多个 VAO 共享对象、当前/未绑定删除和最终释放。

既有 GL30/GL30C 和 MC 的三个 VAO 生命周期入口统一到同一份存储，避免独立计数器产生名字冲突。MC BufferUploader 的绘制实现不改。

### 输入链接

顶点 `layout(location=N)` 优先于链接前 bind 请求，其次在空闲连续范围自动分配。矩阵按列、数组按元素占用位置。活动输入通过实际优化后顶点 SPIR-V 的 Input/Location 反射确定；未使用输入不要求提供 buffer。预绑定变化仅影响下次链接，成功 relink 更新 generation，失败保留旧 executable，但原生绘制与查询拒绝失败链接状态。

查询支持数组元素和矩阵列步进，区分标量与单元素数组。非法 program、未链接、位置越界、保留名称按 GL 错误处理。位置重叠/无法实现的别名或声明形态明确失败并有编译/链接日志。

### 打包与提交

先验证全部启用属性、索引及参数，随后把交错/多来源数据转换成每属性 16 字节的 float32/sint32/uint32 四分量 slot。binding 0 按顶点取值，binding 1 按实例取值；divisor>0 在 CPU 按 `floor(instance/divisor)` 展开，Vulkan 使用 INSTANCE input rate，仍以真实 instanceCount 提交。

顶点流保留 `0..maxReferencedVertex` 前缀，POINTS 的 Arrays 保留 firstVertex；其他图元生成绝对索引。BaseVertex 只在 CPU 索引加一次。着色器的 VertexID/InstanceID 分别对应真实有效顶点号与从 0 开始的实例号，不通过重编号改变其语义。

u8 索引统一转 u16；超过 65535 时转 u32，u32 源保留 u32。LINES/LINE_STRIP、TRIANGLES/TRIANGLE_STRIP/TRIANGLE_FAN 转换为列表索引；三角形循环旋转、线段交换端点，将 GL 默认 LAST provoking vertex 对应到 Vulkan FIRST，保持绕序和 flat 插值来源。丢弃不完整列表尾部，POINTS 直接提交。

设备输入限制与真实 vertex format feature 在建管线前校验；UBO/采样器复用现有设施。缺失的 buffer/纹理或不足范围不补零。规范要求的缺省属性分量和禁用属性初始值 `(0,0,0,1)` 是 GL 值，不是错误后的补值。

### Fence 与完成

fence 校验后同步完成此前 GPU 工作，完成成功才发布唯一、不复用的 long 句柄。有效 fence 的零超时查询返回 ALREADY_SIGNALED 有真实完成依据。创建时已经完成，因此有限时间等待也无需等待；WaitSync 在单队列、已完成前提下仅校验。非法/删除句柄、flags、server timeout 与查询输出均校验。

完成边界沿用 GlFrameSync；新增帧外 pending upload 提交与 device idle 等待，避免未录制时 flush 直接返回却错误宣告完成。Vulkan fence wait 只有 SUCCESS 才登记已完成。提交/等待失败不发布 sync，记 INVALID_OPERATION。

## 简化、上限和未实现语义

1. 最多 16 个属性位置。每次 packet 的流和索引总字节预算 256 MiB，另有受同一预算约束的索引准备数组；分配失败或超过预算报 OUT_OF_MEMORY。它不是 GPU/CPU 总内存上限，Drawer 合并上传会临时再复制一次流。
2. 为保留 VertexID 复制完整前缀，稀疏大索引/大 first 成本较高；divisor 展开和规范化转换也有 CPU/内存代价。尚未做零拷贝、原布局直接取值或 divisor 扩展优化。
3. Pointer 支持 byte/ubyte/short/ushort/int/uint/float/half/double 转 float；IPointer 支持前六种整数类型，均可输入 int/uint：按源符号扩展或零扩展成 32 位后按位写入，SINT/UINT 格式由 shader 输入决定。BGRA、packed、GL_FIXED、LPointer/double shader 输入等不支持，明确报错或保留缺口。仅浮点／整数输入类别不兼容时拒绝，不再要求整数源与 shader 的 signedness 一致。
4. VAO 0 下属性修改和绘制、客户端属性/索引数组、mapped buffer 参与绘制、越界/溢出、无程序/链接失败均拒绝。VAO 0 的 ELEMENT buffer 绑定与数据操作不在拒绝范围内。未加入的重载保持缺口；不解引用客户端索引地址作为替代数据。
5. LINE_LOOP、QUADS、PATCHES 等本轮范围外模式报 INVALID_ENUM 并日志。POINTS 仅支持固定大小 1.0；用户源码引用 gl_PointSize 明确编译失败，不支持 GL_PROGRAM_POINT_SIZE。primitive restart、base-instance、multi-draw/indirect、分离顶点绑定、DSA 顶点数组保持缺口。
6. 禁用属性只实现 GL 初始通用属性值；通用属性 setter 未新增映射。合法但未支持的 alias 绑定明确链接失败。显式 location 只支持顶点输入，其他声明形态明确编译失败。
7. 原有 GLSL/UBO/采样器子集限制继续有效。活动输入反射不是完整驱动级跨阶段链接优化器。未绑定/未分配的采样纹理在原生路径被拒绝。
8. fence 创建是阻塞的全完成操作，可能显著影响性能；没有实现异步 fence 插入和有限超时等待优化。本轮所有有效 fence 都已完成，不存在伪造的未完成轮询状态。
9. 原生函数提供器仍保留原来的 shader lifecycle 等未支持项；本轮只把 VAO、原生 draw 与 sync 注册到同一语义。能力 flags 仍全部为 false。
10. 对象名字与临时 native memory 由渲染线程所有。原生调用者提供的批量输出/字符串指针仍遵守 LWJGL 的有效地址契约；绘制数据只来自经过范围校验的 CPU buffer store。

## 需要游戏 / GPU 的验证清单

本轮没有执行以下验证，也没有启动游戏：

- 实际 Vulkan pipeline/descriptor 创建与输入 format、两 binding、上传对齐和跨帧退休的 validation layer 检查。
- float/normalized/ivec/uvec、矩阵/数组属性、稀疏 location、多个来源、divisor 的真实 shader 输出。
- POINTS、列表/strip/fan 的覆盖、绕序、剔除、flat 插值；VertexID/InstanceID 与 BaseVertex 真实 GPU 结果。
- UBO/采样器和当前 FBO/pass/viewport/scissor 的组合，shader owner 切换与失败后下一次 MC 绘制恢复。
- 保留的 BufferUploader 路径在世界、GUI、后处理和已有集成中的画面回归。
- 帧内/帧外 fence 的真实 GPU 完成、连续 finish/readback 后 pass 恢复，以及同步创建对帧时间的影响。
- 服务 jar 在真实 ModLauncher SERVICE 层部署、启动和 all-or-nothing 实际转换；字节码扫描不是模组功能/频率/画面验收。
- 上轮积累的 UBO dynamic offset、PBO 上传/下载图像、FBO ownership 等待验证项仍需一并检查。

## 改动文件清单

语义与运行时：

- [VkGlVertexArray](<src/main/java/net/vulkanmod/gl/VkGlVertexArray.java>)、[VkGlBuffer](<src/main/java/net/vulkanmod/gl/VkGlBuffer.java>)：对象状态、引用生命周期、CPU 范围读取。
- [GlVertexDraw](<src/main/java/net/vulkanmod/integration/opengl/GlVertexDraw.java>)：校验、打包、索引/图元转换。
- [GlProgramRuntime](<src/main/java/net/vulkanmod/integration/opengl/GlProgramRuntime.java>)、[GlProgramPipelines](<src/main/java/net/vulkanmod/integration/opengl/GlProgramPipelines.java>)：原生提交、资源校验、显式布局缓存。
- [GlProgramCompiler](<src/main/java/net/vulkanmod/integration/opengl/shader/GlProgramCompiler.java>)、[GlShaderProgramStore](<src/main/java/net/vulkanmod/integration/opengl/shader/GlShaderProgramStore.java>)：位置分配/查询与真实 SPIR-V。
- [GlSyncObjects](<src/main/java/net/vulkanmod/integration/opengl/GlSyncObjects.java>)、[GlFrameSync](<src/main/java/net/vulkanmod/integration/opengl/GlFrameSync.java>)、[Renderer](<src/main/java/net/vulkanmod/vulkan/Renderer.java>)：同步句柄、完成边界及等待成功检查。
- [GlCompatQueries](<src/main/java/net/vulkanmod/integration/opengl/GlCompatQueries.java>)、[GlCoreFunctions](<src/main/java/net/vulkanmod/integration/opengl/GlCoreFunctions.java>)：上限查询与精确适配。
- [GlFunctionRegistry](<src/main/java/net/vulkanmod/integration/opengl/GlFunctionRegistry.java>)、[GlNativeKind](<src/main/java/net/vulkanmod/integration/opengl/GlNativeKind.java>)、[GlNativeCall](<src/main/java/net/vulkanmod/integration/opengl/GlNativeCall.java>)、[GlNativeTrampolineManager](<src/main/java/net/vulkanmod/integration/opengl/GlNativeTrampolineManager.java>)、[GlProviderRuntimeProbe](<src/main/java/net/vulkanmod/integration/opengl/GlProviderRuntimeProbe.java>)：语义提供器与固定 uint64 ABI。

Vulkan 与既有入口：

- [VertexInputLayout](<src/main/java/net/vulkanmod/vulkan/shader/VertexInputLayout.java>)、[Pipeline](<src/main/java/net/vulkanmod/vulkan/shader/Pipeline.java>)、[GraphicsPipeline](<src/main/java/net/vulkanmod/vulkan/shader/GraphicsPipeline.java>)、[Drawer](<src/main/java/net/vulkanmod/vulkan/Drawer.java>)。
- [GL30M](<src/main/java/net/vulkanmod/mixin/compatibility/gl/GL30M.java>)、[GL30CM](<src/main/java/net/vulkanmod/mixin/compatibility/gl/GL30CM.java>)、[GlStateManagerM](<src/main/java/net/vulkanmod/mixin/render/GlStateManagerM.java>)：VAO 生命周期统一。

生成器与四份生成产物（只运行脚本更新生成区域）：

- [生成脚本](<tests/gl-redirect/generate_core_mappings.py>)、[派发](<GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java>)、[映射](<GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json>)、[JS 白名单](<GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js>)、[适配测试桩](<tests/gl-redirect/stubs/net/vulkanmod/integration/opengl/GlCoreFunctions.java>)。

测试与文档：

- [顶点语义测试](<tests/gl-redirect/VertexSemanticRegressionTest.java>)、[buffer 回归](<tests/gl-redirect/BufferSemanticRegressionTest.java>)、[JS 回归](<tests/gl-redirect/GlRedirectRegressionTest.java>)、[派发回归](<tests/gl-redirect/DispatchRegressionTest.java>)、[真实 shaderc 回归](<tests/gl-program/GlProgramNativeTest.java>)。
- [buffer 状态桩](<tests/gl-redirect/buffer-stubs/net/vulkanmod/vulkan/VRenderSystem.java>)、[派发程序桩](<tests/gl-redirect/stubs/net/vulkanmod/integration/opengl/GlProgramRuntime.java>)、[主 runner](<tests/gl-redirect/run.ps1>)、[README](<tests/gl-redirect/README.md>)、本报告。
- [同步语义测试](<tests/gl-sync/SyncSemanticRegressionTest.java>)、[真实 ABI 测试](<tests/gl-sync/NativeAbiRegressionTest.java>)、[同步 runner](<tests/gl-sync/run.ps1>)、[完成边界桩](<tests/gl-sync/stubs/net/vulkanmod/integration/opengl/GlFrameSync.java>)、[同步状态桩](<tests/gl-sync/stubs/net/vulkanmod/vulkan/VRenderSystem.java>)。
- [原生运行时测试](<tests/gl-native-draw/GlNativeDrawRuntimeTest.java>)、[原生 runner](<tests/gl-native-draw/run.ps1>)、[原生测试说明](<tests/gl-native-draw/README.md>)、[输出忽略规则](<tests/gl-native-draw/.gitignore>)，及其外部边界桩：[日志](<tests/gl-native-draw/stubs/net/vulkanmod/Initializer.java>)、[RenderSystem](<tests/gl-native-draw/stubs/com/mojang/blaze3d/systems/RenderSystem.java>)、[VertexFormat](<tests/gl-native-draw/stubs/com/mojang/blaze3d/vertex/VertexFormat.java>)、[BufferBuilder](<tests/gl-native-draw/stubs/com/mojang/blaze3d/vertex/BufferBuilder.java>)、[查询](<tests/gl-native-draw/stubs/net/vulkanmod/integration/opengl/GlCompatQueries.java>)、[状态](<tests/gl-native-draw/stubs/net/vulkanmod/vulkan/VRenderSystem.java>)、[Renderer](<tests/gl-native-draw/stubs/net/vulkanmod/vulkan/Renderer.java>)、[管线](<tests/gl-native-draw/stubs/net/vulkanmod/integration/opengl/GlProgramPipelines.java>)。

产物：[服务 jar](<GLRedirectService/build/libs/VulkanMod-GLRedirectService-0.8-forge-1.20.1.jar>)。本轮构建范围是主项目 compileJava 和服务 jar，没有将现有主模组 jar 冒充为已更新的完整发行产物。
