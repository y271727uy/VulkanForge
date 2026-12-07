# 任务 13A / 13B：GUI 批次生命周期与方块状态修复

## 范围

本次实现 13A 全部六项，以及 13B 的染色、模型 AO 和 Indigo 下独立 GUI 边界。不修改 FRAPI 合并规则，不迁移 GPU API，不实现真实 Fabric emission 桥，不修改 Embeddium 开关。工作区含其他任务的并发修改；本报告只描述本次明确负责的代码。

## 实现

### 每个 source、每个实际批次所有

[GuiBufferSourceAccess](<src/main/java/net/vulkanmod/integration/render/GuiBufferSourceAccess.java>) 由 Vulkan 模式下的 [BufferSourceM](<src/main/java/net/vulkanmod/mixin/render/BufferSourceM.java>) 实现。每个 BufferSource 自身持有一个 [GuiRenderBatchState](<src/main/java/net/vulkanmod/integration/render/GuiRenderBatchState.java>)，按 RenderType 身份记录当前 builder 的准备状态，并核对 builder、startedBuffers、lastState、building 与顶点是否仍有效。没有线程级 pending 表，也没有全局 source 强引用表。没有 GUI pending 且不在受管理重入中的普通批次不会捕获/恢复整份快照，保留原渲染器的状态语义；无活动 GUI 的 getBuffer 也不会创建空 ThreadLocal 栈。

getBuffer 可能先自动提交旧 RenderType，所以完成原始调用后才登记新批次。typed draw 开始前仅取出该类型的 pending，token 保存已取出的当前批次；full flush 不应用其他 source 的状态，由其内部各 typed draw 分别消费。空 renderer 及仅取 buffer 未写顶点的 renderer 在关闭时不保留 pending。

原版 full flush 的 Optional 回调会再次查询当前 builder。该查询使用一次性、可嵌套的 Lookup token；标记在 getBuffer 入口消费，不把 GuiGraphics 临时修改的 depth 或灯光重新登记为实体 prepared。标记只跳过该查询的登记，不按整个 flush 时段禁止登记；回调向尚未消费的 fixed batch 追加真实物品时仍执行原合并规则。

### 嵌套恢复与实体时序

[GuiRenderScope](<src/main/java/net/vulkanmod/integration/render/GuiRenderScope.java>) 的 ThreadLocal 只保存正在执行的调用栈，不保存延迟批次。内层关闭恢复外层 P，外层关闭恢复原始 S。pending 不再保存一个可能来自内层的历史 caller；每次 flush token 恢复该次调用开始时的现场。因此 pending 登记后调用者合法修改的 scissor/颜色也不会被旧 caller 覆盖。

[GuiEntityRenderState](<src/main/java/net/vulkanmod/integration/render/GuiEntityRenderState.java>) 只准备边界；实体 prepared 在真正取得 buffer 时捕获，已经过实体专用 Lighting 设置。边界关闭只检查尚未提交的现有批次，不新建 pending；InventoryScreen 内部已经 flush 的顶点不会在 RETURN 后变成幽灵 pending。

### 异常与重入

BufferSource full/typed、GuiGraphics flush/tooltip、InventoryScreen 实体预览以及独立物品边界均使用 WrapMethod 的 try/finally 或 try-with-resources。所有权属于调用级 token，不再放在实例布尔字段里；同实例 full→full、typed→typed 和 full→typed 都不会覆盖外层 token。

renderer 标记失败后，丢弃它触及的未提交批次；失败 flush 同时清理已从 pending 取出的当前 builder 与该 source 剩余 pending。上层捕获异常后可以复用同一 source。边界/flush 深度在 finally 中释放并恢复调用现场；旧 abortAll 已删除。

物品模型方法的 pose finally 独立于边界关闭，附魔指南针的临时 pose 也有自己的 finally。独立物品、tooltip、实体 wrapper 还会回退到边界前 pose，清除原方法因异常遗漏的 push。

### 颜色唯一权威入口

[RenderStateSnapshot](<src/main/java/net/vulkanmod/integration/render/RenderStateSnapshot.java>) 仍通过 RenderSystem.getShaderColor 捕获，恢复改为 RenderSystem.setShaderColor。物品/实体准备白色也走同一正式 setter，经现有 RenderSystemMixin 同步 RenderSystem 数组与 VRenderSystem 映射缓冲，不再单写后者。

### 13B

- [BlockRenderManagerM](<src/main/java/net/vulkanmod/mixin/render/frapi/BlockRenderManagerM.java>) 的两个模型分支共用 blockColors.getColor(state,null,null,0) 计算的 RGB；普通 BakedModel 回退不再传白色。
- [BlockRenderer](<src/main/java/net/vulkanmod/render/chunk/build/renderer/BlockRenderer.java>) 与 [BlockRenderContext](<src/main/java/net/vulkanmod/render/chunk/build/frapi/render/BlockRenderContext.java>) 在取得模型后，按全局 AO、位置相关 getLightEmission(world,pos) 和 Forge useAmbientOcclusion(state,renderType) 决定 DEFAULT AO。普通多层模型使用原始 Forge RenderType 查询，查询后才做 Vulkan 层映射；显式 quad AO TriState 覆盖保持原语义。
- [GuiItemRenderBoundaryM](<src/main/java/net/vulkanmod/mixin/render/GuiItemRenderBoundaryM.java>) 在 13A 物品入口整合后拆出，priority 900 包围最终 ItemRenderer 方法。MixinPlugin 的 Indigo gate 仍只跳过原 FRAPI ItemRendererM，不跳过这个独立边界。开发开关 `vulkanmod.devMode=true` + `vulkanmod.devIndigoPresent=true` 可模拟该分支。

## 自动验证

### 生产状态类行为回归

[运行脚本](<tests/gui-render/run.ps1>) 直接编译六个真实生产类，包括完整 Snapshot，依赖使用最小语义存储替身。它不调用旧 DeferredDrawModel，不复制 pending 决策。复现时序与限制见 [测试说明](<tests/gui-render/README.md>)。

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tests\gui-render\run.ps1
```

覆盖两 source 交替、按类型消费、S→P 嵌套、实体专用光照/内部提交、异常后复用、full/typed 重入、空绘制、颜色双份同步、提交前调用现场变化、builder 新批次、全字段快照，以及 full 内部查询不覆盖 prepared。测试曾实际发现已消费 builder 在异常时未丢弃的缺口，修复后同一断言通过；随后增加 fixed batch 回调追加的回归，防止过宽查询抑制改变合并行为。

最终 **19/19 项通过**，`boundaryChecks=33`、`traceEvents=117`，证据见 [results.log](<build/gui-render-tests/results.log>)。其中追加的回归明确检查 A 提交回调向未消费的 B 追加 cull=false、一次查询 token 只抑制首次内部查询，以及无 GUI pending 的普通 typed/full flush 保留渲染器自身合法状态变化。真实客户端结果另列。

### 完整编译

使用项目指定缓存，未下载或迁移 Gradle：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava
```

完整 compileJava 已成功；最终 token 与探针源码也已由最终 runClient 重新编译并成功启动。现有弃用警告不作为本次引入错误。编译和运行均使用指定 D 盘缓存；运行使用 offline 模式。

### 真实客户端状态探针

[GuiBatchRuntimeProbe](<src/main/java/net/vulkanmod/dev/GuiBatchRuntimeProbe.java>) 使用真实已混入的 BufferSource、GuiGraphics 和 ItemRenderer。测试 RenderType 在真正 end 调用处检查颜色/灯光/深度，随后释放测试顶点而不绘制像素；另绘制普通 GUI 石头物品以确认独立边界应用，并在真实 renderSingleBlock 路径检查草方块/橡树叶的 tint 顶点。该探针不加载世界、不改存档，不等同完整视觉验收。

只在没有其他开发客户端运行时，依次执行：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon --offline -I tests/gui-render/probe.init.gradle `
  '-Dvulkanmod.guiProbe.runDir=D:/document/dev/GitHub/VulkanForge/run/gui-batch-probe/vulkan-final' `
  '-Dvulkanmod.backend=vulkan' '-Dvulkanmod.devMode=true' `
  '-Dvulkanmod.devGuiBatchProbe=true' '-Dvulkanmod.devGuiBatchProbeExit=true' `
  '-Dvulkanmod.devRenderStateValidation=true' runClient
```

第二次添加 `-Dvulkanmod.devIndigoPresent=true`，并把 runDir 改成独立 `indigo-final` 子目录。此用例验证 gate 分支与独立 GUI 边界，不代表安装了真实 Indigo 或验证完整 FRAPI 桥接。

第三次改 `-Dvulkanmod.backend=opengl`，runDir 改成独立 `opengl` 子目录；预期 BufferSource 不实现 Vulkan GUI 适配接口。该模式不调用 Vulkan 状态机。

[probe.init.gradle](<tests/gui-render/probe.init.gradle>) 只为本次进程指定独立工作目录并默认移除 developmentMods 运行依赖；不改变正式构建配置、不安装或删除整合包模组。要与现有开发兼容模组联测可明确传 `-Dvulkanmod.guiProbe.withDevelopmentMods=true`。新下载的 Connector/FFAPI 不会仅因位于 libs 就加入此探针。

通过标记为 `GUI_BATCH_PROBE_CASE_PASS` / `GUI_BATCH_PROBE_PASS`，失败标记为 `GUI_BATCH_PROBE_FAIL`。

最终源码的 Vulkan 原分支运行：**11/11 用例通过、客户端退出码 0**，见 [Vulkan 日志:108](<run/gui-batch-probe/vulkan-final/logs/latest.log:108>) 与 [总通过标记:119](<run/gui-batch-probe/vulkan-final/logs/latest.log:119>)。包含真实 source 隔离、嵌套 S 恢复、实体灯光/深度与内部 flush、两种同类重入、draw 异常后同 source 复用、边界/tooltip 失败清理、空 renderer、颜色同步、草/树叶单方块顶点 tint，以及真实 GUI 石头物品的独立边界。日志中未发现 RENDER_STATE_LEAK / RENDER_STATE_STACK_LEAK。

最终源码的 Indigo 模拟分支运行：**11/11 用例通过、客户端退出码 0**，见 [Indigo 模拟总通过标记:119](<run/gui-batch-probe/indigo-final/logs/latest.log:119>)；`indigoSimulated=true` 且 `independent_item_boundary` 通过，确认 FRAPI 物品覆写跳过后，独立 GUI 边界仍应用。该轮同样未出现状态泄漏标记。

最终源码的 OpenGL 运行：**1/1 隔离用例通过、客户端退出码 0**，见 [OpenGL 总通过标记:75](<run/gui-batch-probe/opengl/logs/latest.log:75>)。启动明确选择 opengl，`opengl_adapter_absent` 确认 BufferSource 未混入 Vulkan GUI 接口；没有进入本次 Vulkan 状态机，也未出现 Vulkan 初始化标记。

需要逐批追踪时额外添加 `-Dvulkanmod.devGuiBatchTrace=true`。细节日志使用 `GUI_BATCH event=... source=... type=... pending=... flushDepth=... itemDepth=... entityDepth=... tooltipDepth=...`；检查提交结束 pending 为 0、最终 depth 为 0，且没有 RENDER_STATE_LEAK / RENDER_STATE_STACK_LEAK。没有启用 Vulkan 验证层，不声称经验证层检查。

## 人工画面复现与验收

1. Vulkan 下打开背包，旋转鼠标看实体预览，紧接着悬停 tooltip、切换创造标签页、关闭再打开界面。实体光照/深度不得影响后续二维 GUI；日志实体内部提交后不能留下 pending。
2. 自定义物品 renderer 中再次调用 GUI ItemRenderer，保持外层调用结束后再 full flush。比较绘制前 S 与最终状态；后续文字、背景和图标不应停留在物品 P。
3. renderer 写入部分顶点后抛 RuntimeException，由上层捕获。检查同一 source 能完成下一次正常绘制，相关 active/pending/tooltip/flush 计数归零。内置探针以受控 ProbeFailure 自动执行状态版用例。
4. 物品绘制前设置非白 shaderColor；实际物品准备与 draw 应为白色，结束恢复调用者颜色；RenderSystem 数组和 Vulkan 映射值必须一致。
5. 通过 renderSingleBlock 绘制草方块、橡树叶或模组染色预览，与原版 Forge / OpenGL 对比；自动探针另对草、树叶输出顶点做 RGB 断言。
6. 启用 [no-AO 资源包](<tests/gui-render/resources/no-ao/pack.mcmeta>)，全局 AO 保持开启，在内角/贴墙放石头，与包关闭及 OpenGL 参考画面对比。模型禁 AO 后不应再有 AO 角落暗化；正常面朝向漫反射不应被误判为 AO。
7. 使用 Indigo 模拟开关后重复物品场景。此时 FRAPI 模型覆写按 gate 跳过，但独立 GUI 边界日志和状态校验仍应出现。

本轮已执行 19 项生产状态回归、最终 Vulkan 11 项、Indigo 分支模拟 11 项和 OpenGL 隔离 1 项，三个最终客户端均退出码 0。未执行整合包世界内的完整背包/tooltip 连续画面、AO 资源包截图对比或真实 FFAPI/Indigo 联测；这些人工复现步骤和测试包已提供。无 GPU 回归与启动后的状态探针不等同整合包全部画面已验收。
