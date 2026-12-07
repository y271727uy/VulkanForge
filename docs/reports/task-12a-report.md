# 任务 12A：非 GPU 旧接口依赖清理报告

## 范围

本任务仅实施任务 12 的第 0～2 阶段。未新增 JVM 功能开关；未修改交换链、MainPass/DefaultMainPass、主附件 getter、截图实现或旧管线桥；未删除两个旧目录中的任何文件；未创建分支/worktree，未 commit。RenderTargetMixin 的本次改动仅为状态类 import，getter 保持原样。

当前工作区存在其他任务的既有与并发修改。本报告的源码差异以 build/task12a/baseline-source 保存的任务开始快照为基准，不将 Git 工作区的其他差异归为本任务。

## 第 0 阶段复扫

对主源码、GLRedirectService、文档及构建/资源配置按点分和斜线包名复扫。实施前两个旧目录之外仍为原报告的 14 个直接消费者，无新增或消失项：Renderer、VRenderSystem、MainPass、DefaultMainPass、ScreenshotUtil、RenderSystemMixin、GlStateManagerM、RenderTargetMixin、VertexBufferM、VBO、CloudRenderer、ShaderLoadUtil、RenderPipelineM、ExtendedRenderPipeline。

扫描时共 119 个文本匹配，包含 package 声明与旧目录内部 imports；这个数量不是活跃调用数量。实现后同范围 Java 匹配为 108，目录外消费者由 14 个减为 7 个。临时构建快照和验证观察器不计入产品源码引用。

旧目录内部依赖链仍保留：

- integration.blaze3d 的 GpuDevice/CommandEncoder/RenderPass 依赖 buffers、slice、fence、textures/view、shader stage、pipeline；OpenGL 命名适配类型依赖这些声明。
- render.engine 的 VkGpuDevice 创建旧 encoder/debug/texture/view/buffer，并维护旧管线和 shader 缓存；VkCommandEncoder/VkRenderPass 通过 ExtendedRenderPipeline 访问旧管线桥；VkGpuTexture 关联 VkGlTexture 并缓存 VkFbo，后者注册并绑定 VkGlFramebuffer。
- 唯一必要的旧目录内部适配是 VkGpuDevice 将旧 ShaderType 转成 SPIR-V ShaderKind 后调用 ShaderLoadUtil。未改旧编译链逻辑。

## 修改文件

| 文件 | 本次修改 |
|---|---|
| [GpuDeviceInfo.java](../../src/main/java/net/vulkanmod/gpu/GpuDeviceInfo.java)（新增） | 不可变 record，保存 backendName、vendor、renderer、version、driverVersion、implementationInformation、shadingLanguageVersion、maxTextureSize、uniformOffsetAlignment；无原生对象 |
| [GpuDevice.java](../../src/main/java/net/vulkanmod/gpu/GpuDevice.java) | 独立缓存设备信息；首次查询不构造资源后端；增加不初始化的窥读入口供早期字符串查询。资源 shutdown 后保留纯字符串/数值快照，与旧 CURRENT 的清理期字符串行为保持一致 |
| [GpuDeviceBackend.java](../../src/main/java/net/vulkanmod/gpu/backend/GpuDeviceBackend.java) | 增加只读 getDeviceInfo 契约 |
| [VkDeviceBackend.java](../../src/main/java/net/vulkanmod/gpu/vulkan/VkDeviceBackend.java) | 从 DeviceManager 现有设备/limits 读取快照，保留原有 Vulkan 描述拼接式，不创建 encoder 或资源缓存 |
| [GlDeviceBackend.java](../../src/main/java/net/vulkanmod/gpu/opengl/GlDeviceBackend.java) | 先检查当前 GLFW GL 上下文与 capabilities，再直接通过 GL11C 读取字符串和限制；不经被重写的 GlStateManager._getString；不注册后端帧监听器 |
| [RenderSystemMixin.java](../../src/main/java/net/vulkanmod/mixin/render/RenderSystemMixin.java) | 旧 VkGpuDevice 仍在原位置创建；仅启动 implementation information 来源改为新快照 |
| [GlStateManagerM.java](../../src/main/java/net/vulkanmod/mixin/render/GlStateManagerM.java) | vendor/renderer/version/GLSL 改读快照；快照初始化前仍返回空串；未知 pname 仍为空串 |
| [Renderer.java](../../src/main/java/net/vulkanmod/vulkan/Renderer.java) | 仅将旧 GlStateManager import 换成原版类，viewport 调用和顺序不变 |
| [RenderTargetMixin.java](../../src/main/java/net/vulkanmod/mixin/render/target/RenderTargetMixin.java) | 仅将旧 GlStateManager import 换成原版类，clear/blit/状态顺序及主附件 getter 不变 |
| [MeshUploadData.java](../../src/main/java/net/vulkanmod/render/vertex/MeshUploadData.java)（新增） | 项目自有 CPU mesh 容器，borrowed/owned 工厂显式区分缓冲所有权；保留 DrawState 的七个字段 |
| [VertexBufferM.java](../../src/main/java/net/vulkanmod/mixin/render/vertex/VertexBufferM.java) | 换成 borrowed 容器；finally RenderedBuffer.release、indexOnly 与显式索引筛选不变，LegacyGpuRouting 分支不变 |
| [VBO.java](../../src/main/java/net/vulkanmod/render/VBO.java) | 参数及 DrawState 换成新容器类型；顶点→索引→close 顺序、自动索引、SHORT/INT、实际绘制与延迟 GPU 释放不变 |
| [CloudRenderer.java](../../src/main/java/net/vulkanmod/render/sky/CloudRenderer.java) | owned 容器接收 native 复制缓冲；旧状态薄转发换原版入口；fancy 两遍绘制、剔除与状态调用顺序不变 |
| [ShaderLoadUtil.java](../../src/main/java/net/vulkanmod/render/shader/ShaderLoadUtil.java) | 两个公开 source 重载的参数从旧 ShaderType 改为现有 SPIRVUtils.ShaderKind，仅映射顶点/片元后缀；加载体、路径和候选查找逻辑不变 |
| [VkGpuDevice.java](../../src/main/java/net/vulkanmod/render/engine/VkGpuDevice.java) | 在默认 source provider 与 remapped source 调用处转换阶段枚举，旧设备与编译实现保留 |
| [VRenderSystem.java](../../src/main/java/net/vulkanmod/vulkan/VRenderSystem.java) | 删除确认无调用方的 applyProjectionMatrix(GpuBufferSlice) 重载及两项旧 import，矩阵重载保留 |

本报告是额外文档交付。临时观察器、Gradle init 配置、编译/运行日志和存档副本均位于忽略的构建或运行目录，不属于产品源码，不应提交。

## 等价性审查

- 状态薄转发原本即调用原版 GlStateManager；本次直接使用相同入口，未绕开缓存，未增删状态操作。
- VertexBufferM 借用 RenderedBuffer 数据；云使用 memAlloc 复制数据并将释放责任交给上传消费者，两个生产者仍在 finally 释放原版 RenderedBuffer。
- 不顺手修复旧 VBO 的异常清理、indexOnly 处理或云缓冲重建等历史行为。
- ShaderLoadUtil 保留原有 namespace/路径拼接行为；ResourceLocation 版缺文件返回 null，String 版原有异常行为保留；未统一到 ShaderSources 或四参数候选加载函数。
- 独立审查曾发现 shutdown 清缓存会改变清理期字符串查询，已修正为保留无资源快照；最终静态复核无阻塞。

## 验证

所有验证使用 D 盘已有 Gradle，未下载或迁移 Gradle。

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon -I build/task12a/check.init.gradle compileJava validateMixinConfig compileAddonExamples
```

上述三个任务成功。init 配置仅隔离构建输出，避免共享工作区其他验证覆盖运行中的 class。

首次改前启动因共享构建目录的 class 被并发操作覆盖，在 Forge 扫描阶段失败；该次不算成功基线。随后用保存的改前源码覆盖集在独立构建目录重建，客户端正常启动、采集描述并正常退出，退出 VMA census 为 buffers=0、images=0。

改前记录：api=`Vulkan 1.4.313, Intel`，vendor=`Intel`，renderer=`Intel(R) Iris(R) Xe Graphics`，version=`Vulkan 1.4.313, Intel`，GLSL=`Vulkan GLSL`。观察器仅读取设备信息，未调用绘制路由。

首张改前自动截图捕获了加载过渡黑帧，不作为画面验收证据。后续界面捕获改为稳定后请求。

运行时 GPU 路由开关保持关闭；开发截图仅用于取证。**未经验证层检查**，日志中的 validationDeltaErrors=0 不能代替验证层验收。

改前与改后 Vulkan 的五项输出逐项一致：

| 查询 | 改前与改后的相同结果 |
|---|---|
| RenderSystem API 描述 | `Vulkan 1.4.313, Intel` |
| GL_VENDOR | `Intel` |
| GL_RENDERER | `Intel(R) Iris(R) Xe Graphics` |
| GL_VERSION 兼容字符串 | `Vulkan 1.4.313, Intel` |
| GL_SHADING_LANGUAGE_VERSION | `Vulkan GLSL` |

改后快照另读到 driverVersion=`101.7076`、maxTextureSize=`16384`、uniformOffsetAlignment=`64`。改前与改后两个独立运行均正常退出，VMA census 均为 buffers=0、images=0。改后稳定主菜单截图已人工读取检查：Minecraft logo、中文按钮与菜单文字可见。

证据：[改前运行日志](../../build/task12a/before-isolated-vulkan.log)、[改后运行日志](../../build/task12a/after-vulkan.log)、[稳定主菜单截图](../../run/screenshots/task12a/after/title.png)。

Vulkan 进世界验收使用独立存档 Task12AWorld 和现有 LifecycleValidationHarness 的 GUI 场景，依次完成 world_stable、背包、聊天、暂停、选项、返回世界、final_shutdown，最终输出 `VULKANMOD_LIFECYCLE_PASS scenario=GUI`，正常退出，VMA census 为 buffers=0、images=0。最终源码也在这次运行前再次完成 compileJava、validateMixinConfig、compileAddonExamples。

[背包截图](../../run/screenshots/task12a/world/inventory.png) 已读取检查：物品图标、玩家模型、中文合成文字以及钻石剑的附魔/攻击属性提示可见。场景时序与正常退出的证据见 [世界运行日志](../../build/task12a/world-vulkan.log)。未额外启用专门的 render-state 检查，harness 的零计数不能作为独立的全部状态恢复证明。

OpenGL 在独立目录的冷切换配置一致后重试成功，观察器在渲染线程的有效 GL 上下文中取得 `GpuDeviceInfo[backendName=OpenGL]`：vendor=`Intel`、renderer=`Intel(R) Iris(R) Xe Graphics`、version=`4.6.0 - Build 32.0.101.7076`、GLSL=`4.60 - Build 32.0.101.7076`、maxTextureSize=`16384`、uniformOffsetAlignment=`16`。原版 API 描述仍为 `Intel(R) Iris(R) Xe Graphics GL version 4.6.0 - Build 32.0.101.7076, Intel`。客户端正常退出；日志确认 VulkanMod 渲染器禁用，无 Vulkan 初始化记录。证据：[OpenGL 冷启动成功日志](../../build/task12a/after-opengl-cold.log)。OpenGL 本次仅做改后实际快照读取与启动验证，没有另做改前 OpenGL 对照；要求的五项字符串改前/改后对照在 Vulkan 模式完成。

## 清理后剩余的 7 个目录外消费者

| 文件 | 保留原因 |
|---|---|
| [MainPass.java](../../src/main/java/net/vulkanmod/vulkan/pass/MainPass.java) | 旧主附件/视图返回类型，留给 12B |
| [DefaultMainPass.java](../../src/main/java/net/vulkanmod/vulkan/pass/DefaultMainPass.java) | 包装交换链颜色/深度附件及视图，留给 12B |
| [RenderTargetMixin.java](../../src/main/java/net/vulkanmod/mixin/render/target/RenderTargetMixin.java) | getter 仍以旧 VkGpuTexture.glId 返回兼容 ID，留给 12B |
| [ScreenshotUtil.java](../../src/main/java/net/vulkanmod/vulkan/util/ScreenshotUtil.java) | 旧纹理/缓冲/encoder/map 路径，留给 12C |
| [RenderSystemMixin.java](../../src/main/java/net/vulkanmod/mixin/render/RenderSystemMixin.java) | 仅旧设备创建仍依赖 VkGpuDevice，本次明确保留 |
| [RenderPipelineM.java](../../src/main/java/net/vulkanmod/mixin/render/shader/RenderPipelineM.java) | 旧 EGlProgram 字段/方法，留给 12D |
| [ExtendedRenderPipeline.java](../../src/main/java/net/vulkanmod/interfaces/shader/ExtendedRenderPipeline.java) | 旧 EGlProgram 接口签名，留给 12D |

## 未解决与不属于本次的事项

- 两旧目录及其内部依赖链仍保留，尚不能删除；本任务未实施 12B/C/D。
- VBO 与 ShaderLoadUtil 的旧类型参数签名按本任务要求改变；它们不属于正式 api.*。未经检查的外部模组若直接调用旧实现签名，仍有二进制兼容风险。
- OpenGL 首次短运行在观察器执行前被 Oculus 的 `sodium$setActive` mixin 目标缺失中断：独立测试目录继承了 Vulkan 的 Embeddium 禁用块，且下一次后端配置仍为 Vulkan。仅调整本任务独立运行目录的冷切换配置后重试；未改主运行目录配置或产品代码。失败日志保留为 [OpenGL 首次日志](../../build/task12a/after-opengl.log)。
- 改前基线已存在 Oculus 对 Embeddium 内部类的污染检测 ERROR，以及 ModernUI OFL.txt 资源路径 ERROR。本任务未新增对 Embeddium 内部类的 mixin，也不在这里修复这些既有兼容问题。
- 世界验证使用的存档副本含历史 Create 注册数据，本次默认模组集未加载 Create，因此加载期间有缺失映射/数据包提示；仍已成功进入世界并完成 GUI 场景，原始存档未被修改。本次结果不是 Create/Flywheel 集成验收。
- 本次没有逐项运行 fancy/fast 云所有视角、每种 indexOnly/自动索引/SHORT/INT 组合的专项回归，也没有进行改前后云截图逐像素比较；这些语义通过定点 diff 与静态复核保持，常规世界运行只覆盖实际出现的路径。
- 构建存在原有映射、弃用和开发环境 refmap 警告；不能将本次通过的开发客户端验收扩大为所有驱动、所有模组或正式发行包的完整兼容证明。
- **未经验证层检查**。
