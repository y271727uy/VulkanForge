import io, json, struct, zipfile, pathlib, collections, datetime, tomllib
ROOT=pathlib.Path(r'D:\Newtrabkl\7-zip\29-jar\Release 2.6.15\.minecraft\versions\机械动力升级测试')
OUT=pathlib.Path(__file__).parent
class Reader:
 def __init__(self,b): self.b=b; self.p=0
 def take(self,n): v=self.b[self.p:self.p+n]; self.p+=n; return v
 def u1(self): return self.take(1)[0]
 def u2(self): return struct.unpack('>H',self.take(2))[0]
 def u4(self): return struct.unpack('>I',self.take(4))[0]
def parse(b):
 r=Reader(b)
 if r.u4()!=0xcafebabe: raise ValueError('bad magic')
 r.take(4); cp=[None]*r.u2(); i=1
 while i<len(cp):
  t=r.u1()
  if t==1: cp[i]=(t,r.take(r.u2()).decode('utf-8','replace'))
  elif t in (3,4): cp[i]=(t,r.take(4))
  elif t in (5,6): cp[i]=(t,r.take(8)); i+=1
  elif t in (7,8,16,19,20): cp[i]=(t,r.u2())
  elif t in (9,10,11,12,17,18): cp[i]=(t,r.u2(),r.u2())
  elif t==15: cp[i]=(t,r.u1(),r.u2())
  else: raise ValueError(f'CP tag {t}')
  i+=1
 def txt(i): return cp[i][1]
 def ref(i):
  v=cp[i]; nt=cp[v[2]]; return (txt(cp[v[1]][1]),txt(nt[1]),txt(nt[2]))
 def gl(v): return v[0].startswith(('org/lwjgl/opengl/','org/lwjgl/opengles/')) and (v[1].startswith(('gl','ngl','wgl','glX','egl')) or v[0].rsplit('/',1)[-1] in ('GL','GL11','GLCapabilities','GLUtil','GLContext'))
 refs={i:ref(i) for i,v in enumerate(cp) if v and v[0] in (10,11)}
 targets={i:v for i,v in refs.items() if gl(v)}
 r.u2(); this=txt(cp[r.u2()][1]); r.u2(); r.take(2*r.u2())
 def attrs():
  return [(txt(r.u2()),r.take(r.u4())) for _ in range(r.u2())]
 for _ in range(r.u2()): r.take(6); attrs()
 hits=[]; indirect=[]
 lengths={**{x:2 for x in (16,18,21,22,23,24,25,54,55,56,57,58,169,188)},**{x:3 for x in (17,19,20,132,*range(153,169),*range(178,185),187,189,192,193,198,199)},185:5,186:5,197:4,200:5,201:5}
 for _ in range(r.u2()):
  access=r.u2(); name=txt(r.u2()); desc=txt(r.u2()); aa=attrs()
  for an,ab in aa:
   if an!='Code': continue
   cr=Reader(ab); cr.take(4); code=cr.take(cr.u4()); p=0
   while p<len(code):
    op=code[p]; n=lengths.get(op,1)
    if op in (182,183,184,185):
     idx=int.from_bytes(code[p+1:p+3],'big')
     if idx in targets: hits.append({'class':this,'method':name+desc,'offset':p,'target':'.'.join(targets[idx][:2]),'descriptor':targets[idx][2],'kind':'invoke'})
     if idx in refs and (refs[idx][0].startswith(('java/lang/reflect/','java/lang/invoke/')) or refs[idx][1]=='loadLibrary'): indirect.append('.'.join(refs[idx][:2]))
    if op in (18,19,20):
     idx=code[p+1] if op==18 else int.from_bytes(code[p+1:p+3],'big'); cv=cp[idx]
     if cv and cv[0]==15 and cv[2] in targets: hits.append({'class':this,'method':name+desc,'offset':p,'target':'.'.join(targets[cv[2]][:2]),'kind':'ldc-methodhandle'})
    if op in (170,171):
     s=p+1; s+=(4-s%4)%4
     if op==170:
      low,high=struct.unpack('>ii',code[s+4:s+12]); n=s+12+4*(high-low+1)-p
     else: n=s+8+8*int.from_bytes(code[s+4:s+8],'big')-p
    elif op==196: n=6 if code[p+1]==132 else 4
    if n<=0 or p+n>len(code): raise ValueError(f'bad instruction {op} at {p}')
    p+=n
 for an,ab in attrs():
  if an=='BootstrapMethods':
   br=Reader(ab)
   for _ in range(br.u2()):
    handle=br.u2(); args=[br.u2() for _ in range(br.u2())]
    for idx in [handle]+args:
     v=cp[idx]
     if v and v[0]==15 and v[2] in targets: hits.append({'class':this,'method':'<bootstrap method handle>','offset':None,'target':'.'.join(targets[v[2]][:2]),'kind':'bootstrap-methodhandle'})
 strings=[v[1] for v in cp if v and v[0]==1]
 suspicious=any('org.lwjgl.opengl' in s or 'org/lwjgl/opengl/' in s for s in strings)
 return hits, {'class':this,'gl_reference':suspicious,'indirect':sorted(set(indirect))} if suspicious and indirect and not hits else None
records=[]; errors=[]; hints=[]; counts=collections.Counter()
def scan(data,outer,chain,depth=0):
 if depth>12: errors.append({'jar':outer,'chain':chain,'error':'depth limit'}); return
 counts['archives']+=1
 try:
  with zipfile.ZipFile(io.BytesIO(data)) as z:
   meta=[]
   if 'META-INF/mods.toml' in z.namelist():
    try: meta=tomllib.loads(z.read('META-INF/mods.toml').decode('utf-8-sig')).get('mods',[])
    except Exception as e: errors.append({'jar':outer,'chain':chain,'error':'metadata: '+str(e)})
   record={'outer':outer,'chain':chain,'mods':[{'id':m.get('modId'),'name':m.get('displayName'),'version':m.get('version')} for m in meta],'classes':0,'hits':[]}; records.append(record)
   for entry in z.infolist():
    if entry.filename.endswith('.class'):
     counts['classes']+=1; record['classes']+=1
     try:
      hh,hint=parse(z.read(entry)); record['hits'].extend(hh)
      if hint: hints.append({'outer':outer,'chain':chain,**hint})
     except Exception as e: errors.append({'jar':outer,'chain':chain,'class':entry.filename,'error':str(e)})
    elif entry.filename.endswith('.jar'): scan(z.read(entry),outer,chain+'!/'+entry.filename,depth+1)
 except Exception as e: errors.append({'jar':outer,'chain':chain,'error':str(e)})
files=sorted((ROOT/'mods').glob('*.jar'))
for f in files:
 scan(f.read_bytes(),f.name,f.name)
 print('SCANNED',f.name,flush=True)
result={'root':str(ROOT),'time':datetime.datetime.now().isoformat(),'top_level_jars':len(files),'disabled':[p.name for p in (ROOT/'mods').glob('*.disabled')],'counts':dict(counts),'records':records,'errors':errors,'reflection_hints':hints}
(OUT/'scan.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
for rec in records:
 if rec['hits']: print('HIT',rec['chain'],len(rec['hits']),len(set(h['class'] for h in rec['hits'])), json.dumps(rec['hits'][:2],ensure_ascii=False))
print('TOTAL',len(files),dict(counts),'errors',len(errors),'hints',len(hints),'conflict_outer',len(set(r['outer'] for r in records if r['hits'])))
print('ERRORS',json.dumps(errors,ensure_ascii=False))
