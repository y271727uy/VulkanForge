# VAO / 原生绘制两处返工交付说明

## 范围与结果

只修复无 VAO 时 ELEMENT_ARRAY_BUFFER 默认绑定槽位，以及整数属性源到 int/uint 的跨符号输入。没有启动游戏，没有下载 Gradle/JDK/依赖，没有运行映射生成器或手改生成区块，没有修改 GlCompatCapabilities，也没有添加模组专属代码。

相对本次返工开始时保存的源码哈希，仅修改下列四个已有文件，另新增本说明：

| 文件 | 对应问题与变更 |
|---|---|
| [VkGlVertexArray.java](<src/main/java/net/vulkanmod/gl/VkGlVertexArray.java>) | 问题 1：独立默认 ELEMENT 槽位、当前有效绑定解析、VAO 切换时查询同步、默认引用删除与释放 |
| [GlVertexDraw.java](<src/main/java/net/vulkanmod/integration/opengl/GlVertexDraw.java>) | 问题 2：只删除 signedness 必须一致的检查，保留整数／浮点类别检查与原有按位转换 |
| [VertexSemanticRegressionTest.java](<tests/gl-redirect/VertexSemanticRegressionTest.java>) | 两个问题的修正断言、默认槽位生命周期回归、六种整数源 × int/uint 输入及实际位模式测试 |
| [上一轮交付报告](<tests/gl-redirect/VAO_NATIVE_DRAW_REPORT.md>) | 仅纠正默认槽位和 signedness 限制的旧表述；上一轮验收计数保留为历史结果，本轮计数见本说明 |

本次未改变公开 API、LWJGL 方法签名、映射数量、能力宣告或原生绘制提交机制。[范围哈希证据](<build/gl-redirect-tests/vao-rework-scope.txt>)确认生成派发、映射、JS 白名单、生成测试桩及能力文件均与返工起点一致。工作区原本保留上一轮未提交变更，因此不能以相对 HEAD 的总 diff 当作本轮增量。

## 问题 1：默认槽位的具体语义

默认槽位保存 buffer **对象引用**，不是一个 VAO 对象，也不属于任何非零 VAO。

- **绑定**：当前 VAO 为 0 时，BindBuffer(ELEMENT_ARRAY_BUFFER, x) 更新默认槽位并同步 GlCompatState 的有效 element 绑定；重复绑定同一对象不重复 retain。替换或绑定 0 时释放旧引用。有当前 VAO 时，仍只修改该 VAO 自己的 element 引用。
- **数据操作**：现有 VkGlBuffer 的 ELEMENT 解析共用 elementBuffer()，无 VAO 时从默认槽位取得对象。因此 BufferData、SubData、Map/Unmap、GetBufferSubData 等无需新增各自分支。
- **VAO 切换**：绑定非零 VAO 使用它自己的 element；新 VAO 的 element 初始为 0，不继承默认值。切回 0 恢复默认值。删除当前 VAO 后同样恢复默认值，不会将默认值清零。
- **查询**：每次绑定、切换或解除引用，都将当前有效的对象名字同步到 GlCompatState；既有 GL_ELEMENT_ARRAY_BUFFER_BINDING 查询继续读取此状态。有 VAO 取 VAO 自己的绑定，无 VAO 取默认槽位。
- **删除**：DeleteBuffers 总会检查并清除匹配的默认槽位，即使它当前被非零 VAO 遮蔽。清除隐藏默认值时不会改动不同对象的当前 VAO element 绑定或其查询值。然后沿用既有规则清除当前 VAO 的引用；未绑定 VAO 的合法保留引用继续持有对象。默认槽位、VAO 引用各自 retain/release 一次，最后引用释放后数据销毁。
- **绘制隔离**：draw prepare 仍先拒绝 VAO 0，默认槽位不能使数组或索引绘制通过。回归在默认槽位已有合法数据时分别验证两种 draw 返回 INVALID_OPERATION。

测试覆盖：无 VAO 绑定与上传/读回、SubData、映射写入、0 → 新 VAO → 独立 element → 0 查询恢复、隐藏默认值删除、同对象重复绑定、默认值替换/解绑、默认和当前 VAO 同时持有同一对象的删除、默认和未绑定 VAO 共享已删除对象的最终释放，以及删除当前 VAO 后恢复非零默认值。

## 问题 2：整数源位模式

删除了源 signedness 必须匹配 shader signedness 的额外拒绝条件。六种 IPointer 整数源类型均可用于 int 和 uint 输入，转换保持原有实现：

| 源类型 | 测试源值 | int 结果位模式 | uint 结果位模式 |
|---|---:|---|---|
| BYTE | -1 | 0xFFFFFFFF | 0xFFFFFFFF |
| UNSIGNED_BYTE | 255 | 0x000000FF | 0x000000FF |
| SHORT | -1 | 0xFFFFFFFF | 0xFFFFFFFF |
| UNSIGNED_SHORT | 65535 | 0x0000FFFF | 0x0000FFFF |
| INT | -1 | 0xFFFFFFFF | 0xFFFFFFFF |
| UNSIGNED_INT | 0xFFFFFFFF | 0xFFFFFFFF | 0xFFFFFFFF |

源类型决定符号扩展或零扩展，putInt 写入 32 位位模式；shader 输入决定显式 Vulkan 布局中的 SINT 或 UINT 格式。每个组合均验证输出分量与布局格式。浮点 VertexAttribPointer → ivec4 仍被拒绝，IPointer → 浮点输入也仍被拒绝。

本次按用户指定语义实现，没有静默偏离要求。

## 验证结果与前后计数

| 子套件 | 返工基线 | 返工最终 |
|---|---:|---:|
| JS / ASM / JVM | 981 | 981 |
| dispatch | 6620 | 6620 |
| 服务核心 / 能力政策 | 194 | 194 |
| buffer / UBO | 140 | 140 |
| std140 | 63 | 63 |
| VAO / 顶点打包 / 布局 | 637 | **715** |
| sync | 107 | 107 |
| 真实 libffi ABI | 54 | 54 |
| 原生绘制运行时 | 93 | 93 |
| gl-program / shaderc | 240 | 240 |

- 重定向完整套件：全部通过，真实退出码 **0**。[日志](<build/gl-redirect-tests/vao-rework-regression.txt>)。
- gl-program 套件：全部通过，真实退出码 **0**。[日志](<build/gl-redirect-tests/vao-rework-shaderc.txt>)。
- compileJava 与 :GLRedirectService:jar：**BUILD SUCCESSFUL in 44s，真实退出码 0**；只有既有 Mixin/弃用警告。[日志](<build/gl-redirect-tests/vao-rework-gradle.txt>)。
- diff --check 通过。中间曾因新增测试辅助方法误覆盖原方法声明导致测试编译失败，已修复后完整重跑；上述日志和计数均来自修复后的成功运行。

使用本机 D 盘 JDK17，Gradle 缓存保持 D 盘；为确保不下载，构建增加 --offline 与禁用 JDK 自动下载参数：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-redirect/run.ps1 -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'
powershell -NoProfile -ExecutionPolicy Bypass -File tests/gl-program/run.ps1 -Javac 'D:\java\jdk17\bin\javac.exe' -Java 'D:\java\jdk17\bin\java.exe'
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
$env:JAVA_HOME = 'D:\java\jdk17'
cmd /d /c '.\gradlew.bat --offline --no-daemon -Dorg.gradle.java.installations.auto-download=false compileJava :GLRedirectService:jar 2>&1'
```

## 映射与覆盖率

同一批本地 libs jar、同一排除政策和真实 scanner/rewriter 复跑：

```text
前：TOTAL candidates=88 convert=72 incomplete=16 mappings=208
后：TOTAL candidates=88 convert=72 incomplete=16 mappings=208
```

无变化，符合预期：本轮只修语义，不新增签名。[覆盖率日志](<build/gl-redirect-tests/vao-rework-coverage.txt>)。

本轮没有游戏/GPU 运行，未重新宣称上一轮仍待实机验证的渲染、同步性能或资源正确性已通过；fence 阻塞、偏保守范围检查和 CPU 重新打包均保持原状。
