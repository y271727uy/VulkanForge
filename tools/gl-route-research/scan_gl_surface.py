#!/usr/bin/env python3
"""Offline GL call inventory; Python 3.11+ standard library, no class loading."""
from __future__ import annotations
import argparse
import csv
import hashlib
import io
import json
from pathlib import Path
import struct
import tomllib
import zipfile

MAX_ENTRY = 128 * 1024 * 1024
MAX_TOTAL = 1024 * 1024 * 1024
MAX_DEPTH = 6

class FormatError(ValueError):
    pass

class Reader:
    def __init__(self, data):
        self.data, self.pos = data, 0
    def take(self, n):
        if n < 0 or self.pos + n > len(self.data):
            raise FormatError(f'truncated input at {self.pos}, need {n}')
        value = self.data[self.pos:self.pos + n]
        self.pos += n
        return value
    def u1(self): return self.take(1)[0]
    def u2(self): return struct.unpack('>H', self.take(2))[0]
    def u4(self): return struct.unpack('>I', self.take(4))[0]

def attributes(r, utf):
    result = []
    for _ in range(r.u2()):
        name, size = utf(r.u2()), r.u4()
        result.append((name, r.take(size)))
    return result

def instructions(code):
    widths = {**{x: 1 for x in (0x10, 0x12, *range(0x15, 0x1a), *range(0x36, 0x3b), 0xa9, 0xbc)},
              **{x: 2 for x in (0x11, 0x13, 0x14, 0x84, *range(0x99, 0xa9), *range(0xb2, 0xb9),
                                0xbb, 0xbd, 0xc0, 0xc1, 0xc6, 0xc7)},
              0xb9: 4, 0xba: 4, 0xc5: 3, 0xc8: 4, 0xc9: 4}
    r = Reader(code)
    while r.pos < len(code):
        start, op = r.pos, r.u1()
        if op in (0xaa, 0xab):
            r.take((-r.pos) % 4)
            r.take(4)
            if op == 0xaa:
                low, high = struct.unpack('>ii', r.take(8))
                if high < low: raise FormatError('invalid tableswitch range')
                r.take((high - low + 1) * 4)
            else:
                count = struct.unpack('>i', r.take(4))[0]
                if count < 0: raise FormatError('negative lookupswitch count')
                r.take(count * 8)
        elif op == 0xc4:
            widened = r.u1()
            if widened not in (*range(0x15, 0x1a), *range(0x36, 0x3b), 0x84, 0xa9):
                raise FormatError('invalid wide opcode')
            r.take(4 if widened == 0x84 else 2)
        elif op > 0xc9:
            raise FormatError(f'reserved opcode {op:02x}')
        else:
            r.take(widths.get(op, 0))
        yield start, op, code[start + 1:r.pos]

def category(owner, name, field=False):
    if (not field and owner == 'com/mojang/blaze3d/platform/GlStateManager'
            and name in ('glAttachShader', 'glDeleteShader')):
        return 'gl_wrapper_call'
    if owner.startswith(('org/lwjgl/opengl/', 'org/lwjgl/opengles/')):
        if field:
            return 'capability_field' if owner.endswith('/GLCapabilities') else 'gl_field_review'
        return 'gl_call' if name.startswith(('gl', 'ngl')) else 'gl_runtime'
    if owner.startswith('org/lwjgl/glfw/'): return 'context_window'
    if owner == 'org/lwjgl/system/JNI': return 'native_dispatch'
    if owner in ('org/lwjgl/system/FunctionProvider', 'org/lwjgl/system/FunctionProviderLocal', 'org/lwjgl/system/APIUtil'):
        return 'function_resolution'
    if owner.startswith(('java/lang/reflect/', 'java/lang/invoke/')) or (owner == 'java/lang/Class' and name in ('forName', 'getMethod', 'getDeclaredMethod', 'getField', 'getDeclaredField')):
        return 'dynamic_access_review'
    return None

def parse_class(data, max_records=200000):
    r = Reader(data)
    if r.u4() != 0xcafebabe: raise FormatError('not a class file')
    minor, major = r.u2(), r.u2()
    count, cp = r.u2(), [None]
    while len(cp) < count:
        tag = r.u1()
        if tag == 1: value = (tag, r.take(r.u2()).decode('utf-8', errors='replace'))
        elif tag in (3, 4): value = (tag, r.take(4).hex())
        elif tag in (5, 6): value = (tag, r.take(8).hex())
        elif tag in (7, 8, 16, 19, 20): value = (tag, r.u2())
        elif tag in (9, 10, 11, 12, 17, 18): value = (tag, r.u2(), r.u2())
        elif tag == 15: value = (tag, r.u1(), r.u2())
        else: raise FormatError(f'unknown constant-pool tag {tag}')
        cp.append(value)
        if tag in (5, 6): cp.append(None)
    if len(cp) != count: raise FormatError('invalid constant-pool size')
    def entry(i, tags):
        if i <= 0 or i >= len(cp) or cp[i] is None or cp[i][0] not in tags:
            raise FormatError(f'invalid constant-pool reference {i}, expected {tags}')
        return cp[i]
    def utf(i): return entry(i, (1,))[1]
    def cls(i): return utf(entry(i, (7,))[1])
    def member(i):
        item = entry(i, (9, 10, 11))
        nt = entry(item[2], (12,))
        return cls(item[1]), utf(nt[1]), utf(nt[2])
    access, class_name, _super = r.u2(), cls(r.u2()), r.u2()
    r.take(r.u2() * 2)
    for _ in range(r.u2()):
        r.take(6)
        attributes(r, utf)
    methods, natives = [], []
    for _ in range(r.u2()):
        flags, name, desc = r.u2(), utf(r.u2()), utf(r.u2())
        attrs = attributes(r, utf)
        if flags & 0x100: natives.append(name + desc)
        for attr_name, raw in attrs:
            if attr_name == 'Code':
                cr = Reader(raw)
                cr.take(4)
                code = cr.take(cr.u4())
                cr.take(cr.u2() * 8)
                nested, lines = attributes(cr, utf), []
                for nested_name, payload in nested:
                    if nested_name == 'LineNumberTable':
                        lr = Reader(payload)
                        lines.extend((lr.u2(), lr.u2()) for _ in range(lr.u2()))
                methods.append((name, desc, code, sorted(lines)))
    class_attrs = attributes(r, utf)
    if r.pos != len(data): raise FormatError('trailing class data')
    bootstraps = []
    for name, raw in class_attrs:
        if name == 'BootstrapMethods':
            br = Reader(raw)
            for _ in range(br.u2()):
                bootstraps.append((br.u2(), [br.u2() for _ in range(br.u2())]))
    calls = []
    def emit(index, kind, caller, desc, offset, lines, handle_kind=None):
        owner, name, target_desc = member(index)
        cat = category(owner, name, cp[index][0] == 9)
        if cat is None: return
        if kind == 'bootstrap_handle' and cat == 'dynamic_access_review':
            cat = 'bootstrap_linkage_review'
        line = next((line for pc, line in reversed(lines) if pc <= offset), None)
        row = dict(caller_class=class_name, caller_method=caller, caller_descriptor=desc,
                   offset=offset, line=line, kind=kind, owner=owner, name=name,
                   descriptor=target_desc, category=cat, member_is_interface=cp[index][0] == 11)
        if handle_kind is not None: row['handle_kind'] = handle_kind
        if len(calls) >= max_records: raise FormatError('reference record count limit')
        calls.append(row)
    def handle(i, kind, caller, desc, offset, lines):
        item = entry(i, (15,))
        emit(item[2], kind, caller, desc, offset, lines, item[1])
    for name, desc, code, lines in methods:
        for offset, op, operands in instructions(code):
            if 0xb2 <= op <= 0xb9:
                emit(struct.unpack('>H', operands[:2])[0], f'op_{op:02x}', name, desc, offset, lines)
            elif op == 0xba:
                dynamic = entry(struct.unpack('>H', operands[:2])[0], (18,))
                if dynamic[1] >= len(bootstraps): raise FormatError('missing invokedynamic bootstrap')
                bsm, args = bootstraps[dynamic[1]]
                handle(bsm, 'bootstrap_handle', name, desc, offset, lines)
                for arg in args:
                    if cp[arg] and cp[arg][0] == 15:
                        handle(arg, 'invokedynamic_handle', name, desc, offset, lines)
            elif op in (0x12, 0x13, 0x14):
                idx = operands[0] if op == 0x12 else struct.unpack('>H', operands[:2])[0]
                item = entry(idx, (3, 4, 5, 6, 7, 8, 15, 16, 17))
                if item[0] == 15: handle(idx, 'ldc_handle', name, desc, offset, lines)
                elif item[0] == 17:
                    if len(calls) >= max_records: raise FormatError('reference record count limit')
                    calls.append(dict(caller_class=class_name, caller_method=name, caller_descriptor=desc,
                                      offset=offset, line=None, kind='constant_dynamic', owner='', name='',
                                      descriptor='', category='dynamic_constant_review'))
    hints = sorted({value[1] for value in cp if value and value[0] == 1 and
                    (('org.lwjgl.' in value[1] or 'org/lwjgl/' in value[1]) and len(value[1]) < 512)})
    return dict(name=class_name, major=major, minor=minor, native_methods=natives,
                calls=calls, reference_hints=hints)

def jar_metadata(z, read_entry=None):
    meta = {}
    read_entry = read_entry or z.read
    for filename in ('META-INF/mods.toml', 'fabric.mod.json', 'META-INF/jarjar/metadata.json', 'META-INF/MANIFEST.MF'):
        if filename not in z.namelist(): continue
        info = z.getinfo(filename)
        try:
            if info.file_size > 1024 * 1024: raise FormatError(f'metadata too large: {filename}')
            text = read_entry(info).decode('utf-8', errors='replace')
            if filename.endswith('.toml'):
                parsed = tomllib.loads(text)
                mods, deps = parsed.get('mods', []), parsed.get('dependencies', {})
                if not isinstance(mods, list) or not all(isinstance(m, dict) for m in mods) or not isinstance(deps, dict):
                    raise FormatError('invalid Forge mods/dependencies types')
                meta['forge_mods'], meta['forge_dependencies'] = mods, deps
            elif filename == 'fabric.mod.json':
                parsed = json.loads(text)
                if not isinstance(parsed, dict): raise FormatError('Fabric metadata must be an object')
                for key in ('id', 'version'):
                    if key in parsed and not isinstance(parsed[key], str): raise FormatError(f'Fabric {key} must be a string')
                for key in ('jars', 'mixins'):
                    if key in parsed and not isinstance(parsed[key], list): raise FormatError(f'Fabric {key} must be a list')
                if 'depends' in parsed and not isinstance(parsed['depends'], dict): raise FormatError('Fabric depends must be an object')
                meta['fabric'] = {key: parsed[key] for key in ('id', 'version', 'depends', 'jars', 'environment', 'mixins') if key in parsed}
            elif filename.endswith('metadata.json'):
                parsed = json.loads(text)
                if not isinstance(parsed, dict) or not isinstance(parsed.get('jars', []), list):
                    raise FormatError('JarJar metadata must be an object with a jars list')
                meta['jarjar'] = parsed
            else:
                unfolded = text.replace('\r\n', '\n').replace('\n ', '')
                meta['manifest'] = dict(line.split(': ', 1) for line in unfolded.splitlines() if ': ' in line)
        except (ValueError, RuntimeError) as exc:
            meta[filename + '_error'] = str(exc)
    return meta

def scan(paths, root=None):
    root = Path(root or '.').resolve()
    result = dict(schema_version=2, scope='static-inventory-not-runtime-coverage', archives=[], calls=[], review=[], errors=[],
                  limits=dict(max_entry_bytes=MAX_ENTRY, max_total_uncompressed_bytes=MAX_TOTAL, max_nested_depth=MAX_DEPTH))
    total, entry_count = 0, 0
    def archive(data, identity, parent, depth):
        nonlocal total, entry_count
        if len(result['archives']) >= 512:
            result['errors'].append(dict(archive=identity, error='archive count limit')); return
        if depth > MAX_DEPTH:
            result['errors'].append(dict(archive=identity, error='nested archive depth limit')); return
        row = dict(archive=identity, parent=parent, sha256=hashlib.sha256(data).hexdigest(), bytes=len(data),
                   classes=0, calls=0, shader_resources=[], native_resources=[], multi_release_entries=0)
        result['archives'].append(row)
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                entry_count += len(z.infolist())
                if entry_count > 500000:
                    raise FormatError('ZIP entry count limit')
                def bounded_read(info):
                    nonlocal total
                    if info.file_size > MAX_ENTRY or total + info.file_size > MAX_TOTAL:
                        raise FormatError('uncompressed size limit')
                    total += info.file_size
                    return z.read(info)
                row['metadata'] = jar_metadata(z, bounded_read)
                for key, value in row['metadata'].items():
                    if key.endswith('_error'):
                        result['errors'].append(dict(archive=identity, entry=key[:-6], error=value))
                names = [entry.filename for entry in z.infolist()]
                if len(names) != len(set(names)):
                    result['errors'].append(dict(archive=identity, error='duplicate ZIP entry names'))
                for info in sorted(z.infolist(), key=lambda entry: entry.filename):
                    name = info.filename
                    if info.is_dir(): continue
                    if name.startswith('META-INF/versions/'):
                        row['multi_release_entries'] += 1
                        result['review'].append(dict(archive=identity, entry=name, category='skipped_multi_release_entry'))
                        continue
                    lower = name.lower()
                    if lower.endswith(('.glsl', '.vert', '.frag', '.comp', '.geom', '.tesc', '.tese', '.vsh', '.fsh')):
                        row['shader_resources'].append(name)
                    if lower.endswith(('.dll', '.so', '.dylib')): row['native_resources'].append(name)
                    if not lower.endswith(('.class', '.jar')): continue
                    if lower.endswith('.jar') and depth >= MAX_DEPTH:
                        result['errors'].append(dict(archive=identity, entry=name, error='nested archive depth limit')); continue
                    try:
                        payload = bounded_read(info)
                        if lower.endswith('.jar'):
                            archive(payload, identity + '!/' + name, identity, depth + 1); continue
                        parsed = parse_class(payload, max_records=200000-len(result['calls']))
                        if len(result['calls']) + len(parsed['calls']) > 200000:
                            raise FormatError('reference record count limit')
                        row['classes'] += 1
                        row['calls'] += len(parsed['calls'])
                        for call in parsed['calls']: result['calls'].append(dict(archive=identity, entry=name, **call))
                        if parsed['native_methods']:
                            result['review'].append(dict(archive=identity, entry=name, category='native_declaration', methods=parsed['native_methods']))
                        if parsed['reference_hints']:
                            result['review'].append(dict(archive=identity, entry=name, category='constant_pool_reference_hints', references=parsed['reference_hints']))
                    except (ValueError, IndexError, KeyError, struct.error, zipfile.BadZipFile, RuntimeError) as exc:
                        result['errors'].append(dict(archive=identity, entry=name, error=str(exc)))
        except (ValueError, zipfile.BadZipFile, RuntimeError) as exc:
            result['errors'].append(dict(archive=identity, error=str(exc)))
    for path in sorted({Path(p).resolve() for p in paths}, key=lambda p: p.as_posix()):
        try: identity = path.relative_to(root).as_posix()
        except ValueError: identity = path.as_posix()
        try:
            if path.stat().st_size > MAX_ENTRY: raise FormatError('top-level archive size limit')
            archive(path.read_bytes(), identity, None, 0)
        except (OSError, ValueError) as exc: result['errors'].append(dict(archive=identity, error=str(exc)))
    result['class_selection_complete'] = not any(a['multi_release_entries'] for a in result['archives'])
    result['archives'].sort(key=lambda row: row['archive'])
    result['calls'].sort(key=lambda row: (row['archive'], row['entry'], row['caller_method'], row['caller_descriptor'], row['offset'], row['kind'], row['owner'], row['name'], row['descriptor']))
    return result

def summarize(data):
    groups = {}
    for call in data['calls']:
        key = (call['category'], call['owner'], call['name'], call['descriptor'])
        item = groups.setdefault(key, dict(category=key[0], owner=key[1], name=key[2], descriptor=key[3], callsites=0, archives=set(), samples=set()))
        item['callsites'] += 1
        item['archives'].add(call['archive'])
        item['samples'].add(call['archive'].split('!/', 1)[0])
    return [dict(item, archives=sorted(item['archives']), samples=sorted(item['samples']), sample_count=len(item['samples'])) for key, item in sorted(groups.items())]

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', type=Path, default=Path('libs'))
    parser.add_argument('--out', type=Path, default=Path('build/gl-route-research'))
    parser.add_argument('--root', type=Path, default=Path('.'))
    args = parser.parse_args(argv)
    paths = sorted(args.input.glob('*.jar'))
    if not paths: parser.error(f'no jars in {args.input}')
    data = scan(paths, args.root)
    groups = summarize(data)
    args.out.mkdir(parents=True, exist_ok=True)
    for filename, value in (('inventory.json', data), ('signatures.json', groups)):
        (args.out / filename).write_text(json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + '\n', encoding='utf-8')
    columns = ('category', 'owner', 'name', 'descriptor', 'callsites', 'sample_count', 'samples')
    with (args.out / 'signatures.csv').open('w', encoding='utf-8-sig', newline='') as stream:
        writer = csv.DictWriter(stream, fieldnames=columns, extrasaction='ignore')
        writer.writeheader()
        writer.writerows(dict(item, samples=';'.join(item['samples'])) for item in groups)
    print(json.dumps(dict(top_level_samples=len(paths), archives=len(data['archives']), classes=sum(row['classes'] for row in data['archives']), callsites=len(data['calls']), signatures=len(groups), errors=len(data['errors'])), sort_keys=True))
    return 1 if data['errors'] else 0

if __name__ == '__main__':
    raise SystemExit(main())
