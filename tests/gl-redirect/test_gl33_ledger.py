"""Offline regression checks for the ledger's trust boundaries; standard library only."""
import copy
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import sys
sys.dont_write_bytecode = True
import zipfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('ledger', Path(__file__).with_name('generate_gl33_ledger.py'))
ledger = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ledger)

class LedgerRegression(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        jars = list(Path('D:/document/dev/gradle/.gradle/caches/modules-2/files-2.1/org.lwjgl/lwjgl-opengl/3.3.1').glob('**/lwjgl-opengl-3.3.1.jar'))
        if len(jars) != 1:
            raise RuntimeError('Exactly one cached LWJGL 3.3.1 jar required; no downloads attempted')
        cls.jar = jars[0]
        cls.empty = {'schema_version': 1, 'functions': {}}
        cls.doc = ledger.build(ROOT, cls.jar, cls.empty)

    def test_actual_jar_inventory(self):
        # Established independently by javap and the supplied 718-gap baseline.
        self.assertEqual(904, len(self.doc['signatures']))
        self.assertEqual(389, len(self.doc['functions']))
        self.assertEqual(set(ledger.CLASSES), {r['owner'].rsplit('/',1)[1] for r in self.doc['signatures']})
        self.assertEqual(len(self.doc['signatures']), len({(r['owner'],r['name'],r['descriptor']) for r in self.doc['signatures']}))

    def test_mappings_do_not_claim_semantics(self):
        self.assertGreater(self.doc['signature_totals']['mapped'], 0)
        self.assertEqual(389, self.doc['totals']['missing'])
        self.assertTrue(all(f['status'] == 'missing' for f in self.doc['functions']))

    def test_ngl_abi_is_retained_but_grouped(self):
        raw = [r for r in self.doc['signatures'] if r['name'] in ('glBufferData','nglBufferData')]
        f = next(f for f in self.doc['functions'] if f['name']=='glBufferData')
        self.assertEqual(len(raw), f['signatures'])
        self.assertTrue(any(r['name']=='nglBufferData' for r in raw))
        self.assertFalse(any(f['name']=='nglBufferData' for f in self.doc['functions']))

    def test_annotation_cannot_invent_function(self):
        with self.assertRaisesRegex(ValueError, 'stale function'):
            ledger.build(ROOT, self.jar, {'functions': {'glInvented': {'status':'implemented'}}})

    def test_nonmissing_needs_evidence(self):
        with self.assertRaisesRegex(ValueError, 'requires notes and evidence'):
            ledger.build(ROOT, self.jar, {'functions': {'glFinish': {'status':'implemented'}}})
        with self.assertRaisesRegex(ValueError, 'absent evidence'):
            ledger.build(ROOT, self.jar, {'functions': {'glFinish': {'status':'limited','notes':'test','evidence':['does-not-exist.java']}}})

    def test_partial_abi_cannot_be_implemented(self):
        with tempfile.TemporaryDirectory() as d:
            mapping = Path(d)/'mapping.json'
            mapping.write_text('{"mappings": []}', encoding='utf-8')
            audit = {'functions': {'glFinish': {'status':'implemented', 'notes':'test',
                    'evidence':['src/main/java/net/vulkanmod/integration/opengl/GlFrameSync.java']}}}
            with self.assertRaisesRegex(ValueError, 'signatures unmapped'):
                ledger.build(ROOT, self.jar, audit, mapping)

    def test_limit_evidence_and_uniqueness(self):
        row = dict(pname='GL_MAX_SAMPLES', bound='>= 4', current=None,
                   assessment='Not provided', source='Table 6.48, printed p324')
        with self.assertRaisesRegex(ValueError, 'duplicate or empty'):
            ledger.build(ROOT, self.jar, dict(functions={}, limits=[row,row]))
        missing = dict(row); del missing['source']
        with self.assertRaisesRegex(ValueError, 'missing field'):
            ledger.build(ROOT, self.jar, dict(functions={}, limits=[missing]))
        invalid = dict(row, source='')
        with self.assertRaisesRegex(ValueError, 'incomplete normative evidence'):
            ledger.build(ROOT, self.jar, dict(functions={}, limits=[invalid]))
        doc=ledger.build(ROOT, self.jar, dict(functions={}, limits=[row]))
        self.assertIn('| GL_MAX_SAMPLES | >= 4 | Not provided |',ledger.markdown(doc,None))

    def test_invalid_class_rejected(self):
        for data in (b'', b'broken', bytes.fromhex('cafebabe00000034000301000541')):
            with self.assertRaises(ValueError): ledger.methods(data)
        with zipfile.ZipFile(self.jar) as jar:
            data=jar.read('org/lwjgl/opengl/GL33C.class')
        with self.assertRaises(ValueError): ledger.methods(data[:100])

    def test_family_counts_and_diff(self):
        self.assertEqual(389, sum(sum(c.values()) for c in self.doc['families'].values()))
        text=ledger.markdown(self.doc,self.doc)
        self.assertIn('Family changes against baseline',text)
        self.assertIn('| samplers | 0 | 0 | 0 | 0 |',text)
        self.assertEqual(text,ledger.markdown(copy.deepcopy(self.doc),copy.deepcopy(self.doc)))

if __name__=='__main__': unittest.main(verbosity=2)
