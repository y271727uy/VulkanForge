# GL 3.3 第一期最终交付

**本期合并验收完成，现已停止；不开始或准备第二期。** 编译、正式生成、`gl-redirect`/`gl-program`完整回归、总账`--check`和覆盖率复跑均最终退出0。没有启动游戏或GPU验证，因此不是完整GL3.3合规宣告。

| 指标 | 本期前 | 最终 |
|---|---:|---:|
| implemented | 17 | 20 |
| limited | 102 | 321 |
| missing | 270 | 48 |
| spec-error | 0 | 0 |
| 核心签名映射 | 186/904 | 768/904 |
| 服务全部映射 | 208 | 790 |
| 同一候选类可转换 | 72/88 | 76/88 |
| 不完整候选类 | 16/88 | 12/88 |

全部389个canonical逐函数状态、13功能族统计及每项限制见总账。`uniforms and reflection`为50项limited/0 missing；并不因为全族有实现就标为完整implemented。四个新增可转换类为SiteExporter、GLSurface、PNGExporter、TextureUpload$Compressed；GLCaps_GL和UIManagerForge仅减少阻塞。完整类名、所有88条记录及剩余阻塞见 [覆盖率明细](GL33_COVERAGE.md)。历史检查点仅供追溯，本页结论优先。

## 最终顺序验收

唯一顺序入口：[accept.ps1](../../build/gl33-phase1-final/accept.ps1)。它依次运行离线生产编译、正式映射生成、完整 gl-redirect、完整 gl-program、总账生成与 `--check`，最后覆盖率扫描/比较；每一步使用 native 真实退出码，非零立即停止。

机器结果：[results.json](../../build/gl33-phase1-final/acceptance/results.json)。最终产物的映射、JS与SHA-256核验见 [artifact-manifest.json](../../build/gl33-phase1-final/artifact-manifest.json)。

| 顺序 | 验收项 | 真实最终退出码 | 日志 |
|---|---|---:|---|
| 1 | 离线生产编译/服务jar/资源 | 0 | [compile](../../build/gl33-phase1-final/acceptance/01-compile.utf8.log) |
| 2 | 正式映射生成 | 0 | [generate](../../build/gl33-phase1-final/acceptance/02-generate.utf8.log) |
| 3 | gl-redirect全部 | 0 | [redirect](../../build/gl33-phase1-final/acceptance/03-gl-redirect.utf8.log) |
| 4 | gl-program全部 | 0 | [program](../../build/gl33-phase1-final/acceptance/04-gl-program.utf8.log) |
| 5 | 总账生成与--check | 0 / 0 | [generate ledger](../../build/gl33-phase1-final/acceptance/05-ledger-generate.utf8.log)、[check](../../build/gl33-phase1-final/acceptance/06-ledger-check.utf8.log) |
| 6 | 总账规则9项 | 0 | [ledger rules](../../build/gl33-phase1-final/acceptance/07-ledger-rules.utf8.log) |
| 7 | 覆盖率扫描/比较 | 0 / 0 | [scan](../../build/gl33-phase1-final/acceptance/09-coverage-scan.utf8.log)、[comparison](../../build/gl33-phase1-final/coverage-compare-recovery.utf8.log) |
| 8 | 覆盖率规则4项 | 0 | [coverage rules](../../build/gl33-phase1-final/coverage-rules-final.utf8.log) |

覆盖率比较初次因PowerShell把成功扫描写成UTF-16而返回1；原始记录保存在 [recovery前结果](../../build/gl33-phase1-final/acceptance/results-before-coverage-recovery.json)。保留原日志，转换同一次扫描为UTF-8后重新比较退出0，没有改候选集合或隐藏失败。脚本现已明确UTF-8输出。合并阶段发现并修复了opaque sampler数组诊断遮蔽、旧32单元/非方阵拒绝/不完整三角形测试期望，以及程序名称解码对FBO helper的耦合；未通过放宽规范校验来强行通过。

关键断言：JS2727、dispatch25357、service1291、buffer692、顶点/restart1505、版本indexed137、descriptor版本gate110、typedquery2393、scope90、sync107/native ABI408、native draw853、真实shaderc1008，全部在上述完整runner中执行。其他纹理/FBO/sampler/image/clear套件逐项结果保留于完整日志。

额外集成证据：真实函数指针 [provider 结果](../../build/gl33-phase1-final/provider/abi-result.json) 为471断言、85回调、0 callback faults、退出0；[GUI scope 回归](../../build/gl33-phase1-final/gui-scope.log)19项、33 boundary checks、117 trace events、退出0。它们不代表 GPU 像素验收。

## 本期八族交付范围

- **buffer**：CPU 权威存储、Base/Range 绑定、map/flush/unmap、copy、查询和生命周期；实际36个UBO绑定槽。未支持的TF/texture-buffer目标仍明确拒绝。
- **sampler**：上下文对象与48单元绑定，完整参数入口，共享实际Vulkan描述与设备格式/过滤/比较校验；纹理默认参数和非零 sampler 覆盖保持区分。
- **纹理 target**：2D、2D-array、cube、3D真实图像/视图/子资源；上传、子更新、读回、复制、参数、mipmap与设备过滤后的压缩块路径。
- **MRT/FBO/clear/renderbuffer**：八附件存储，稀疏输出孔位不压缩，独立read/draw FBO与路由，真实mip/layer/face，typed clear、MSAA renderbuffer与颜色resolve。
- **program/uniform**：typed f/i/ui标量/向量、数组元素及partial count、方阵/非方阵和转置、uniform读取；生命周期、source/log、active attrib/uniform/indices/block查询。真实SPIR-V布局/类型/常量与load/access-chain活动反射，默认uniform公开布局不泄漏内部合成UBO。ValidateProgram检查实际上下文资源，未初始化设备时明确失败而非假成功。
- **常量顶点属性**：ordinary/I/normalized/packed真实上下文值，禁用属性真实打包，查询与VAO格式分离，FIRST/LAST provoking；primitive restart按原始无符号index在baseVertex前比较并分段展开。
- **状态获取**：bool/float/double/int/int64及indexed共享类型化来源；raw/NIO/数组统一，GLboolean一字节、64位源不绕double、输出预检、错误不写、position/limit保留。
- **小状态**：实际blend constants/depth range/polygon/sample coverage/mask与scope恢复；其他无法真实执行的合法值仍明确受限，不用只存查询值冒充实现。

具体变更文件、每函数语义及证据分别在 [JSON审计](gl33_semantics.json)、[可读总账](GL33_LEDGER.md) 和 [机器总账](GL33_LEDGER.json)。映射覆盖与语义状态始终分开，不能用映射数量宣布GL3.3完整。

## 状态版本和拒绝日志

[GlCompatState](../../src/main/java/net/vulkanmod/integration/opengl/GlCompatState.java) 使用单调本地版本与 [GlDrawStateVersion](../../src/main/java/net/vulkanmod/integration/opengl/GlDrawStateVersion.java) 资源世代合成 draw version。上下文setter、sampler/顶点常量/小状态回调、buffer/VAO、texture/FBO变更及restore/reset都使相关准备失效，恢复不会退回旧版本。

[Renderer.isDrawReady](../../src/main/java/net/vulkanmod/vulkan/Renderer.java) 先比较版本和pipeline身份；版本不变不创建sampler/small-state快照、不执行其昂贵复核。版本变化时普通路径必须重新准备descriptor，不能因快照内容相等忽略资源更新。scoped准备失效后明确拒绝，直到显式重新prepare；这是安全保守的limited行为。FBO完整性/后端结果也以版本和名字缓存；缓存失败仍按每次GL调用记录错误。

拒绝日志事件为`GL_COMPAT_DRAW_REJECT`，按reason首次立即输出、之后每5秒至多一次，汇总suppressed次数，含frame/FBO/program和detail，覆盖不完整FBO、后端不支持、descriptor拒绝、scoped陈旧和pipeline0。所有实际Vulkan draw入口继续共用门控。

## 规范最低容量与设备限制

| 项目 | GL3.3要求 | 本期逻辑实现/真实查询来源 |
|---|---:|---:|
| UBO绑定点 | ≥36 | 36，真实`VkGlBuffer`数组及query一致 |
| 每个已支持阶段的uniform block | ≥12 | vertex12、fragment12，编译器分阶段校验 |
| combined uniform block | ≥36 | 36，独立合计容量与查询 |
| combined texture image units | ≥48 | 48，真实上下文四target绑定数组与sampler store |

这些容量不等于实际设备能同时提交对应数量的native descriptor。默认uniform的内部packed UBO可能额外消耗一个descriptor。程序执行/验证按真实反射stage mask检查`maxPerStageDescriptorUniformBuffers`、`maxDescriptorSetUniformBuffers`、`maxDescriptorSetUniformBuffersDynamic`、sampler/image descriptor和`maxPerStageResources`；设备不足时拒绝并给诊断，不越界创建pipeline。没有运行GPU，因此无法给出当前设备实测容量达标结论。几何阶段不在本期，combined36不是宣称已实现该阶段。

其他70项原版规范上限、关系式及查询来源见 [gl33_limits.json](gl33_limits.json)；设备相关公式不写成测量值。

## 保留的 limited 边界

完整逐函数清单在总账，本期主要限制如下：

1. shader语言支持受限：struct/多维或runtime数组、row-major声明、double/half uniform、sampler数组及无法由实际编译产物证实的初值明确失败；源码采用UTF-8 Java String模型，最多4096段/16MiB。早期链接失败无法产生真实reflection时，本次查询数据库为空，不借旧executable冒充新结果。
2. sampler border/LOD、numeric/compare/filter/格式或设备无法表达的组合拒绝；非seamless cube linear受限。48是逻辑单元命名空间，不保证48个同时活动的native sampler描述符。
3. 纹理默认对象0编辑、完整pixel format转换、不兼容非零mip重定义、非零base mipmap、组合depth/stencil packed传输等仍有限；压缩格式按实际已启用device feature及format支持列出。
4. 部分颜色/模板写掩码clear需要真实masked-clear shader；layered附件层数不同且清除超过framebuffer最小层数、重叠附件alias、legacy独立depth/stencil等明确拒绝。GL completeness与native可表达性分开，不删附件伪通过。
5. depth/stencil resolve、1→N复制、多样本缩放/相对翻转、部分精确clip/scissor路径未实现；普通float清除颜色到integer附件仍有限，typed整数clear保留原值。
6. point size仅1，read clamp仅FIXED_ONLY，禁用MULTISAMPLE和部分NaN状态拒绝；non-solid polygon依赖实际启用feature。coverage使用实现选择的低位样本模式。
7. 版本变化对scoped batch采取保守拒绝/要求重新prepare；外部绕过GL API直接修改`VkGlBuffer.getData()`裸视图不能自动观察，但正常GL写入及map/flush/unmap均有失效钩子。generic纹理完成边界保正确性但可能有阻塞性能成本。
8. GPU、窗口系统与MC实际渲染行为尚未验收；离线描述和环境桩证明的边界不等于设备执行结果。

## 必须另行开游戏/GPU验证

- sampler过滤、LOD/bias/border/compare、unit覆盖及cube seamless实际像素。
- array/cube/3D、压缩格式与读回/复制真实像素、设备format/size限制。
- 八路稀疏MRT、各typed clear/mask/scissor/layer/face，MSAA颜色resolve及read-buffer选择。
- uniform向量/矩阵/数组、真实反射与执行结果、uint位模式，常量属性与flat provoking、restart分段。
- blend constants、depth mapping、polygon/line、coverage/mask和scope恢复。
- Vulkan验证层、资源替换/删除/重建时的上传、barrier、descriptor与GPU退休顺序；版本快速路径和限流日志在真实负载下的表现。
- MC原有2D上传、借用图像、GUI/item/entity/chunk绘制与性能回归。

本次未启动游戏、未运行GPU探针、未下载依赖、未迁移Gradle/JDK、未改blacklist或mod特定适配。能力集合仍为空，版本仍GL3.0。

## 本期停止边界

验收结束后停止。1D/rectangle/多重采样纹理、纹理buffer、查询对象、条件渲染、几何着色器、transform feedback、dual-source blending、MultiDraw等均不实施，也不做第二期准备。它们继续在GL3.3全量总账中体现为missing/limited，不被隐去。
