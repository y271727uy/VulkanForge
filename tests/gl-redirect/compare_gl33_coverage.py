"""Compare ServiceCoverageReport logs produced with -Dglredirect.detail=*.

python tests/gl-redirect/compare_gl33_coverage.py before.log after.log output-prefix
Writes sorted Markdown and JSON, preserving duplicate class occurrences across jars.
No classes are loaded and no mapping count is interpreted as semantic correctness.
"""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import re

DETAIL = re.compile(r'^\s*\[(REWRITTEN|INCOMPLETE|NO_GL)] ([\w.$]+)(?: missing=(.*))?$')
TOTAL = re.compile(r'^TOTAL candidates=(\d+) convert=(\d+) incomplete=(\d+) mappings=(\d+)$')


def parse(path):
    classes = defaultdict(list)
    totals = None
    for line in path.read_text(encoding='utf-8-sig').splitlines():
        match = DETAIL.match(line)
        if match:
            outcome, name, missing = match.groups()
            classes[name].append(dict(outcome=outcome, missing=missing or ''))
        match = TOTAL.match(line)
        if match:
            totals = dict(zip(('candidates', 'convert', 'incomplete', 'mappings'), map(int, match.groups())))
    if totals is None:
        raise ValueError(f'{path}: no completed TOTAL line; failed/partial report cannot be compared')
    if sum(map(len, classes.values())) != totals['candidates']:
        raise ValueError(f'{path}: detail does not cover every candidate; use -Dglredirect.detail=*')
    # Scanner traversal order is not a class identity. Preserve all occurrences but
    # compare identical duplicate-class multisets independent of traversal order.
    return dict(totals=totals, classes={k: sorted(v, key=lambda r:(r['outcome'],r['missing']))
                                      for k,v in sorted(classes.items())})


def compare(before, after):
    rows = []
    for name in sorted(before['classes'].keys() | after['classes'].keys()):
        old = before['classes'].get(name, [])
        new = after['classes'].get(name, [])
        for index in range(max(len(old),len(new))):
            b = old[index] if index < len(old) else None
            a = new[index] if index < len(new) else None
            if b is None: change = 'added candidate'
            elif a is None: change = 'removed candidate'
            elif b == a: change = 'unchanged'
            elif b['outcome'] != a['outcome']: change = 'conversion changed'
            else: change = 'blocking signatures changed'
            rows.append(dict(class_name=name, occurrence=index+1, before=b, after=a, change=change))
    return dict(schema_version=1, before=before['totals'], after=after['totals'],
                policy='Bytecode conversion only, not GL semantics or in-game acceptance. Duplicate occurrences preserved; jar identity is not supplied by the source detail format.',
                rows=rows)


def render(doc):
    lines=['# GL redirect per-class coverage comparison','',doc['policy'],'',
           '| Metric | Before | After | Delta |','|---|---:|---:|---:|']
    for key in ('candidates','convert','incomplete','mappings'):
        old,new=doc['before'][key],doc['after'][key]
        lines.append(f'| {key} | {old} | {new} | {new-old} |')
    lines += ['', '| Class / occurrence | Before | After | Change | Remaining blocking signatures |',
              '|---|---|---|---|---|']
    for row in doc['rows']:
        b,a=row['before'],row['after']
        missing=(a['missing'] if a else '').replace('|','\\|')
        lines.append(f"| `{row['class_name']}` / {row['occurrence']} | {b['outcome'] if b else 'absent'} | {a['outcome'] if a else 'absent'} | {row['change']} | `{missing}` |")
    return '\n'.join(lines)+'\n'


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('before',type=Path)
    parser.add_argument('after',type=Path)
    parser.add_argument('output_prefix',type=Path)
    args=parser.parse_args()
    doc=compare(parse(args.before),parse(args.after))
    Path(str(args.output_prefix)+'.json').write_text(json.dumps(doc,indent=2)+'\n',encoding='utf-8',newline='\n')
    Path(str(args.output_prefix)+'.md').write_text(render(doc),encoding='utf-8',newline='\n')
    print(json.dumps(dict(before=doc['before'],after=doc['after'],changed=sum(r['change']!='unchanged' for r in doc['rows']))))


if __name__=='__main__': main()
