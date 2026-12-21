# VulkanForge 渲染与兼容架构

第一张图展示运行时绘制，后三张图展示加载期间的兼容处理。实线表示调用或处理方向，虚线表示配置、条件或辅助数据。

## 1. Blaze3D 风格的 GPU 抽象层

```mermaid
flowchart TD
    Addon["扩展模组 · api.gpu.device.VulkanGpu"] --> Device["GpuDevice"]
    Internal["内部渲染代码"] --> Device
    Device --> Resources["GpuBuffer / GpuTexture"]
    Device --> Encoder["CommandEncoder"]
    Encoder --> Pass["RenderPass"]
    Resources -.-> Pass
    Pipeline["RenderPipeline · 管线描述"] -.-> Pass
    Switch["BackendSelection.active · 本次启动生效"] -.->|isVulkan| Device
    Device --> Backend["GpuDeviceBackend"]
    Backend -->|OpenGL| GL["GlDeviceBackend"]
    Backend -->|Vulkan| VK["VkDeviceBackend"]
    Encoder --> Commands["CommandEncoderBackend"]
    Commands -->|创建| Draw["RenderPassBackend"]
    Pass -->|委托绘制| Draw
    GL --> GP
    subgraph OpenGLPipeline["OpenGL 管线"]
        GP["GlRenderPass · 绑定帧缓冲并设置管线"] --> Kind{"RenderPipeline.isCustom"}
        Kind -->|原版| Vanilla["VanillaShaders.resolve → ShaderInstance"]
        Kind -->|自定义| Cache["ShaderPipelineCache → GlProgram"]
        Vanilla -->|标准 uniform 与采样器| Vertices["drawVertices · 配置顶点输入"]
        Cache -->|自定义参数、纹理与存储缓冲| Vertices
        Vertices --> Submit["OpenGL · glDrawElements 系列命令"]
    end
    GL -.->|管理程序缓存| Cache
    VK --> VP["VkRenderPassBackend"]
    Draw -.-> GP
    Draw -.-> VP
    VP --> V["记录到 Vulkan 当前帧"]
```

扩展使用公开的 [api.gpu](../src/main/java/net/vulkanmod/api/gpu)。首次创建设备时，`GpuDevice.get()` 根据 [BackendSelection](../src/main/java/net/vulkanmod/backend/BackendSelection.java) 的当前值选择实现。`setNext` 修改下次启动的选择，本次绘制继续使用原设备。

### 1b. OpenGL 管线

```mermaid
flowchart TD
    Device["GlDeviceBackend.createCommandEncoder"] --> Pass["创建 GlRenderPass · 绑定目标帧缓冲"]
    Pass --> Set["setPipeline · 保存 RenderPipeline"]
    Set --> Draw{"绘制时检查 isCustom"}
    Draw -->|自定义| Cache["GlDeviceBackend.program · ShaderPipelineCache"]
    Cache -->|无可用程序| Stop["跳过本次绘制"]
    Cache -->|取得 GlProgram| State["applyState · 应用混合、深度等状态"]
    Draw -->|原版| State
    State -->|自定义| Custom["GlProgram.draw · 绑定自定义参数、纹理和存储缓冲"]
    State -->|原版| Vanilla["VanillaShaders.resolve · 获取 ShaderInstance"]
    Vanilla --> Apply["设置标准 uniform 与采样器并调用 apply"]
    Custom --> Vertices["drawVertices · 配置顶点输入"]
    Apply --> Vertices
    Vertices --> GL["执行 OpenGL 绘制命令"]
```

[GlDeviceBackend](../src/main/java/net/vulkanmod/gpu/blaze3d/opengl/GlDeviceBackend.java) 管理自定义程序缓存，[GlRenderPass](../src/main/java/net/vulkanmod/gpu/blaze3d/opengl/GlRenderPass.java) 在绘制时应用管线状态。这里的 GL 命令由 OpenGL 后端直接执行。图 3 的调用重定位只在 Vulkan 客户端生效。

源码入口为 [抽象层说明](../src/main/java/net/vulkanmod/gpu/blaze3d/package-info.java)、[GpuDevice](../src/main/java/net/vulkanmod/gpu/blaze3d/systems/GpuDevice.java) 和 [后端接口](../src/main/java/net/vulkanmod/gpu/blaze3d/backend)。

## 2. 兼容处理与共享黑名单

```mermaid
flowchart TD
    Backend["BackendSelection.isOpenGl"] -.-> Load["MixinPlugin.onLoad · 缓存 openGlBackend"]
    Load -->|发布客户端与后端状态| Launch["GlRedirectLaunchState"]
    Launch -.-> GL["Coremod · 裸 GL 调用重定位"]
    Load -.->|OpenGL 时拒绝应用| Plugin
    Load -.->|仅 Vulkan 客户端注册| Mix
    Mods["第三方模组"] --> GL
    Mods --> Manual["逐个模组适配"]
    Mods --> Mix["Mixin · 注入点重定位"]
    Black[("共享黑名单 · 模组 ID 与类名前缀")]
    Black -.-> Rules["GlRedirectRules"]
    Black -.-> Ex["MixinExclusions"]
    Rules -.-> GL
    Ex -.-> Mix
    GL --> A["改写调用指令与方法句柄 · 图 3"]
    Manual --> Plugin["MixinPlugin.shouldApplyMixin"]
    Plugin --> Special["按已加载模组启用专用 Mixin"]
    Mix --> B["调整第三方注入目标 · 图 4"]
    classDef shared fill:#fff2c2,stroke:#ad7100,color:#432d00
    class Black shared
```

两条自动路径分别读取 [共享黑名单](../GLRedirectService/src/service/resources/glredirect/vulkanmod_gl_redirect_exclusions.json)。命中时跳过相应的自动处理。专用适配独立判断是否启用，加入黑名单本身不会创建适配代码。例如 Oculus 有排除条目，也有 [MixinPlugin](../src/main/java/net/vulkanmod/mixin/MixinPlugin.java) 按模组 ID 启用的专用 Mixin。

同一模组的不同类可以走不同路径。排查时先区分出问题的是 GL 调用、模组自有渲染流程，还是指向已变化代码的注入点。

## 3. Coremod 重定位裸 GL 调用

项目通过 ModLauncher 的 `ITransformationService` 注册 ASM 转换器。候选扫描与后端判断分开执行。扫描阶段就用 GlCallRewriter 判定每个引用 GL 的类：只有能整类改写的类才注册为转换目标，因为 ModLauncher 会对每个目标类完整解析并以 COMPUTE_FRAMES 重写，无论是否改动；不完整的类在扫描时输出 `VULKANMOD_GL_REDIRECT_MISSING`。类型迁移候选在扫描后按全部模组的类索引判定，同样只保留真正会改动的类。各 jar 的扫描结果缓存在 `.cache/vulkanmod/glredirect-scan.bin`，以文件身份和规则指纹为键，`-Dvulkanmod.glRedirect.scanCache=false` 可关闭。转换时读取 [GlRedirectLaunchState](../src/main/java/net/vulkanmod/integration/opengl/GlRedirectLaunchState.java) 发布的 `vulkanmod.glRedirect.*` 属性。状态尚未就绪时，当前类直接返回，之后不会重试。

```mermaid
flowchart TD
    S["GlRedirectTransformationService · 获取模组文件"] --> Scan["GlCandidateScanner · 扫描并排除 Mixin 类"]
    Published["GlRedirectLaunchState.publish"] --> Flags["系统属性 · resolved / client / vulkanBackend"]
    Flags -.-> Gate
    Black[("共享黑名单")] -.-> S
    Black -.-> Gate
    Scan --> Gate{"GlRedirectTransformer · 后端已确定且为 Vulkan 客户端，类未排除？"}
    Gate -->|否| Skip["返回输入类"]
    Gate -->|是| Migration["类型候选按需执行 ClassMigration"]
    Migration -->|GL 候选| Rewrite["GlCallRewriter · 收集待修改指令"]
    Map["映射表 · owner + name + descriptor"] -.-> Rewrite
    Rewrite --> Check{"整类 GL 站点均已覆盖？"}
    Check -->|否| Miss["INCOMPLETE · 放弃整类 GL 修改"]
    Check -->|是，无修改| None["NO_GL · 保留现状"]
    Check -->|是，有修改| Commit["REWRITTEN · 统一提交"]
    Commit -->|运行时调用| Dispatch["GlCallsiteDispatch 等映射目标"]
```

例如映射表将 `GL11.glColor4f(FFFF)V` 指向同签名的 `GlCallsiteDispatch.glColor4f`。映射表和 `GlCallsiteDispatch` 都在构建时由 [tools/glcontracts](../tools/glcontracts/GlContractGenerator.java) 生成：[GlCoreFunctions](../src/main/java/net/vulkanmod/integration/opengl/GlCoreFunctions.java) 里的每个同名同描述符方法自动获得入口，并从所有 `GLxx`/`GLxxC` 类重定向；例外（额外重定向的扩展类、其他处理器、metadata 门控、手写入口）登记在 [gl-functions.contracts](../tools/glcontracts/gl-functions.contracts)，手写入口位于 [GlDispatchSupport](../src/main/java/net/vulkanmod/integration/opengl/GlDispatchSupport.java)。扫描还检查字段读取、LDC 方法句柄和 invokedynamic 引导参数。已由 LWJGL 覆写覆盖的调用可原样保留。

整类提交只覆盖 [GlCallRewriter](../GLRedirectService/src/service/java/net/vulkanmod/glredirect/GlCallRewriter.java) 收集的修改。[GlRedirectTransformer](../GLRedirectService/src/service/java/net/vulkanmod/glredirect/GlRedirectTransformer.java) 先执行的类型迁移不会随 GL 修改一起回滚。

## 4. Mixin 重定位注入

```mermaid
flowchart TD
    B["BackendSelection.isOpenGl"] -.-> P{"MixinPlugin.onLoad · 非 OpenGL 且为客户端？"}
    P -->|否| Skip["跳过 MixinCompat 注册"]
    P -->|是| Gate["OpenGlOnlyMixinGate.register"]
    Gate --> C["MixinCompat.register"]
    C --> R["MixinAnnotationAdjusterRegistrar"]
    R --> A["StaticMixinAdjuster · 检查目标类与注解"]
    Black[("共享黑名单")] -.-> E["MixinExclusions"]
    E -.-> A
    A -->|排除或不支持| Keep["返回原注解"]
    A -->|显式规则| Static["匹配目标方法与调用指令"]
    A -->|自动分析| Index["ImpactIndex · 筛选受影响方法"]
    Index -->|按需分析| Data["默认 LiveSnapshots 或指定 clean / dirty 类对"]
    Static --> Patch["调整方法选择器、注入点或调用签名"]
    Data --> Patch
    Patch -->|成功| Apply["Mixin 按新目标应用注入"]
    Patch -->|无适用调整| Keep
    C -->|实时模式| Gen["GeneratedMixins · 按配置生成伴随 Mixin"]
    Gen --> List["MixinPlugin.getMixins"]
```

OpenGL 模式下，`shouldApplyMixin` 拒绝本插件管理的 Mixin，`getMixins` 返回空列表。跨后端共用的 Mixin 由独立的 `vulkanmod.common.mixins.json` 管理。

显式规则与自动分析可以同时生效。影响索引限制自动分析范围，未命中索引时仍可使用显式规则。默认开启实时分析，指定成对的 clean 和 dirty 路径时使用离线类对。

以 [兼容规则](../src/main/resources/vulkanmod_mixin_compat.json) 中的 `Window.updateVsync(Z)V` 为例，原调用接收整数，新调用接收布尔值。迁移时还要处理第三方处理器所期望的参数。

| 位置 | 原目标 | 新目标 |
| --- | --- | --- |
| 调用指令 | `GLFW.glfwSwapInterval(I)V` | `Vulkan.setVsync(Z)V` |
| 参数适配 | 布尔值转整数用 `swapInterval(Z)I` | 整数转布尔值用 `vsyncEnabled(I)Z` |

源码入口为 [MixinCompat](../src/main/java/net/vulkanmod/integration/mixinrepair/MixinCompat.java)、[StaticMixinAdjuster](../src/main/java/net/vulkanmod/integration/mixinrepair/StaticMixinAdjuster.java) 和 [LiveSnapshots](../src/main/java/net/vulkanmod/integration/mixinrepair/LiveSnapshots.java)。
