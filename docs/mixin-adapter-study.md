# VulkanForge 的 Mixin 兼容改写调研

适用范围为 Minecraft 1.20.1、Forge 47.4.10、VulkanForge `8153883`。本次只研究普通模组的渲染注入。竞争管线沿用人工适配，裸 GL 调用沿用 GLRedirectService。

## 已接入的静态规则

配置位于 [vulkanmod_mixin_compat.json](../src/main/resources/vulkanmod_mixin_compat.json)。[StaticMixinAdjuster](../src/main/java/net/vulkanmod/integration/mixinrepair/StaticMixinAdjuster.java) 按目标类、方法选择器和原始 INVOKE 建索引。每条规则提供唯一 id、点分 target_class、开发名及 SRG 名 methods、方法 descriptor 和完整 invoke。仅为没有重载歧义的方法配置省略描述符的选择器。支持的注入器取决于规则，改写动作二选一。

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

### 自身 Mixin 影响索引

Gradle 的 generateMixinImpact 在 compileJava 后执行，[ImpactScanner](../tools/mixinimpact/ImpactScanner.java) 读取 vulkanmod.mixins.json 和 vulkanmod.common.mixins.json 的 mixins、client 列表。它用 ASM 读取声明的编译类和内部类，无需加载目标模组。@Mixin 的类字面量和字符串目标均转换为 JVM 内部名。注解处理器生成的 refmap 和成员映射提供发布名别名。processResources 将 build/generated/mixin-impact/vulkanmod_mixin_impact.json 放入内层 Jar，verifyReleaseJar 对比文件内容。扫描工具不会打包。

构建和游戏启动时均用 [ImpactIndex](../src/main/java/net/vulkanmod/integration/mixinrepair/ImpactIndex.java) 建立 Computatio MultisetIndex。构建时逐行反查验证，运行时叠加显式规则。哈希只筛选候选，最终比较完整键。快照采集按目标类筛选，[ImpactScope](../src/main/java/net/vulkanmod/integration/mixinrepair/ImpactScope.java) 进一步检查方法和注入点。

- 对 @Overwrite、@WrapMethod 和未声明 @At 的修改保留整个方法。方法声明带描述符时区分重载，只有名称时允许匹配对应重载。
- 普通 INVOKE、FIELD 按注入点类型及目标引用筛选。ordinal、shift、by 和 slice 记录在资源中，不用作排除条件，因为改写本身就可能移动序号。局部捕获、切片、返回点及变量分析保留方法级判断。多个位置命中任一项即可进入后续一致性检查。
- 结构、成员和生成类规则可显式扩展到整个目标类。指定目标方法的规则扩展对应方法。原共享黑名单仍优先。独立离线分析工具仍可分析明确提供的快照对。
- 清单覆盖两份配置声明的候选范围，包含有条件启用的兼容 Mixin。运行期在首次查询时建立索引，vulkanmod.mixins.json 中被 MixinPlugin.shouldApplyMixin 拒绝的 Mixin 不贡献条目，common 配置没有插件，全部保留，显式规则组不参与裁剪。首次查询发生在所有 onLoad 之后，插件状态已完整。日志 VULKANMOD_MIXIN_IMPACT 记录启用数量。此索引描述自身声明的修改位置，不推导间接调用链及修改前后的指令差异。
- 快照按需采集。MixinSquared 的注解调整器在它自己的 ExtensionAnnotationAdjust.preApply 中运行，StaticMixinAdjuster 在那里记录存在第三方注入器通过影响范围检查的目标类，LiveSnapshots.preApply 只为这些类序列化原始字节。MixinSquared 在其配置插件的 getMixins 中把自身扩展移到列表最前，之后注册的扩展追加在后，因此调整器先于快照运行。LiveSnapshots 在活动扩展列表变化时重新核对这一顺序，不成立时记录警告并回到对每个候选类采集。MemberMappings 在修改目标类或安装依赖基线的注入点之前补采，因此基线仍是任何改动之前的状态。
- 自身 Mixin 的启用状态按 (目标类, Mixin) 询问 shouldApplyMixin，与 Mixin 的调用方式一致。不使用 TargetClassContext.getMixins() 逐类裁剪：调整器在同一轮 preApply 中先于本扩展运行，届时索引必须已经确定；索引本身按目标类分键，逐类裁剪只会额外排除准备失败的 Mixin，保留它们只会多做分析。

### 会话报告与应用后验证

[CompatReport](../src/main/java/net/vulkanmod/integration/mixinrepair/CompatReport.java) 为每个通过影响范围检查或命中兼容规则的第三方注入器记录一行：目标类、来源模组、Mixin、handler、ADJUST/REPAIR/CANDIDATE/SKIP/ERROR 事件和验证结果。准备阶段按原 handler 名记录，注入阶段按合并后名称的后缀归并到同一行。每 15 秒在有变化时写入 logs/vulkanmod-mixin-compat.json，退出时写最终版本，问题行排在最前。

LiveSnapshots.postApply 按 @MixinMerged 的 mixin 值和名称后缀找到合并后的 handler，检查目标类中是否有方法调用它。来自 vulkanmod$ 合成桥接方法的调用只在桥接方法本身被调用时计入。结果为 VERIFIED、UNMATCHED（已合并但无调用，例如 require = 0 时零匹配）、NOT_MERGED（目标类完成转换但没有该 handler）或 UNVERIFIED（目标类未加载，或转换失败未到达 postApply）。验证只观察，不改变注入结果，也不持久化修复结论。

### 自动模式

Vulkan 客户端默认启用，无需预先准备 Jar、启动第二次或设置路径。范围由构建期影响索引和显式兼容规则确定。共享排除规则、静态规则优先。OpenGL 和专服不安装扩展。

同一目标类可以显式列出多个方法，重载方法需要完整描述符。@ModifyVariable、@ModifyArg、@ModifyArgs 和 @WrapOperation 的多方法动态迁移要求单个无切片注入点，各方法必须得到相同的变量选择器修改、调用序号修改或参数映射。@Inject 的切片和多点规则见下文。

- 实例 @Inject 支持 INVOKE 和 RETURN 序号修复，以及唯一的继承调用 owner 迁移。
- @ModifyArg 和 @WrapOperation 的序号修复仅适用于显式指定 ordinal、无 shift 的 INVOKE。自动和手动快照都要求调用目标、描述符、操作码一致，并沿用静态规则的参数校验。分析从字节码读取操作码，区分静态调用和有接收者的调用。遇到构造器、接收者变化、改名替换或重复候选时保留原匹配。

### @ModifyVariable 局部变量迁移

[LocalVariablePatch](../src/main/java/net/vulkanmod/integration/mixinrepair/analysis/LocalVariablePatch.java) 对比 clean 和 dirty 的局部变量表。仅处理显式指定 index 或变量 ordinal 其中一项的单参数同型返回 handler，要求 LOAD 或 STORE、无偏移、无切片，且 @At.ordinal 缺省或为 0。变量 ordinal 按同类型槽位排序，参数和 this 也参与计数，long 和 double 各占两格。@At.ordinal 表示读写次数，始终保持原值。

无槽位复用和异常处理区的直线代码沿用单写单读匹配，要求来源为唯一的无参调用或字段读取，实例访问仅接受 this。读取后紧接同一单参数调用或同类返回指令。

带条件跳转的方法由 [LocalFlow](../src/main/java/net/vulkanmod/integration/mixinrepair/analysis/LocalFlow.java) 追踪 int、long、float、double。ASM SourceInterpreter 检查每个读取点的值是否都来自同一条写入指令，BasicInterpreter 排除有路径未初始化的槽位。写入后和各次读取时，排在前面的同型槽位必须都在作用域内且已初始化。比较两份快照的跳转边、返回点、写入前的栈表达式和每个读取点的基本块、栈深度及后继指令。表达式最多 128 条有效指令，必须包含方法调用或字段访问，允许内部前向跳转和分支汇合。读取可以位于循环中。

[LocalFlowGraph](../src/main/java/net/vulkanmod/integration/mixinrepair/analysis/LocalFlowGraph.java) 按有效指令划分基本块。含异常处理区或槽位复用的方法也走 LocalFlow，即使没有显式条件跳转。

- TABLESWITCH、LOOKUPSWITCH 分别比较每个键的目标和默认分支。对分支首条指令栈为空的 switch 表达式，回溯到分派指令和选择值，避免只比较最后一个分支。
- try/catch/finally 依照异常表顺序核对保护范围所在的基本块、处理器入口、异常类型及受保护的潜在抛异常操作，包含 catch-all 项。ASM 帧分析同时考虑异常边。
- 复用槽位按 LVT 半开区间分开。STORE 读取写入后的有效范围，LOAD 读取执行前的有效范围。原 index 或变量 ordinal 选中的全部生命周期必须能够按序唯一映射，且新选择器不能增加命中。测试覆盖两个同型局部变量先后占用同一槽位，共同移动和分别移动两种情况。

遇到生命周期重叠、同一范围内多次写入、来源不唯一、缺表、跳转或异常结构改变、选择器只能匹配部分生命周期时，保留原匹配。按名称选择、隐式选择、argsOnly、print 和额外捕获仍跳过。@Inject 的 locals 捕获和 MixinExtras 的 @Local 不在该路径内。

[RainFlowTest](../tests/mixincompat/RainFlowTest.java) 直接读取本地 FarmersTales 的 farmerstales$rainSplashDensity 注解和映射后的 Forge LevelRenderer.tickRain。测试在原方法中模拟插入一个 float，验证 STORE 的变量 ordinal 从 0 变为 1，槽位从 2 变为 3，@At.ordinal 保持缺省。逆向、未变化、除数改变、运算符改变、读取改道和分支多写有独立断言。实际游戏是否发生移位取决于同一轮合入的方法。另一个独立的 Mixin 执行测试用简化方法检查提前返回、两条画质分支和循环中的计算结果。

自动模式在没有原切片时添加覆盖整个方法的切片，起点 VULKANMOD:VM_LOCAL 继承 MethodHead。Mixin 0.8.5 在构造 LOAD、STORE 和注入器的局部变量选择器前先解析切片，此时修改当前 handler 的选择器，读写匹配仍由 Mixin 自己执行。手动模式直接调整注解副本。独立 JVM 测试覆盖同型变量插入、导出快照回放、重复来源、槽位复用和缺表。离线类差异报告没有第三方 handler 选择器，不输出局部变量迁移。

### 参数桥接及返回变量转换

[MethodUpgrader](../src/main/java/net/vulkanmod/integration/mixinrepair/analysis/MethodUpgrader.java) 对比同一目标方法中唯一的同 owner、同名调用。支持 INVOKESTATIC、INVOKEVIRTUAL 和 INVOKEINTERFACE，调用种类和返回类型必须保持一致。实例接收者必须直接从同一未改写的参数槽位或 this 加载。接收者不计入 @ModifyArg 的 index。用 ASM 栈帧对照实参类型和直接来源，支持方法参数加载或常量。多次调用、多个同源候选、参数类型变化或来源不明均跳过。不会自动选择不同名称的替代调用。

- 单参数 @ModifyArg 可跟随实参移动，允许其余参数被插入或移除。完整参数回调要求所有原参数都能映射。新签名可以插入参数或换序。[ParameterBridge](../src/main/java/net/vulkanmod/integration/mixinrepair/ParameterBridge.java) 按槽位转发原参数，保留原方法体、栈帧和返回类型，支持 long 和 double。局部捕获也复用这个桥接器。
- @ModifyArgs 和 @WrapOperation 允许旧实参换序或增加新实参。要求私有回调、单个无偏移的 INVOKE、ordinal 缺省或为 0，所有旧实参都能映射。手动回放还要核对导出和现场的映射一致。
- [InvocationUpgrade](../src/main/java/net/vulkanmod/integration/mixinrepair/InvocationUpgrade.java) 为 @ModifyArgs 提供旧参数顺序的 Args 视图。size、get、set 和 setAll 使用旧下标，写入时由 Mixin 实际生成的 Args 校验类型。setAll 保留新增参数的当前值。
- @WrapOperation 桥接先保存新调用的接收者及实参，再按旧签名执行回调。[InvocationAdapters](../src/main/java/net/vulkanmod/integration/mixinrepair/InvocationAdapters.java) 每次 Operation.call 都从保存的值重新组装实参，允许跳过或重复调用。实例接收者占 Operation 的第一个位置，不占 Args 下标。暂不处理 Operation 后的额外捕获参数。
- 对 @ModifyVariable(at = @At("RETURN"))，仅处理单一返回点，要求原局部变量来源和槽位不变，且合并后只读取一次，直接作为静态包装调用的最后一个实参。自动模式在 PREINJECT 时已选定注入器，因此把注入点提前至 LOAD。指定 clean 和 dirty 的回放模式直接转换为 @ModifyArg，沿用原注入次数要求。此转换依赖传入快照与实际运行环境一致。
- 独立 JVM 测试覆盖 (int, long) 变为 (long, double, int)、单参数迁移、重复实参拒绝，以及先修改再包装的执行顺序。

### Redirect 转 WrapOperation

[RedirectWrapper](../src/main/java/net/vulkanmod/integration/mixinrepair/RedirectWrapper.java) 在共享排除和动态分析范围筛选后，通过 [RedirectSites](../src/main/java/net/vulkanmod/integration/mixinrepair/RedirectSites.java) 查找私有 @Redirect 方法体中的原操作。支持多个匹配位置，保留分支、switch、异常处理表和 finally 路径。未调用原操作、额外捕获参数、切片、偏移或签名不匹配时保留原注解。

- INVOKE 支持静态、虚方法和接口调用。每个匹配位置分别调用 Operation，短路路径不会额外调用。
- FIELD 区分 GETFIELD、PUTFIELD、GETSTATIC、PUTSTATIC，按接收者、字段类型和返回值核对签名。数组元素重定向不在此范围。
- NEW 支持显式工厂描述符，如 (J)Lexample/Box;。同时识别 MixinExtras 0.4.1 的 FactoryRedirectWrapper。ASM 栈帧必须证明构造调用接收者和保留值来自同一个 NEW 后的 DUP。若分配与初始化之间跨分支或异常边界、未初始化对象写入局部变量、仅指定类名，则跳过。回调返回 null 时抛出 NullPointerException。

MixinSquared 先替换注解，保留 method、at、remap 和次数要求。Mixin 完成 handler 名称映射后，PREINJECT 内部切片再向签名末尾添加 Operation，移动临时槽位并更新完整栈映射帧。原调用已求值的接收者与实参按逆序出栈暂存，按原顺序装箱传给 Operation.call。返回值按原类型转换，void 丢弃结果。独立 JVM 测试同时检查转换后的方法签名、短路次数、异常与 finally 执行次数、四种 long 字段操作、工厂返回值、参数副作用及包装器嵌套顺序。

### Redirect 跨目标迁移与类型适配

内层 Jar 的 [vulkanmod_mixin_compat.json](../src/main/resources/vulkanmod_mixin_compat.json) 用 redirect_mappings 指定旧调用和替代调用。只对通过共享排除检查的 INVOKE Redirect 生效。原回调仍需满足上面的转换条件。实际目标中必须存在唯一的替代调用，操作码必须与规则相同，且该方法中不能同时存在原调用。多方法选择器必须命中同一条规则。

- target_class 和 methods 指定目标类与完整方法描述符。方法名可以同时列出开发名和 SRG 名。可选 bridge_method 将包装器移到同类、同描述符、静态性相同的 vulkanmod$ 桥接方法。
- invoke、replace_invoke 分别指定原调用和替代调用。invoke_opcode 和 replacement_opcode 可分别为 INVOKEVIRTUAL、INVOKEINTERFACE 或 INVOKESTATIC。实例接收者算第 0 项，静态调用从首个参数开始，long 和 double 各算一项。
- old_from_new 按旧签名排列，每项给出进入旧回调时读取的新参数下标。new_from_old 按新签名排列，每项取旧回调实际求值后的操作数。-1 保留进入包装器时的新参数。比如旧调用 legacy.apply(int)，新调用 modern.paint(long, Integer)，分别填 [0, 2] 和 [0, -1, 1]。通过双向对象适配器，旧回调换掉接收者时，新调用也会收到替换后的对象。
- [TypeAdapters](../src/main/java/net/vulkanmod/integration/mixinrepair/TypeAdapters.java) 支持相同类型、基本类型与对应包装类互转，以及完全保值的数值拓宽。其他转换通过 type_adapters 声明可访问的单参数静态方法，按描述符推导方向。规则内的列表覆盖顶层默认列表。返回类型变化时也需要新到旧和旧到新两个方向。适配器的实际可见性和转换语义由规则作者确认。缺少转换方向、重复选择器和越界下标会在注册时报告配置错误。

Window 的规则将 updateVsync 内针对 glfwSwapInterval(int) 的 Redirect 移至 vulkanmod$applySwapInterval 内的 Vulkan.setVsync(boolean)。进入旧回调时 true 转为 1、false 转为 0，回调传出的非零间隔启用垂直同步。布尔接口无法保留间隔大小及负间隔的自适应语义。测试使用同一规则和替代的测试调用，覆盖开关反转，不依赖图形设备。

### Shadow、Accessor、Invoker 与全局类型规则

[MemberMappings](../src/main/java/net/vulkanmod/integration/mixinrepair/MemberMappings.java) 在 preApply 保存基线之后、Mixin 绑定成员之前处理单目标类。使用 MixinSquared 的 TargetClassContextExtension 和 StateExtension 读取、写回 Mixin 类。沿用影响索引、共享排除名单及自动模式开关。手动回放要求目标类存在成对快照。规则写在内层 vulkanmod_mixin_compat.json，两个新配置项默认留空。

以下是示例，名称和描述符使用当前运行环境中的字节码名称。

```json
{
  "global_types": {
    "Lexample/OldBuffer;": "Lexample/NewBuffer;"
  },
  "type_adapters": [
    "Lexample/Adapters;upgrade(Lexample/OldBuffer;)Lexample/NewBuffer;",
    "Lexample/Adapters;legacy(Lexample/NewBuffer;)Lexample/OldBuffer;"
  ],
  "member_mappings": [
    {"target_class":"com.mojang.blaze3d.example.Buffer","from":"oldCount:I","to":"count:Ljava/lang/Integer;"},
    {"target_class":"com.mojang.blaze3d.example.Buffer","from":"oldAdd(I)I","to":"add(Ljava/lang/Integer;)Ljava/lang/Integer;"}
  ]
}
```

- member_mappings 精确匹配所有者、原名和原描述符。字段使用 名称:类型，方法使用 名称(参数)返回类型。显式规则优先于 global_types。后者只在旧签名缺失、同名新签名存在且静态性一致时生效，类型按完整 JVM 描述符匹配。字段与全局类型需要双向适配器。
- Shadow 字段的使用点改为直接访问目标类的新字段，读后转换回旧类型，写前转换成新类型。确认所有使用点可迁移后移除旧 Shadow 声明。外部类的公共字段也能按同一配置迁移，校验时从类资源读取声明，不初始化目标类。
- Accessor 和 Invoker 支持显式目标名与常规方法名前缀推断。同签名直接更新注解值。类型变化时，在目标类生成私有合成方法，通过 Invoker 绑定，其他模组仍按原接口签名调用。Invoker 参数数量及顺序保持一致。
- 同一类型规则对范围内所有符合条件的 Mixin 生效。不会替换整个模组的类名、任意方法体中的类型引用或泛型签名。未配置拆分的多目标类、构造工厂、Mutable Shadow、final 字段写入及需要重写 Shadow 字段句柄的情况不做自动迁移。目标成员需在 preApply 时已经存在。

### Shadow 方法重定向和参数迁移

等长、按原顺序转换的 Shadow 方法可直接复用 member_mappings。需要换序、增减参数或迁移 @Inject 目标时使用 parameter_mappings。下面是 JVM 测试中的三个规则，生产配置默认为空。

```json
{
  "parameter_mappings": [
    {
      "kind": "shadow",
      "target_class": "com.mojang.blaze3d.probe.RenderProbe",
      "from": "originalCall(IJ)I",
      "to": "updatedCall(JLjava/lang/Integer;II)Ljava/lang/Integer;",
      "arguments": [1, 0, {"constant": 5}, 0]
    },
    {
      "kind": "inject",
      "target_class": "com.mojang.blaze3d.probe.RenderProbe",
      "from": "originalHook(IJD)I",
      "to": "updatedHook(JLjava/lang/String;Ljava/lang/Integer;)I"
    },
    {
      "kind": "inject",
      "target_class": "com.mojang.blaze3d.probe.RenderProbe",
      "from": "beforeExplicit(IIJ)I",
      "to": "afterExplicit(II)I",
      "arguments": [1, 0, {"constant": 7}]
    }
  ]
}
```

下标从 0 开始，long 和 double 各占一个参数下标。this 和 CallbackInfo 不参与编号。两种规则的传值方向不同。

| kind | arguments 按什么排列 | 下标指向 |
|---|---|---|
| shadow | 新目标调用参数 | 原调用实参 |
| inject | 旧回调的目标方法参数 | 新目标方法参数 |

第一条将旧调用 (x, y) 变成 (y, Integer.valueOf(x), 5, x)，返回值自动拆箱。静态和实例方法分别生成同静态性的私有桥接，保留旧调用描述符，改写直接调用及方法句柄并移除旧 Shadow 声明。原实参只求值一次。支持继承搜索，不处理接口目标或静态性变化。

参数变换器将插入、删除、类型替换、交换、移动、内联和参数替代合并为一次并行赋值。重复下标复用同一个输入，未引用的输入被丢弃。内联支持基本类型常量、字符串、引用 null，或用 {"factory":"Lexample/Defaults;value()I"} 调用可访问的无参静态工厂。工厂访问权限、副作用与装箱空值由规则作者检查。显式 -1 只允许用于旧回调完全未读写的参数。

省略 arguments 时，EnhancedParamsDiff 按参数名和兼容类型、唯一精确类型、唯一可转换类型依次匹配。名称来自 MethodParameters 或入口局部变量表。重复类型无法区分时不猜下标。支持装拆箱、保值拓宽、引用向上转型及顶层 type_adapters。第二条省略了未使用的 double，忽略新增 String。第三条显式换序并补回旧回调仍需使用的 long。

SoftMethodParamsPatch 还可在没有显式规则时处理同名签名变化。要求旧签名已消失，有唯一同静态性、同返回类型的候选，旧参数全部可映射。它先读取新参数，再按旧槽位写回，保留回调取消逻辑并同步 Mixin ClassInfo。仅处理单一完整目标签名的私有 @Inject，跳过构造器、额外局部捕获、参数注解和需要同步修改其他调用点的回调。该路径不改变 @ModifyArg、@ModifyArgs 和 @WrapOperation 已有的调用点分析。

### 匿名字段、继承和结构规则

匿名目标按 InnerClasses 或末尾的 $ 加数字识别。原字段名消失、没有显式映射、Mixin 内只有一个同描述符 Shadow、目标仅有一个描述符和静态性都一致的字段时，改写字段访问。遇到 Mutable、写 final 或遗留字段句柄会放弃这次迁移。

内外层用同一份 Hierarchy 源码，构建时分别编入各自的包。方法优先沿父类链查找，再排除被子接口覆盖的声明。字段逐层检查声明、接口和父类。遇到缺失的必要类头、继承环或歧义时不猜测。外层只迁移 public 成员，内层还可以为目标继承的 protected 成员生成桥接。快照回放需要同时提供相关层次的类文件。

structure_mappings 默认为空。以下例子将同一个 Mixin 按已注册目标拆分，成员选择器使用运行时名称和完整 JVM 描述符。

```json
{
  "structure_mappings": [
    {
      "mixin": "probe.mixins.Parts",
      "target_class": "com.mojang.blaze3d.probe.RenderProbe",
      "remove_methods": ["onlyOther()I"],
      "make_public": ["sharedValue()I"]
    },
    {
      "mixin": "probe.mixins.Parts",
      "target_class": "com.mojang.blaze3d.probe.RenderProbe$Other",
      "remove_methods": ["onlyMain()I"]
    }
  ]
}
```

remove_fields 使用 fieldName:I 这样的选择器。保留的方法、初始化器或方法句柄仍引用被删除成员时，整个规则副本作废。make_public 支持字段和普通实例方法。postApply 恢复原始 Mixin。需要把方法复制到尚未声明的目标时，使用下面的 generated_mixins。

### 在内存中生成独立 Mixin

仅在 Vulkan 客户端的自动模式开启。默认规则为空。以下示例来自跨配置 JVM 测试，源 Mixin 的回调仍然注入 number()I，生成的副本注入新目标的 renamed()I。

```json
{
  "generated_mixins": [
    {
      "mixin": "probe.mixins.Parts",
      "target_class": "com.mojang.blaze3d.probe.RenderProbe$Fresh",
      "include_methods": [
        "addBonus(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"
      ],
      "target_methods": { "number()I": "renamed()I" }
    }
  ]
}
```

1. MixinPlugin.getMixins 在准备阶段查找已有的源 IMixinInfo。跳过共享黑名单、源未启用、已声明该目标、找不到目标类或加载跟踪器已报告目标加载的情况。显式声明的新目标加入影响索引，仍要求是普通类。每个源和目标组合只能有一条规则。
2. include_methods 用源字节码的方法名和完整描述符选定方法。ASM 递归收集直接调用、方法句柄和 invokedynamic 参数引用的自身方法、Shadow 和常量字段。新类保留源优先级，重写自身类型和 @Mixin 目标。源类须直接继承 Object，不支持接口、嵌套宿主、构造器或需要运行初始化代码的字段。反射字符串及其他类的访问权限需要规则作者检查。
3. 可选的 target_methods 将注入器 method 数组里的原始选择器替换成新目标的运行时完整方法签名。映射未命中或目的方法不存在时跳过该条规则。生成类使用宿主插件，生成后的验证和注入失败仍按宿主配置的 require 处理。
4. 注册依赖 Mixin 0.8.5 的 Config.allConfigs、MixinConfig.mixins、service、refMapper 和 getReferenceMapper。仅包装宿主配置的字节码和引用查询。Mixin 自行准备、校验和应用新类。运行时不会改写原模组 Jar 或全局类加载器。反射入口不可用时记录警告并停止生成。

测试先加载新目标，再加载原目标，分别断言生成类的配置、名称、独立目标、私有辅助方法、无关方法过滤和原回调行为。自动模式得到 42，排除、关闭、手动快照和回放模式保留新目标原值 7。

### 生成类自动沿用第三方 refmap

generated_mixins 无需额外配置。注册时从源配置取得实际 IReferenceMapper，记录生成类名、源 Mixin 内部名和 target_methods 的运行时签名。CompanionRefmap 对生成类使用原始类名查询源映射器，保留运行时包装和显式 remapWithContext 查询。宿主自己的类仍由原宿主映射器处理。显式指定的运行时签名原样返回，避免二次改名。源映射器找不到的引用不会再套用宿主映射。

该机制覆盖通过 Mixin 引用映射器解析的选择器，不改写普通字节码，也不会猜测新目标的成员名。源映射后的 owner、描述符和注入点仍须适用于新目标。跨配置测试使用两个 refmap，验证 @ModifyArg 的 method 和 @At.target 同时改名、上下文切换、显式签名优先、未知引用保留及宿主同名引用隔离。

### Synthetic instanceof

私有 ModifyExpressionValue 或 Redirect 指向的唯一布尔调用消失时，VM_INSTANCEOF 比较参数槽、可选 getter、分支方向和两侧最多四条有效指令。只接受唯一 INSTANCEOF。MixinExtras 0.4.1 通过合成的 (Z)Z 方法接收判断结果。Redirect 的实现还必须与新类型检查等价，才会改为直接返回判断结果。自定义切片、多目标方法、异常区、重复候选和参数重写都会跳过该修复。

独立 JVM 测试分别验证同类型改名、装箱字段的读写、跨类静态字段、参数和返回类型变化。自动与回放模式在转换前移除测试目标的旧字段和旧方法签名，确认旧接口确实通过新成员执行。禁用和排除模式使用原始类作为对照。

### 第三方普通类的全局字节码迁移

构建时将同一份 vulkanmod_mixin_compat.json 复制到外层 Jar 的 glredirect 目录。外层 [MigrationRules](../GLRedirectService/src/service/java/net/vulkanmod/glredirect/MigrationRules.java) 使用服务层 JSON 解析器。扫描器分别收集 GL 候选和类型候选，无 GL 引用的类也能被选中。只处理启用外层服务的 Vulkan 客户端。关闭 vulkanmod.mixinCompat.auto 时跳过普通类迁移。沿用模组 ID、包名前缀和 GL 注入点保护，跳过 Mixin 类及 VulkanMod 自身。

1. global_types、member_mappings 和顶层 type_adapters 用于普通类对外部公共成员的访问。读取已发现模组的类头，按所有者和完整描述符验证声明。显式映射优先。同名自动迁移要求旧声明缺失、新声明存在。支持字段读写、静态、虚方法和接口调用。构造器、特殊调用、final 写入、方法参数数量变化不走该路径。
2. [ClassMigration](../GLRedirectService/src/service/java/net/vulkanmod/glredirect/ClassMigration.java) 生成当前类的静态桥接方法，在边界适配字段值、参数和返回值。原调用方的操作数类型保持不变。直接指令、LDC 方法句柄、invokedynamic 引导参数及嵌套 ConstantDynamic 复用桥接。外部适配器应当是公开可访问的单参数静态方法。
3. 仅在新旧类兼容且确实需要改变公开签名时配置 class_relocations，例如 `{"class_relocations":{"example.old.Buffer":"example.next.Buffer"}}`。ASM ClassRemapper 会迁移描述符、泛型签名、栈帧、注解类型、类型指令及方法句柄。不会重命名旧类定义、改写反射字符串或搬运资源文件。请核对所有调用方是否都能使用新签名，尤其是被排除的模组。目标类需存在，禁止链式重定位。成员签名冲突时放弃该类的改写。

这些规则默认留空。普通类迁移可单独运行 Gradle 任务 `:GLRedirectService:verifyClassMigration` 检查目录和 Jar 扫描、后端开关、共享排除、Lambda 方法引用、静态及实例字段、同名成员类型变化和整类重定位。

### MixinExtras 注入点修复与注入器转换

[ExtraInjectors](../src/main/java/net/vulkanmod/integration/mixinrepair/ExtraInjectors.java) 在单目标类的 preApply 阶段读取原注解，在 Mixin 选择 InjectionInfo 之前完成注入器转换。共享排除、影响索引和手动快照条件与成员迁移一致。注入点序号在 PREINJECT 阶段根据合并后的目标方法计算。

| 注入器 | 自动处理范围 |
|---|---|
| @ModifyExpressionValue | 显式 ordinal 的 INVOKE，调用返回类型须与原回调兼容 |
| @ModifyReturnValue | 显式 ordinal 的 RETURN，包括目标方法新增提前返回的情况 |
| @WrapWithCondition | 原版和 v2 注解的 INVOKE 序号，保留原布尔回调 |
| @WrapMethod | 从回调末尾的 Operation 及其余参数还原目标描述符，收窄重载选择器。可用 member_mappings 指定同签名方法的改名 |

前三种复用切片边界、调用上下文和操作数来源分析。多个方法必须对同一 @At 得到一致的新序号，任意一处不确定就不提交整组序号修改。回放模式还核对保存的 dirty 快照与现场。暂不处理带额外参数注解、偏移、自定义 @At 参数或缺少显式 ordinal 的常规回调。

自动转换要求 @ModifyVariable 使用显式 index、同型单参数回调，各目标方法都能在基线中找到唯一匹配位置。

- INVOKE 向后偏移两条指令，且调用之后紧接同类型、同槽位的 STORE 时，改写为 @ModifyExpressionValue。原调用结果在写入前传给回调，槽位改变不再影响捕获。
- RETURN 向前偏移一条指令，且唯一返回点前直接 LOAD 指定槽位时，改写为 @ModifyReturnValue。含异常处理区的目标方法跳过此转换。

保留 method、remap、require、expect 和 allow。两种转换均从 ordinal 0 开始，避免新增位置让回调重复执行。与既有的 Redirect 转 WrapOperation、返回包装变量转 ModifyArg 分别匹配。未提供任意两种注入器的互转。

### 对象追踪和回调捕获

对象和数组按 JVM 描述符严格匹配。相同的 ALOAD 或 ASTORE 操作码可能访问完全不同的类型，因此先根据有效的 LVT 区间区分类型，再比较赋值表达式和读取位置。对同类型的不同对象，还需确认来源唯一。分析过程不加载目标类，不推断父子类型转换。

[CaptureLayout](../src/main/java/net/vulkanmod/integration/mixinrepair/analysis/CaptureLayout.java) 对照同一目标方法中各个 INVOKE 和 RETURN 的快照。支持 @At 数组、同一选择器多次命中和显式 @At.ordinal。先核对命中次数、操作码和基本块，再逐点计算捕获参数和变量选择器。所有注入点必须能共用同一个转发签名、参数顺序和选择器修改。任意一处无法匹配或需要不同的修改，就保留整组原注解。不会降低 require。

要求有效局部变量表连续，槽位已初始化，捕获值可追溯到唯一写入。long 和 double 按两格计算。手动回放还会核对现场与保存的 dirty 布局。缺表、重复来源、捕获点命中次数变化或偏移均不迁移。多个方法共用一个回调时，逐方法、逐注入点核对方案，出现冲突就保留整组原选择器。

[CaptureSlices](../src/main/java/net/vulkanmod/integration/mixinrepair/CaptureSlices.java) 分别在各份快照中解析 @Inject 的默认和命名 @Slice。边界包含两端，支持 HEAD、TAIL、RETURN、INVOKE、FIELD 和 CONSTANT，按 Mixin 的 FIRST、LAST、ONE 选择命中位置。先截取范围，再计算 INVOKE 或 RETURN 的 ordinal。缺失命名切片、边界未命中、反向范围、边界偏移及第三方注入点均跳过。无局部捕获的私有回调可在切片内迁移显式 ordinal。

动态迁移保留 cancellable，并将原 CallbackInfo 或 CallbackInfoReturnable 传给回调。由 Mixin 处理 cancel()、setReturnValue() 及正常返回。静态 Window 桥接仍不迁移可取消回调。

[CaptureRepair](../src/main/java/net/vulkanmod/integration/mixinrepair/CaptureRepair.java) 保留原切片，附加内部切片，在 PREINJECT 阶段处理以下捕获方式。

- 原生 @Inject 的私有回调按声明顺序捕获局部变量。若捕获位置发生变化，保留原方法体和原描述符，生成接收新局部变量序列的转发方法，只向原回调传递对应参数。保留原捕获失败策略和注入次数要求。
- MixinExtras 0.4.1 的 @Inject 参数使用 @Local 时，在 SugarWrapper 拆分参数前调整 index 或 ordinal。原来唯一的隐式选择出现多个候选时，可依据来源改用显式 index。对 LocalRef<T> 从泛型签名读取具体对象类型，对八种基本类型引用使用对应的 JVM 类型。引用的创建、初始化和写回都由 MixinExtras 负责。
- 同一回调可以先声明原生 locals，再声明只读 @Local、可写 @Local 和 @Share。桥接调整原生捕获前缀，同时保留尾部参数的泛型签名和 sugar 顺序。argsOnly 和 @Share 参数保留原选择器。暂不处理按名称选择、无法解析的泛型、交错排列的原生参数与 sugar、其他未知 sugar。

[CaptureSignatures](../src/main/java/net/vulkanmod/integration/mixinrepair/CaptureSignatures.java) 用 ASM 读取 LocalRef 的实际类型，按 JVM 擦除规则处理嵌套参数化类型、内部类、数组、上界通配符及签名中可解析的方法类型变量上界。无界通配符、下界通配符和未知类型变量不用于推断槽位。

独立测试让一个混合回调在两个 INVOKE 上运行，检查第二次调用能否读到第一次写回的对象、整数和共享计数，最后核对新增变量未被误写。另有重复调用、指定第二个调用、切片外同名调用、两个方法选择器冲突、取消与正常返回的回归测试。自动模式与手动回放均验证最终执行结果。

### 快照生命周期

[LiveSnapshots](../src/main/java/net/vulkanmod/integration/mixinrepair/LiveSnapshots.java) 使用当前转换的 ClassNode 实例区分不同轮次，不按类名跨启动复用。每个转换都有以下阶段。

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
| INHERITED | 原调用消失，唯一的新虚方法或接口调用拥有相同名称和描述符，快照能证明两个 owner 解析到同一非私有实例声明 | 更新调用目标 |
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
| transformer/ModifyRedirectToWrapper | 分析原 handler 指令与参数使用，无法识别会跳过 | 同签名直接转换，跨目标调用按显式规则适配接收者、参数和返回类型 |
| transformer/DisableMixin、ExtractMixin、SplitMixinTransform | 前者删除整个方法，跨类提取涉及字段、lambda 和新类注册 | 不放进首版。删除注解和删除方法的后果不同 |
| runtime、plugin | 前者提供专用 instanceof 注入器，后者做构建期差异分析 | 无需随 VulkanMod 发布 |

如复制源码，改用 net.vulkanmod.integration.mixinrepair 包并随分发保留所用项目的完整 MIT 声明。[Adapter](https://github.com/Sinytra/Adapter/blob/31326ec2f112edd100936c8b151c20440897aef1/LICENSE) 和 [Connector](https://github.com/Sinytra/Connector/blob/7f68ac02291fde986119a3f5cab85436bed5c350/LICENSE) 的版权人不同。避免再次打入 org.sinytra.adapter、独立 ASM 或 Fabric Mixin。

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
