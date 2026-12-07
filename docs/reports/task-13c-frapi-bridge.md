# 任务 13C：真实 Fabric / Connector FRAPI 桥接范围调研

调研日期：2026-12-06。对象是用户指定整合包当前磁盘内容与 VulkanForge 当前源码。本任务没有修改源码、构建配置或整合包，没有运行 Gradle，也没有启动游戏。按用户另行授权，仅向项目现有依赖目录下载了两个 jar，并创建本报告。

## 结论

**不能得出“整合包没有 emission 依赖，所以保持现状”的结论。** 当前目录未发现可确认由 Connector 加载的、兼容 1.20.1 的纯 Fabric 游戏内容模组，但 Forge 版 **Constancy 确实直接使用真实 FRAPI 的 block/item emission、quad transform、mesh、RenderMaterial、BlendMode 和 RendererAccess**。它还内嵌 FRAPI 与 Indigo，TxnI Lib 则内嵌整套旧 FFAPI；删除顶层 Connector/FFAPI 并不等于没有 FRAPI 提供方。

建议第一阶段保留真实 Indigo 作为 mesh/material 提供方，在 Vulkan 地形构建和必要的非地形入口实现真实 FRAPI RenderContext 到本地 quad/CPU 光照流程的消费适配。暂不注册第二个 Renderer，不做 GPU API 迁移。物品先保留真实 Indigo 发射路径并由任务 13A/13B 的独立 GUI 状态边界包围，避免重复 emission。

另外，必须修正任务 13 对流体的宽泛推断：**Connector 自身已提供 Fabric handler → Forge FluidType 的纹理/颜色桥接**。缺失的是本地流体注册表的直接对接、任意自定义流体几何回调及完整上下文语义；不能说所有 Fabric 流体纹理/颜色必然丢失。本整合包扫描未发现内容模组直接调用真实 FluidRenderHandlerRegistry，暂不建议把自定义流体几何列为首期必做。

## 1. 范围、方法及证据强度

整合包目录：[机械动力升级测试](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试>)，只读扫描其中 [mods](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods>)。

- 顶层启用扩展名 jar：**271**；其中 **269** 个包含 `META-INF/mods.toml`，**7** 个包含 `fabric.mod.json`。两种计数有重叠，不能相加。
- 递归检查所有 jar 条目，含嵌套依赖：**484** 个归档、**101,345** 个 class 条目；最多递归三层，无归档读取错误。
- 第一阶段检索 emission 方法名，以及真实 API owner：`RenderMaterial`、`BlendMode`、`FluidRenderHandlerRegistry`、`RendererAccess`、`FabricBakedModel`。
- 第二阶段对命中的关键类使用本机 `javap -c -p`，并在内存解析下载 jar 的 Code 属性及真实 invoke/getstatic 指令，排除仅同名、注解字符串和 API 定义自身。
- 元数据说明“候选/声明”，方法指令说明“存在该调用实现”，均不自动证明当前配置运行时走到了该分支。没有执行任何模组 class 或入口。
- 未穷举反射拼接、运行时生成或重定位后的未知 API 名称，因此“未发现”不等于数学意义的不存在。
- 现有日志不是有效 UTF-8，读取工具无法解码。本报告不使用这些历史日志证明实际加载顺序、当前 renderer 或 Vulkan 画面。
- 下载的 Connector/FFAPI 仅存放项目 [libs](<D:/document/dev/GitHub/VulkanForge/libs>)，未安装进整合包。Modrinth 平台兼容筛选不等于已验证整个整合包能启动。

## 2. 最新兼容依赖的选择与下载

先检查项目目录：现有目录为 [libs](<D:/document/dev/GitHub/VulkanForge/libs>)，没有另建 `lib`。其中此前没有 Connector 或 FFAPI。筛选 Modrinth 版本列表的 `game_versions` 包含 `1.20.1`、`loaders` 包含 `forge`、`status=listed`，再按 `date_published` 降序选择最新版本；Connector 最新为 beta，FFAPI 最新为 release，没有改选其他 Minecraft 版本。

| 项目 | 选定版本 / Modrinth 版本 ID | 发布时间 UTC | 下载文件 / 大小 |
|---|---|---|---|
| [Connector](https://modrinth.com/mod/connector/version/1MQDrKN7) | 1.0.0-beta.49+1.20.1 / 1MQDrKN7 | 2026-07-04 09:17:44 | [Connector jar](<D:/document/dev/GitHub/VulkanForge/libs/Connector-1.0.0-beta.49+1.20.1.jar>)，5,046,109 字节 |
| [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api/version/g0MxcWXy) | 0.92.6+1.11.15+1.20.1 / g0MxcWXy | 2026-08-13 17:28:27 | [FFAPI jar](<D:/document/dev/GitHub/VulkanForge/libs/fabric-api-0.92.6+1.11.15+1.20.1.jar>)，3,065,833 字节 |

版本列表来源：[Connector API](https://api.modrinth.com/v2/project/connector/version?game_versions=%5B%221.20.1%22%5D&loaders=%5B%22forge%22%5D)、[FFAPI API](https://api.modrinth.com/v2/project/forgified-fabric-api/version?game_versions=%5B%221.20.1%22%5D&loaders=%5B%22forge%22%5D)。每个文件均从 API 返回的 primary CDN URL 下载，实算 SHA-512 和 SHA-1 与 API 完全一致：

```text
Connector-1.0.0-beta.49+1.20.1.jar
URL: https://cdn.modrinth.com/data/u58R1TMW/versions/1MQDrKN7/Connector-1.0.0-beta.49%2B1.20.1.jar
SHA-512: c6f029b95bbb868a37eb3fe1dc71d696e7016584b10cadec36357b03c710f0f715d57c0bba5c467c0679bc32e6e5d8e366cf4edbb7d7b3edcf47f7794191e626
SHA-1: 2b167110353c0622939a674b80ae35b1ed6b5625

fabric-api-0.92.6+1.11.15+1.20.1.jar
URL: https://cdn.modrinth.com/data/Aqlf1Shp/versions/g0MxcWXy/fabric-api-0.92.6%2B1.11.15%2B1.20.1.jar
SHA-512: da1e59fa754edb24d8a3b6023ef648d6431a8297a9e873d18bfe866aca9384f491af1b438c2c4b75dbf9bd4b9a11daf717a8d1469e9efaed145e5c53f9cbcf37
SHA-1: a37689ff8da8a32f82304ea4a1011873bb4c7eca
```

选定 FFAPI 中模块为 FRAPI **3.2.2+cf68abbe77**、Indigo **1.5.3+b5b2da4177**、Rendering Fluids **3.0.29+4ac5e37a77**。主 FFAPI 的 Forge 元数据声明 Minecraft `[1.20.1,1.21)`、Forge `[47.1.3,)`；项目目前的 Forge 47.4.10 在该范围内。这只确认元数据匹配，不代替依赖解析和启动验证。

## 3. Fabric / Connector 加载候选清单

下表穷尽本次元数据扫描发现的顶层 Fabric 元数据候选。F 表示该 jar 同时含 Forge 元数据，不能据 Fabric 文件直接认定会经 Connector 加载。全部候选均未命中上述真实 FRAPI 能力的直接引用；该判断不包括另外单列的 Forge 模组 Constancy。

| jar / Fabric ID | 元数据版本 | 加载归类 | 本次 FRAPI 与 getQuads 结论 |
|---|---|---|---|
| [AmbientSounds](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/AmbientSounds_FORGE_v6.3.8_mc1.20.1.jar>) / ambientsounds | Fabric 元数据 6.3.6，文件名 6.3.8 | F；Forge 发行包，元数据版本不同 | 无指定 FRAPI 引用；不属于需要 emission 保真回退的模型证据 |
| [AsyncParticles](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/AsyncParticles-20.1.4.6-1.20.1.jar>) / asyncparticles | 20.1.4.6 | F；双平台代码，含 Fabric 入口 | 无指定 FRAPI 引用；粒子自身线程兼容不在本报告范围 |
| [BadOptimizations](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/BadOptimizations-2.4.1-1.20.1.jar>) / badoptimizations | 2.4.1 | F | 无指定 FRAPI 引用 |
| [Bountiful Fares Fabric 包](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/bountifulfares-1.21.1-2.0.5.jar>) / bountifulfares | 2.0.5 | 无 Forge 元数据；要求 Minecraft ~1.21、Java >=21 | 不兼容本次 1.20.1 目标；无指定 FRAPI 引用，不应作为可用 Connector 支持对象 |
| [Collective](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/collective-1.20.1-8.40.jar>) / collective | 8.40 | F | 无指定 FRAPI 引用 |
| [Festive Delight](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/festive_delight-2.0.0-forge-1.20.1.jar>) / festive_delight | Fabric 元数据 1.3.0，文件名 2.0.0 | F；Forge 发行包 | 无指定 FRAPI 引用 |
| [Footprint Particle](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/footprintparticle-0.5.4b-mc1.20(.1).jar>) / footprintparticle | 0.5.4b-mc1.20(.1) | F | 无指定 FRAPI 引用 |

嵌套 Fabric 元数据候选另外有 AsyncParticles 的 MixinSquared、BadOptimizations 的 MixinExtras、Bountiful Fares 的 Terraform Wood API 11.0.0，以及 ResourcefulLib 的 bytecodecs 1.0.2 / yabn 1.0.3。这些均未出现本次目标 FRAPI 使用证据，不能把库的 Fabric 元数据当作需要 Connector 的游戏内容清单。

两个不含 Forge 元数据的顶层 jar 是上述 Bountiful Fares 与 KotlinForForge；后者是加载语言支持，不能按缺少 mods.toml 判成 Fabric 游戏模组。目录另有 [BountifulFares Forge Bridge](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/bountifulfares-forge-bridge-1.20.1-1.3.0.jar>)，声明同一 `bountifulfares` ID、版本 1.3.0-1.20.1。没有启动或修改该组合，不能判断实际去重/拒载结果；它不使 1.21 Fabric jar 自动兼容。

用户已说明删除 Connector 与顶层 FFAPI，本次没有发现兼容目标的纯 Fabric 内容模组可被确认正由 Connector 加载。**但下节的 Forge 内容确实使用 FRAPI，这与是否存在 Connector 是两个问题。**

## 4. 真正 FRAPI 使用者、提供方及误报排除

| 对象 | emitBlockQuads | emitItemQuads | RenderMaterial / BlendMode | RendererAccess | 流体 handler | getQuads 回退 |
|---|---|---|---|---|---|---|
| [Constancy 0.1.1 Forge](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/constancy-unofficial-0.1.1-1.20.1.forge.jar>) | 确认 override 与真实调用 | 确认 override 与真实调用 | 确认发光、禁 diffuse、AO FALSE、各 BlendMode | 确认 getRenderer → meshBuilder | 未发现 | 只保留 wrapped 基础模型，不能保留 CTM/发光/额外 overlay |
| [TxnI Lib 1.0.24](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/txnilib-forge-1.0.24-1.20.1.jar>) | 命中位于内嵌 FFAPI | 同左 | API / Indigo 实现定义 | 提供方代码 | FFAPI 定义与默认调用 | 不能据内嵌 API 判定本体依赖 emission |
| [Embeddium 0.3.31](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/embeddium-0.3.31+mc1.20.1.jar>) | FRAPI 适配消费者 | 无本次直接证据 | 由 Indigo 上下文处理 | 不等于替换 renderer | 未发现 | 识别 isVanillaAdapter；非 vanilla 模型走 IndigoBlockRenderContext |
| [Storage Drawers 12.15.1](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/StorageDrawers-forge-1.20.1-12.15.1.jar>) | 未发现真实 FRAPI 引用 | 仅自有同名方法 | 未发现 | 未发现 | 未发现 | 已核实 Supplier/BiConsumer 自有接口从 getQuads 调用，非 Fabric RenderContext |
| [FerriteCore 6.0.1](<D:/Newtrabkl/7-zip/29-jar/Release 2.6.15/.minecraft/versions/机械动力升级测试/mods/ferritecore-6.0.1-forge.jar>) | 仅兼容注入目标方法名命中 | 未发现 | 未发现 | 未发现 | 未发现 | 本次命中类实际是同步 Map 缓存操作，非 emission 生产者 |

除这些命中对象与其嵌套 API 外，扫描的其他 class 未出现目标引用。特别是，**没有发现内容模组调用真实 FluidRenderHandlerRegistry 的证据**；不能因 FFAPI 自己的接口定义和默认实现命中，就给内容模组打上流体扩展标签。

### 4.1 Constancy 的调用级证据

以下是精确 class、方法与 JVM Code 字节偏移，可通过同一 jar 的 `javap -c -p` 复核，不是 Java 源码行号：

- `me.pepperbell.continuity.client.model.CtmBakedModel.emitBlockQuads`：偏移 82 调用 `RenderContext.pushTransform`；95 委托 `ForwardingBakedModel.emitBlockQuads`；100 `popTransform`；112 `getEmitter`，117 将 ProcessingContext 的额外 quad 输出。
- `EmissiveBakedModel.emitBlockQuads`：133 pushTransform；146 委托 block emission；151 popTransform；166 MeshBuilder.build；178 Mesh.outputTo。
- `EmissiveBakedModel.emitItemQuads`：100 pushTransform；109 委托 item emission；113 popTransform；128 build；139 outputTo。
- `EmissiveBakedModel.<clinit>`：46 MaterialFinder.emissive(true)，52 disableDiffuse(true)，60 ambientOcclusion(TriState.FALSE)，67 blendMode，72 find。该材质语义不能靠基础 getQuads 推导。
- `ModelObjectsContainer.<init>`：49 读取 RendererAccess.INSTANCE；52 getRenderer；57 meshBuilder。`ProcessingContextImpl.<init>` 同样在 30/35 调用 getRenderer/meshBuilder。
- `CtmBakedModel` 和 `EmissiveBakedModel` 继承真实 `net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel`，没有定义等价的处理后 getQuads。下载 FFAPI 中 ForwardingBakedModel 的普通 getQuads 与 Forge 五参数 getQuads 都仅委托 wrapped（分别偏移 7、11）。

因此 getQuads 回退通常能留下基础方块形状，但没有执行连接纹理变换、发光附加面、overlay 材质；不应宣称功能正常。效果是否实际可见还取决于 Constancy 开关及资源包是否包含对应规则。

### 4.2 顶层删除后仍存在的模块

Constancy 的 JarJar 元数据声明以下坐标，都是 Forge 形式的 FFAPI 模块，不需要先由 Connector 转换才能存在：

```text
dev.su5ed.sinytra.fabric-api:fabric-api-base:0.4.32+ef105b4977
 dev.su5ed.sinytra.fabric-api:fabric-renderer-api-v1:3.2.2+cf68abbe77
 dev.su5ed.sinytra.fabric-api:fabric-renderer-indigo:1.5.3+b5b2da4177
```

TxnI Lib 则通过 JarJar 声明 `dev.su5ed.sinytra.fabric-api:fabric-api:0.92.2+1.11.12+1.20.1`，其中含 FRAPI 3.2.1、Indigo 1.5.2、Rendering Fluids 3.0.28。此次下载的顶层 FFAPI 带 FRAPI 3.2.2/Indigo 1.5.3。

### 4.3 无 Connector 时 Constancy 内嵌 Indigo 的注册链

这不是 Fabric loader entrypoint 的推测，而是内嵌 Forge 模块有独立启动入口：

1. Constancy 的 `META-INF/jarjar/metadata.json` 声明 Forge 形式的 FRAPI、Indigo 和 API Base 依赖，Forge 的 JarJar 依赖发现机制可发现这些模块。
2. 内嵌 Indigo 的 `META-INF/mods.toml` 声明 `modLoader=javafml`、`modId=fabric_renderer_indigo`，其 manifest 声明 Indigo mixin 配置；无需 Connector 把它从 Fabric jar 转成 Forge mod。
3. 内嵌 `net.fabricmc.fabric.impl.client.indigo.IndigoMod` 带 `@Mod("fabric_renderer_indigo")`。公开源码构造器检查 `FMLLoader.getDist()==Dist.CLIENT` 后调用 `Indigo.onInitializeClient()`；本地 Constancy 内嵌 class 的注解及该方法引用也已核对。
4. Indigo 初始化再检查 `shouldApplyIndigo()`，允许时执行 `RendererAccess.INSTANCE.registerRenderer(IndigoRenderer.INSTANCE)`。因此 Connector 缺席不阻止这条 Forge 注册链；其他 renderer 的元数据仍可阻止 Indigo 自身注册。

### 4.4 最新 FFAPI 与内嵌旧模块的去重：能证明和不能证明的内容

**静态能证明**：Constancy 声明的 API/Indigo artifactVersion 分别是 3.2.2/1.5.3；TxnI 的旧 FFAPI 中相应版本是 3.2.1/1.5.2；模块使用同一 `dev.su5ed.sinytra.fabric-api` group/artifact 身份及开放上限版本范围，新版满足较旧声明的下限。此次下载最新 FFAPI 的模块版本与 Constancy 一致。存在按坐标/范围选择兼容版本的条件，不应把物理归档中的每份类都算作活动提供方。

**静态不能证明**：当前实际选中了哪个物理 jar、哪一份 nested module 的加载来源、Forge 是否因其他未纳入条件报依赖解析问题、Indigo 是否注册成功，以及 activeRenderer 最终类名。本次未运行依赖解析或游戏，下载也未安装进整合包；因此不把“通常 JarJar 会去重”写成已经验证的运行结论。后续验收需记录 Forge 选中模块及来源、`RendererAccess.hasRenderer/getRenderer` 和实际 renderer 类，不能仅看模组 ID。


## 5. 谁提供 Renderer，谁真正消费 emission

### 5.1 FFAPI / Connector 的职责

真实 FFAPI 的 Renderer 接口提供 `meshBuilder`、`materialFinder`、材质注册查询；不以“GPU 直接绘制接口”为职责。RendererAccessImpl 只有一个 activeRenderer，第二次注册会抛 `UnsupportedOperationException`。Indigo 在 `shouldApplyIndigo()` 为真时将 IndigoRenderer.INSTANCE 注册到 RendererAccess。

IndigoMixinConfigPlugin 检查 Forge mod properties：`fabric-renderer-api-v1:contains_renderer` 存在时禁用 Indigo；`fabric-renderer-indigo:force_compatibility` 存在时启用兼容模式。**模组文件存在与 renderer 已注册不是同一个事实。** 本仓库资源元数据未发现这两个键。

这些规则既由公开源码支持，也由此次下载的 FFAPI 字节码核对：`Indigo.onInitializeClient` 偏移 32/35/38 读取 RendererAccess/IndigoRenderer 并执行 registerRenderer；RendererAccessImpl.registerRenderer 在 activeRenderer 非空分支构造异常。

Connector 负责 Fabric 模组发现、转换与加载以及 Forge 互操作，不替代 FFAPI 的 mesh/material renderer。其下载包把实际 mod 代码放在嵌套 Connector mod jar；不能仅扫描顶层 class 就断言它没有流体桥。

### 5.2 OpenGL 与 Vulkan 模式

| 场景 | Renderer 提供方预期 | emission 实际消费路径与限制 |
|---|---|---|
| OpenGL，普通 Forge 渲染器 + FFAPI | Indigo，除非其他 renderer 元数据禁用它 | FFAPI 的原版区块、方块、物品 mixin；VulkanForge 的 renderer config 在 OpenGL 下全跳过 |
| OpenGL，Embeddium 0.3.31 + Indigo | 仍可由 Indigo 提供 mesh/material | Embeddium 的 FRAPIModelUtils 识别 !isVanillaAdapter；IndigoBlockRenderContext 继承真实 Indigo BlockRenderContext，用 MethodHandle 兼容 Fabric/FFAPI 的 render 签名，再 flush 到 Embeddium 构建缓冲。不是“Embeddium 存在就没有 FRAPI” |
| Vulkan，当前仓库 + Indigo | Indigo 仍可能注册；本地 VulkanModRenderer 并未注册到真实 RendererAccess | Vulkan 自有地形 BlockRenderer 只识别本地 BlockStateModel，否则 getQuads；绕过原版 Indigo 区块重建钩子。物品则因本仓库跳过 ItemRendererM，真实 Indigo ItemRendererMixin 仍可能处理 !isVanillaAdapter。不能把物品与地形的支持程度混为一谈 |
| 任一模式，另一个 renderer 声明 contains_renderer | Indigo 不注册 | 必须核对真正 activeRenderer；仅检测 fabric_renderer_indigo 模组 ID 不足以证明 Indigo 正在提供服务 |

本仓库依据：[MixinPlugin:42](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/mixin/MixinPlugin.java:42>) 在 OpenGL 直接退出，且 shouldApplyMixin 返回 false；[MixinPlugin:101](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/mixin/MixinPlugin.java:101>) 检测到 Indigo 就跳过整个 ItemRendererM；[OpenGlOnlyMixinGate:9](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/integration/OpenGlOnlyMixinGate.java:9>) 的禁用前缀为 Iris/相关 OpenGL 模组，并不屏蔽 Indigo；[BlockRenderer:81](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/render/chunk/build/renderer/BlockRenderer.java:81>) 的模型分流仍是本地接口与 Forge 回退。

**原审查与本次修复状态分开记录**：任务 13 原审查时 GUI 边界位于受 Indigo 门控的 ItemRendererM 内，因而会一起跳过。本次任务 13B 已在当前工作区拆出 [GuiItemRenderBoundaryM:16](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/mixin/render/GuiItemRenderBoundaryM.java:16>)，用独立 WrapMethod 包围 GUI ItemRenderer 调用，并已在 [Mixin 配置:93](<D:/document/dev/GitHub/VulkanForge/src/main/resources/vulkanmod.mixins.json:93>) 注册。当前 Indigo 门控只匹配 FRAPI ItemRendererM，不匹配这个独立边界；因此“GUI 边界随 ItemRendererM 一起跳过”不再作为当前未修缺陷列出。此处核实的是源码拆分与注册，不代表本任务完成了运行注入验证；13A 的完整状态机验证由主任务执行。独立 GUI 边界本身不会让真实地形 emission 自动接通。

无 Connector 的 Forge 入口源码另见 [IndigoMod](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-indigo/src/client/java/net/fabricmc/fabric/impl/client/indigo/IndigoMod.java)，与本地 Constancy 内嵌 class 的入口身份/调用引用交叉核对。

### 5.3 流体：已有间接桥，不等于完整支持

Connector 下载 jar 的 `FluidHandlerCompat.initFabricFluidTypes` 偏移 90/94 查询真实 FluidRenderHandlerRegistry，随后构造 FabricFluidType。其匿名 IClientFluidTypeExtensions 实现：

- `getSprites` 偏移 19 调用真实 handler.getFluidSprites；still/flow/overlay 方法取对应 sprite 的资源位置。
- 两个 `getTintColor` 重载调用真实 handler.getFluidColor，世界相关重载转入 getter/pos/state。
- 桥为 Connector 识别的流体所属模组建立；并非所有 Forge 模组注册的任意 Fabric handler 都会被这层自动覆盖。
- 该类没有把真实 handler 的自定义 renderFluid 几何回调转为 Forge 绘制。默认纹理查询还使用 null world/pos，不能宣称完全保留世界相关 sprite 选择。

VulkanForge 的 [FluidRenderer:70](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/render/chunk/build/renderer/FluidRenderer.java:70>) 查本地表、尝试水/熔岩回退，再到 Forge handler；[FluidRenderer:110](<D:/document/dev/GitHub/VulkanForge/src/main/java/net/vulkanmod/render/chunk/build/renderer/FluidRenderer.java:110>) 通过 IClientFluidTypeExtensions 取纹理、颜色。因此 **Connector 的间接桥可能被现有 Vulkan 路径利用**，需运行确认初始化时序、handler 是否存在、资源重载及空上下文行为。自定义几何仍不能据此判定已支持。

## 6. 桥接方案与取舍

### 方案 A：保留 Indigo 提供方，适配真实 FRAPI 消费上下文（建议先做）

范围锁定 Minecraft 1.20.1 / Forge 47.x 的 FFAPI 0.92.6+1.11.15，FRAPI 3.2.2、Indigo 1.5.3。对整合包遗留 FRAPI 3.2.1/Indigo 1.5.2 单独跑兼容矩阵；未验证前不承诺所有 3.x，尤其不兼容 1.21/新版 submit-node API。

1. 建立可选兼容模块，在无 FFAPI 时不提前链接其 class；记录实际 renderer 类、API/Indigo 模块版本、模型是否 vanilla adapter。OpenGL 继续使用 FFAPI/Embeddium 原路径。
2. Vulkan 地形入口识别真实 FabricBakedModel 的 `isVanillaAdapter`。非 adapter 执行真实 emitBlockQuads，提供 RenderContext、QuadEmitter、transform 栈、baked-model fallback、ModelData 和 RenderLayer 上下文，保持随机 seed/剔除语义。
3. 真实 quad 在 emission/transform 完成后按公开 API 读取属性，复制到本地 quad，不强转 Indigo 内部编码数组或假定两边二进制布局相同；mesh.outputTo、废弃 fallbackConsumer/bakedModelConsumer 也需覆盖。
4. 明确映射 DEFAULT/SOLID/CUTOUT/CUTOUT_MIPPED/TRANSLUCENT、emissive、disableDiffuse、ambientOcclusion TriState、disableColorIndex、glint；最后接现有 CPU 光照和 terrain builder。transform 顺序按后进先出，拒绝的 quad 不再送后续 transform，异常时清栈与上下文。
5. 非地形方块补真实 emission 消费入口；物品优先保留 Indigo ItemRenderContext，外部仅加任务 13A/13B 状态边界，防止一个模型被两条管线重复输出。确实绕过 Indigo 的物品入口另做定向适配。
6. 首期只验证默认流体纹理/颜色间接桥；没有内容模组使用证据的任意自定义流体几何暂缓，输出一次明确能力日志，不无声承诺完全兼容。

优点是保留现成 mesh/material factory 与注册时序，首期聚焦已证明的 Constancy 需求。风险在 transform/fallback 契约、Forge ModelData 与层传递、cull/AO/透明排序和线程复用；仅实现“把 getQuads 重新包装一遍”不能满足 Constancy。

### 方案 B：注册 VulkanForge 为 FFAPI 唯一 Renderer（后续备选）

需要实现真实 Renderer、MeshBuilder/Mesh、所有 quad 与 material 接口及材质注册；以 contains_renderer 元数据/兼容插件在正确阶段禁用 Indigo，并在资源烘焙前注册。本地现有 Renderer 接口与真实 Renderer 方法集不同，不能直接注册本地单例。

必须保留 OpenGL 下 Indigo，确保 contains_renderer 不会静态地使两种模式都失去提供方；处理第三方 renderer 的独占注册冲突。替换 provider 也不会自动接通地形/物品调用，方案 A 的消费入口仍然需要实现。

优点是长期减少对 Indigo 提供方的依赖、统一 CPU mesh；缺点是增加大量契约面和初始化风险。对当前仅确认的 Constancy 需求，收益不足以覆盖首期成本，不建议立即走此路线。

## 7. 首期能力、退化和预计工作量

| 能力 | 首期建议 | 未支持时应明确的退化 |
|---|---|---|
| Constancy block emission / transform / extra mesh | 必做 | 基础 getQuads 可能显示，但 CTM、overlay 和发光面丢失 |
| RenderMaterial、BlendMode、AO / diffuse / tint / emissive | 必做 | 层错误、发光仍受暗化、颜色或剔除异常；不能标“已支持 emission” |
| item emission | 保留 Indigo 实现，验证 GUI/世界物品与 foil | 仅基础模型可见，发光物品附加面可能丢失；独立 GUI 边界不补几何 |
| RendererAccess | 保持真实 Indigo 单一提供方，增加运行诊断 | renderer=null 时不得继续空指针；明确拒绝依赖能力的模型 |
| 默认 FluidRenderHandler 纹理/颜色 | 先验证 Connector→Forge 间接桥 | 允许记录原因后退回默认水/熔岩，不能声称自定义视觉完整 |
| 自定义 fluid render 几何 | 暂缓，待实际使用者出现 | 使用默认形状；无法保留自定义几何须说明 |
| 1.21 Fabric 包 / 新 FRAPI | 不支持本任务目标 | 版本不兼容，应使用对应 1.20.1 版本；不做二进制“强制兼容” |
| 自定义任意 RenderType / shader pack | 暂不扩张承诺 | 固定支持的层映射之外报告不支持；不借此启动 GPU 迁移或 Oculus 光影支持 |

估算为熟悉当前渲染器的一名开发者的工程日，包含实现和回归，非承诺工期：

- 方案 A：可选加载与版本诊断 1–2 日；真实 quad/transform/fallback/material 上下文和地形消费 4–7 日；非地形入口与物品协同 2–4 日；Constancy、资源重载、透明层、并行构建和双后端回归 3–5 日。合计约 **10–18 工程日**，风险中高。
- 默认流体间接桥验证约 1–2 日；若后续确需任意自定义流体几何，再估 **3–6 日**，取决于与 terrain builder/VertexConsumer 的适配。
- 方案 B：在方案 A 消费入口基础上，真实 Renderer/mesh/material 实现与 provider 生命周期再增加约 **8–15 日**，总计约 **18–33 日**，风险高。

这些估算不包含修复整合包其他独立模组兼容问题，不包含 GPU API 迁移、Embeddium 开关健壮性或为错误游戏版本模组做移植。

## 8. 建议验收矩阵（本次未执行）

1. 日志一次性输出实际 FRAPI/Indigo 版本、RendererAccess active renderer 类名、选中后端；区分“模块存在”“Indigo 注册”和“模型 emission 被调用”。
2. 同一世界、同一资源包、同一视角比较 OpenGL+Indigo、OpenGL+Embeddium、Vulkan 三种组合。资源包必须实际包含 CTM、overlay、emissive 与自定义 layer 规则，否则看不出退化。
3. 对 Constancy 的 CtmBakedModel、EmissiveBakedModel 分别计数 block/item emission 与输出 quad，验证 getQuads 回退时计数不被误报为完整支持。
4. 覆盖 opaque/cutout/cutout_mipped/translucent、发光面、AO FALSE、tint 禁用、手持与 GUI 附魔；执行资源包重载和区块并行重建。
5. 无 FFAPI、仅 Constancy 内嵌模块、仅 TxnI 内嵌 FFAPI、增加最新顶层 FFAPI 四种依赖组合，记录 Forge 实际选中模块来源；不能仅按物理 jar 推断注册次数。
6. 若测试 Connector 流体，使用兼容 1.20.1 的真实 handler 模组，核对 registry 注册时间、纹理/颜色、world/pos 依赖和资源重载；单独标明自定义几何是否调用。
7. 本报告的 1.21 Bountiful Fares 不作为 1.20.1 成功用例；不更改或安装到用户整合包来“试运行”。

## 9. 可复核身份及来源

关键整合包 jar 的 SHA-256（对应本次磁盘快照，防止修改版与上游发行包混淆）：

```text
constancy-unofficial-0.1.1-1.20.1.forge.jar
5de7bcb1533dc05a10f61dae87100154bc3e2fc20a9892a198a3926dbe8ec8d0
txnilib-forge-1.0.24-1.20.1.jar
71ca69345ef763903213e0b0db3c9c07d2a090ad311d1de66c31798a813a9d0e
bountifulfares-1.21.1-2.0.5.jar
5a614b4463bf07e4fd9e1b58ceba75aeafafbd51fc80d16f1e65ddad3a592d27
bountifulfares-forge-bridge-1.20.1-1.3.0.jar
f82c1b8c76a44b2da25e4a7fdf2d1752932e0abc2ea6dd3689d0993ec14fbd70
StorageDrawers-forge-1.20.1-12.15.1.jar
5b9fc30a0c7988292bf169ce4a1379f304c97cda3fc7a226d98c2faeac0c07b8
embeddium-0.3.31+mc1.20.1.jar
eed3d1325f2acc2fd4e69bb495e5ccb91d962126ac5330f0582ebc2a3daf47fb
```

公开源码参考固定 FFAPI commit `f5fd869edf4befbf813614de49873abccf057229`；源码使用开发映射名，与发行 jar 的 Forge/SRG 名称不同，关键注册、委托和流体行为已另核下载字节码。源码不是整合包当前已执行的证据。

- [Indigo 初始化与注册](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-indigo/src/client/java/net/fabricmc/fabric/impl/client/indigo/Indigo.java)
- [IndigoMixinConfigPlugin 提供方选择](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-indigo/src/client/java/net/fabricmc/fabric/impl/client/indigo/IndigoMixinConfigPlugin.java)
- [RendererAccessImpl 独占注册](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-api-v1/src/client/java/net/fabricmc/fabric/impl/renderer/RendererAccessImpl.java)
- [真实 Renderer 方法集](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-api-v1/src/client/java/net/fabricmc/fabric/api/renderer/v1/Renderer.java)
- [RenderContext 的 transform、fallback、ModelData/RenderLayer 契约](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-api-v1/src/client/java/net/fabricmc/fabric/api/renderer/v1/render/RenderContext.java)
- [ForwardingBakedModel 的 getQuads 委托](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-api-v1/src/client/java/net/fabricmc/fabric/api/renderer/v1/model/ForwardingBakedModel.java)
- [Indigo 物品 emission 注入](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-indigo/src/client/java/net/fabricmc/fabric/mixin/client/indigo/renderer/ItemRendererMixin.java)
- [Indigo 原版区块 emission 注入](https://github.com/Sinytra/ForgifiedFabricAPI/blob/f5fd869edf4befbf813614de49873abccf057229/fabric-renderer-indigo/src/client/java/net/fabricmc/fabric/mixin/client/indigo/renderer/ChunkBuilderBuiltChunkRebuildTaskMixin.java)
- [Connector FluidHandlerCompat](https://github.com/Sinytra/Connector/blob/7f68ac02291fde986119a3f5cab85436bed5c350/src/mod/java/org/sinytra/connector/mod/compat/FluidHandlerCompat.java)；当前分支源码与 beta.49 的相关调用分别核对，未假定整个 commit 等于发行包。

最终建议：先完成任务 13A/13B；随后以 **Constancy 的真实 CTM/发光资源包用例**推动有限 FRAPI 消费适配，而不是以“能显示 getQuads”作为验收。Connector 和 FFAPI 下载仅为调研材料；本任务未改变任何实际运行环境。
