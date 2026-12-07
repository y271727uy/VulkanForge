# VulkanForge GL buffer / UBO 能力族交付报告

## 结果与边界

本次只扩展通用 GL 兼容层，没有针对具体模组增加适配，没有修改黑名单、Flywheel 或 Arc3D 集成。开始时工作区已有大量未提交改动；这些旧改动保留，不计入本次成果。没有启动游戏、创建 GL/Vulkan 上下文、下载 Gradle/JDK/依赖，也没有迁移 D 盘缓存。

- 新增 23 个精确 LWJGL 形态签名，统一适用于 GLxx/GLxxC owner 家族。
- CPU buffer 数据是支持范围内的权威副本。外部 std140 块通过现有逐帧 UBO 上传机制在实际 `update(ptr)` 时读取当前绑定和当前数据，不创建常驻 GPU buffer。
- `GlCompatCapabilities.SUPPORTED` 仍为空；没有宣告 OpenGL31、ARB_uniform_buffer_object 或 ARB_shader_storage_buffer_object。
- 所有离线测试、主项目 Java 编译和服务 jar 构建通过。离线转换覆盖率不是模组运行成功率，也不是 GPU/视觉验收。

## 验证结果

| 验证 | 基线 | 最终 |
|---|---:|---:|
| 真实 JS / ASM / JVM | 660 断言 | 729 断言，通过 |
| 真实派发 | 3241 断言 | 3979 断言，通过 |
| 服务核心与能力政策 | 96 断言 | 187 断言，通过 |
| 真实 CPU buffer / UBO.update | 本次新增 | 134 断言，通过 |
| 真实 std140 纯 Java 前端 | 本次新增 | 63 断言，通过 |
| 真实 shaderc / SPIR-V / program | 扩展原有测试 | 191 断言，通过 |
| compileJava | — | 成功 |
| :GLRedirectService:jar | — | 成功 |
| 生成器四个输出幂等 | — | SHA-256 比较通过 |
| 服务 jar 打包 | — | 124 条映射逐字节一致，ModLauncher 服务注册存在 |

执行命令：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-redirect/run.ps1 `
  -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'

powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-program/run.ps1 `
  -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'

$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
$env:JAVA_HOME = 'D:\java\jdk17'
.\gradlew.bat --offline --no-daemon -Dorg.gradle.java.installations.auto-download=false compileJava :GLRedirectService:jar

python tests/gl-redirect/generate_core_mappings.py .
```

Gradle 保留原生退出码的最终验证为 0。首次日志也显示 BUILD SUCCESSFUL，但 PowerShell 将编译器 stderr 上的警告记录为 NativeCommandError，导致外层状态 1；随后用 `cmd /c ... 2>&1` 明确合并输出并检查实际退出码。既有 Mixin 可见性、废弃 API 与 Gradle 弃用警告未冒充本次编译错误，也未通过联网重试解决。

证据日志：
- [最终隔离回归](<build/gl-redirect-tests/ubo-regression-verified.txt>)。
- [真实 shaderc 回归](<build/gl-redirect-tests/ubo-shaderc-final.txt>)。
- [最终离线 Gradle 构建](<build/gl-redirect-tests/ubo-gradle-final.txt>)。
- [覆盖率改动前](<build/gl-redirect-tests/ubo-coverage-before.txt>)、[覆盖率改动后](<build/gl-redirect-tests/ubo-coverage-after.txt>)。

服务产物：[VulkanMod GLRedirectService jar](<GLRedirectService/build/libs/VulkanMod-GLRedirectService-0.8-forge-1.20.1.jar>)。这不是主模组完整 jar 的交付；本次按要求执行的是 compileJava 与服务 jar。

## 离线覆盖率对比

使用同一批本地 libs jar、同一排除政策和真实服务扫描/重写器；包含内嵌 jar，不加载模组类，也不启用 source-covered 的额外 what-if 选项。

```text
前：TOTAL candidates=88 convert=62 incomplete=26 mappings=101
后：TOTAL candidates=88 convert=65 incomplete=23 mappings=124
变化：候选不变；可转换 +3；不完整 -3；映射 +23。
```

- LDLib：14 个候选，11 → 13 可转换，3 → 1 不完整。
- `ShaderUBO`：**INCOMPLETE → REWRITTEN**，原有七个阻塞签名全部覆盖。
- `ShaderSSBO`：**INCOMPLETE → REWRITTEN**，仅表示全部调用位点现在都有派发映射，**不表示实现了 SSBO**。`glShaderStorageBlockBinding` 记 GL_INVALID_OPERATION；SSBO target 不支持，相关 buffer 调用记 GL_INVALID_ENUM；GLSL `buffer` 块编译失败。能力标志为 false，调用方应走自己的回退。不能把这个转换类计数解释成 SSBO 功能成功。
- ModernUI jar 的通用扫描结果：16 → 17 可转换，16 → 15 不完整；这是通用新增签名的自然结果，没有修改其 Arc3D 集成。

新的缺口前 10（次数为包含该精确缺口的被阻塞类数；相同次数沿用报告输出次序，不表示额外优先级）：

| 排名 | 类数 | 缺口签名 |
|---:|---:|---|
| 1 | 3 | `org/lwjgl/opengl/GL11.glFinish()V` |
| 2 | 2 | `org/lwjgl/opengl/GL11C.glGetString(I)Ljava/lang/String;` |
| 3 | 2 | `org/lwjgl/opengl/GL11.glTranslatef(FFF)V` |
| 4 | 2 | `org/lwjgl/opengl/GL33C.glBindSampler(II)V` |
| 5 | 1 | `org/lwjgl/opengl/GL.getFunctionProvider()Lorg/lwjgl/system/FunctionProvider;` |
| 6 | 1 | `org/lwjgl/opengl/GLDebugMessageAMDCallback.<init>()V` |
| 7 | 1 | `org/lwjgl/opengl/GL45C.glIsTexture(I)Z` |
| 8 | 1 | `org/lwjgl/opengl/GL11C.glFlush()V` |
| 9 | 1 | `org/lwjgl/opengl/GL45C.glVertexArrayAttribFormat(IIIIZI)V` |
| 10 | 1 | `org/lwjgl/opengl/GL11.glMultMatrixf(Ljava/nio/FloatBuffer;)V` |

这些函数本轮保持缺口，没有为了增加转换数量添加空成功实现。

## 语义与数据流

### Buffer 与绑定点

普通 ARRAY、ELEMENT_ARRAY、PIXEL_PACK、PIXEL_UNPACK 路径保留，新增 UNIFORM_BUFFER。按 GL 核心语义检查非零对象名是否已生成。Base/Range 绑定同时更新普通 UNIFORM_BUFFER target。

- `BindBufferBase` 引用整个当前 store，重新 BufferData 后大小和地址随之变化。
- `BindBufferRange` 保存固定 offset/size，重新分配不会变为整个 store。
- Range offset 按兼容层声明的 16 字节对齐；不要求 size 为 16 的倍数。
- 删除 buffer 清除全部普通与索引绑定，然后释放 CPU 内存。
- SubData 只写已分配区间，不扩容、不重新分配；GetSubData 从同一 CPU 数据读回。
- 指针、float[]、int[] 及 NIO 读回按 native 数值表示处理；调用方 position/limit 保持不变。只读目标在语义层拒绝，避免直接地址绕过只读保护。
- 非法 target/usage 记 INVALID_ENUM；负数、越界、非法索引记 INVALID_VALUE；未绑定、映射状态冲突等记 INVALID_OPERATION。超过 Java ByteBuffer 单存储容量的合法正 size 记 OUT_OF_MEMORY。失败不修改已有 store 或绑定。

### Program、布局与上传

数据流：块名 → program 内块索引 → 当前 GL 绑定点 → 当前 buffer 对象及 range → `GlBufferUniformBlock.update` → 当帧 uniform buffer。

- 接受显式 `layout(std140)`，可选十进制整数 `binding=` 和可选实例名。
- 支持 float/int/uint/bool、相关 2/3/4 分量向量、2/3/4 方阵与单维定长成员数组；方阵别名归一化。
- `array[1]` 仍是数组，使用 std140 数组对齐/stride；vec3 后 float 可位于 offset 12。
- 跨阶段同名块成员及顺序、类型和布局必须一致。实例名可不同，但有无实例须一致。只有一阶段显式 binding 时采用该值；两阶段不同显式值链接失败。
- GenericUniforms 保留 Vulkan binding 0，原采样器仍是 1..N；外部块从 N+1 起，每块独立 descriptor。GL 绑定点不会被当成 Vulkan descriptor 编号。
- 未找到块返回 GL_INVALID_INDEX（Java -1）而不记错；非法 program、未链接、非法块索引/绑定点按相应错误返回。
- 成功 relink 重置初始绑定，失败 relink 保留现有 executable 的数据和绑定；失败链接后的新块查询仍拒绝。生命周期沿用原 Store 行为。
- 每次绘制（包括命中管线缓存）先验证当前数据绑定；真正 update 再解析当前绑定点和 CPU 地址，不缓存数据快照。
- 绑定无效时记 GL 错误并拒绝本次自定义 draw，不补零、不回退到 MC 替画。设备实际 UBO descriptor 数量/range 更低时，在创建兼容管线前记错并明确记录日志。

## 上限、简化与未实现

1. 32 个 GL UBO 绑定点；单 program 最多 7 个外部块；每块最大 64 KiB；Range offset 对齐 16。GenericUniforms 另占一个动态 UBO，实际 Vulkan 设备限制另行检查。总 CPU store 受 Java ByteBuffer 的 int 容量限制，分配不足报 OUT_OF_MEMORY；不代表每个 buffer 都限制为 64 KiB。
2. **只支持可证明的显式 std140 子集。** shared、packed、缺省布局、std430、显式 column_major/row_major、成员 layout(offset/align)、结构体、非方阵、double/opaque 类型、实例数组、运行时数组、多维数组、逗号组合成员及其他无法证明的形态明确编译/链接失败。默认列主序支持。GenericUniforms 块名保留；使用该外部块名会链接失败。不是通用 GLSL 反射器或完整 GL linker，沿用声明级元数据，不承诺驱动级 inactive-resource 优化/裁剪。
3. **不支持 SSBO、transform feedback 或其他 GPU 对这些 GL buffer 的写入。** CPU 权威假设限于本兼容 owner 的支持范围；没有宣告相关能力。
4. **MapBufferRange / nglMapBufferRange / 持久映射 / 显式 flush 不新增映射，仍为缺口。** 既有 MapBuffer 支持整 store 的 map/unmap 状态与 access 校验；四参数 LWJGL 形态只限制返回的 Java view 长度，映射对象仍是整个 store，不复用可选 oldBuffer。BufferData 替换 store 会结束旧映射。已失效的旧 Java view 无法被撤销，调用者不得继续访问；与 native 地址一样存在生命周期契约。
5. 传入 native 地址须由调用者保证有效。空的非零长度源/目标会被拒绝，但无法在 Java 层证明任意非零 native 地址的可访问性。新增 NIO 上传适配按 LWJGL 地址/remaining 约定处理，不扩展其 direct-buffer 使用约束。
6. 仅新增任务相关 FloatBuffer/IntBuffer、float[]/int[] 重载与 native Data/SubData/GetSubData；其他 short/long/double 形态、完整 buffer 查询/反射与 DSA buffer 能力不宣告。本次可选 glCreateBuffers() 实现了单对象创建，不意味着支持全套 DSA。
7. BufferData 的空数据存储内容遵循 GL 的未定义初始内容，不承诺清零；无效/不足的 UBO 绑定则明确拒绝，而非上传未定义补值。
8. 本轮没有扩大已有普通 uniform、采样器、程序生命周期或非 UBO GLSL 的支持承诺；原有约束继续存在。

## 需要游戏 / GPU 的后续验证

本轮没有启动游戏。真实 shaderc 和 SPIR-V 检查已经离线完成，**不列为必须开游戏才能验证**；真实 UBO.update 的 CPU 拷贝也已离线验证。仍未验证：

- 真实 Vulkan 设备上 descriptor layout 创建、dynamic offset 绑定和帧内上传后的 GPU 取值。
- 实际 Minecraft 绘制调用、render-thread ownership、管线切换和异常拒绝路径在游戏运行中的表现。
- PIXEL_PACK/UNPACK 的真实纹理上传/下载图像正确性及与 UBO 共享对象时的 GPU 输出；这里只验证旧 CPU 接口/状态不被破坏。
- 第三方实际功能路径、调用频率、画面正确性、性能与逐帧行为。ShaderUBO REWRITTEN 只证明离线转换验收。
- 服务 jar 在真实 ModLauncher SERVICE 层的部署/启动和 JS fallback 的实际运行门控，沿用原有未实机验证边界。

## 本次文件清单

### 语义、编译与绘制

- [VkGlBuffer](<src/main/java/net/vulkanmod/gl/VkGlBuffer.java>)：CPU store、传输、映射、绑定、删除、错误和即时读取。
- [GlBufferLimits](<src/main/java/net/vulkanmod/gl/GlBufferLimits.java>)：共享上限。
- [GlCompatFunctions](<src/main/java/net/vulkanmod/integration/opengl/GlCompatFunctions.java>)：buffer 语义委托和块 API 错误边界。
- [GlCompatQueries](<src/main/java/net/vulkanmod/integration/opengl/GlCompatQueries.java>)：UBO 普通绑定、大小/数量/对齐整数查询。
- [GlCoreFunctions](<src/main/java/net/vulkanmod/integration/opengl/GlCoreFunctions.java>)：精确 LWJGL 形态适配。
- [GlUniformBlocks](<src/main/java/net/vulkanmod/integration/opengl/shader/GlUniformBlocks.java>)：顶层扫描与可证明 std140 布局。
- [GlProgramCompiler](<src/main/java/net/vulkanmod/integration/opengl/shader/GlProgramCompiler.java>)：跨阶段合并、独立 binding 和源重写。
- [GlShaderProgramStore](<src/main/java/net/vulkanmod/integration/opengl/shader/GlShaderProgramStore.java>)：块元数据、索引和可变绑定。
- [GlProgramRuntime](<src/main/java/net/vulkanmod/integration/opengl/GlProgramRuntime.java>)：块入口及拒绝绘制控制流。
- [GlBufferUniformBlock](<src/main/java/net/vulkanmod/integration/opengl/GlBufferUniformBlock.java>)：实际 UBO 子类。
- [GlProgramPipelines](<src/main/java/net/vulkanmod/integration/opengl/GlProgramPipelines.java>)：逐 draw 校验、设备限制和外部块接入。

### 生成器与生成输出

- [生成脚本](<tests/gl-redirect/generate_core_mappings.py>)：FloatBuffer/float[]/int[] 类型支持及 ngl* 名称识别。
- [GlCallsiteDispatch](<GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java>)。
- [映射表](<GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json>)。
- [JS 白名单](<GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js>)。
- [生成适配器测试桩](<tests/gl-redirect/stubs/net/vulkanmod/integration/opengl/GlCoreFunctions.java>)。

上述四个输出只通过脚本生成，没有手改生成区块。

### 测试与说明

- [GlRedirectRegressionTest](<tests/gl-redirect/GlRedirectRegressionTest.java>)、[DispatchRegressionTest](<tests/gl-redirect/DispatchRegressionTest.java>)：数组样例与完整新增入口调用/Handle/错误边界覆盖。
- [ServiceRegressionTest](<tests/gl-redirect/ServiceRegressionTest.java>)：新增家族签名断言，保留真实 LWJGL 能力诚信检查。
- [BufferSemanticRegressionTest](<tests/gl-redirect/BufferSemanticRegressionTest.java>)、[UniformBlockLayoutRegressionTest](<tests/gl-redirect/UniformBlockLayoutRegressionTest.java>)。
- 环境桩：[VRenderSystem](<tests/gl-redirect/buffer-stubs/net/vulkanmod/vulkan/VRenderSystem.java>)、[UBO](<tests/gl-redirect/buffer-stubs/net/vulkanmod/vulkan/shader/descriptor/UBO.java>)、[fastutil 容器](<tests/gl-redirect/buffer-stubs/it/unimi/dsi/fastutil/ints/Int2ReferenceOpenHashMap.java>)。
- [隔离 runner](<tests/gl-redirect/run.ps1>)、[测试 README](<tests/gl-redirect/README.md>)。
- [GlProgramNativeTest](<tests/gl-program/GlProgramNativeTest.java>)、[shaderc runner](<tests/gl-program/run.ps1>)。
- 本交付报告。

本次没有修改服务扫描器/重写器规则或排除表，没有改 Gradle 配置，没有改 GlCompatCapabilities；Git 中这些位置如存在改动，属于任务开始前已存在的工作区状态。
