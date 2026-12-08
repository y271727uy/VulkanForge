import json,pathlib,collections,zipfile,io,subprocess
D=pathlib.Path(__file__).parent
s=json.loads((D/'scan.json').read_text(encoding='utf-8')); root=pathlib.Path(s['root'])
by=collections.defaultdict(list)
for r in s['records']: by[r['outer']].append(r)
prefer=['glDispatchCompute','glDrawElementsInstanced','glDrawArraysInstanced','glDrawElements','glReadPixels','glScissor','glLogicOp','glCreateShader','glCreateProgram','glBindFramebuffer','glBindBuffer','glGenTextures','glEnableVertexAttribArray','glEnable']
summary=[]; verification=[]
for outer,rr in by.items():
 hit=[r for r in rr if r['hits']]
 if not hit: continue
 allhits=[(r,h) for r in hit for h in r['hits'] if h['kind']=='invoke' and h['target'].split('.')[-1].startswith(('gl','ngl'))]
 r,h=min(allhits,key=lambda x:prefer.index(x[1]['target'].split('.')[-1]) if x[1]['target'].split('.')[-1] in prefer else 999)
 proofdir=D/'javap'; proofdir.mkdir(exist_ok=True)
 data=(root/'mods'/outer).read_bytes()
 for inner in r['chain'].split('!/')[1:]:
  with zipfile.ZipFile(io.BytesIO(data)) as z: data=z.read(inner)
 with zipfile.ZipFile(io.BytesIO(data)) as z: cb=z.read(h['class']+'.class')
 cl=proofdir/(str(len(summary)+1)+'.class'); cl.write_bytes(cb)
 proof=proofdir/(str(len(summary)+1)+'.txt')
 with proof.open('w',encoding='utf-8') as f: p=subprocess.run([r'D:\java\jdk17\bin\javap.exe','-c','-p',str(cl)],stdout=f,stderr=subprocess.STDOUT)
 text=proof.read_text(encoding='utf-8',errors='replace')
 token=h['target']+':'+h['descriptor']; passed=p.returncode==0 and token in text
 verification.append({'outer':outer,'passed':passed,'exit':p.returncode,'target':token,'proof':str(proof)})
 entry={'outer':outer,'mods':rr[0]['mods'],'calls':sum(len(r['hits']) for r in hit),'hit_classes':len(set((r['chain'],h['class']) for r in hit for h in r['hits'])),'archives':[{'chain':r['chain'],'calls':len(r['hits'])} for r in hit],'example':h,'proof':str(proof),'verified':passed}
 summary.append(entry)
brief={'top_level_jars':s['top_level_jars'],'counts':s['counts'],'errors':s['errors'],'reflection_hints':s['reflection_hints'],'disabled':s['disabled'],'conflicts':summary,'verification':verification}
(D/'summary.json').write_text(json.dumps(brief,ensure_ascii=False,indent=2),encoding='utf-8')
lines=[f"{i+1}. {e['outer']} | {e['calls']} calls / {e['hit_classes']} classes | javap={e['verified']}\n  {e['example']['class']}#{e['example']['method']} @ {e['example']['offset']} -> {e['example']['target']}{e['example']['descriptor']}\n  archives: "+'; '.join(a['chain'] for a in e['archives']) for i,e in enumerate(summary)]
(D/'summary.txt').write_text('\n'.join(lines)+'\n\nREFLECTION HINTS\n'+json.dumps(s['reflection_hints'],ensure_ascii=False,indent=2)+'\nDISABLED\n'+'\n'.join(s['disabled']),encoding='utf-8')
print('javap checked',len(verification),'passed',sum(v['passed'] for v in verification)); print('failed',[v for v in verification if not v['passed']])
