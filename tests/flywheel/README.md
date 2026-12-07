# Flywheel GL 兼容回归测试

运行（使用现有 D 盘 Gradle 缓存）：

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon compileJava verifyFlywheelBackendAccess
```

测试编译的是生产代码中的 `FlywheelBackendAccess`、`FlywheelCompatAdapter`、后端策略及环境快照；Forge、日志、GL runtime 和 Flywheel 类使用此目录中的最小替身。测试源目录不加入 `sourceSets`，替身不会进入模组 jar，也不会出现在客户端类路径。

覆盖：
- 已知字段、重复强制 off、字段改名且类型唯一。
- 不支持的字段布局（多个候选、final 常量、Object 状态）明确失败且不乱写。
- OFF_BACKEND 不存在时使用公开 BackendManager.offBackend()。
- 未知 Create/Flywheel 版本仍执行 off 策略。
- caps 非空、instancing/indirect/dsa 为 true、GLSL 非 V150 时仅记警告。
- OpenGL 模式调用策略入口不会初始化任何 Flywheel 替身类。

这是反射边界和诊断行为的独立测试，不替代真实游戏启动、provider 原生安装或动画画面验收。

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
