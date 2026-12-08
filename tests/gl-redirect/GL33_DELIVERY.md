# GL 3.3 第一期历史交付记录

> **本文件是历史检查点，不是当前结论。** 八路合并已完成最终编译、生成、完整回归、总账检查与覆盖率验收。当前统计、实际退出码、limited清单和GPU待验项统一见 [GL33_PHASE1_FINAL.md](GL33_PHASE1_FINAL.md)。以下旧计数、未验证状态及早期uniform撤回记录仅为追溯保留；本期结束后停止，不开始或准备第二期。

## 主结果与可复跑总账

- [GL33_LEDGER.md](GL33_LEDGER.md) / [GL33_LEDGER.json](GL33_LEDGER.json)：逐函数、逐 ABI、功能族、真实状态、证据路径和前后差异。
- [gl33_semantics.json](gl33_semantics.json)：`implemented / limited / missing / spec-error` 审计，不以映射替代实现。
- [gl33_limits.json](gl33_limits.json)：原版 GL3.3 规范的70项最低值/关系式与当前查询来源；历史值由 [gl33_limits.baseline.json](gl33_limits.baseline.json) 独立保存。
- [GL33_COVERAGE.md](GL33_COVERAGE.md) / [GL33_COVERAGE.json](GL33_COVERAGE.json)：同一88个候选类全部逐类结果。
- [GL33_SPEC_NOTES.md](GL33_SPEC_NOTES.md)：原版规范依据及与较新参考页不同的处理。
- [GL33_TEXTURE_REPORT.md](GL33_TEXTURE_REPORT.md)、[GL33_MRT_REPORT.md](GL33_MRT_REPORT.md)：纹理/MRT阶段完整改动、边界与已通过证据。
- [GL33_MILESTONES.md](GL33_MILESTONES.md)：剩余阶段顺序、人日估算与GPU/游戏验收清单。

| 统计 | 本期前 | 最终 |
|---|---:|---:|
| implemented | 17 | 20 |
| limited | 102 | 281 |
| missing | 270 | 88 |
| spec-error | 0 | 0 |
| GL11C–GL33C 签名映射 | 186/904 | 639/904 |
| 服务全部映射行 | 208 | 661 |
| 同一候选类可转换 | 72/88 | 76/88 |
| 不完整候选类 | 16/88 | 12/88 |

`spec-error=0` 不表示没有错误路径，而是没有用“只有报错”冒充已完成函数。`glPrimitiveRestartIndex` 已映射但合法值全部拒绝，仍是 `missing`。服务映射包含核心统计以外的 owner/入口，因此661与639不是同一口径。

## 八族真实进度

| 功能族 | 本次交付 | 明确未完成或 limited |
|---|---|---|
| buffer | 全部20 canonical有真实范围/映射/显式flush/copy/query/生命周期语义，70相关ABI | 不支持的TF/texture-buffer目标、CPU权威存储及GPU性能仍有限；整族标limited |
| sampler | 18 canonical：3 implemented、15 limited，40 ABI；真实上下文对象和每单元Vulkan描述 | border/LOD/格式或设备无法表达的组合拒绝，sampler数组仍有限 |
| texture targets | 41 limited、9 missing；127 ABI；真实2D-array/cube/3D子资源、读回/复制/参数/压缩块 | 默认对象0编辑、完整格式转换、不兼容非零mip重定义、非零base mipmap、组合depth/stencil传输等未完成 |
| MRT/FBO/clear/RBO | 28 limited、1 missing；63 ABI；8附件、稀疏路由、独立read/draw、typed clear、真实MSAA与颜色resolve | 部分写掩码clear、超过framebuffer最小层数的layered clear、重叠alias、legacy独立DS、DS resolve/1→N/部分clip等有限 |
| programs/uniform | 保留已验证MRT片元输出、原有链接/UBO/sampler子集 | uniform/reflection37 missing、13 limited；ui/vector/count/array/非方阵/getter和完整active查询/lifecycle/validate整族未交付；旧默认值表达式求值仍有限 |
| 顶点常量 | 全部157 ABI；上下文常量、ordinary/I/normalized/packed、真实禁用属性打包与query、FIRST/LAST拓扑消费 | 跨类型域结果按规范未定义；部分超出现有绘制拓扑/接口的能力仍有限，不声明整族conformance |
| typed/indexed获取 | 32相关ABI；约110真实pname共享源，bool/float/double/int/int64、UBO/indexed mask、零extension的Stringi | 不支持的GPU/TF/query对象状态不伪造；完整GL状态空间仍未齐 |
| 小状态 | blend constants/depth range/polygon mode/coverage/mask实际后端消费；两word最多64样本 | point size仅1、primitive restart setter拒绝、read clamp仅FIXED_ONLY、禁用MULTISAMPLE拒绝、NaN拒绝、nonSolid依赖真实feature |

详细每函数限制均在总账，不能把上表的“真实路径”理解为完整函数族达标。未实现的1D/rectangle/MS纹理、texture buffer、query/conditional rendering、geometry/TF、dual-source等按阶段计划保持未完成。

## 关键改动文件

- 对象与状态：[VkGlBuffer](../../src/main/java/net/vulkanmod/gl/VkGlBuffer.java)、[GlSamplerObjects](../../src/main/java/net/vulkanmod/gl/GlSamplerObjects.java)、[VkGlTexture](../../src/main/java/net/vulkanmod/gl/VkGlTexture.java)、[GlTextureObjectState](../../src/main/java/net/vulkanmod/gl/GlTextureObjectState.java)、[VkGlFramebuffer](../../src/main/java/net/vulkanmod/gl/VkGlFramebuffer.java)、[VkGlRenderbuffer](../../src/main/java/net/vulkanmod/gl/VkGlRenderbuffer.java)、[VkGlVertexArray](../../src/main/java/net/vulkanmod/gl/VkGlVertexArray.java)、[GlCompatState](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatState.java)。
- 公共语义：[GlVertexAttributeConstants](../../src/main/java/net/vulkanmod/integration/opengl/GlVertexAttributeConstants.java)、[GlCompatQueries](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatQueries.java)、[GlQueryValues](../../src/main/java/net/vulkanmod/integration/opengl/GlQueryValues.java)、[GlSmallState](../../src/main/java/net/vulkanmod/integration/opengl/GlSmallState.java)、[GlSmallStateDescription](../../src/main/java/net/vulkanmod/integration/opengl/GlSmallStateDescription.java)、[GlVertexDraw](../../src/main/java/net/vulkanmod/integration/opengl/GlVertexDraw.java)。
- Vulkan：[VulkanImage](../../src/main/java/net/vulkanmod/vulkan/texture/VulkanImage.java)、[ImageUtil](../../src/main/java/net/vulkanmod/vulkan/texture/ImageUtil.java)、[MemoryManager](../../src/main/java/net/vulkanmod/vulkan/memory/MemoryManager.java)、[DeviceManager](../../src/main/java/net/vulkanmod/vulkan/device/DeviceManager.java)、[Framebuffer](../../src/main/java/net/vulkanmod/vulkan/framebuffer/Framebuffer.java)、[RenderPass](../../src/main/java/net/vulkanmod/vulkan/framebuffer/RenderPass.java)、[GraphicsPipeline](../../src/main/java/net/vulkanmod/vulkan/shader/GraphicsPipeline.java)、[PipelineState](../../src/main/java/net/vulkanmod/vulkan/shader/PipelineState.java)、[Renderer](../../src/main/java/net/vulkanmod/vulkan/Renderer.java)、[VRenderSystem](../../src/main/java/net/vulkanmod/vulkan/VRenderSystem.java)。
- 接线与生成：[GlCoreFunctions](../../src/main/java/net/vulkanmod/integration/opengl/GlCoreFunctions.java)、[GlFunctionRegistry](../../src/main/java/net/vulkanmod/integration/opengl/GlFunctionRegistry.java)、[generate_core_mappings.py](generate_core_mappings.py)、[GlCallsiteDispatch](../../GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java)、[coremod JS](../../GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js)、[映射JSON](../../GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json)。JS配置索引用数组精确查找，保留逐项白名单/目标一致性/重复项拒绝，修复大型Nashorn动态字典的错误校验。
- scope与完成边界：[GlFrameSync](../../src/main/java/net/vulkanmod/integration/opengl/GlFrameSync.java)、[DrawState](../../src/main/java/net/vulkanmod/vulkan/DrawState.java)、[RenderStateSnapshot](../../src/main/java/net/vulkanmod/integration/render/RenderStateSnapshot.java)。

必要MC共用路径变化：图像删除/替换会在退休前完成待提交上传；当前draw/read FBO附件按被删的实际对象身份脱离，未绑定FBO保留引用；borrowed同image不同名字不互相清selector。pipeline失败及不完整FBO会拒绝真实draw；MC默认单样本builder、2D legacy上传和直接clear保留原入口。动态blend/depth/line状态会在绑定时真实重录。实际MC视觉和性能仍未验证。

## 规范最低值

当前明确数值不达标：UBO bindings32<36；vertex uniform blocks7<12；fragment blocks7<12；combined blocks14<36；combined texture units32<48。不能宣称GL3.3。

已满足的静态数字包括vertex attributes16、UBO block size65536、color attachment slots8、sample mask words2；这些只证明对应数值。draw buffers取min(8,真实设备容量)，纹理/渲染缓冲尺寸、样本数、压缩格式和阶段采样限制有真实查询来源，但未运行GPU，均不宣称实测达标。

## 验证与复跑

生产编译/服务jar使用既定D盘缓存与offline，最终 [compile-rerun.log](../../build/gl33-delivery/compile-rerun.log) 退出0。最终jar中映射与源码644行逐字节一致。真实shaderc [program.log](../../build/gl33-delivery/program.log)547条、退出0。总账9项和覆盖率4项规则测试通过。

**修复后完整单次复跑已通过，退出码0：** [redirect-complete.log](../../build/gl33-delivery/redirect-complete.log)。它依次执行全部JS、派发、服务、buffer、texture、FBO、vertex、query、小状态、scope、sync/native ABI及native draw测试；不再仅依赖分段通过。产物身份与SHA-256清单见 [artifact-manifest.json](../../build/gl33-delivery/artifact-manifest.json)。

[历史回归日志](../../build/gl33-delivery/redirect-rerun-utf8.log) 已通过JS2289、dispatch20661、service1203、buffer684、texture168/wrapper2200、FBO221/helper45、vertex1283/helper19、typed query2389、小状态573/pipeline27及其余已有sampler/image/sync前置测试；随后scope脚本漏core依赖导致编译失败。该脚本已修，后半套件重新执行通过：scope90、sync107、真实libffi ABI408、native draw139，四项断言组所在三个入口均退出0。原始失败日志保留，不将失败总退出码伪称为完整绿灯；全部组成套件已验证通过。服务jar随后重新核验，内含644条映射与源码完全一致；该jar按设计不含coremod JS。JS属于主模组资源，另用`:processResources`刷新输出；对应日志为 [resources-final.log](../../build/gl33-delivery/resources-final.log)。服务打包日志为 [package-final.log](../../build/gl33-delivery/package-final.log)。

```powershell
$env:GRADLE_USER_HOME='D:\document\dev\gradle\.gradle'
.\gradlew.bat --offline --no-daemon compileJava :GLRedirectService:jar
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-redirect/run.ps1 -Javac D:\java\jdk17\bin\javac.exe -Java D:\java\jdk17\bin\java.exe
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-program/run.ps1 -Javac D:\java\jdk17\bin\javac.exe -Java D:\java\jdk17\bin\java.exe
D:/python/python.exe tests/gl-redirect/generate_gl33_ledger.py . --check
```

## 后续验收

未启动游戏、GPU、下载依赖、迁移Gradle/JDK、修改blacklist或mod专用适配。能力集合保持空，版本保持3.0。

GPU待验：采样/边界/LOD/shadow、array/cube/3D/压缩像素；八路稀疏MRT/typed clear/scissor/layers；MSAA颜色resolve及设备格式；constant输入/flat provoking；blend/depth/line/sample mask；Vulkan验证层与删除重分配同步；MC共用渲染和性能回归。完整清单与后续顺序/人日估算见阶段文档，不在本次自动启动游戏执行。

## 后续小范围：对象身份和 detach

在继续目标时仅补三个入口：`glIsShader`、`glIsProgram`、`glDetachShader`。真实对象表区分shader/program与零/未知名字；删除标记的shader最后一次detach才退休；已链接executable、generation和uniform状态不因detach自动失效。错误对象类型、未知名字和未附着的shader走共享GL错误队列。三个canonical保守记limited，程序/uniform整族仍未完成。

语义负责人本轮独立验证真实shaderc582条、native draw158条，均退出0；测试位于既有 [GlProgramNativeTest](../gl-program/GlProgramNativeTest.java) 和 [GlNativeDrawRuntimeTest](../gl-native-draw/GlNativeDrawRuntimeTest.java)。其job在子会话收集，主线程未将子会话job冒充可直接读取的主日志。本轮主线程生产编译、服务jar及主资源刷新退出0，日志为 [compile.log](../../build/gl33-program-lifecycle/compile.log)。[artifact-manifest.json](../../build/gl33-program-lifecycle/artifact-manifest.json) 记录647条映射与服务jar、主模组JS逐字节一致及SHA-256。覆盖率重算退出0，仍为76/88可转换、12不完整，没有把减少阻塞条目冒充新增可转换类。ABI隔离恢复验证已通过：JS2298、dispatch20759、service1213，各退出0；主线程已直接读取 [result.json](../../build/gl33-lifecycle-abi/result.json) 与其中三份日志。原子会话job续接后不可读，未追认其退出码；这里只计现成classes重新执行的恢复验证。上一份 [redirect-complete.log](../../build/gl33-delivery/redirect-complete.log) 是644映射检查点的完整通过证据，不冒称覆盖此后三条新增映射。

## 后续小范围：原始源码与真实附着查询

只新增 `glGetShaderSource` 的5个实际jar签名及 `glGetAttachedShaders` 的3个签名，共8条ABI。原始source与compiler转译源码分离；empty source的GL_SHADER_SOURCE_LENGTH修为0；UTF-8按字节截断、NUL终止、max0不写输出，String截断按实际LWJGL解码器。大source便利查询用可释放native内存，不挤入默认MemoryStack。附着查询来自真实引用集合，包含待删除但仍附着对象，并按maxCount截断。raw/heap/direct输出统一语义，direct IntBuffer按native字节序写；全部输出先预检，失败保持不变，position/limit保留。UTF-8 String模型及整个程序系统的其他限制仍存在，两个canonical继续标limited。

本轮主线程已读取 [program.log](../../build/gl33-program-queries/program.log)：599条真实shaderc断言、EXIT_CODE=0；[abi-result.json](../../build/gl33-program-queries/abi-result.json) 和三份日志记录JS2322 /dispatch21017 /service1238，各退出0。最终 [native.log](../../build/gl33-program-queries/native.log) 为221条、退出0，包含100KiB原始source容量修复后的fresh编译；[results.json](../../build/gl33-program-queries/results.json) 保存两语义套件结果。主线程生产编译、服务打包、主资源刷新退出0，独立日志为 [production-compile.log](../../build/gl33-program-queries/production-compile.log)；[artifact-manifest.json](../../build/gl33-program-queries/artifact-manifest.json) 核对655条服务映射与主模组JS逐字节一致并记录SHA-256。隔离javac原日志与主构建同名覆盖，ABI结果文件已如实标注不可恢复，未把主构建日志冒称为隔离javac日志；隔离退出0已在执行时捕获，三项ABI测试日志均独立存在。覆盖率复跑退出0，仍76/88可转换。不把旧检查点的完整回归冒称覆盖新增八条。完整uniform反射、validate、shader/program其他查询仍按总账未完成项处理。

## 后续小范围：checked shader/program 参数输出

`glGetShaderiv` 与 `glGetProgramiv` 补raw/NIO/int[]，已有scalar便利查询统一到同一checked参数源。实际jar共8签名，scalar原已映射，本轮净新增6条。未知名字/wrong-kind/pname在访问输出前报错；有效值0与失败null区分；direct按native字节序写，heap按数值写，位置和失败输出保持。两个native provider从unsupported且错误四参数签名改为真实`void(int,int,pointer)`，并与call-site共用runtime。

这仍是limited参数集：shader返回原5个查询状态，program返回原LINK_STATUS/DELETE_STATUS/INFO_LOG_LENGTH/ATTACHED_SHADERS/ACTIVE_UNIFORMS。未实现的合法program pname仍未提供，ACTIVE_UNIFORMS旧source声明计数限制不被伪称为优化后活动反射。没有扩展compiler、uniform或geometry/TF。本轮已直接读取语义日志：[program.log](../../build/gl33-program-parameters/program.log)619条、[native.log](../../build/gl33-program-parameters/native.log)367条，均EXIT_CODE=0；[results.json](../../build/gl33-program-parameters/results.json) 保存退出码与断言。ABI [abi-result.json](../../build/gl33-program-parameters/abi-result.json) 记录JS2340 /dispatch21209 /service1263，各退出0。主线程 [production-compile.log](../../build/gl33-program-parameters/production-compile.log) 离线生产构建退出0，[artifact-manifest.json](../../build/gl33-program-parameters/artifact-manifest.json) 核对661条服务映射与JS资源对应当前源码。覆盖率重算仍76/88可转换，12不完整。各日志只证明本轮实际范围，完整第一阶段仍未完成。

## 后续小范围：真实 native program 创建链

本轮不增加Java映射（仍661），而是把native provider原7个unsupported创建/源码/编译/附着/链接/选择入口替换成共享Runtime，并补2个删除入口。`glShaderSource`的实际签名为`void(int,int,pointer,pointer)`。Runtime只将预期ApiException转换为GL错误，失败源码上传保留旧source/compiled状态；先验证对象与count再访问caller指针。UseProgram只在Store接受后同步当前选择，失败不改选中程序和renderer缓存，未建立Renderer时也不NPE。真实编译/链接失败只更新status/log，不误报GL API错误。源码4096字符串/16MiB、UTF-8 String模型和stage限制仍limited。

已直接读取 [semantic-result.json](../../build/gl33-program-provider/semantic-result.json)：program634 /native419，均退出0。[abi-result.json](../../build/gl33-program-provider/abi-result.json) 与 [abi-provider.log](../../build/gl33-program-provider/abi-provider.log) 证明实际registry→函数地址→libffi trampoline→真实Runtime/store→shaderc闭环：201断言、41回调、0 callback faults，三个独立编译阶段及provider执行均退出0，包含错误线程门控、非法对象ptr1前置拒绝及删除生命周期。只将MC/GPU环境换成桩，registry/runtime/state/store/compiler不是复制模型。

主线程 [production-compile.log](../../build/gl33-program-provider/production-compile.log) 离线构建退出0；[artifact-manifest.json](../../build/gl33-program-provider/artifact-manifest.json) 记录661条映射及主模组JS与生产输出一致。独立 [provider runner](../gl-program-provider/run.ps1) 要求先有生产compileJava类，自己不会调用Gradle/联网；未把它隐式加到原无Gradle runner。九个函数仍limited，总账计数保持20 implemented /281 limited /88 missing，完整第一阶段未完成。
