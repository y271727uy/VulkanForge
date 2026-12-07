# Create 水车 GPU API 路径（任务 11）

## 当前交付状态

这是默认关闭的实验实现，保留任务 10 的旧 Vulkan 绘制路径。按用户要求，本轮仅实现与人工静态审阅，**没有编译、没有运行测试、没有启动游戏**。没有画面一致性或性能提升结论；运行结果仍待验收。未经验证层检查。

## 开关

生产使用需要同时显式允许专项优化并选择实现：

```text
# 默认：原版 Create 绘制
vulkanmod.createKineticOptimization 未设置（OFF）
vulkanmod.createGpuApi 未设置（false）

# 旧优化（保留）
-Dvulkanmod.createKineticOptimization=on
-Dvulkanmod.createGpuApi=false

# 新 GPU API 优化
-Dvulkanmod.createKineticOptimization=on
-Dvulkanmod.createGpuApi=true
```

总开关也接受显式 `auto`，原有环境门和会话熔断仍有效。单独指定 `createGpuApi=true` 不会打开生产优化。OpenGL 模式不接管原版绘制。现有 `devCreateDynamicDraw`、`devCreatePersistentMesh`、`devCreateBatching` 只供显式开发诊断；与 API 选择器一起可分别检查非缓存单体、持久网格单体和批量路径。

保留 `vulkanmod.devCreateBatchInitialCapacity`（缺省 1024，至少 1）。API 流式缓冲由后端维护帧内/跨帧版本，不再自行使用 Vulkan frame slot 或 binding 4。

## 数据流与资源所有权

1. 保留现有真实 ClientLevel、live BE、版本和 SBB 状态检查。
2. 调用 Create 原有标准动力旋转变换，分离不可变几何与每实例状态。
3. 新路径在世界 BER 阶段内入队成功后才取消原版绘制；阶段外/不支持状态/准备失败继续原版。
4. 在现有 `bufferSource.endBatch()` 后通过 `encoder.createRenderPass()` 绘制到当前帧缓冲，不清屏、不强制切主目标或改视口方向。
5. 单体和批量共用 GLSL、96 字节实例格式及 SSBO；批量按几何身份分组，单体 instanceCount=1。索引为三角形索引，因此管线声明 TRIANGLES。
6. 每个 epoch 只上传一次实例数组，组内用 `InstanceBase + gl_InstanceID` 定位，不使用 firstInstance 或 push constant。

实例布局：ObjectTransform 偏移 0，InstanceColor 偏移 64，InstanceLight 偏移 80，std430 数组 stride 96。顶点布局为 32 字节：Position、Color、UV0、UV2、四分量 signed Normal；Normal.w 继续保存原 Catnip 面着色标记。

缓存只持有 identity key 和 GpuBuffer 顶点/索引，不持有 BE、世界、PoseStack 或 SBB。GPU API 同步复制打包输入，未缓存单体也不会引用随后会被重用的打包区。缓存预算 64 MiB（顶点与索引之和），LRU 淘汰不得关闭本 epoch 已入队并 pinned 的网格。无效 quad、溢出或预算不足时拒绝优化该次绘制。

`BlockAtlas` / `Lightmap` 使用 VulkanTextures 中只读拥有者解析和 wrap。借用视图不拥有图像，不能由 Create 缓存关闭。方向光和世界雾通过 GPU/Vulkan 侧只读值快照传给 pass，不手动修改 VRenderSystem、VTextureSelector 或共享 ShaderInstance 采样器表。矩阵与 ColorModulator 由显式 pass projection/transforms 提供。

普通/custom GPU draw 的临时状态和管线恢复由 Vulkan pass backend 负责；legacy BOUND/SHADER 绘制语义保持不变。

## 生命周期

- 资源重载：清空待提交队列，close 网格、实例缓冲和 CPU staging；下个 epoch 重新解析图集/光照贴图。shader reload 仍使用 API 的最后有效着色器策略。
- 设备资源/帧队列重建：现有 idle 重建钩子中 close 缓冲、discard 自有管线，发生在旧 MemoryManager drain 之前；新代次懒创建，不把旧 GPU allocation 引入新 manager。
- 普通窗口缩放：不保留 framebuffer，下一 pass 使用当前绑定目标。
- 换世界/退主菜单：清空 epoch，释放自有资源；重新进世界重新建立。
- 临时网格和缓存 close 幂等；世界阶段 finally 会 abort，避免异常阶段的数据留到下一帧或下一世界。

准备失败发生在取消原版之前时，继续原版路径。提交中途出错可能已有命令录制，因此不整批重复绘制；记录故障并熔断后续优化。**已取消原版的本帧命令无法保证安全重放**，不能将这类日志视作画面验收成功。

## 版本限制为何保留

仍限定已有验证目标 Create 6.0.8 / Flywheel 1.0.5。GPU API 迁移只替换提交与资源管理，未替换 CreateRawGeometryAccess 对 Catnip 私有字段、TemplateMesh int 数组、stride 和面明暗分界的反射读取。字段存在不等于布局及语义兼容，因此本任务没有放宽全局 Create/Flywheel 版本策略。

## 诊断及以后恢复验证时的步骤

以下仅为待执行清单，本轮未执行。任务 10 的 `devCreateStateValidation` 探针包含旧管线存在及旧实例缓冲的断言，不能直接当作新 API 路径通过证明；新路径须依据自身提交计数、资源存量及下列实际场景验收。

- `CREATE_GPU_API_ROUTE`：确认 GPU_API 实现、stride 和严格版本门。
- `CREATE_GPU_API_CENSUS`：epoch、接受/提交实例、draws、单体 draw、实例上传字节、容量、增长、拒绝及网格缓存存量/命中/上传/淘汰。
- `CREATE_GPU_API_DISABLED_FOR_SESSION`：失败与原版回退原因。
- 现有 Create 性能产物追加优化判定、实现标签及 API census。census 为会话累计值；采样窗口的耗时看原有 optimization 时间统计，不能把累计缓存创建次数当成 transfer fence 完成数。

明确恢复“编译验证”后，仍使用已有 D 盘缓存：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava
```

实际客户端要带 `-PwithCreate`（仓库当前将 Create 运行依赖改为显式 opt-in），使用它内嵌的匹配 Flywheel，不额外强制 1.0.6 绕过门槛。后端由 JAVA_TOOL_OPTIONS 加 `-Dvulkanmod.backend=vulkan`。一次只开一个客户端，原进程完全退出后再开下一个；不改玩家原存档。

后续验收项目：

- 同一专用世界副本比较旧优化与 API 优化，固定视角/配置，检查旋转方向、颜色、明暗、满亮、超应力和调试显示，连同箱子/告示牌/物品展示框、透明物体、粒子和 GUI。
- 固定 64、100 个水车场景，分别用现有 `water64` / 新增 `water100`。同样 warmup/sample 帧数，比较帧时间中位数/P95及打包、实例写入、提交耗时；确认优化判定有效且 submittedInstances 实际增长，不能把版本拒绝或锁帧 FPS 当成性能结果。
- F3+T、窗口缩放、帧队列重建、退主菜单再进世界；前后记录资源存量并检查泄漏、崩溃及旧世界实例残留。
- 分别覆盖开关缺省、显式 OFF、API 开关 false、版本不支持和故障熔断的原版回退。

此机器未安装 Vulkan SDK，不添加 `-Dvulkanmod.validation=true`。将结果注明“未经验证层检查”，截图/日志只放任务子目录，不放 run 根目录或提交 build 日志。
