import json,pathlib,collections
D=pathlib.Path(__file__).parent
s=json.loads((D/'scan.json').read_text(encoding='utf-8')); brief=json.loads((D/'summary.json').read_text(encoding='utf-8'))
root=pathlib.Path(s['root'])
external=[r for r in brief['conflicts'] if not r['outer'].startswith('VulkanMod_')]
assert len(external)==23 and len(brief['verification'])==24 and all(v['passed'] for v in brief['verification']) and not s['errors']
names=['Accelerated Rendering 1.0.14 alpha','AsyncParticles 20.1.4.6','机械动力 Create 6.0.8（内嵌 Flywheel、Ponder）','Embeddium 0.3.31','EntityCulling 1.11.3（内嵌 TRender）','FancyMenu 3.9.12','Farmer\'s Ranch Mixin Core / FRMC 1.0.0','FTB Library 2001.2.13','GuideME 20.1.15','ImmediatelyFast 1.5.5','Lava Fishing 1.2.1','LDLib 1.0.52.a','Library Ferret 4.0.0','Modern UI 3.12.0.1','Oculus Flywheel Compat 2.0.3','Oculus 1.8.0','Photon 1.1.17（另内嵌 LDLib）','SDM Core 2001.3.0（另内嵌 ImGui）','3D Skin Layers 1.11.3（内嵌 TRender）','Stellar View 0.5.3','WATUT 1.2.3','Xaero 小地图 26.6.0','Xaero 世界地图 1.47.0']
for r,n in zip(external,names):r['label']=n
lines=['# 机械动力升级测试：裸 OpenGL 调用冲突审计','',f"扫描时间：{s['time']}（主机本地时间）。",'',f"扫描对象：[实例目录](<{root.as_posix()}>/)。",'', '**结论：按“涉及裸 GL 调用即冲突”的规则，当前 271 个启用 JAR 中，23 个第三方模组 JAR 判定为冲突；VulkanMod 本体另列。**','', '扫描了 484 个归档（含内嵌 JAR）、101,371 个 Java 类，归档与类解析错误为 0。12 个 `.disabled` 文件未扫描其内容、不计入启用冲突数。每个命中对象均选一条实际 GL 调用用 JDK 17 javap 独立反汇编核对，共 24/24 通过。','', '## 判定方式','', '读取 Java class 常量池、Code 指令和 BootstrapMethods，检查直接调用 LWJGL OpenGL/OpenGL ES 的指令和 GL 方法句柄，同时记录上下文辅助 API。下表每个第三方模组均有实际 gl* 调用证据；不是仅凭类名、常量或字符串判定。即使相关功能可选、默认关闭，或 VulkanMod 有重定向/回退，仍按用户规则判为冲突。','', '这是静态冲突筛选，不代表 23 项都已启动实测崩溃。递归扫描的内嵌库按存在即计入，不模拟 Forge Jar-in-Jar 版本选择；例如 Photon 的旧 LDLib 在运行时可能由独立新版替代。多版本归档中的类也均计入。任意 JNI、本地 DLL 内部、动态拼接的反射调用，不能凭 Java 字节码扫描保证穷尽。未命中仅表示本次未发现直接接口调用，不能保证完整 Vulkan 兼容。','', '## 冲突名单','', '| # | 模组 / 实际版本 | 实际 JAR | 代表证据 |','|---:|---|---|---|']
for i,e in enumerate(external,1):
 h=e['example']; cl=h['class'].split('/')[-1]; method=h['method'].split('(')[0]; target=h['target'].split('/')[-1]
 link=(root/'mods'/e['outer']).as_posix()
 lines.append(f"| {i} | {e['label']} | [{e['outer']}](<{link}>) | `{cl}.{method}` → `{target}` |")
lines += ['', '## 需要注意的归属','', '- Create：顶层本体未检出直接调用，内嵌 Flywheel 1.0.5 和 Ponder 1.0.91 均命中，整体按冲突处理。','- EntityCulling、3D Skin Layers：裸 GL 来自两者打包的 TRender 1.0.17，涉及界面裁剪，不应描述成实体遮挡算法或皮肤几何本身必然使用裸 GL。','- GuideME：除了 SiteExporter 的导出功能，DocumentScreen.renderHoverOutline 也有 glLogicOp/glEnable 调用，不能仅归为离线导出风险。','- Photon：本体粒子计算着色器即已命中，此外内嵌 LDLib 1.0.42；独立 LDLib 是 1.0.52.a。','- SDM Core：本体 ImGuiExtension 和内嵌 imgui-java-lwjgl3 1.88.0 均命中。','- Xaero 两个地图：各自本体和内嵌 XaeroLib 1.7.3 均命中。','', '## 间接依赖与渲染器本体','', 'Chloride 1.8.1、Flerovium 1.2.19 自身在本次扫描中未命中直接 GL 调用，但其 mods.toml 分别声明强制依赖 Embeddium [0,) 和 [0.3.25,)；排除 Embeddium 时也需处理这两个附属模组。它们没有计入上面的 23 项。','', 'VulkanMod Forge 0.8 本体也命中 GL 调用，包括 OpenGL 后端及 Forge 启动画面桥接。外层 all.jar 还含一份内层主 JAR，扫描时两份均被读取。本体不计入第三方冲突数；仅凭这些调用不能判定 Vulkan 路径实际执行了它们。','', '## 每项代表调用的完整证据','']
for i,e in enumerate(external,1):
 h=e['example']; proof=pathlib.Path(e['proof']).as_posix(); raw=sum(1 for r in s['records'] if r['outer']==e['outer'] for x in r['hits'] if x['target'].split('.')[-1].startswith(('gl','ngl','wgl','egl')))
 lines += [f"### {i}. {e['label']}",'',f"实际 GL 函数调用/句柄记录数：{raw}；含辅助 API 的 GL 相关记录数：{e['calls']}；命中类数：{e['hit_classes']}（按归档路径区分）。",'', '```text', 'Class: '+h['class'], 'Method: '+h['method'], 'Bytecode offset: '+str(h['offset']), 'Target: '+h['target']+h['descriptor'], '```','',f"[JDK javap 反汇编证据](<{proof}>)（已核对目标方法签名）。",'', '命中归档：','']
 for a in e['archives']: lines.append('- `'+a['chain']+'`')
 lines.append('')
lines += ['## 机器可读证据及范围','', '[完整扫描 JSON](<scan.json>) 保存所有归档、模组元数据、实际调用类/方法/偏移/目标、错误及反射线索。[汇总 JSON](<summary.json>) 保存按顶层 JAR 归属的命中和独立验证结果。','', '本次唯一的“有 GL 引用且反射调用但无直接 GL 调用”线索来自 VulkanMod 内层 JAR 的 CreateDynamicObjectContract；未发现需另列第三方确定冲突的新对象。这类线索不等于已证实执行裸 GL。','', '所有操作仅读取实例，没有删除、移动、禁用、替换任何模组，没有启动游戏或下载依赖。']
(D/'裸GL冲突审计.md').write_text('\n'.join(lines)+'\n',encoding='utf-8')
(D/'conflicts.json').write_text(json.dumps(external,ensure_ascii=False,indent=2),encoding='utf-8')
print('Report generated:',len(external),'third-party JARs; verified:',len(brief['verification']))
