# MUI GUI 条带与黑块修复

## 已确认的根因

MUI 文字引擎会将 2048×2048 字形图集镜像上传至 Vulkan，一次 RGBA 上传约 16 MiB。GUI 中首次加载的 tab、slider 和浅色泥土背景也使用同一组 staging buffer。

图片上传通过 `addCommandBuffer(commandBuffer, true)` 登记 semaphore，只能约束后续 GPU 工作。原实现只有存在 completion callback 时才额外登记 fence；普通图片上传不在 `Synchronization.waitFences()` 的等待集合中。因此 staging 在重置或容量回绕后可能被 CPU 提前覆盖，GPU 最后复制到 GUI 图片中的实际内容会变成后写入的字形数据。

证据：

- 实际客户端可稳定复现用户提供的创建世界黑块、标签白条和视场角滑块白条。
- 上传边界记录显示 NativeImage 的 GL 绑定对象、Vulkan 目标与源像素指针一致，CPU tab 图片正确。
- 修复前 GPU tab 图片的 RGB 恒为 255、alpha 为字形图案；与原版资源相比，65,533 / 65,536 个像素不同。
- 单独补齐 sampler 刷新和 MUI 纹理恢复后，画面缺陷仍在，排除了将这两项直接认定为本次根因。
- 加入每次图片提交都登记 fence 的修复后，tab、widgets、普通背景和浅色背景的 GPU 读回逐像素与原版资源相同，画面条带和黑块消失。

## 实施内容

1. `ImageUploadHelper.submitCommands()` 每次提交都登记一个完成 fence；保留原 semaphore 与命令缓冲退休逻辑。该批完成回调先复制为独立数组，再按原顺序执行，避免按回调个数重复登记同一个 fence。
2. 原版即时绘制、VBO 与 legacy GPU 路由在 `shader.apply()` 前补齐 `Sampler0…11` 刷新，恢复原版 `VertexBuffer` 的绘制语义。显式命名 sampler 路径保持原行为。
3. MUI 图集绑定按实际 slot 保存并配对恢复；同步上传失败时不留下恢复项；文字与效果 RenderType 的清理通过 `finally` 恢复纹理。
4. 主源码中的临时纹理追踪已移除。验证探针和诊断快照保留在隔离运行目录。

不修改公开 API、配置格式、资源格式或 MUI 开关，不升级依赖。保留任务前和并行任务的已有改动。

## 已完成验证

环境：Minecraft 1.20.1、Forge 开发环境 47.4.10、Modern UI 3.12.0.1、Intel Iris Xe / 32.0.101.7076。

最终主源码编译通过：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava
```

正常 Vulkan 路径完成六张实际截图，覆盖选项页、创建世界、资源重载、窗口缩放、返回选项页和混合文字/纹理场景。中文、英文、emoji、粗体、斜体、下划线和删除线可正常显示。

- tab：65,536 / 65,536 像素与原版相同。
- widgets：65,536 / 65,536 像素与原版相同。
- 普通背景：256 / 256 像素与原版相同。
- 浅色背景：256 / 256 像素与原版相同。
- 人为给 shader 留下旧 sampler，再绘制另一纹理：断言通过。
- MUI 槽 0 / 3 嵌套绑定、配对恢复和空清理：断言通过。
- 补丁增量审阅与 `git diff --check` 通过。

## 追加压力验证

启用 legacy GPU 与 texture GPU 路由，使用去掉临时追踪的最终补丁完成独立串行运行，退出码为 0。

- 连续上传 6 张 2048×2048 RGBA 图片，共 100,663,296 字节（96 MiB），超过默认 64 MiB staging 容量。
- 回绕后分别读取每张纹理的四个位置，共 24 个采样点，所有 RGBA 分量均符合各自上传值。
- 两个完成回调按 `[1, 2]` 的顺序各执行一次；重复等待不会再次执行。
- `MUI_UPLOAD_LIFETIME_PASS`、`MUI_TEXTURE_SCOPE_PASS`、`MUI_RENDER_REGRESSION_PASS` 均通过。
- 六张截图的安全读回均完成，运行正常退出。
- Legacy 路由下 tab、widgets、普通背景与浅色背景的 GPU 像素再次全部匹配原版资源。

部分早期验证尝试因并行 GUI 源码写入或 Gradle 清理交替构建的类目录而未能启动。最终结果来自固定源码快照和串行客户端；这类启动失败没有作为渲染修复成功或失败的依据。

## 验证范围

已确认本次两张截图对应的菜单缺陷修复。正常路径验证没有加载或改写用户存档；本次未将完整世界渲染、任意第三方资源包或其他 GPU 驱动列为已验证项。运行日志中的 validation 计数不能代替启用 Vulkan validation layer 的全面检查。

## 画面与运行记录

- [修复前后对照](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/comparison.png>)
- [创建世界修复后](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/fence-fixed/create-world.png>)
- [选项页修复后](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/fence-fixed/options.png>)
- [资源重载后](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/fence-fixed/create-world-reloaded.png>)
- [缩放后](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/fence-fixed/create-world-resized.png>)
- [正常路径运行日志](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/fence-fixed-isolated.log>)
- [最终编译日志](<D:/document/dev/GitHub/VulkanForge/run/mui-render-regression/compile-final.log>)
