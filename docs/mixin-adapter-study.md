# VulkanForge 的 Mixin 兼容改写调研

适用范围为 Minecraft 1.20.1、Forge 47.4.10、VulkanForge `8153883`。本次只研究普通模组的渲染注入。竞争管线沿用人工适配，裸 GL 调用沿用 GLRedirectService。

## 已接入的静态规则

配置位于 [vulkanmod_mixin_compat.json](../src/main/resources/vulkanmod_mixin_compat.json)。[StaticMixinAdjuster](../src/main/java/net/vulkanmod/integration/mixincompat/StaticMixinAdjuster.java) 按目标类、方法选择器和原始 INVOKE 建索引。每条规则提供唯一 id、点分 target_class、开发名及 SRG 名 methods、方法 descriptor 和完整 invoke。仅为没有重载歧义的方法配置省略描述符的选择器。支持的注入器取决于规则，改写动作二选一。

| 动作 | 行为 |
|---|---|
| bridge | 迁移到同类同签名的实例方法，原调用前对应 HEAD，AFTER 对应 RETURN。仅处理单注入点，桥接方法应只有一个正常出口 |
| replace_invoke | 方法不变，替换单个调用目标。保留同一注解里的其他注入点、原始方法选择器和偏移。新调用须存在于原目标方法内 |

首条规则 window-swap-interval 选用桥接路径。WindowMixin 仍然先写 vsync，再通过桥接方法调用 Vulkan.setVsync。桥接只适用于返回 void 的实例方法上的 @Inject。可取消、局部捕获、带参数注解、切片、多目标类、多目标方法和不支持的偏移保持原样。未接入自动删除注解或 handler 签名改写。

### 静态调用改写

直接替换规则默认仅适用于 @Inject。要同时允许 @ModifyArg 和 @WrapOperation，需要校对原调用和替换调用的字节码，并显式填写 invoke_opcode 与 replacement_opcode。两项必须相同，限 INVOKESTATIC、INVOKEVIRTUAL、INVOKEINTERFACE，且调用描述符完全相同。引擎信任规则作者对实际指令的声明。以下是测试格式示例，不是内置映射。

```json
{
  "id": "example-draw",
  "target_class": "example.Renderer",
  "methods": ["render"],
  "descriptor": "()V",
  "invoke": "Lexample/Old;draw(II)V",
  "replace_invoke": "Lnet/vulkanmod/Test;draw(II)V",
  "invoke_opcode": "INVOKESTATIC",
  "replacement_opcode": "INVOKESTATIC"
}
```

静态改写只接受未指定 ordinal 或 0。两种新注入器均要求无 shift。@ModifyArg 校验索引、返回类型及单参数或完整参数列表，重复类型需要显式索引。@WrapOperation 校验 Operation 位置、返回值及实例接收者，不迁移额外捕获参数。Window 的 GLFW 调用参数为 int，Vulkan 侧接收 boolean，因此未开放给这两种注入器。

## P0 / P1 字节码快照分析

### 自动模式

Vulkan 客户端默认启用，无需预先准备 Jar、启动第二次或设置路径。范围限于 net.minecraft.client.renderer 和 com.mojang.blaze3d。共享排除规则、静态规则优先。OpenGL 和专服不安装扩展。

同一目标类可以显式列出多个方法，重载方法需要完整描述符。@ModifyVariable、@ModifyArg、@ModifyArgs 和 @WrapOperation 的多方法动态迁移要求单个无切片注入点，各方法必须得到相同的变量选择器修改、调用序号修改或参数映射。@Inject 的切片和多点规则见下文。

- 实例 @Inject 支持 INVOKE 和 RETURN 序号修复，以及唯一的继承调用 owner 迁移。
- @ModifyArg 和 @WrapOperation 的序号修复仅适用于显式指定 ordinal、无 shift 的 INVOKE。自动和手动快照都要求调用目标、描述符、操作码一致，并沿用静态规则的参数校验。分析从字节码读取操作码，区分静态调用和有接收者的调用。遇到构造器、接收者变化、改名替换或重复候选时保留原匹配。

### @ModifyVariable 局部变量迁移

[LocalVariablePatch](../src/main/java/net/vulkanmod/integration/mixincompat/analysis/LocalVariablePatch.java) 对比 clean 和 dirty 的局部变量表。仅处理显式指定 index 或变量 ordinal 其中一项的单参数同型返回 handler，要求 LOAD 或 STORE、无偏移、无切片，且 @At.ordinal 缺省或为 0。变量 ordinal 按同类型槽位排序，参数和 this 也参与计数，long 和 double 各占两格。@At.ordinal 表示读写次数，始终保持原值。

无槽位复用和异常处理区的直线代码沿用单写单读匹配，要求来源为唯一的无参调用或字段读取，实例访问仅接受 this。读取后紧接同一单参数调用或同类返回指令。

带条件跳转的方法由 [LocalFlow](../src/main/java/net/vulkanmod/integration/mixincompat/analysis/LocalFlow.java) 追踪 int、long、float、double。ASM SourceInterpreter 检查每个读取点的值是否都来自同一条写入指令，BasicInterpreter 排除有路径未初始化的槽位。写入后和各次读取时，排在前面的同型槽位必须都在作用域内且已初始化。比较两份快照的跳转边、返回点、写入前的栈表达式和每个读取点的基本块、栈深度及后继指令。表达式最多 128 条有效指令，必须包含方法调用或字段访问，允许内部前向跳转和分支汇合。读取可以位于循环中。

[LocalFlowGraph](../src/main/java/net/vulkanmod/integration/mixincompat/analysis/LocalFlowGraph.java) 按有效指令划分基本块。含异常处理区或槽位复用的方法也走 LocalFlow，即使没有显式条件跳转。

- TABLESWITCH、LOOKUPSWITCH 分别比较每个键的目标和默认分支。对分支首条指令栈为空的 switch 表达式，回溯到分派指令和选择值，避免只比较最后一个分支。
- try/catch/finally 依照异常表顺序核对保护范围所在的基本块、处理器入口、异常类型及受保护的潜在抛异常操作，包含 catch-all 项。ASM 帧分析同时考虑异常边。
- 复用槽位按 LVT 半开区间分开。STORE 读取写入后的有效范围，LOAD 读取执行前的有效范围。原 index 或变量 ordinal 选中的全部生命周期必须能够按序唯一映射，且新选择器不能增加命中。测试覆盖两个同型局部变量先后占用同一槽位，共同移动和分别移动两种情况。

遇到生命周期重叠、同一范围内多次写入、来源不唯一、缺表、跳转或异常结构改变、选择器只能匹配部分生命周期时，保留原匹配。按名称选择、隐式选择、argsOnly、print 和额外捕获仍跳过。@Inject 的 locals 捕获和 MixinExtras 的 @Local 不在该路径内。

[RainFlowTest](../tests/mixincompat/RainFlowTest.java) 直接读取本地 FarmersTales 的 farmerstales$rainSplashDensity 注解和映射后的 Forge LevelRenderer.tickRain。测试在原方法中模拟插入一个 float，验证 STORE 的变量 ordinal 从 0 变为 1，槽位从 2 变为 3，@At.ordinal 保持缺省。逆向、未变化、除数改变、运算符改变、读取改道和分支多写有独立断言。实际游戏是否发生移位取决于同一轮合入的方法。另一个独立的 Mixin 执行测试用简化方法检查提前返回、两条画质分支和循环中的计算结果。

自动模式在没有原切片时添加覆盖整个方法的切片，起点 VULKANMOD:VM_LOCAL 继承 MethodHead。Mixin 0.8.5 在构造 LOAD、STORE 和注入器的局部变量选择器前先解析切片，此时修改当前 handler 的选择器，读写匹配仍由 Mixin 自己执行。手动模式直接调整注解副本。独立 JVM 测试覆盖同型变量插入、导出快照回放、重复来源、槽位复用和缺表。离线类差异报告没有第三方 handler 选择器，不输出局部变量迁移。

### 参数桥接及返回变量转换

[MethodUpgrader](../src/main/java/net/vulkanmod/integration/mixincompat/analysis/MethodUpgrader.java) 对比同一目标方法中唯一的同 owner、同名调用。支持 INVOKESTATIC、INVOKEVIRTUAL 和 INVOKEINTERFACE，调用种类和返回类型必须保持一致。实例接收者必须直接从同一未改写的参数槽位或 this 加载。接收者不计入 @ModifyArg 的 index。用 ASM 栈帧对照实参类型和直接来源，支持方法参数加载或常量。多次调用、多个同源候选、参数类型变化或来源不明均跳过。不会自动选择不同名称的替代调用。

- 单参数 @ModifyArg 可跟随实参移动，允许其余参数被插入或移除。完整参数回调要求所有原参数都能映射。新签名可以插入参数或换序。[ParameterBridge](../src/main/java/net/vulkanmod/integration/mixincompat/ParameterBridge.java) 按槽位转发原参数，保留原方法体、栈帧和返回类型，支持 long 和 double。局部捕获也复用这个桥接器。
- @ModifyArgs 和 @WrapOperation 允许旧实参换序或增加新实参。要求私有回调、单个无偏移的 INVOKE、ordinal 缺省或为 0，所有旧实参都能映射。手动回放还要核对导出和现场的映射一致。
- [InvocationUpgrade](../src/main/java/net/vulkanmod/integration/mixincompat/InvocationUpgrade.java) 为 @ModifyArgs 提供旧参数顺序的 Args 视图。size、get、set 和 setAll 使用旧下标，写入时由 Mixin 实际生成的 Args 校验类型。setAll 保留新增参数的当前值。
- @WrapOperation 桥接先保存新调用的接收者及实参，再按旧签名执行回调。[InvocationAdapters](../src/main/java/net/vulkanmod/integration/mixincompat/InvocationAdapters.java) 每次 Operation.call 都从保存的值重新组装实参，允许跳过或重复调用。实例接收者占 Operation 的第一个位置，不占 Args 下标。暂不处理 Operation 后的额外捕获参数。
- 对 @ModifyVariable(at = @At("RETURN"))，仅处理单一返回点，要求原局部变量来源和槽位不变，且合并后只读取一次，直接作为静态包装调用的最后一个实参。自动模式在 PREINJECT 时已选定注入器，因此把注入点提前至 LOAD。指定 clean 和 dirty 的回放模式直接转换为 @ModifyArg，沿用原注入次数要求。此转换依赖传入快照与实际运行环境一致。
- 独立 JVM 测试覆盖 (int, long) 变为 (long, double, int)、单参数迁移、重复实参拒绝，以及先修改再包装的执行顺序。

### Redirect 转 WrapOperation

[RedirectWrapper](../src/main/java/net/vulkanmod/integration/mixincompat/RedirectWrapper.java) 在共享排除和动态分析范围筛选后，通过 [RedirectSites](../src/main/java/net/vulkanmod/integration/mixincompat/RedirectSites.java) 查找私有 @Redirect 方法体中的原操作。支持多个匹配位置，保留分支、switch、异常处理表和 finally 路径。未调用原操作、额外捕获参数、切片、偏移或签名不匹配时保留原注解。

- INVOKE 支持静态、虚方法和接口调用。每个匹配位置分别调用 Operation，短路路径不会额外调用。
- FIELD 区分 GETFIELD、PUTFIELD、GETSTATIC、PUTSTATIC，按接收者、字段类型和返回值核对签名。数组元素重定向不在此范围。
- NEW 支持显式工厂描述符，如 (J)Lexample/Box;。同时识别 MixinExtras 0.4.1 的 FactoryRedirectWrapper。ASM 栈帧必须证明构造调用接收者和保留值来自同一个 NEW 后的 DUP。若分配与初始化之间跨分支或异常边界、未初始化对象写入局部变量、仅指定类名，则跳过。回调返回 null 时抛出 NullPointerException。

MixinSquared 先替换注解，保留 method、at、remap 和次数要求。Mixin 完成 handler 名称映射后，PREINJECT 内部切片再向签名末尾添加 Operation，移动临时槽位并更新完整栈映射帧。原调用已求值的接收者与实参按逆序出栈暂存，按原顺序装箱传给 Operation.call。返回值按原类型转换，void 丢弃结果。独立 JVM 测试同时检查转换后的方法签名、短路次数、异常与 finally 执行次数、四种 long 字段操作、工厂返回值、参数副作用及包装器嵌套顺序。

### 对象追踪和回调捕获

对象和数组按 JVM 描述符严格匹配。相同的 ALOAD 或 ASTORE 操作码可能访问完全不同的类型，因此先根据有效的 LVT 区间区分类型，再比较赋值表达式和读取位置。对同类型的不同对象，还需确认来源唯一。分析过程不加载目标类，不推断父子类型转换。

[CaptureLayout](../src/main/java/net/vulkanmod/integration/mixincompat/analysis/CaptureLayout.java) 对照同一目标方法中各个 INVOKE 和 RETURN 的快照。支持 @At 数组、同一选择器多次命中和显式 @At.ordinal。先核对命中次数、操作码和基本块，再逐点计算捕获参数和变量选择器。所有注入点必须能共用同一个转发签名、参数顺序和选择器修改。任意一处无法匹配或需要不同的修改，就保留整组原注解。不会降低 require。

要求有效局部变量表连续，槽位已初始化，捕获值可追溯到唯一写入。long 和 double 按两格计算。手动回放还会核对现场与保存的 dirty 布局。缺表、重复来源、捕获点命中次数变化或偏移均不迁移。多个方法共用一个回调时，逐方法、逐注入点核对方案，出现冲突就保留整组原选择器。

[CaptureSlices](../src/main/java/net/vulkanmod/integration/mixincompat/CaptureSlices.java) 分别在各份快照中解析 @Inject 的默认和命名 @Slice。边界包含两端，支持 HEAD、TAIL、RETURN、INVOKE、FIELD 和 CONSTANT，按 Mixin 的 FIRST、LAST、ONE 选择命中位置。先截取范围，再计算 INVOKE 或 RETURN 的 ordinal。缺失命名切片、边界未命中、反向范围、边界偏移及第三方注入点均跳过。无局部捕获的私有回调可在切片内迁移显式 ordinal。

动态迁移保留 cancellable，并将原 CallbackInfo 或 CallbackInfoReturnable 传给回调。由 Mixin 处理 cancel()、setReturnValue() 及正常返回。静态 Window 桥接仍不迁移可取消回调。

[CaptureRepair](../src/main/java/net/vulkanmod/integration/mixincompat/CaptureRepair.java) 保留原切片，附加内部切片，在 PREINJECT 阶段处理以下捕获方式。

- 原生 @Inject 的私有回调按声明顺序捕获局部变量。若捕获位置发生变化，保留原方法体和原描述符，生成接收新局部变量序列的转发方法，只向原回调传递对应参数。保留原捕获失败策略和注入次数要求。
- MixinExtras 0.4.1 的 @Inject 参数使用 @Local 时，在 SugarWrapper 拆分参数前调整 index 或 ordinal。原来唯一的隐式选择出现多个候选时，可依据来源改用显式 index。对 LocalRef<T> 从泛型签名读取具体对象类型，对八种基本类型引用使用对应的 JVM 类型。引用的创建、初始化和写回都由 MixinExtras 负责。
- 同一回调可以先声明原生 locals，再声明只读 @Local、可写 @Local 和 @Share。桥接调整原生捕获前缀，同时保留尾部参数的泛型签名和 sugar 顺序。argsOnly 和 @Share 参数保留原选择器。暂不处理按名称选择、无法解析的泛型、交错排列的原生参数与 sugar、其他未知 sugar。

[CaptureSignatures](../src/main/java/net/vulkanmod/integration/mixincompat/CaptureSignatures.java) 用 ASM 读取 LocalRef 的实际类型，按 JVM 擦除规则处理嵌套参数化类型、内部类、数组、上界通配符及签名中可解析的方法类型变量上界。无界通配符、下界通配符和未知类型变量不用于推断槽位。

独立测试让一个混合回调在两个 INVOKE 上运行，检查第二次调用能否读到第一次写回的对象、整数和共享计数，最后核对新增变量未被误写。另有重复调用、指定第二个调用、切片外同名调用、两个方法选择器冲突、取消与正常返回的回归测试。自动模式与手动回放均验证最终执行结果。

### 快照生命周期

[LiveSnapshots](../src/main/java/net/vulkanmod/integration/mixincompat/LiveSnapshots.java) 使用当前转换的 ClassNode 实例区分不同轮次，不按类名跨启动复用。每个转换都有以下阶段。

| 阶段 | 采集内容 | 用途 |
|---|---|---|
| clean | IExtension.preApply 收到的目标类，已经包含更早期的 Forge 转换 | 本轮 Mixin 合并前的基线 |
| dirty | PREINJECT 解析第一个合格注入点时的目标类，已合并方法和 @Overwrite | 与 clean 对照，按方法缓存判断 |
| post | IExtension.postApply 收到的类 | 可选诊断，不用于本轮修复 |

MixinSquared 将符合条件的注入点延迟到 VULKANMOD:VM_INVOKE 或 VULKANMOD:VM_RETURN。二者分别继承原版 BeforeInvoke 和 BeforeReturn，保留原有匹配、优先级与失败检查。仅在有唯一证据时修正传给原版匹配器的序号或目标。无快照、无对应方法、分析出错或证据不足时继续原有匹配。不会降低 require。调用与返回点序列没有变化时跳过索引和数据流分析。

边界由 Mixin 生命周期决定。更早的 coremod 改动在 clean 里已经存在，PREINJECT 之后的 @WrapOperation、@WrapMethod 或其他注入器造成的变化也不会反向影响本轮判断。post 只代表扩展被回调时的状态，后续扩展仍可能修改类。改名替换和渲染语义变化仍需人工确认。

默认仅在内存中保存，postApply 释放本轮快照。需要导出时设置 JVM 参数 `-Dvulkanmod.mixinCompat.dumpDir=D:\snapshots`。每次运行创建独立 session 目录，导出进入分析的类，按 clean、dirty、post 分开。导出的是 ASM 分析输入，不能作为可运行 Jar 使用。用 `-Dvulkanmod.mixinCompat.auto=false` 关闭自动采集并保留静态规则。

### 手动快照与离线报告

显式同时提供 `-Dvulkanmod.mixinCompat.clean=D:\snapshots\clean` 和 `-Dvulkanmod.mixinCompat.dirty=D:\snapshots\dirty` 会优先使用手动快照。两份快照应属于同一 Forge 版本、同一映射命名空间、同一模组组合，可传 Jar 或以包路径为根的目录。手动快照不会自动验证版本。离线分析继承关系时还需在 dirty 下提供相关子类字节码，自动模式则按需从类资源读取层次信息。

离线报告命令如下。targetClasses 允许多个逗号分隔的点分类名。

```powershell
$env:GRADLE_USER_HOME = 'D:\document\dev\gradle\.gradle'
.\gradlew.bat --no-daemon analyzeMixinCompat "-PcleanClasses=D:\snapshots\clean" "-PdirtyClasses=D:\snapshots\dirty" "-PtargetClasses=com.mojang.blaze3d.platform.Window,net.minecraft.client.renderer.LevelRenderer"
```

结果位于 `build/reports/mixin-compat.json`。target 为空且 ordinal 非负表示 RETURN。每项都带有原方法、原目标、候选目标、原始和新序号及调用次数。报告不更改内置规则。只比较出现次数变化的调用和返回点，等数量重排、跨类搬迁及语义等价性不在自动判断范围内。

| kind | 依据 | 运行时处理 |
|---|---|---|
| ORDINAL | 相同调用或返回点数量变化，双向唯一匹配且输入一致 | 仅更新显式指定的 ordinal |
| INHERITED | 原调用消失，唯一的新虚方法或接口调用拥有相同名称和描述符，快照能证明新 owner 继承原 owner | 更新调用目标 |
| REPLACEMENT | 精确上下文或两个唯一相邻调用之间发现替代项 | 只供审核 |
| AMBIGUOUS / MISSING | 上下文重复、输入不确定、找不到对应指令或方法 | 不改写 |

Computatio MultisetIndex 按前后两个方向的操作码计数检索候选。ASM 逐条核对顺序、操作数、方法和字段引用，排除无法证明跳转等价的窗口。自动修复还要通过 SourceInterpreter 的栈输入检查。每侧最多五条指令，遇到方法调用或终止指令停止。无法证明匹配时不降级 require。

日志中 VULKANMOD_MIXIN_SNAPSHOT 标记自动采集，VULKANMOD_MIXIN_REPAIR 标记动态改写，VULKANMOD_MIXIN_ADJUST 标记静态改写，调试级别的 VULKANMOD_MIXIN_CANDIDATE 记录候选。匹配日志不能证明回调已经执行。

verifyMixinCompat 包含离线 ASM 断言及五个独立 JVM 的 Mixin 和 MixinExtras 转换测试，覆盖自动、手动空快照、导出回放、排除、关闭。自动模式检查 INVOKE 和 RETURN 回调时序、继承关系导致的 owner 迁移及三份导出。回放验证原生捕获和 @Local 接收到的对象身份及双槽值。测试还会在原调用前插入同名调用，验证 @ModifyArg 和 @WrapOperation 只改变预期位置的实参。测试服务及测试类均在 tests/mixincompat/live 下，不参与发布。

## 接入位置

保留现有双层 Jar。外层继续声明 ITransformationService 和 EmbeddedModLocator。内层通过 [MixinPlugin.onLoad](../src/main/java/net/vulkanmod/mixin/MixinPlugin.java) 的 Vulkan 客户端分支注册一个 MixinSquared 调整器，在内部按确定顺序运行规则。0.3.7 的注册器使用 HashSet，不能依赖多个调整器之间的注册顺序。普通 OpenGL 客户端和服务端不注册。

唯一的排除清单是 [现有 JSON](../GLRedirectService/src/service/resources/glredirect/vulkanmod_gl_redirect_exclusions.json)。内层 processResources 只复制这一项，保留相同路径，verifyReleaseJar 比较内外资源字节。两个模块分别解析，不跨层引用 Java 类。内层按自身模块读取，覆盖开发环境不启用外层服务的情况。

- 与 [外层规则](../GLRedirectService/src/service/java/net/vulkanmod/glredirect/GlRedirectRules.java) 一致，检查来源文件的所有 mod ID 和来源 Mixin 类的点分包名前缀。任一命中即原样返回。不能按被注入的 Minecraft 类判断。
- 调整器回调只提供目标类列表、来源 Mixin 类名、handler 的 MethodNode 和注解。首次遇到候选类时缓存命中 mods 的文件根路径，按来源类路径查询现有文件系统索引。加载列表不可用时保留原样，下一次重新尝试。后续需要实测普通 Forge、JarJar、Connector 转换产物和开发目录。
- [GlCandidateScanner](../GLRedirectService/src/service/java/net/vulkanmod/glredirect/GlCandidateScanner.java) 先过滤 GL 引用，记录的 mixinExcluded 是要保护的目标类，不能用作来源名单。既有 OpenGlOnlyMixinGate 的人工取消策略不变。

## 上游实际执行链

源码基线为 [Connector 7f68ac0](https://github.com/Sinytra/Connector/tree/7f68ac02291fde986119a3f5cab85436bed5c350) 和 [Adapter 31326ec](https://github.com/Sinytra/Adapter/tree/31326ec2f112edd100936c8b151c20440897aef1)。Connector 的 gradle.properties 固定了 definition 1.11.67-1.20.1。下文分析的是分支源码，未对该 Maven 制品逐字节比对。

1. Adapter 的 plugin 模块通过 AdapterCompareJarTask 比较两套 Jar，生成补丁数据及局部变量偏移。Connector 的 JarTransformInstance 在命名转换后执行 MixinPatchTransformer，再处理 refmap。补丁顺序为人工优先规则、传入的数据补丁、人工常规规则、动态修复。
2. definition 的 PatchInstance 从类级不可见 @Mixin 读取 value 或 targets，扫描方法可见注解。ClassPatchInstance 用来源类的 refmap 解析 method 和 @At.target，记录命中的原始 selector。MethodContextImpl 按需查询修改前后的方法，以及注入点对应的指令。
3. ModifyInjectionTarget 改外层 method，ModifyInjectionPoint 改内层 @At。两者可组合。PatchContext 支持延后执行删除等结构操作。Connector 持有整份 ClassNode，必要时重算栈帧，还能把新类写入 Mixin 配置。MixinSquared 的单方法回调没有这些完整能力。
4. VulkanForge 的关键差异是渲染改动本身来自同轮 Mixin。preApply 阶段读到的目标类不能直接当作 Vulkan 最终字节码。动态分析对比相同映射、相同模组组合下的基线与转换后导出，替换调用的候选规则经人工确认再启用。不得在回调里主动加载目标游戏类来获取对照。

## 源码取舍

下表路径相对 [Adapter definition 的 patch 目录](https://github.com/Sinytra/Adapter/tree/31326ec2f112edd100936c8b151c20440897aef1/definition/src/main/java/org/sinytra/adapter/patch)。

| 源码 | 已核对的行为 | VulkanForge 处理 |
|---|---|---|
| ClassPatchInstance、selector/AnnotationValueHandle | getNested 取列表首项，另有 slice.from 回退路径 | 借用按 owner 解析的思路。显式枚举所有 @At，区分主注入点与切片边界 |
| transformer/ModifyInjectionTarget | ADD 追加，REPLACE 移除匹配项再追加，默认 OVERWRITE 整组覆盖 | 只改确定命中的 selector，保序。多方法共享同一个 @At 时不能局部改变该 @At 的含义 |
| transformer/ModifyInjectionPoint | 可改 value、target，可清除 ordinal、shift、by | 每条规则明确偏移处理。改变注入点类型时重新校验 args、slice、匹配次数 |
| fixes/MethodUpgrader | 调用目标变化只分派 ModifyArgs 和 WrapOperation。后者构造新参数列表时预置实例接收者 | 不能套用到静态 GLFW 调用。局部变量升级也只处理特定参数化场景 |
| transformer/dynamic/DynamicInjectorOrdinalPatch | 只接收 Inject、ModifyVariable。调用或返回点数量变化时，按上下文寻找唯一候选 | 已接入离线及按需分析，重复片段和无匹配均不自动改写 |
| transformer/dynamic/DynamicLVTPatch、MethodContextImpl | 依赖 FabricUtil 和带整数兼容级别的 Locals.getLocalsAt | Forge Mixin 0.8.5 的 API 不同。已用 ASM 局部变量表实现受限的 @ModifyVariable 槽位和序号迁移 |
| transformer/ModifyRedirectToWrapper | 分析原 handler 指令与参数使用，无法识别会跳过 | 已接入同签名直接调用的转换，保留已求值实参和副作用 |
| transformer/DisableMixin、ExtractMixin、SplitMixinTransform | 前者删除整个方法，跨类提取涉及字段、lambda 和新类注册 | 不放进首版。删除注解和删除方法的后果不同 |
| runtime、plugin | 前者提供专用 instanceof 注入器，后者做构建期差异分析 | 无需随 VulkanMod 发布 |

如复制源码，改用 net.vulkanmod.integration.mixincompat 包并随分发保留所用项目的完整 MIT 声明。[Adapter](https://github.com/Sinytra/Adapter/blob/31326ec2f112edd100936c8b151c20440897aef1/LICENSE) 和 [Connector](https://github.com/Sinytra/Connector/blob/7f68ac02291fde986119a3f5cab85436bed5c350/LICENSE) 的版权人不同。避免再次打入 org.sinytra.adapter、独立 ASM 或 Fabric Mixin。

## 桥接设计依据与后续验证

选 Window.updateVsync(Z)V。当前 [WindowMixin](../src/main/java/net/vulkanmod/mixin/window/WindowMixin.java) 写入 vsync 后调用 Vulkan.setVsync(Z)V，未执行 original。原版 GLFW.glfwSwapInterval(I)V 参数为整数。不能用同一条规则处理 Inject、Redirect、ModifyArg 和 WrapOperation。

1. 首先验证能否保留原方法执行，只包裹 GLFW 调用。对照原版的线程断言、状态写入及 Forge 修改。若可行，优先保留原有注入点，省去针对该点的第三方改写。
2. 需要短路时，参考 [Connector 的规则](https://github.com/Sinytra/Connector/blob/7f68ac02291fde986119a3f5cab85436bed5c350/src/main/java/org/sinytra/connector/transformer/MixinPatches.java#L28-L34) 和 [ItemStackMixin](https://github.com/Sinytra/Connector/blob/7f68ac02291fde986119a3f5cab85436bed5c350/src/mod/java/org/sinytra/connector/mod/mixin/item/ItemStackMixin.java)。在相同目标类添加名称稳定、签名一致的实例桥接方法，由实际执行路径调用。对单一、无局部捕获、不可取消、无偏移的 Inject，分别验证调用前与调用后的语义。桥接方法需覆盖对应执行阶段，不能把整组 HEAD、RETURN 无条件迁移。
3. Mixin 0.8.5 先合并普通方法再准备注入。Injector 检查其他 Mixin 合入的方法，默认要求桥接提供方优先级严格低于注入方。HEAD、RETURN、TAIL 的实现覆盖了此检查，普通 INVOKE 仍需核对。还要检查 @Final、选择器是否明确、名称是否被改写。不要全局降低现有渲染 Mixin 的优先级。
4. 先排除自身和共享名单，再按目标类与注解类型筛选。深拷贝注解并保留 remapper，在副本上解析 refmap。缺少 remapper 时无参 applyRefmap 不做转换。只在所有匹配和校验完成后提交修改，不写回未命中副本。多目标类、多方法、slice、局部捕获、存在歧义时首版原样返回并对候选冲突给出原因。保留 require、expect 和 allow，不用降低注入要求掩盖失败。
5. 用合成第三方模组验证实际回调次数、状态顺序、开发名与 SRG、同优先级和低优先级、排除名单中的 ID 单独命中与前缀单独命中、OpenGL、专服及 Connector 共存。ShaderInstance.apply 存在无 pipeline 的提前返回，不能把绑定成功与方法结束视为同一时机。

## 已完成的离线验证

使用本地 ASM 9.8、MixinSquared 0.3.7、Mixin 0.8.5 和 Adapter 的两个 selector 源文件，按 Java 17 目标编译小型探针。构造包含 HEAD 和 INVOKE 的 Inject。Adapter 的 getNested("at") 只读出 HEAD，MixinSquared 的 getAt() 可见两项。复制后用模拟 remapper 将 updateVsync 映射到 m_85409_，原注解保持开发名。再改副本的 method 和第二个调用点，经过 ClassWriter 与 ClassReader 往返，断言新目标、HEAD 和 require=1 均保留。

另一次独立的 JVM 实验使用 Mixin 0.8.5、MixinExtras 0.4.1 和 MixinSquared 0.3.7，将编译后的 WindowMixin 中两个 vsync 方法移入测试类，用记录事件的桩替换字段写入和 Vulkan 调用。模拟第三方分别注入 GLFW 调用前和 AFTER，require 为 1。开发名和使用测试 refmap 的 SRG 两种环境都得到一次且仅一次的「写字段 → 前置回调 → 交换链调用 → 后置回调」。额外的模拟类验证了 @ModifyArg 和 @WrapOperation 实际改变了参数，以及插入一次同名调用后回调移动到正确位置。该实验的模拟启动服务位于仓库外。仓库内另有专门验证自动快照的独立 Mixin 测试服务。额外的外部自动快照实验将目标方法和 INVOKE 目标同时通过测试 refmap 映射，回调仍然选中插入新调用前的原始位置。

真实 Forge 中的模组加载顺序、整合包的 refmap、Connector 来源和实际渲染仍需启动游戏验证。
