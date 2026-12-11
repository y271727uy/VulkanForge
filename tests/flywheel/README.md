# Flywheel GL 兼容回归测试

运行（使用现有 D 盘 Gradle 缓存）：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava verifyFlywheelCompat
```

Flywheel 不再被强制 off：兼容层如实报告 OpenGL 3.3 core + GL_ARB_shader_bit_encoding，由 Flywheel 自己选择
backend（正常情况下是 instancing）。测试编译生产代码中的 `FlywheelCompatAdapter`、后端策略及环境快照；Forge、日志、
GL runtime 和 Flywheel 类使用此目录中的最小替身，不进入模组 jar。

覆盖：
- provider 安装前不初始化任何 Flywheel 类（尤其是 GlCompat，否则它会在 caps 为空时把所有能力判为不可用）。
- 只读取 Flywheel 选中的 backend，不改写。
- OpenGL 模式下不触碰任何 Flywheel 类。

着色器层面的覆盖见 `tests/gl-program/FlywheelShaderTest.java`（真实 Flywheel/Create 着色器编译链接），
绘制形状见 `tests/gl-native-draw` 的 Flywheel 用例。这些都不替代真实游戏启动和画面验收。

## 开发客户端依赖

将本地 Create jar 放入忽略的 libs 目录，默认文件名为 create-1.20.1-6.0.8.jar（内嵌 Flywheel 1.0.5）。使用 `-PwithCreate` 启用；Oculus Flywheel Compat 也随此开关加载，因为它强依赖 Flywheel。`-PwithCreate=false` 或不传该参数均不加载 Create 及该伴随兼容包。

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
$env:JAVA_TOOL_OPTIONS = '-Dvulkanmod.backend=vulkan'
.\gradlew.bat --no-daemon -PwithCreate runClient
```

若 libs 中另外放置官方较新独立版 flywheel-forge-1.20.1-1.0.6.jar：

```powershell
.\gradlew.bat --no-daemon -PwithCreate '-PflywheelVersion=1.0.6' runClient
```

可使用 `-PcreateVersion=...` 选择同命名规则的本地 Create 包。Flywheel 独立版本必须满足 Create/JarJar 声明的兼容范围；不要通过改写版本元数据伪装测试版本。实际加载版本以 VULKANMOD_COMPAT_ENV 日志为准。

验证时一次只启动一个客户端，原客户端必须完全退出。避免对原存档运行放置方块的开发探针；请使用世界副本。没有 Vulkan SDK 的机器不要启用 `vulkanmod.validation=true`；运行结果必须注明“未经验证层检查”。
