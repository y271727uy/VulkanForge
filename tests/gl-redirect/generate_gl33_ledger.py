"""Reproducible GL 3.3 ledger. No JVM, GL context, packages or network required.

python tests/gl-redirect/generate_gl33_ledger.py . --jar <cached lwjgl-opengl-3.3.1.jar>
Use --check in CI, --baseline <ledger.json> for comparison. Status is audited data,
NEVER inferred from mapping presence. Unknown semantics are conservatively missing.
"""
import argparse
import collections
import hashlib
import json
from pathlib import Path
import struct
import sys
import zipfile

CLASSES = ['GL11C', 'GL12C', 'GL13C', 'GL14C', 'GL15C', 'GL20C',
           'GL21C', 'GL30C', 'GL31C', 'GL32C', 'GL33C']
STATUSES = ['implemented', 'spec-error', 'limited', 'missing']


def methods(data):
    """Read declared public static methods from a JVM class, without loading it."""
    pos = 0
    def take(n):
        nonlocal pos
        if pos + n > len(data):
            raise ValueError('truncated class')
        result = data[pos:pos+n]
        pos += n
        return result
    def u2():
        return struct.unpack('>H', take(2))[0]
    def u4():
        return struct.unpack('>I', take(4))[0]
    if u4() != 0xCAFEBABE:
        raise ValueError('invalid class magic')
    take(4)
    count = u2()
    pool = [None] * count
    i = 1
    while i < count:
        tag = take(1)[0]
        if tag == 1:
            pool[i] = take(u2()).decode('utf-8', errors='replace')
        elif tag in (3, 4): take(4)
        elif tag in (5, 6): take(8); i += 1
        elif tag in (7, 8, 16, 19, 20): take(2)
        elif tag in (9, 10, 11, 12, 17, 18): take(4)
        elif tag == 15: take(3)
        else: raise ValueError(f'unknown constant pool tag {tag}')
        i += 1
    take(6)
    take(2 * u2())
    def attributes():
        for _ in range(u2()):
            take(2)
            take(u4())
    for _ in range(u2()):
        take(6)
        attributes()
    result = []
    for _ in range(u2()):
        access, name, descriptor = u2(), u2(), u2()
        attributes()
        if access & 0x0001 and access & 0x0008 and pool[name] != '<clinit>':
            result.append((pool[name], pool[descriptor]))
    return result


def family(name):
    n = name.removeprefix('n') if name.startswith('ngl') else name
    if any(x in n for x in ('TransformFeedback', 'TransformFeedbackVarying')): return 'transform feedback'
    if 'ConditionalRender' in n: return 'conditional rendering'
    if any(x in n for x in ('Query', 'Timestamp')): return 'queries'
    if 'Sampler' in n: return 'samplers'
    if any(x in n for x in ('Framebuffer', 'Renderbuffer', 'DrawBuffer', 'ReadBuffer', 'ClearBuffer')): return 'FBO and clear'
    if any(x in n for x in ('Tex', 'Mipmap', 'PixelStore')): return 'textures'
    if 'UniformBlock' in n or 'ActiveUniform' in n or 'UniformIndices' in n: return 'uniforms and reflection'
    if 'Uniform' in n: return 'uniforms and reflection'
    if 'Buffer' in n: return 'buffers'
    if any(x in n for x in ('VertexAttrib', 'VertexArray', 'AttribLocation')): return 'generic vertex attributes'
    if any(x in n for x in ('Sync', 'Finish', 'Flush')): return 'synchronization'
    if any(x in n for x in ('Shader', 'Program', 'FragData')): return 'shaders and programs'
    if any(x in n for x in ('Draw', 'PrimitiveRestart')): return 'drawing'
    return 'state and queries'


def build(root, jar, audit, mappings_path=None):
    mappings_path = mappings_path or root / 'GLRedirectService/src/service/resources/glredirect/vulkanmod_gl_redirect_mappings.json'
    mappings = json.loads(mappings_path.read_text('utf-8'))['mappings']
    rows = []
    grouped = collections.defaultdict(list)
    with zipfile.ZipFile(jar) as archive:
        for cls in CLASSES:
            owner = 'org/lwjgl/opengl/' + cls
            for name, descriptor in methods(archive.read(owner + '.class')):
                match = next((m for m in mappings if m['name'] == name and m['descriptor'] == descriptor and
                              m['source_owner'] in (owner, 'org/lwjgl/opengl/GL*')), None)
                row = dict(owner=owner, name=name, descriptor=descriptor, mapped=match is not None,
                           target=None if match is None else match['target_owner'] + '.' + match['target_name'])
                rows.append(row)
                canonical = name[1:] if name.startswith('ngl') else name
                grouped[canonical].append(row)
    unknown = set(audit['functions']) - set(grouped)
    if unknown:
        raise ValueError('stale function annotations: ' + ', '.join(sorted(unknown)))
    functions = []
    for name, signatures in sorted(grouped.items()):
        entry = audit['functions'].get(name, {})
        state = entry.get('status', 'missing')
        if state not in STATUSES: raise ValueError(f'{name}: invalid status {state}')
        evidence = entry.get('evidence', [])
        for path in evidence:
            if not (root / path.split('#')[0]).is_file(): raise ValueError(f'{name}: absent evidence {path}')
        if state != 'missing' and (not entry.get('notes') or not evidence):
            raise ValueError(f'{name}: non-missing status requires notes and evidence')
        mapped = sum(s['mapped'] for s in signatures)
        # A partial ABI cannot silently count as a complete public function family.
        if state == 'implemented' and mapped != len(signatures):
            raise ValueError(f'{name}: implemented but {len(signatures)-mapped} signatures unmapped')
        functions.append(dict(name=name, family=entry.get('family', family(name)), status=state,
                              notes=entry.get('notes', 'Not semantically audited; mapping presence is not implementation evidence.'),
                              evidence=evidence, mapped_signatures=mapped, signatures=len(signatures)))
    limits = audit.get('limits', [])
    limit_names = set()
    for limit in limits:
        for field in ('pname', 'bound', 'current', 'assessment', 'source'):
            if field not in limit: raise ValueError(f'limit missing field: {field}')
        if not limit['pname'] or limit['pname'] in limit_names:
            raise ValueError(f'duplicate or empty limit pname: {limit["pname"]}')
        if not limit['bound'] or not limit['assessment'] or not limit['source']:
            raise ValueError(f'incomplete normative evidence: {limit["pname"]}')
        limit_names.add(limit['pname'])
    totals = dict(collections.Counter(f['status'] for f in functions))
    families = {}
    for f in functions:
        counts = families.setdefault(f['family'], {s: 0 for s in STATUSES})
        counts[f['status']] += 1
    return dict(schema_version=1, lwjgl_version='3.3.1', jar_sha256=hashlib.sha256(jar.read_bytes()).hexdigest(),
                classes=CLASSES, policy='Audited semantics, not mapping coverage. ngl variants grouped with gl names; raw entries retained.',
                totals={s: totals.get(s, 0) for s in STATUSES}, families=dict(sorted(families.items())),
                signature_totals=dict(total=len(rows), mapped=sum(r['mapped'] for r in rows)),
                functions=functions, signatures=sorted(rows, key=lambda r: (r['owner'], r['name'], r['descriptor'])),
                feature_families=audit.get('feature_families', [
                    {'family': 'geometry shaders', 'status': 'missing', 'notes': 'Generic shader functions do not implement the geometry stage; stage compilation, interfaces and pipeline remain absent.'},
                    {'family': 'layered rendering', 'status': 'missing', 'notes': 'Attaching a single layer does not implement layered framebuffer rendering; geometry-stage layer routing is absent.'}
                ]),
                limits=audit.get('limits', []), milestones=audit.get('milestones', []))


def markdown(doc, baseline):
    lines = ['# GL 3.3 core consistency ledger', '',
             '> Mapping coverage is separate from semantic implementation. Unreviewed entries are missing, not implemented.',
             '> Capability/version declarations remain unchanged. No GPU correctness is inferred from this report.', '',
             f"LWJGL: {doc['lwjgl_version']}; jar SHA-256: `{doc['jar_sha256']}`", '',
             '## Status summary', '', '| Status | Functions | Baseline | Delta |', '|---|---:|---:|---:|']
    for s in STATUSES:
        old = baseline['totals'].get(s, 0) if baseline else None
        now = doc['totals'][s]
        lines.append(f'| {s} | {now} | {old if old is not None else "—"} | {now-old if old is not None else "—"} |')
    sig = doc['signature_totals']
    lines += ['', f"Public static signatures (declared per owner): {sig['total']}; mapped: {sig['mapped']}; unmapped: {sig['total']-sig['mapped']}.", '',
              '## Function families', '', '| Family | implemented | spec-error | limited | missing |', '|---|---:|---:|---:|---:|']
    for name, counts in doc['families'].items():
        lines.append('| ' + name + ' | ' + ' | '.join(str(counts[s]) for s in STATUSES) + ' |')
    if baseline:
        lines += ['', '### Family changes against baseline', '',
                  '| Family | implemented delta | spec-error delta | limited delta | missing delta |',
                  '|---|---:|---:|---:|---:|']
        for name in sorted(set(doc['families']) | set(baseline['families'])):
            current = doc['families'].get(name, {})
            old = baseline['families'].get(name, {})
            lines.append('| ' + name + ' | ' + ' | '.join(str(current.get(s, 0)-old.get(s, 0)) for s in STATUSES) + ' |')
    lines += ['', '## Functions', '', '| Function | Family | Status | Mapped / signatures | Notes / evidence |', '|---|---|---|---:|---|']
    for f in doc['functions']:
        refs = ', '.join(f'[{Path(p.split("#")[0]).name}](../../{p})' for p in f['evidence'])
        notes = f['notes'].replace('|', '\\|').replace('\n', ' ')
        lines.append(f"| `{f['name']}` | {f['family']} | {f['status']} | {f['mapped_signatures']} / {f['signatures']} | {notes} {refs} |")
    lines += ['', '## Features sharing generic entry points', '',
              'These rows are separate from unique-function totals; mapping a generic entry point cannot complete an entire shader stage.', '',
              '| Feature family | Status | Notes |', '|---|---|---|']
    for feature in doc.get('feature_families', []):
        lines.append('| ' + feature['family'] + ' | ' + feature['status'] + ' | ' + feature['notes'].replace('|', '\\|') + ' |')
    lines += ['', '## Specification implementation limits', '',
              'Normative source: [OpenGL 3.3 core specification](https://registry.khronos.org/OpenGL/specs/gl/glspec33.core.pdf).',
              'Only verified normative bounds may be entered. Device-dependent formulas are not GPU measurements.', '',
              '| pname | Normative bound | Current query | Assessment | Source |', '|---|---|---|---|---|']
    for limit in doc['limits']:
        lines.append('| ' + ' | '.join(('Not provided' if limit.get(k) is None else str(limit[k])).replace('|', '\\|') for k in ('pname', 'bound', 'current', 'assessment', 'source')) + ' |')
    if not doc['limits']: lines += ['| Pending normative audit | unverified | unverified | NOT COMPLETE | Specification tables must be reviewed |']
    lines += ['', '## Milestones / phase two', ''] + ['- ' + x for x in doc['milestones']]
    return '\n'.join(lines) + '\n'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('root', type=Path)
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--audit', type=Path)
    parser.add_argument('--baseline', type=Path)
    parser.add_argument('--mappings', type=Path, help='Historical mapping snapshot; does not replace production mappings')
    parser.add_argument('--limits', type=Path, help='Separate normative limit audit JSON')
    parser.add_argument('--output-prefix', default='GL33_LEDGER', help='Output basename within tests/gl-redirect')
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    root = args.root.resolve()
    directory = root / 'tests/gl-redirect'
    jar = args.jar
    if jar is None:
        jars = sorted(Path('D:/document/dev/gradle/.gradle/caches/modules-2/files-2.1/org.lwjgl/lwjgl-opengl/3.3.1').glob('**/lwjgl-opengl-3.3.1.jar'))
        if len(jars) != 1: parser.error('pass --jar: expected exactly one cached runtime jar; no download attempted')
        jar = jars[0]
    audit_path = args.audit or directory / 'gl33_semantics.json'
    audit = json.loads(audit_path.read_text('utf-8'))
    if audit.get('schema_version') != 1: raise ValueError('unknown annotation schema')
    limits_path = args.limits or directory / 'gl33_limits.json'
    if limits_path.is_file():
        limits = json.loads(limits_path.read_text('utf-8'))
        if limits.get('schema_version') != 1: raise ValueError('unknown limits schema')
        audit['limits'] = limits['limits']
    elif args.limits:
        raise ValueError(f'missing limit audit: {limits_path}')
    doc = build(root, jar, audit, args.mappings)
    baseline_path = args.baseline
    if baseline_path is None and args.output_prefix == 'GL33_LEDGER':
        candidate = directory / 'GL33_BASELINE.json'
        if candidate.is_file(): baseline_path = candidate
    baseline = json.loads(baseline_path.read_text('utf-8')) if baseline_path else None
    prefix = args.output_prefix
    if not prefix or Path(prefix).name != prefix or '/' in prefix or '\\' in prefix:
        raise ValueError('output-prefix must be a basename')
    outputs = {prefix + '.json': json.dumps(doc, indent=2, ensure_ascii=False) + '\n',
               prefix + '.md': markdown(doc, baseline)}
    for name, text in outputs.items():
        path = directory / name
        if args.check:
            if not path.is_file() or path.read_text('utf-8') != text: raise ValueError(f'stale output: {path}')
        else: path.write_text(text, encoding='utf-8', newline='\n')
    print(json.dumps({'functions': doc['totals'], 'signatures': doc['signature_totals'], 'families': doc['families']}, sort_keys=True))


if __name__ == '__main__':
    try: main()
    except (ValueError, KeyError, OSError, zipfile.BadZipFile) as exc:
        print(f'ledger error: {exc}', file=sys.stderr)
        sys.exit(1)
