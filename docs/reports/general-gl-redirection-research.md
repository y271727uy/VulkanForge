# 通用 GL 重定向兼容路线：前置调研结论

日期：2026-12-07。范围：Minecraft 1.20.1 / Forge、当前工作区及本地依赖。**本轮是离线静态调研与工具验证，不是模组兼容验收。未修改生产渲染代码、未运行 Gradle、未启动游戏、未升级或下载依赖。**

## 结论与决策

**应把 coremod 统一重定位提升为兼容主线，把工作单位由“逐模组替代渲染”改成“补齐可复用 GL 能力”。** 本地样本提供了充分的需求证据，但现有实现远未达到“扩大扫描范围即可兼容”。

1. **入口机制可复用，关键工程量在统一语义层。** 现有 coremod 只有两个 FBO 入口；shader、GPU buffer/UBO、VAO、draw 和同步存在实质缺口。
2. **Create/Flywheel 应优先验证保留原 instancing 链，而不是继续按每种动力部件写专项渲染器。** 实例数据主要走整数 buffer texture，并不只是 VAO divisor；indirect 再单列 compute/SSBO/持久映射能力建设。
3. **Modern UI/Arc3D 有集中的 GLInterface→GLCaps_GL→LWJGL 调用边界，可以保留 UI/排版/绘制组织。** 但需完整承接资源、shader、draw、sync 和最终合成；只改几个 GL 方法仍会留在现有桥接中。
4. **通用 GL 层不能解决全部不兼容。** EMF、ETF、Connector、FFAPI、Chloride、Flerovium 在此次库存中没有直接 GL 调用；渲染钩子、加载转换、版本和后端替换仍需单独归因。零直接调用不代表兼容。
5. **暂不解除现有保护、不改变默认行为。** 不假报 GL3.3/4.6，不用空编译、空 draw、伪造 fence 成功骗过上游能力门，不将遗漏调用回落到不存在的真实 GL 上下文。

推荐顺序：**统一入口/诊断 → 纹理与缓冲资源闭环（地图作横向样本）→ shader/UBO/VAO/实例化闭环（Flywheel instancing 作首条完整引擎链）→ Arc3D 离屏直达 Vulkan → indirect/OIT 等高阶能力。** 现有专项和桥接保留为对照及受控备用，不继续把它们扩成默认长期架构。

## 1. 调研方法、样本与证据边界

工具：[扫描器](<../../tools/gl-route-research/scan_gl_surface.py>)、[保守对照器](<../../tools/gl-route-research/assess_gl_surface.py>)、[测试](<../../tools/gl-route-research/test_scan_gl_surface.py>)、[使用说明](<../../tools/gl-route-research/README.md>)。

- 用 Python 标准库读取 ZIP、class constant pool、Code 与 BootstrapMethods；不导入/执行模组，不解压依赖到磁盘。
- 递归检查物理存在的内嵌 Jar，保留顶层与嵌套身份、SHA-256、元数据、调用方类/方法/描述符、字节码偏移及可用行号。
- 精确记录 owner/name/JVM descriptor；区分普通指令、invokedynamic/常量方法句柄、capability 字段、函数解析、JNI、GLFW、反射及正常 bootstrap 链接。
- 用本地 `javap -p -c` 深查 Flywheel 和 Arc3D 的控制流/资源/着色器；部分结构用 `javap -v` 确认方法句柄。
- 静态库存包含未使用分支、重复打包依赖、未装载模块和可选功能，**不是实际 loader 解析集、可达性或运行频率**。未读取用户原存档，也不将已有日志当本轮验收。
- 不递归求解 ConstantDynamic 内部 bootstrap；反射/动态地址/native 路径需人工调查。多版本条目明确跳过并标记 class selection 不完整；本批发现 **0** 条多版本条目。
- 原始调用库存位于 [构建目录](<../../build/gl-route-research/inventory.json>)；可提交的证据索引为 [JSON](<gl-route-research/coverage.json>) 与 [CSV](<gl-route-research/coverage.csv>)。索引保留所有归档哈希、源文件哈希和每个 GL 签名最多三个调用例证；完整调用方列表可由工具重建。

### 扫描实测结果

| 指标 | 本轮值 | 含义 |
| --- | ---: | --- |
| 顶层 Jar | 14 | 本地样本，不等于用户全部不兼容清单 |
| 含嵌套依赖归档 | 85 | 物理库存，不能当独立模组数 |
| class | 15,842 | 不执行 class |
| 全部分类记录 | 24,269 | 含 bootstrap、反射等，不能称为 GL 调用数 |
| GL 调用/句柄记录 | 1,206 | 按 GL owner/name 分类，含重载与未执行分支 |
| 精确 GL 签名 | 566 | owner + name + descriptor，不是 566 项独立语义 |
| 有直接 GL 记录的顶层样本 | 8 | 含 Create 内嵌与独立 Flywheel 重复引擎 |
| capability 字段 / 其他 GL 字段 | 186 / 28 | 布尔能力、函数地址等必须另行承接 |
| JNI / 函数解析 / GLFW 记录 | 20 / 45 / 202 | 不能只拦 Java 的 glXXX |
| 正常 bootstrap / 反射审查记录 | 20,864 / 1,659 | bootstrap 不是 20,864 次可疑 GL 绕行 |
| 解析/限额错误 | 0 | 不等于语义/运行正确 |

### 本地样本横向分类

以下计数含每个顶层 Jar 的内嵌依赖；同一调用在不同版本中分别计数。

| 样本及版本 | GL 记录 | 精确签名 | 本轮判断 |
| --- | ---: | ---: | --- |
| Create 6.0.8（内嵌 Flywheel 1.0.5） | 199 | 117 | 保留 Flywheel instancing 的通用能力样本；不能继续只认水车 |
| Flywheel 1.0.6（独立） | 196 | 116 | 与 1.0.5 分版本取证；未验证 loader 最终选择 |
| Modern UI 3.12.0.1（含 Arc3D） | 397 | 311 | 集中 GL 后端＋字体/MC 集成旁路；通用路线深查样本 |
| Xaero Minimap 26.6.0 | 92 | 20 | 纹理/PBO/读回/压缩上传需求；可作较小资源链样本 |
| Xaero World Map 1.47.0 | 81 | 29 | 同上，另含 finish/map 等；没有直接 draw 不等于没有渲染 |
| Embeddium 0.3.31 | 54 | 48 | GL 资源/绘制与平台 native 调用审查；同时是地形渲染替换，不能只靠 GL 重定位 |
| Oculus 1.8.0 | 176 | 127 | shader/FBO/阶段集成；光影接管与渲染阶段另行设计 |
| Oculus Flywheel Compat 2.0.3 | 11 | 8 | 两套上游后端的集成假设，不能因入口覆盖就宣称兼容 |
| EMF 3.2.2 | 0 | 0 | 优先查实体模型/顶点/渲染钩子，不凭零调用判支持 |
| ETF 7.1 | 0 | 0 | 优先查纹理身份、发光层及实体渲染钩子 |
| Chloride 1.8.1 | 0 | 0 | 有 GLFW 及已有 Mixin 屏蔽；需按具体功能归因 |
| Flerovium 1.2.19 | 0 | 0 | 已有 Mixin 屏蔽，不能由 GL 入口层修复全部行为 |
| Connector beta.49 | 0 | 0 | 跨加载器转换问题；模组元数据还存在内嵌 mod Jar 中 |
| Forgified Fabric API 0.92.6+1.11.15 | 0 | 0 | FRAPI/Indigo 与 MC 渲染钩子链，不是“裸 GL 全转掉”即可替代 |

对应文件/哈希/元数据见 [样本索引](<gl-route-research/coverage.json>)。FFAPI 的版本占位符按原始元数据保留，manifest 版本另存，不凭文件名覆盖原始值。

### 共享能力需求（自动粗分，非实现工时估算）

| 能力族 | 精确签名数 | 记录数 | 复用方向 |
| --- | ---: | ---: | --- |
| 纹理/采样/传输 | 108 | 346 | 地图、Arc3D、Flywheel、Oculus |
| buffer storage/upload | 83 | 154 | 上述引擎、地图与 Embeddium |
| shader/program/uniform | 110 | 208 | Arc3D、Flywheel、Oculus/联动及 Embeddium |
| vertex input | 48 | 105 | Arc3D、Flywheel、Oculus、Embeddium |
| draw/compute | 30 | 45 | 同上，compute 与普通 draw 不属同一阶段 |
| FBO/render target | 59 | 111 | Arc3D、Flywheel、Oculus |
| sync | 26 | 52 | 引擎提交与资源回收，地图也有 finish |
| query/capability | 32 | 84 | 分支选择和能力宣传 |
| state/其他待核查 | 70 | 101 | 还需枚举与调用上下文核实 |

分类来自方法名启发式，只用于找工作簇。不能将两版本 Flywheel 当两个独立受益引擎，也不能将 DSA/非 DSA、指针/Buffer 重载当独立功能。比如同一个 `GL20C.nglShaderSource(IIJJ)V` 出现在 5 个顶层样本中，证明需要共享入口，而非需要写 5 套 shader 管理器。

## 2. 现有接管架构：有基础，但不一致

### 三个入口应汇入同一语义系统

```text
第三方 GL/GLC/扩展静态调用、方法句柄 ─ coremod ─ Java 适配入口 ─┐
LWJGL 已有方法 Mixin ──────────────────────────────────────┤
LWJGL GLCapabilities / 缓存函数地址 / JNI ─ provider/trampoline ┤
                                                         ↓
                                      单一 GL 状态/资源/错误语义
                                                         ↓
                                  既有 GPU API / 内部后端能力
                                                         ↓
                                                   Vulkan
```

这不是三次转换。普通调用可直接进入 Java 语义层；native provider 只为未走普通调用的函数地址路径提供相同语义。禁止重入真实 LWJGL 形成递归或双提交。

### 已确认的硬边界

| 位置 | 静态事实 | 后果 |
| --- | --- | --- |
| [coremod](<../../GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js#L5-L49>) | 仅 `GL30/GL30C` 的 bind/status 两签名、INVOKESTATIC；启用和 Vulkan 开关均需满足 | 此次 1,206 条 GL 记录仅 **2** 条语法符合现规则，不代表已被选中或执行 |
| [构建目标名单](<../../GLRedirectService/build.gradle#L5-L23>) | 默认空，按 `glRedirectClasses` 生成；排除 MC/Forge/LWJGL/本项目 | 当前不是生态级自动接入；脚本仍指旧 `compat/opengl` 转发包名，实际类已是 [integration/opengl](<../../GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java#L1>) |
| [Mixin 配置](<../../src/main/resources/vulkanmod.mixins.json#L40-L44>) | GL11/14/15/30/30C 少量方法适配 | GL*C、继承 owner、扩展和方法句柄并不能据此全部覆盖；逐签名处理 |
| [provider 注册表](<../../src/main/java/net/vulkanmod/integration/opengl/GlFunctionRegistry.java#L124-L274>) | 部分状态、2D 纹理、buffer/FBO；shader/program/draw/instanced/indirect/map 明确拒绝 | provider 存在≠具有通用 GL 绘制后端 |
| [缓冲实现](<../../src/main/java/net/vulkanmod/gl/VkGlBuffer.java#L11-L79>) | CPU texture-copy buffer；array/element/pack/unpack target | 不是 GPU vertex/index/UBO/SSBO 完整实现；[共享入口](<../../src/main/java/net/vulkanmod/integration/opengl/GlCompatFunctions.java#L338-L343>) 也不接受 UBO/COPY_WRITE |
| [shader](<../../src/main/java/net/vulkanmod/gl/VkGlShader.java#L28-L46>) / [program](<../../src/main/java/net/vulkanmod/gl/VkGlProgram.java#L70-L86>) | compile/link 为空；部分 status 恒成功 | 旧类不能作为通用语义能力证明，也不能用于骗过探测 |
| [能力字符串](<../../src/main/java/net/vulkanmod/integration/opengl/SemanticGlProviderStrings.java#L16-L21>) / [查询](<../../src/main/java/net/vulkanmod/integration/opengl/GlCompatQueries.java#L16-L17>) | GL3.0、GLSL1.50、零扩展及有限查询 | 与 Arc3D 的最低 GL3.3 不符；不能只改版本号 |
| [provider 生命周期](<../../src/main/java/net/vulkanmod/integration/opengl/GlCompatRuntime.java#L41-L48>) | Modern UI bridge 模式保留真实 GL provider，跳过语义 provider | 不能简单同时开启；需定义会话路由、上下文与资源域 |
| [trampoline](<../../src/main/java/net/vulkanmod/integration/opengl/GlNativeTrampolineManager.java#L64-L83>) | 检查线程，捕获 callback 异常并记 GL error | 是 ABI 入口，不提供缺失的绘制/资源语义 |
| [GL11 finish](<../../src/main/java/net/vulkanmod/mixin/compatibility/gl/GL11M.java#L259-L270>) | finish/hint 记录 INVALID_OPERATION | 不能当 GPU 完成同步；Arc3D/fence 回收需真实完成语义 |

机器对照为 566 个签名给出：157 个“native 同名注册线索”、47 个“同名明确拒绝”、362 个“native 同名未注册”。**这不是支持/不支持比例**：Java 重载、native 函数名、向量别名、继承 owner 与 Mixin 覆盖不同，157 也包含部分语义。索引刻意将每项 semantic_status 保持为待人工合同核查、未经运行验证。

### GPU API 可复用什么，还缺什么

已有 [局部上传与纹理拷贝](<../../src/main/java/net/vulkanmod/gpu/CommandEncoder.java#L31-L124>)、[readback 完成回调](<../../src/main/java/net/vulkanmod/gpu/CommandEncoder.java#L128-L184>)、[storage buffer 和 uniform 绑定](<../../src/main/java/net/vulkanmod/gpu/RenderPass.java#L125-L155>)、[indexed instancing/baseVertex 提交](<../../src/main/java/net/vulkanmod/gpu/RenderPass.java#L195-L215>) 可以复用。

但 [RenderPipeline](<../../src/main/java/net/vulkanmod/gpu/RenderPipeline.java#L27-L44>) 用资源定位、声明 uniform/sampler/storage 与 Minecraft VertexFormat；[VkCustomPipeline](<../../src/main/java/net/vulkanmod/gpu/vulkan/VkCustomPipeline.java#L32-L70>) 也按这些声明转换 shader。它们不等于任意运行时 GL program、独立 UBO range、动态 VAO layout、整数 texel buffer 已支持。已有 draw API 对零实例/零索引、负 baseVertex 等的限制也不能直接当 GL 合同。

建议：GL 逻辑 ID、program/link/reflection、binding、错误放在内部兼容层；底层优先复用既有设备/资源/提交，缺少的动态 shader、vertex layout、texel buffer、range binding、completion 能力先做内部设计审核。**本轮不新增公开 addon API，也不把底层 Vulkan 句柄暴露给普通适配代码。**

## 3. Create/Flywheel：保留原 instancing，不逐种对象重写

证据源：[Create 6.0.8](<../../libs/create-1.20.1-6.0.8.jar>) 内嵌 `META-INF/jarjar/flywheel-forge-1.20.1-1.0.5.jar`，SHA-256 为 `316ca250f19244956b5f0cd75329309ea65a77b4b8da854389b6a9222e7f427c`，与本地既有 1.0.5 检查副本逐字节一致。另查 [独立 1.0.6](<../../libs/flywheel-forge-1.20.1-1.0.6.jar>)。两版 backend/assets 的 311 个非目录条目有 21 项不同；能力门和许多 buffer/draw 类相同，但 program compiler、manager、部分 shader 有差异，不可宣称等价或同时装载。

### 能力门与真实数据链

- `GlCompat.<clinit>` 读 `GL.getCapabilities()`、vendor/renderer/version；`maxGlslVersion()` **真正创建/编译/查询测试 shader**，并非只读版本文本。
- instancing 选择检查 OpenGL33 或其扩展分支，backend 还检查 programs 与 shader-pack 条件；indirect 门则需要 GL4.6 或 compute/DSA/SSBO/multidraw/多绑定等一组扩展。
- `WaterWheelVisual.setupInstance()` 使用 ROTATING InstanceType→InstancerProvider→createInstance→setup/setChanged；材料变化删/建实例。其他类型有 SCROLLING、SCROLLING_TRANSFORMED、FLUID 等不同 Layout/Writer/shader。
- 旋转 shader 使用 `offset + flw_renderSeconds * speed`；保留原组织方式可以保留 shader 时间驱动动画，不必每帧由本项目为每个水车重打矩阵。收益仍需实测。
- `InstancedInstancer.updateBuffer()` 容量不足全量 upload，否则按 changed 区间 subData；非 DSA `Buffer$Core` 绑定 **COPY_WRITE_BUFFER** 后调用 `nglBufferData/nglBufferSubData`。源 MemoryBlock 上传后即释放，兼容实现必须在调用返回前拥有数据副本，不能延后读取原 CPU 指针。
- `TextureBuffer.bind()` 的 `GL32.glTexBuffer` 将实例 buffer 以默认 **RGBA32UI/usamplerBuffer** 读取；光照 LUT/sections 也使用整数 buffer texture，具体格式分别按构造参数核对。不是普通 2D 纹理，也不是“加 divisor 就实现了全部实例数据”。
- 五个 `_Flw*Uniforms` std140 block 绑定 0–4，经 `glBindBufferRange` 上传/绑定。mesh VAO 还包含 normalized byte/ubyte、short/ushort 与浮点属性。
- `GlCompat.safeShaderSource()` 调 **GL20C.nglShaderSource(IIJJ)V**。动态变体由 InstanceType、context/light/material、cutout/debug/OIT 等组合，不是几个固定 Minecraft shader。
- `MeshPool$PooledMesh.draw(int)`：offset 32 是 `GL32.glDrawElementsInstancedBaseVertex(IIIJII)V`；offset 64 是单实例 `glDrawElementsBaseVertex(IIIJI)V`。必须处理 index offset/type、baseVertex、gl_InstanceID 与真实 pipeline。

**最小完整引擎验证链**：保留原 instancer/draw manager、原布局和 shader，先选不透明、非 embedded 的真实 Create visual；承接 COPY_WRITE upload/subdata→整数 buffer texture→std140 UBO→mesh VAO/EBO→动态 shader→普通及实例化 baseVertex draw→MC atlas/light/overlay 与目标状态→真实完成/释放。计数应证明源实例、脏上传、变体及 Vk draw，而不只证明选中后端。

instancing 冷启动也会准备 OIT 资源/compiler。不能只写不透明 draw 后忽略初始化，或宣布透明、破坏覆盖、Ponder、embedded 均通过。线程结构是 CPU 并行更新、render 前同步、render 消费延迟 GPU 初始化；资源删除还必须遵守 GPU 在飞生命周期。

### indirect 为什么后置

`IndirectDrawManager` 涉及深度金字塔、cull/apply/scatter compute、SSBO binding 0–7、shader-storage/command barriers、36-byte draw command（标准字段后还有材质/模型字段）、draw/base-instance ID 和透明/OIT 阶段。非 Intel 走 MultiDrawElementsIndirect，Intel 分支可循环 DrawElementsIndirect。

StagingBuffer 使用 DSA buffer storage、persistent mapped raw pointer、显式 flush、fence 后 reclaim；GlFence 检查真实 signal。不能仅返回普通 CPU buffer 指针而未实现上传与可见性，也不能用空 barrier 或永久 signal 假装支持。应作为一组共享高阶能力单独验证，不把其成本混入首条 instancing 链。

现有 [Flywheel off 策略](<../../src/main/java/net/vulkanmod/integration/flywheel/FlywheelBackendPolicy.java#L23-L29>) 保留；[水车专项](<../../src/main/java/net/vulkanmod/integration/create/CreateGpuRenderer.java#L188-L228>) 是本项目分组/打包/专项 SSBO pipeline，不是以上原链。它可做对照，但不应再默认推广成“每对象一适配”。

## 4. Modern UI/Arc3D：接管 GL 后端，不重写 UI

证据源：[Modern UI 3.12.0.1](<../../libs/ModernUI-Forge-1.20.1-3.12.0.1-universal.jar>) 的本地 class 与 shader。

### 接入边界

```text
Core.initOpenGL → GLUtil.makeOpenGL → GLDevice.make
→ 创建 GLCaps_GL（同一对象兼作 capabilities 与 GLInterface）
→ GLBuffer/GLTexture/GLFramebuffer/GLCommandBuffer
→ invokeinterface GLInterface.glXXX
→ GLCaps_GL 的 LWJGL GL*C/ngl 静态调用
```

GLDevice 工厂识别具体 `org.lwjgl.opengl.GLCapabilities` 类，构造器私有，不是可直接传任意 GLInterface 的公开工厂。优先调查普通调用重定位，不为 Arc3D 单独复制一套 GPU 管理器；初始化 capabilities 仍需解决。

GLFontAtlas.resize、UIManager.render、Core debug/字符串、格式查询还有直接 GL 调用，不能只拦一个接口类。GLCaps_GL 构造器读取 OpenGL33，否则抛异常；最低 GLSL330。DSA、buffer storage、texture storage、copy image、vertex binding、SPIR-V 等多有能力分支，可以后置未实现分支，**但不能仅为绕过门就假报完整 OpenGL33**。baseVertex、dual-source blending 及实际 UI shader/格式/限制仍需验证。

### 完整链路关键证据（javap 字节码偏移）

| class.method | 证据 | 必要语义 |
| --- | --- | --- |
| GLBuffer.allocateMutable / doUploadData | 非 DSA bufferData/subData；map 返回原生地址 | GPU buffer、range/offset、CPU 指针/PBO 区分与在飞生命周期 |
| GLVertexArray legacy attribute | VertexAttribPointer(IIIZIJ)、IPointer(IIIIJ)、divisor | VAO 局部 EBO、整数/归一化属性、stride/offset |
| GLUtil.glCompileShader | 56：shaderSource(IIJJ)；121：compile；137/149：status/log | 真实动态 shader 编译、错误反馈 |
| GLGraphicsPipelineBuilder.finish | 250：link；GL3.3 路径 666/702：uniform block index/binding | UBO/采样器反射和管线构建 |
| GLCommandBuffer.bindUniformBuffer | 46：BindBufferRange(IIIJJ) | 范围和 alignment，不是几个普通 uniform 替代 |
| GLCommandBuffer.drawIndexed/Instanced | baseVertex / instanced 分支 | 真实 indexed/instanced 提交；高阶 baseInstance 可关闭，但回退仍需实现 |
| GLFramebuffer / beginRenderPass | create/bind/attachments/drawBuffers/status、color/depth/stencil clear | 单 sample 单 color 可作起点，MSAA resolve/clip/stencil另验收 |
| GLCommandBuffer.submit | 23：FenceSync；38：Flush | 真正提交/完成 |
| checkFinishedAndReset | 24：ClientWaitSync；55：DeleteSync；67–71：回调和释放 | 不能返回永远完成，否则内存被过早释放 |
| waitUntilFinished | 7：Finish | 不是记录 INVALID_OPERATION 就算完成 |

UI thread 负责 RecordingContext，render thread 执行 ImmediateContext；GLDevice 还会排队创建/释放资源。不能要求所有调用必须位于 MC 主 render pass。最终 layer 原本与 MC 同 GL 资源域直接采样，无需 CPU 读回；本项目 [manager 接点](<../../src/main/java/net/vulkanmod/mixin/compatibility/modernui/ModernUiManagerMixin.java#L24-L35>) 则截断它，调用 [独立 GL bridge](<../../src/main/java/net/vulkanmod/integration/modernui/ModernUiBridge.java#L47-L140>)。

**因此重定位之外仍有少量集成边界要调整**：逻辑 GLTexture ID→同一 Vulkan texture view；离屏图直接交给既有合成 API；禁用旧的隐藏真实 GL context/读回链；保留 MinecraftDrawHandler 的变换、裁剪和顺序。这是边界适配，不应复制 UI 布局/控件引擎。

最小 Arc3D 验证内容：GL3.3 所需实际合同→texture/vertex/index/UBO→GLSL330→VAO→单 sample RGBA8 离屏 FBO→scissor/blend/必要 stencil→普通/实例化→真实 fence→Vulkan 图像直接合成→MC handler。一次三角形不足以宣称 UI 已迁移；滤镜、复杂 clip、MSAA、popup/原生表面交错等继续分项验收。

### 字形是共享资源链用例，不必永久做专属镜像

`GLFontAtlas.stitch(GLBakedGlyph,long)` 已有原始 CPU 像素、落点、rowBytes，offset 242–283 调 GLDevice.writePixels；resize 还需 copyImage、swizzle 与纹理身份更新，compact/reload/close 影响 UV 和资源。

若通用 texture upload/copy 合同可靠，原上传可直接更新 Vulkan 图集，无需“GL 图集→整图读回→Vulkan 图集”。过渡原始像素局部镜像仍可保留，但必须注明不是全后端迁移，不因性能删除生命周期同步。现有 bridge 保留作对照，不与通用资源逻辑 ID 混用。

## 5. 地图及非 GL 问题：避免扩大承诺

地图样本包含 texImage/subImage、compressed texture、getTexImage、mipmap、bufferData、map/unmap、finish 等。其直接 GL 签名比两引擎少，可先验证共享 texture/PBO/查询/读回链；但最终 draw 可能走 Minecraft 封装，不能因为扫描没有裸 draw 就忽略它的渲染与状态恢复。

具体地，两地图 ImprovedFramebuffer 继承 TextureTarget，经 Minecraft GlStateManager 建立/绑定 FBO（beginWrite 偏移30：`_glBindFramebuffer(II)V`；framebufferTexture2D 偏移27：`_glFramebufferTexture2D(IIIII)V`），并可反射替换 mainRenderTarget；MinimapFBORenderer 混用 RenderSystem/GlStateManager 与裸 GL。coremod 与 Minecraft 既有路径必须共享目标/纹理身份、attachment、状态和恢复。World Map 还查询 NVX/ATI VRAM 扩展，不能假报支持或把 GL 专属查询直接等同 Vulkan 可用预算。PNG 导出与正常地图更新/显示分别验收。

JNI/函数解析统计只是审查线索：Embeddium 的一部分 JNI 是 libc/Kernel32/User32 等系统调用，Oculus 的部分 APIUtil 是 token formatting/free，不能都当作原生 OpenGL 绕行证据。零 GL 的 Chloride/Flerovium 包也含 CPU 剔除/模型等 Mixin，整包取消并不证明所有功能本质不兼容或应永久禁用。

不支持压缩格式时必须真实拒绝/选择已验证格式路径，不能空上传；PBO offset、row layout、mip、ID 删除复用和同步读回均为资源链合同。零 GL 的 EMF/ETF 等优先收集具体错误和渲染钩子路径，不新增“模组名→专用 renderer”的默认分支。

[已有屏蔽规则](<../../src/main/java/net/vulkanmod/integration/OpenGlOnlyMixinGate.java#L9-L18>) 覆盖 Iris/Oculus、irisflw、Chloride、Flerovium Mixin；这是现有保护事实，不是各问题根因已定位。Oculus 的光影 render stages、Embeddium 的地形 renderer、FRAPI/Indigo 的模型提交钩子与加载转换，都不能仅靠 GL 函数重定向恢复。

## 6. GTNH 对照：借鉴入口设计，不搬整套依赖

固定检查 Angelica commit `3372b3385389115576556fcad591bc94eaeb5d46`：

- [README](<https://github.com/GTNewHorizons/Angelica/blob/3372b3385389115576556fcad591bc94eaeb5d46/README.MD>)：默认 OpenGL，实验 SDL GPU 后端经 SDL3 使用 Vulkan/Metal/D3D12；GLSM、LWJGL3 backend、SDL GPU 是不同职责。
- [GLSMRedirector](<https://github.com/GTNewHorizons/Angelica/blob/3372b3385389115576556fcad591bc94eaeb5d46/glsm/src/main/java/com/gtnewhorizons/angelica/glsm/redirect/GLSMRedirector.java>)：大量核心/扩展方法映射、capability/特殊上下文处理、invokedynamic 方法句柄、未映射/不可路由诊断，落到自有 GLSM 状态/后端语义。
- [ModRedirector](<https://github.com/GTNewHorizons/Angelica/blob/3372b3385389115576556fcad591bc94eaeb5d46/glsm/src/main/java/com/gtnewhorizons/angelica/glsm/loading/ModRedirector.java>)：排除自身/LWJGL/后端，常量池预筛、可选目标前缀、class dump；不是给每个第三方模组重写 renderer。

可借鉴：按能力映射而非模组定制、保留底层后端排除、早期加载与顺序控制、遗漏诊断、变换前后证据。不能直接照搬旧 LWJGL2/FFP 入口或 SDL GPU 依赖，也不能由对方实验后端推导本项目兼容率/性能。网络搜索服务不可用，以上资料通过固定 URL 直接读取。

## 7. 后续实施切片与硬验收门槛（需单独审批）

### M0：让 coremod 真正成为受控公共入口

修过期转发包名；采用精确 owner/name/descriptor/opcode 合同映射，覆盖 GL/GLC/ngl/必要扩展和句柄。以扫描得到的第三方调用类生成候选清单，并经审查选择能力闭合的类/资源域，而非继续手工逐类加名单或直接全包名替换。

保持后端冷开关，排除 LWJGL/本项目 GL 后端、bridge 真实 GL 域、专用 native 库；验证 Mixin/transformer 顺序、过早加载、反射/缓存函数地址。普通调用直进 Java 服务；provider 处理地址路径；两者只共享一套合同/状态。若 Forge 当前 class-target 脚本无法可靠覆盖所需加载范围，先证明限制，再规划加载插件，不假定 1.7.10 transformer 机制可原样照搬。

验收：变换前后 fixture（普通、GLC、扩展、重载、句柄、未映射）、验证字节码、OpenGL 后端不变、真实 GL 域不被误接管、错误可见。计数须分为“候选/改写/执行/成功提交”，不能只打 redirected 日志。

### M1：共享资源合同，地图与图集做横向验证

统一 texture/sampler/FBO/逻辑 ID、buffer target与PBO/CPU指针、局部上传/拷贝/读回、格式/query/error、资源销毁与复用；沿已有 GPU API 复用并核对提交顺序。枚举缺口明确拒绝，任何兼容回退必须在改写/资源所有权切换前决定，不能执行一半再把相同 ID 交回真实 GL。

验收：两种地图的可达资源路径、字形追加/扩容/压缩/重载、指针上传后立即释放、同帧更新/采样、图像读回和状态恢复。地图不是替代引擎 draw 验收，也不在本阶段默认承诺全模组支持。

### M2：通用 shader＋UBO＋VAO＋实例化，首验 Flywheel instancing

优先建立动态 shader source→compile/link/reflection→管线、UBO range、整数 texel buffer、mesh vertex input、indexed/baseVertex/instanced 与状态快照。既有 API 无法表达的能力先做内部扩展设计，不新增每种对象 renderer。

验收：原 Flywheel 布局/变体/dirty upload 实际生效、真实 Vk draw、单实例/多实例、负/零 draw参数的正确 GL 语义、光照/雾/材质/超应力、MC 混合、冷启动 OIT 资源、reload/换世界/失效对象。保持精确版本门；未达门槛仍 off。先不透明，透明/embedded/Ponder/crumbling 独立分项。

### M3：Arc3D 离屏直接 Vulkan，逐步退出 CPU bridge

在共享能力上补齐 Arc3D 实际 shader/顶点/采样/格式、必要 stencil/dual-source、队列 fence、UI/render 线程和最终 image view 交接。版本高阶分支只在实现验证后宣传。首次迁移保留离屏合成，不强行让 UI 直接画 MC 主表面。

验收：静态/动画、中文/emoji、图集 resize/compact、clip/透明/滤镜范围、reload/缩放/资源重建、Minecraft surfaces、真实完成回调；已迁移路径不能仍创建隐藏真实 GL context 或做 GL→CPU→Vulkan 整图搬运。

### M4：compute/indirect/OIT 与其他引擎能力

根据横向需求再实现 SSBO、storage image、persistent mapping、memory barriers、draw/base-instance ID、间接命令及深度金字塔/OIT。Oculus/Embeddium 的阶段/renderer 所有权仍单独评审，不能将 GL 能力齐全当上层集成齐全。

### 共同运行验证与性能门槛

另行批准后使用独立测试实例、不改原存档、一次一个客户端。先单模组再组合；Vulkan/OpenGL 后端、能力未满足、线程错误、未映射、上下文丢失和在飞资源均有负面测试。不能在当前帧已提交后整批重放，不能用广泛异常吞掉隐藏缺绘。

五层证据：**改写命中→入口执行→实际上传/提交→视觉/生命周期→性能收益**。性能分别对照安全回退、现有专项/bridge、通用路径和正常 OpenGL 上游；固定环境预热并至少三次重复，记录中位/P95、上传/读回字节、CPU 分配、源实例/实际实例、draw、等待及交互延迟。不以额外 UI 一帧延迟换 CPU 均值；收益须超过重复波动，证据不足保持显式选择。未使用 Vulkan validation layers 必须注明。

## 8. 本轮工具验证与未完成事项

隔离测试覆盖普通调用、重载/描述符、重复调用点、GLC/扩展、invokedynamic与 LDC handle、native 声明、字段与字符串排除、switch/wide、内嵌归档/哈希/元数据、畸形 class/ZIP/元数据类型、预算/深度前置、MR 未检查标记、确定性和保守对照。fixture 的 static initializer 故意抛错，但不会被加载执行；只调用 JDK 编译器生成测试字节码。

最终结果：**12/12 测试通过；14 个顶层样本全量重跑结果逐对象一致；assessment 重建一致；来源哈希与本地报告链接校验通过；Git 空白检查通过。** 工具和深查结论经过独立只读复核；元数据类型/预算、MR 标记、记录预算等问题已修复并回归。

可复核输出 SHA-256：
- 原始 inventory：`2bbfe704402e2a0a15c8708ea64e97c7699ca94eb650463b1e3ee6ccc918d467`。
- coverage JSON：`0756df58c36c9517b2c2351380fe3a3f19dd77255346ebab6f6cd8625932389d`。

这些哈希固定本轮静态证据，不保证未来依赖或源码修改后仍适用。工作区存在其他并发/既有修改，本轮不清理、不覆盖、不提交它们。

本轮没有修 coremod 生产包名、没有补 shader/draw、没有启用 Flywheel 原后端，也没有迁移 Arc3D。未提供的其他不兼容模组、真实运行版本解析、各功能可达性、视觉/驱动/性能结论均待后续验证。此结论支持“投入通用兼容层”，不支持“十多个模组已经兼容”。

后续若需要项目编译，只使用现有 D 盘缓存与命令，不下载或迁移 Gradle：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava
```
