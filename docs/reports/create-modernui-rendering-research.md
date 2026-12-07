# Create 与 Modern UI 渲染适配调研

日期：2026-12-07。目标版本：Minecraft 1.20.1、Create 6.0.8 / Flywheel 1.0.5、Modern UI 3.12.0.1。

本次仅调研和记录：未修改生产代码、未构建、未启动游戏、未升级依赖。结论基于当前工作区源码、既有报告、本地依赖字节码与直接读取的上游资料。既有报告不是本轮重跑结果。

> 后续路线补充（2026-12-07）：原报告以下推荐顺序保留为当时判断，不再作为继续逐对象扩展专项适配的默认顺序。现将[通用 GL 重定向兼容路线验证](<general-gl-redirection-research.md>)提升为前置主线：先调查可复用 GL 能力及完整链路，优先评估保留 Flywheel 原 instancing 与 Arc3D 原绘制组织。原专项/桥接保留为对照及受控备用；本次补充不表示生产路径已迁移或默认保护已解除。

## 三项判断

| 对象 | 有没有理论负优化 | 应不应该走自己的抽象层，以全 Vulkan 为目标 | 应不应该进一步处理 |
| --- | --- | --- | --- |
| Create | 有风险，但没有有效 A/B 实测证明净倒退。禁用 Flywheel 原生实例化会损失其优化机会；专项优化在小规模场景也可能增加管理成本。 | 应该沿已有 GPU API 路径推进，不另起一套。当前水车专项实现不是完整 Flywheel Vulkan 后端。 | 应该。先验收现有实现，再按热点扩展；保持默认关闭、版本门和回退。 |
| Modern UI | 有明确桥接附加开销；是否导致总帧时间倒退及幅度仍待实测。 | 长期应减少乃至消除 OpenGL 依赖；短期不建议重写整套 UI 引擎。合成接入抽象层不等于上游绘制 Vulkan 化。 | 应该。先削减字形全量同步和画面读回成本，再独立评估完整后端迁移。 |

## 问题记录 VF-CREATE-RENDER（本报告内标识）

### 当前事实

- Vulkan 下 Flywheel 策略只允许 `flywheel:off`，不允许原生 instancing/indirect。见 [后端策略](<../../src/main/java/net/vulkanmod/integration/flywheel/FlywheelBackendPolicy.java#L23-L29>)。
- 普通 Create 回退仍可由 VulkanForge 的 Minecraft Vulkan 路径绘制；“回退”不等于最后仍走 OpenGL。损失的是 Flywheel 的实例化优化机会，不能仅凭 API 名称判断最终帧率。
- 专项优化默认关闭，见 [优化策略](<../../src/main/java/net/vulkanmod/integration/create/CreateKineticOptimizationPolicy.java#L119-L146>)。
- 已有 GPU API 路径采用持久网格、按几何分组、实例数据上传和实例化提交，见 [提交实现](<../../src/main/java/net/vulkanmod/integration/create/CreateGpuRenderer.java#L188-L228>)。
- 接管范围严格限于真实 ClientLevel 的水车；虚拟世界、已移除或失效方块实体等继续回退，见 [接管边界](<../../src/main/java/net/vulkanmod/integration/create/CreateDynamicObjectContract.java#L153-L184>)。
- 现有交付明确尚无画面一致性或性能提升结论，且仍依赖 Catnip 私有布局。见 [已有路径说明](<../create-gpu-api.md#L3-L58>)。

### 性能结论边界

需分别比较：
1. Vulkan 安全回退与专项优化：专项优化本身是否收益为正。
2. 正常 OpenGL + Flywheel 与 Vulkan：迁移后的总性能是否保留。

独立核查的 task9 回退采样中 GPU_CONTRACT.draws 为 0，专项优化计时全为 0；不同 Flywheel 版本的回退采样不能替代以上两种 A/B。不能据此发布提升百分比或认定净负优化。

理论风险包括：回退路径的逐对象处理、动态顶点处理和传输；专项路径的缓存查询、分组、实例打包、冷启动上传及资源管理成本。实例少、几何不复用或缓存频繁失效时，专项路径未必更快。

### 崩溃记录

截图提及“上游崩溃”，但目前没有核实原始堆栈、复现步骤及上游 issue，归属待确认。独立核查发现的一份崩溃是本项目验证探针断言 `Task10 check failed: Create water wheel loaded`，不能记为上游缺陷。

后续先取得实际堆栈和模组组合，分别核对普通世界、Ponder、蓝图预览与失效方块实体；不以广泛吞异常或已有虚拟世界保护代替根因修复。

### 推荐路线

1. 保留默认关闭、精确版本门、安全回退及会话熔断。
2. 优先验收已有水车 GPU API 实现，不新增第二套提交和资源系统。
3. 按实测热点扩展重复动力部件，不将水车成功泛化为所有 Create 对象成功。
4. 只有明确需要覆盖 Flywheel 自定义实例格式、材质与着色器时，再独立规划完整 Vulkan 后端。

## 问题记录 VF-MUI-BRIDGE（本报告内标识）

### 当前事实

离屏路径：

`Arc3D/OpenGL 绘制 → glGetTexImage 读回 CPU → 自有 GPU API 上传 Vulkan → 合成`

见 [合成路径](<../../src/main/java/net/vulkanmod/integration/modernui/ModernUiBridge.java#L91-L138>) 和 [读回实现](<../../src/main/java/net/vulkanmod/integration/modernui/ModernUiBridge.java#L176-L200>)。

- 并非无条件每帧传输：没有新命令且来源、尺寸不变时复用纹理；触发更新时整张读取与上传。
- 按 RGBA8 整图更新计算，读回加上传的逻辑数据量：1920×1080 约 15.8 MiB/次；3840×2160 约 63.3 MiB/次。不是实测带宽，也不表示核显一定发生等量物理总线传输。
- 字形图集标脏后全图同步；alpha 图集还逐像素扩展为 RGBA。并非每次画字都同步。见 [字形同步](<../../src/main/java/net/vulkanmod/integration/modernui/ModernUiTextBridge.java#L140-L175>)。
- 菜单条带、黑块和上传生命周期已有修复与局部回归记录，不能当作全部仍未修复，也不能为性能移除正确性同步。见 [已有修复报告](<mui-rendering-fix.md#L3-L62>)。

### 为什么不能直接切换全 Vulkan

本轮对本地 3.12.0.1 包执行只读 `javap -c -p`，确认：

- `VulkanResourceProvider.createSampler()` 返回 null。
- `VulkanResourceProvider.onCreateNewBuffer()` 返回 null。
- `VulkanQueueManager.createNewCommandBuffer()` 返回 null。
- `VulkanDevice` 中部分 render target、render pass 及同步入口也为空实现。

因此“存在 Vulkan 后端类”不等于“完整后端可启用”。

[当前 Arc3D 文档](<https://github.com/BloCamLimb/Arc3D/blob/master/README.md>)已列 Vulkan 模块，且[当前资源提供器](<https://github.com/BloCamLimb/Arc3D/blob/master/modules/vulkan/src/main/java/icyllis/arc3d/vulkan/VulkanResourceProvider.java>)已有更完整实现，但不能据此认定能兼容替换本地内嵌引擎。当前仓库 LWJGL 版本为 3.3.1，见 [构建配置](<../../build.gradle#L18-L25>)；上游当前文档对 Vulkan 后端要求更高版本。直接升级不在本方案执行范围。

[Modern UI 上游概述](<https://github.com/BloCamLimb/ModernUI/blob/master/README.md>)与 [MC 集成代码](<https://github.com/BloCamLimb/ModernUI-MC/blob/1.20.1/common/src/main/java/icyllis/modernui/mc/UIManager.java>)提供架构参考；移动分支不是本地版本验收证据。

### 推荐路线

第一阶段：
- 分开统计离屏与图集读回次数、上传字节、同步耗时和缓冲分配。
- 优先截取字形原始 CPU 像素与落点，用现有局部纹理上传更新 Vulkan 镜像，避免先传 OpenGL 再读回。
- 图集扩容、压缩重排、释放与纹理身份复用必须覆盖；无法可靠识别时继续全量同步，避免错误复用。
- 复用 [局部上传接口](<../../src/main/java/net/vulkanmod/gpu/CommandEncoder.java#L31-L68>)；第一阶段不新增公开 API 或配置格式。

第二阶段：
- 若动画界面仍受读回影响，再评估异步读回或 GPU 图像共享。
- 异步读回必须测输入到显示延迟，不以额外一帧延迟掩盖同步成本。
- GL/Vulkan 共享依赖能力、设备身份及同步协议，只是过渡桥接，不得宣传为全 Vulkan。

第三阶段：
- 完整后端单独立项，优先保留布局、排版和绘制语义的后端适配或上游协作方案，不自行重写控件引擎。
- 必须覆盖资源所有权、UI/渲染线程交接、队列同步、裁剪、透明度、滤镜及 Minecraft 表面混合顺序。缺失能力另行审核，不向普通适配代码随意泄露 Vulkan 句柄。

## 验证与验收建议（待执行）

### Create

- 同一世界副本、视角、分辨率和配置，对比普通回退、旧专项路径、新 GPU API；另设正常 OpenGL + Flywheel 基线。
- 低实例数、64 和 100 水车，固定预热与采样，至少三次重复；记录帧时间中位数/P95、CPU 打包时间、上传字节、draw 数和实际提交实例数。
- 覆盖旋转、光照、超应力、雾、透明物体及 GUI；重载、缩放、设备资源重建与换世界。
- 选中 GPU_API 不代表实际提交。旧路径探针依赖旧计数和管线，不能原样当新路径验收。
- 准备失败必须回退；接管后提交失败可能当前帧缺绘，需记录并熔断，不整批重放造成重复绘制。

### Modern UI

- 静态界面、动画、中文/emoji 新字形、图集扩容/压缩、重载、缩放与混合 Minecraft 表面。
- 记录帧时间中位数/P95、读回和上传字节、CPU 分配、交互延迟；检查视觉与生命周期。
- 静态状态不应重复传整图；常规追加字形的同步量应随更新区域增长，而不是随整图面积增长。

### 共同门槛

正确性优先；计数证明路径实际生效；收益必须超出重复测试波动，不以明显 P95 或交互延迟倒退换取均值。证据不足保持显式选择，不改变默认行为。没有 Vulkan validation layer 的验证需注明未经验证层检查。

后续构建继续使用现有 D 盘缓存：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava
```

不下载或迁移 Gradle，不修改用户原存档，一次只运行一个客户端。

## 执行边界

本次批准范围仅为保存调研记录，不包括生产迁移、依赖升级或启用实验路径。后续实施另行确认。联网搜索服务因 HTTP 402 不可用，上游资料通过直接读取仓库获得；具体上游崩溃 issue 未独立核实。
