"""Regenerates everything derived from GlCoreFunctions' signatures: family mapping rows, the JS audited whitelist,
the generated GlCallsiteDispatch block/counters and the test stub. Usage: python generate_core_mappings.py <repo root>
Idempotent; run after adding or changing a GlCoreFunctions adapter, then run run.ps1."""
import re, json, sys
root = sys.argv[1]
src = open(root + '/src/main/java/net/vulkanmod/integration/opengl/GlCoreFunctions.java', encoding='utf-8').read()
T = {'byte':'B','short':'S','int':'I','float':'F','double':'D','boolean':'Z','long':'J','void':'V',
     'ByteBuffer':'Ljava/nio/ByteBuffer;','IntBuffer':'Ljava/nio/IntBuffer;','CharSequence':'Ljava/lang/CharSequence;','CharSequence[]':'[Ljava/lang/CharSequence;',
     'GLDebugMessageCallbackI':'Lorg/lwjgl/opengl/GLDebugMessageCallbackI;',
     'ShortBuffer':'Ljava/nio/ShortBuffer;','FloatBuffer':'Ljava/nio/FloatBuffer;',
     'LongBuffer':'Ljava/nio/LongBuffer;','DoubleBuffer':'Ljava/nio/DoubleBuffer;','PointerBuffer':'Lorg/lwjgl/PointerBuffer;',
     'short[]':'[S','long[]':'[J','double[]':'[D','float[]':'[F','int[]':'[I','String':'Ljava/lang/String;'}
FQ = {'ShortBuffer':'java.nio.ShortBuffer','ByteBuffer':'java.nio.ByteBuffer','IntBuffer':'java.nio.IntBuffer','FloatBuffer':'java.nio.FloatBuffer',
      'GLDebugMessageCallbackI':'org.lwjgl.opengl.GLDebugMessageCallbackI',
      'LongBuffer':'java.nio.LongBuffer','DoubleBuffer':'java.nio.DoubleBuffer','PointerBuffer':'org.lwjgl.PointerBuffer'}
funcs = []
for m in re.finditer(r'public static (\w+) (n?gl\w+)\(([^)]*)\)', src):
    ret, name, params = m.groups()
    ps = [p.strip().split() for p in params.split(',') if p.strip()]
    desc = '(' + ''.join(T[t] for t, _ in ps) + ')' + T[ret]
    funcs.append((name, desc, ret, ps))
names = sorted({f[0] for f in funcs})
FAMILY = 'org/lwjgl/opengl/GL*'
DISPATCH = 'net/vulkanmod/integration/opengl/GlCallsiteDispatch'
mp = root + '/GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect_mappings.json'
old = json.load(open(mp))['mappings']
entries, seen = [], set()
def add(owner, name, desc):
    k = (owner, name, desc)
    if k in seen: return
    seen.add(k); entries.append(k)
core = {(f[0], f[1]) for f in funcs}
for e in old:  # hand-audited surface; GL owners widen to the version family, GlStateManager stays exact
    if (e['name'], e['descriptor']) in core: continue  # regenerated below (idempotent re-runs)
    # only version-class owners widen to the family; GlStateManager and other exact owners (e.g. GL) stay exact
    owner = FAMILY if re.fullmatch(r'org/lwjgl/opengl/GL[1-4][0-9]C?', e['source_owner']) else e['source_owner']
    add(owner, e['name'], e['descriptor'])
for name, desc, _, _ in funcs:
    add(FAMILY, name, desc)
with open(mp, 'w', newline='\n') as f:
    f.write('{\n  "schema_version": 1,\n  "mappings": [\n')
    f.write(',\n'.join('    ' + json.dumps({"source_owner": o, "name": n, "descriptor": d, "target_owner": DISPATCH, "target_name": n})
                       for o, n, d in entries))
    f.write('\n  ]\n}\n')
# JS audited whitelist
js = root + '/GLRedirectService/src/main/resources/coremods/vulkanmod_gl_redirect.js'
s = open(js, encoding='utf-8').read()
start = s.index('var AUDITED_SIGNATURES = Object.create(null);\n[\n') + len('var AUDITED_SIGNATURES = Object.create(null);\n[\n')
end = s.index('].forEach(function (signature) {')
s = s[:start] + ',\n'.join('    ' + json.dumps([o, n, d]) for o, n, d in entries) + '\n' + s[end:]
open(js, 'w', encoding='utf-8', newline='\n').write(s)
# dispatch methods + counters
dp = root + '/GLRedirectService/src/main/java/net/vulkanmod/integration/opengl/GlCallsiteDispatch.java'
d = open(dp, encoding='utf-8').read()
BEGIN, END = '    // BEGIN generated core functions (GlCoreFunctions)\n', '    // END generated core functions\n'
if BEGIN in d:
    d = d[:d.index(BEGIN)] + d[d.index(END) + len(END) + 1:]  # +1: the blank line written after END
CB, CE = '            // BEGIN generated core counters\n', '            // END generated core counters\n'
if CB in d:
    d = d[:d.index(CB)] + d[d.index(CE) + len(CE):]
    # restore the hand-written anchor (last entry, no trailing comma) so the block can be re-inserted
    d = d.replace('java.util.Map.entry("glGetIntegerv", new Counters()),\n    );',
                  'java.util.Map.entry("glGetIntegerv", new Counters())\n    );')
# Hand-written counters (e.g. glGetProgramInfoLog(II)) already cover overloads sharing their name; a duplicate key
# would make Map.ofEntries fail at class initialisation.
hand_counters = set(re.findall(r'Map\.entry\("(\w+)"', d))
def jt(t): return FQ.get(t, t)
# Existing audited hand-written service methods keep their dispatch policy. Only exact ABI matches are skipped.
hand_abi = set()
for match in re.finditer(r'public static ([\w.]+) (\w+)\(([^)]*)\)', d):
    ret, name, params = match.groups()
    types = [p.strip().split()[0].split('.')[-1] for p in params.split(',') if p.strip()]
    ret = ret.split('.')[-1]
    if ret in T and all(t in T for t in types):
        hand_abi.add((name, '(' + ''.join(T[t] for t in types) + ')' + T[ret]))
body = [BEGIN]
for name, desc, ret, ps in funcs:
    if (name, desc) in hand_abi: continue
    sig = ', '.join(jt(t) + ' ' + n for t, n in ps)
    args = ', '.join(n for _, n in ps)
    call = f'GlCoreFunctions.{name}({args})'
    if ret == 'void':
        body.append(f'    public static void {name}({sig}) {{\n        runService("{name}", () -> {call});\n    }}\n\n')
    else:
        body.append(f'    public static {jt(ret)} {name}({sig}) {{\n        return callService("{name}", () -> {call});\n    }}\n\n')
body.append(END + '\n')
anchor = '    /** New audited services must surface failures instead of returning invented GL success. */\n'
d = d.replace(anchor, ''.join(body) + anchor)
canchor = '            java.util.Map.entry("glGetIntegerv", new Counters())\n'
assert canchor in d
d = d.replace(canchor, '            java.util.Map.entry("glGetIntegerv", new Counters()),\n' + CB +
              ',\n'.join(f'            java.util.Map.entry("{n}", new Counters())' for n in names if n not in hand_counters) + '\n' + CE)
open(dp, 'w', encoding='utf-8', newline='\n').write(d)
# test stub
stub = ['package net.vulkanmod.integration.opengl;',
        '/** Generated: records into GlProgramRuntime so the existing service assertions cover these adapters too. */',
        'public final class GlCoreFunctions {',
        '    public static final java.nio.ByteBuffer MAPPED = java.nio.ByteBuffer.allocate(8);',
        '    public static final float FLOAT_RESULT = 1.25f;',
        '    private static void call(String function, Object... args) {',
        '        GlProgramRuntime.lastFunction = function; GlProgramRuntime.lastArgs = args;',
        '        if (GlProgramRuntime.failure != null) throw GlProgramRuntime.failure;',
        '        if (GlProgramRuntime.linkageFailure != null) throw GlProgramRuntime.linkageFailure;',
        '    }']
RET = {'double':'2.5d','float':'FLOAT_RESULT','long':'GlProgramRuntime.longResult','int':'GlProgramRuntime.intResult', 'boolean':'GlProgramRuntime.intResult != 0', 'ByteBuffer':'MAPPED', 'String':'GlProgramRuntime.stringResult'}
for name, desc, ret, ps in funcs:
    sig = ', '.join(jt(t) + ' ' + n for t, n in ps)
    args = ''.join(', ' + n for _, n in ps)
    r = '' if ret == 'void' else f' return {RET[ret]};'
    stub.append(f'    public static {jt(ret)} {name}({sig}) {{ call("{name}"{args});{r} }}')
stub.append('}')
open(root + '/tests/gl-redirect/stubs/net/vulkanmod/integration/opengl/GlCoreFunctions.java', 'w', newline='\n').write('\n'.join(stub) + '\n')
print('functions', len(funcs), 'names', len(names), 'mappings', len(entries), 'shared_hand_abi', sum((name, desc) in hand_abi for name, desc, _, _ in funcs))
