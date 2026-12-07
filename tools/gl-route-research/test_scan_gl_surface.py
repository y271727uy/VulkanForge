"""Isolated scanner tests. Compiles fixtures with javac; never executes them."""
import io
import json
from pathlib import Path
import shutil
import struct
import subprocess
import tempfile
import unittest
import zipfile
import scan_gl_surface as scanner

JAVAC = shutil.which('javac') or r'D:\java\jdk17\bin\javac.exe'


def jar_bytes(entries):
    out = io.BytesIO()
    with zipfile.ZipFile(out, 'w') as archive:
        for name, value in entries.items(): archive.writestr(name, value)
    return out.getvalue()


def handle_class(interface=False):
    """Minimal hand-built class containing an LDC MethodHandle (not javac generated)."""
    cp = []
    def utf(s):
        data = s.encode(); cp.append(b'\x01' + struct.pack('>H', len(data)) + data); return len(cp)
    def cls(s):
        i = utf(s); cp.append(b'\x07' + struct.pack('>H', i)); return len(cp)
    this, sup, owner = cls('HandleFixture'), cls('java/lang/Object'), cls('org/lwjgl/opengl/GL11')
    name, desc = utf('glPing'), utf('()V')
    cp.append(b'\x0c' + struct.pack('>HH', name, desc)); nt = len(cp)
    cp.append(bytes((11 if interface else 10,)) + struct.pack('>HH', owner, nt)); method = len(cp)
    cp.append(b'\x0f\x06' + struct.pack('>H', method)); handle = len(cp)
    run, code_name = utf('run'), utf('Code')
    code = bytes((0x12, handle, 0x57, 0xb1))
    payload = struct.pack('>HHI', 1, 0, len(code)) + code + b'\x00\x00\x00\x00'
    method_info = struct.pack('>HHHHHI', 9, run, desc, 1, code_name, len(payload)) + payload
    return (struct.pack('>IHHH', 0xcafebabe, 0, 61, len(cp) + 1) + b''.join(cp) +
            struct.pack('>HHHHHH', 0x21, this, sup, 0, 0, 1) + method_info + b'\x00\x00')


class ScannerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        base = Path(__file__).resolve().parents[2] / 'build' / 'gl-route-research-tests'
        base.mkdir(parents=True, exist_ok=True)
        cls.tmp = tempfile.TemporaryDirectory(prefix='fixtures-', dir=base)
        cls.root = Path(cls.tmp.name)
        sources = {
            'org/lwjgl/opengl/GL11.java': 'package org.lwjgl.opengl; public class GL11 { public static void glPing() {} public static void glPing(int n) {} }',
            'org/lwjgl/opengl/GL30C.java': 'package org.lwjgl.opengl; public class GL30C { public static void glBindFramebuffer(int a,int b) {} }',
            'org/lwjgl/opengl/GLStatic.java': 'package org.lwjgl.opengl; public interface GLStatic { static void glPing() {} }',
            'org/lwjgl/opengl/ARBFixture.java': 'package org.lwjgl.opengl; public class ARBFixture { public static void glExtension() {} }',
            'org/lwjgl/opengl/GLCapabilities.java': 'package org.lwjgl.opengl; public class GLCapabilities { public boolean OpenGL33; public long glPing; }',
            'Fixture.java': '''import org.lwjgl.opengl.*; import java.util.function.IntConsumer;
public class Fixture {
 static { if (System.nanoTime() > 0) throw new Error("must never be loaded"); }
 public native void nativeMethod();
 public static void call(GLCapabilities caps, int n) {
  GL11.glPing(); GL11.glPing(); GL11.glPing(n);
  GL30C.glBindFramebuffer(0,0); ARBFixture.glExtension(); GLStatic.glPing();
  Runnable r = GL11::glPing; IntConsumer c = GL11::glPing;
  if (caps.OpenGL33) System.out.println(caps.glPing);
  String hint = "org.lwjgl.opengl.NotACall";
  switch(n) {case 1: GL11.glPing(); break; case 7: break; default: break;}
  switch(n) {case 100: break; case 101: break; case 102: break; default: break;}
 }
}'''}
        for name, text in sources.items():
            path = cls.root / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(text)
        subprocess.run([JAVAC, '--release', '17', '-g', '-d', str(cls.root), *[str(cls.root / name) for name in sources]], check=True)
        cls.fixture = (cls.root / 'Fixture.class').read_bytes()
    @classmethod
    def tearDownClass(cls):
        # Only the TemporaryDirectory created in setUpClass, never a user path.
        cls.tmp.cleanup()
    def test_exact_calls_overloads_and_duplicate_sites(self):
        parsed = scanner.parse_class(self.fixture)
        pings = [c for c in parsed['calls'] if c['owner'].endswith('/GL11') and c['kind'] == 'op_b8']
        self.assertEqual(len(pings), 4)
        self.assertEqual({c['descriptor'] for c in pings}, {'()V', '(I)V'})
        self.assertTrue(all(c['line'] is not None for c in pings))
        self.assertEqual(parsed['native_methods'], ['nativeMethod()V'])
    def test_handles_and_fields(self):
        calls = scanner.parse_class(self.fixture)['calls']
        handles = [c for c in calls if c['kind'] == 'invokedynamic_handle' and c['name'] == 'glPing']
        self.assertEqual({c['descriptor'] for c in handles}, {'()V', '(I)V'})
        self.assertTrue(any(c['category'] == 'capability_field' and c['name'] == 'OpenGL33' for c in calls))
        self.assertTrue(any(c['owner'].endswith('GL30C') for c in calls))
        self.assertTrue(any(c['owner'].endswith('ARBFixture') for c in calls))
        self.assertFalse(any(c['owner'].endswith('NotACall') for c in calls))
    def test_ldc_handle(self):
        calls = scanner.parse_class(handle_class())['calls']
        self.assertEqual(len(calls), 1)
        self.assertEqual((calls[0]['name'], calls[0]['kind']), ('glPing', 'ldc_handle'))
    def test_nested_inventory_metadata_and_determinism(self):
        inner = jar_bytes({'Fixture.class': self.fixture, 'assets/test.vert': '#version 330',
                           'fabric.mod.json': json.dumps({'id':'nested', 'version':'1'})})
        path = self.root / 'sample.jar'
        path.write_bytes(jar_bytes({'META-INF/jarjar/nested.jar':inner,
          'META-INF/mods.toml':'[[mods]]\nmodId="fixture"\nversion="1"',
          'META-INF/MANIFEST.MF':'Manifest-Version: 1.0\nImplementation-Version: 1\n',
          'META-INF/versions/21/Future.class':b'ignored', 'root.class':handle_class()}))
        a, b = scanner.scan([path], self.root), scanner.scan([path], self.root)
        self.assertEqual(a, b); self.assertFalse(a['errors']); self.assertEqual(len(a['archives']), 2)
        self.assertEqual(a['archives'][0]['multi_release_entries'], 1)
        self.assertEqual(a['archives'][1]['metadata']['fabric']['id'], 'nested')
        self.assertIn('assets/test.vert', a['archives'][1]['shader_resources'])
        groups = scanner.summarize(a)
        self.assertTrue(any(g['callsites'] > 1 for g in groups))
    def test_malformed_class_and_zip(self):
        for data in (b'', b'not a class', self.fixture[:50]):
            with self.assertRaises((ValueError, IndexError)): scanner.parse_class(data)
        path = self.root / 'bad.jar'; path.write_bytes(b'bad')
        self.assertTrue(scanner.scan([path], self.root)['errors'])
        path.write_bytes(jar_bytes({'bad.class':b'bad'}))
        self.assertTrue(scanner.scan([path], self.root)['errors'])
    def test_size_and_depth_limits(self):
        path = self.root / 'bounded.jar'; path.write_bytes(jar_bytes({'fixture.class': self.fixture}))
        previous = scanner.MAX_TOTAL
        try:
            scanner.MAX_TOTAL = 1
            self.assertTrue(scanner.scan([path], self.root)['errors'])
        finally: scanner.MAX_TOTAL = previous
        path.write_bytes(jar_bytes({'nested.jar':jar_bytes({})}))
        previous = scanner.MAX_DEPTH
        try:
            scanner.MAX_DEPTH = 0
            self.assertTrue(scanner.scan([path], self.root)['errors'])
        finally: scanner.MAX_DEPTH = previous
    def test_variable_instructions(self):
        wide = b'\xc4\x84\x00\x01\x00\x02\xb1'
        self.assertEqual([x[0] for x in scanner.instructions(wide)], [0,6])
        with self.assertRaises(ValueError): list(scanner.instructions(b'\xaa\x00'))
        with self.assertRaises(ValueError): list(scanner.instructions(b'\xc4\x00'))
    def test_metadata_types_budget_and_incomplete_selection(self):
        path = self.root / 'metadata.jar'
        for text in ('null', '[]', '1', '{bad'):
            path.write_bytes(jar_bytes({'fabric.mod.json':text, 'ok.class':handle_class()}))
            value = scanner.scan([path], self.root)
            self.assertTrue(value['errors'])
            self.assertEqual(value['archives'][0]['classes'], 1)
        path.write_bytes(jar_bytes({'META-INF/jarjar/metadata.json':'[]'}))
        self.assertTrue(scanner.scan([path],self.root)['errors'])
        path.write_bytes(jar_bytes({'fabric.mod.json':'{"id":"budget"}'}))
        previous = scanner.MAX_TOTAL
        try:
            scanner.MAX_TOTAL = 1
            self.assertTrue(scanner.scan([path],self.root)['errors'])
        finally: scanner.MAX_TOTAL = previous
        path.write_bytes(jar_bytes({'META-INF/versions/17/Fixture.class':self.fixture}))
        value = scanner.scan([path],self.root)
        self.assertFalse(value['class_selection_complete'])
        import assess_gl_surface as assessment
        self.assertFalse(assessment.build_assessment(value,Path(__file__).resolve().parents[2])['class_selection_complete'])
        self.assertEqual(value['review'][0]['category'],'skipped_multi_release_entry')
        self.assertEqual(scanner.category('org/lwjgl/opengl/GLCapabilities','glPing',True),'capability_field')
        self.assertEqual(scanner.category('org/lwjgl/opengl/GL11','glPing',True),'gl_field_review')
    def test_depth_checked_before_read(self):
        from unittest.mock import patch
        path = self.root / 'depth.jar'
        path.write_bytes(jar_bytes({'nested.jar':jar_bytes({})}))
        previous, reads, original = scanner.MAX_DEPTH, [], zipfile.ZipFile.read
        def tracked(archive, info, *args, **kwargs):
            reads.append(info.filename if hasattr(info,'filename') else info)
            return original(archive, info, *args, **kwargs)
        try:
            scanner.MAX_DEPTH = 0
            with patch.object(zipfile.ZipFile,'read',tracked):
                self.assertTrue(scanner.scan([path],self.root)['errors'])
            self.assertNotIn('nested.jar', reads)
        finally: scanner.MAX_DEPTH = previous
    def test_assessment_is_not_coverage_claim(self):
        import assess_gl_surface as assessment
        call = scanner.parse_class(handle_class())['calls'][0]
        call.update(archive='fixture.jar',entry='Fixture.class',name='nglDrawArrays',descriptor='(III)V')
        inventory=dict(errors=[],archives=[],calls=[call])
        root=Path(__file__).resolve().parents[2]
        value=assessment.build_assessment(inventory,root)
        signature=value['signatures'][0]
        self.assertEqual(signature['provider_hint'],'explicitly_unsupported_native_name')
        self.assertEqual(signature['coremod_syntactically_eligible_sites'],0)
        self.assertEqual(signature['semantic_status'],'requires_manual_contract_review_not_runtime_validated')
        self.assertEqual(assessment.family('glDrawElementsInstancedBaseVertex'),'draw_compute')
        with self.assertRaises(ValueError):
            assessment.build_assessment(dict(inventory,errors=['incomplete']),root)
    def test_interface_reference_evidence(self):
        calls = scanner.parse_class(self.fixture)['calls']
        direct = next(c for c in calls if c['owner'].endswith('/GLStatic'))
        self.assertEqual(direct['kind'], 'op_b8')
        self.assertIs(direct['member_is_interface'], True)
        normal = scanner.parse_class(handle_class())['calls'][0]
        interface = scanner.parse_class(handle_class(interface=True))['calls'][0]
        self.assertIs(normal['member_is_interface'], False)
        self.assertIs(interface['member_is_interface'], True)
        self.assertEqual(interface['handle_kind'], 6)
        path = self.root / 'schema.jar'
        path.write_bytes(jar_bytes({'Fixture.class': self.fixture}))
        self.assertEqual(scanner.scan([path], self.root)['schema_version'], 2)

    def test_coremod_shared_mapping_carriers_and_old_inventory(self):
        import assess_gl_surface as assessment
        root = Path(__file__).resolve().parents[2]
        mappings = assessment.load_mappings(root)
        self.assertEqual(len(mappings), 37)
        base = dict(owner='org/lwjgl/opengl/GL30C', name='glBindFramebuffer', descriptor='(II)V',
                    kind='op_b8', member_is_interface=False)
        calls = [base, dict(base, kind='ldc_handle', handle_kind=6),
                 dict(base, kind='invokedynamic_handle', handle_kind=6),
                 dict(base, member_is_interface=True), dict(base, kind='op_b6'),
                 dict(base, kind='ldc_handle', handle_kind=5),
                 dict(base, kind='bootstrap_handle', handle_kind=6),
                 dict(base, descriptor='(I)V'), dict(base, owner='org/lwjgl/opengl/GL31')]
        legacy = dict(base)
        del legacy['member_is_interface']
        calls.append(legacy)
        counts = assessment.coremod_match_counts(calls, mappings)
        self.assertEqual(counts['coremod_candidate_sites'], 4)
        self.assertEqual(counts['coremod_syntactically_eligible_sites'], 3)
        self.assertEqual(counts['coremod_interface_unknown_sites'], 1)
        self.assertEqual(counts['coremod_syntactically_eligible_by_carrier'],
                         dict(direct=1, ldc_handle=1, invokedynamic_handle=1))
        scissor = dict(base, owner='org/lwjgl/opengl/GL11', name='glScissor', descriptor='(IIII)V')
        scissor_counts = assessment.coremod_match_counts([scissor,
            dict(scissor, owner='org/lwjgl/opengl/GL11C'),
            dict(scissor, owner='org/lwjgl/opengl/GL30'),
            dict(scissor, descriptor='(FFFF)V'), dict(scissor, member_is_interface=True)], mappings)
        self.assertEqual(scissor_counts['coremod_syntactically_eligible_sites'], 1)
        call = scanner.parse_class(handle_class())['calls'][0]
        call.update(base, archive='fixture.jar', entry='Fixture.class')
        inventory = dict(schema_version=2, errors=[], archives=[], calls=[call])
        result = assessment.build_assessment(inventory, root)
        self.assertEqual(result['schema_version'], 2)
        self.assertIn(assessment.MAPPINGS, result['source_hashes'])
        self.assertEqual(result['signatures'][0]['coremod_syntactically_eligible_sites'], 1)
        del call['member_is_interface']
        inventory['schema_version'] = 1
        result = assessment.build_assessment(inventory, root)
        self.assertEqual(result['signatures'][0]['coremod_syntactically_eligible_sites'], 0)
        self.assertEqual(result['signatures'][0]['coremod_interface_unknown_sites'], 1)
        for version in (True, 3):
            with self.assertRaises(ValueError):
                assessment.build_assessment(dict(inventory, schema_version=version), root)

    def test_coremod_mapping_rejects_invalid_contracts(self):
        import assess_gl_surface as assessment
        import copy
        root = Path(__file__).resolve().parents[2]
        data = json.loads((root / assessment.MAPPINGS).read_text(encoding='utf-8'))
        target = self.root / 'mapping-contract'
        path = target / assessment.MAPPINGS
        path.parent.mkdir(parents=True, exist_ok=True)
        invalid = [dict(data, schema_version=True), dict(data, unknown=1), dict(data, mappings=[]),
                   dict(data, mappings=data['mappings'] * 2)]
        for key, value in [('source_owner', 'org.lwjgl.opengl.GL30'), ('descriptor', '(J)V'),
                           ('target_owner', 'java/lang/System'), ('target_name', 'other'),
                           ('unknown', 'value'), ('name', 42)]:
            changed = copy.deepcopy(data)
            changed['mappings'][0][key] = value
            invalid.append(changed)
        for changed in invalid:
            path.write_text(json.dumps(changed), encoding='utf-8')
            with self.assertRaises(ValueError):
                assessment.load_mappings(target)
        # JSON numbers 1 and 1.0 have the same meaning in production JavaScript; booleans do not.
        path.write_text(json.dumps(dict(data, schema_version=1.0)), encoding='utf-8')
        self.assertEqual(len(assessment.load_mappings(target)), 37)

    def test_complete_raw_program_mapping_surface(self):
        import assess_gl_surface as assessment
        root = Path(__file__).resolve().parents[2]
        mappings = assessment.load_mappings(root)
        self.assertEqual(len(mappings), 37)
        for owner, name, descriptor in mappings:
            base = dict(owner=owner, name=name, descriptor=descriptor, kind='op_b8', member_is_interface=False)
            calls = [base, dict(base, kind='ldc_handle', handle_kind=6),
                     dict(base, kind='invokedynamic_handle', handle_kind=6),
                     dict(base, member_is_interface=True), dict(base, descriptor=descriptor + 'X'),
                     dict(base, kind='bootstrap_handle', handle_kind=6)]
            counts = assessment.coremod_match_counts(calls, mappings)
            self.assertEqual(counts['coremod_syntactically_eligible_sites'], 3, (owner, name, descriptor))
        for name in ('glEnable', 'glDisable', 'glLogicOp'):
            self.assertIn(('org/lwjgl/opengl/GL20', name, '(I)V'), mappings)
            self.assertNotIn(('org/lwjgl/opengl/GL21', name, '(I)V'), mappings)
        self.assertIn(('org/lwjgl/opengl/GL43', 'glCreateShader', '(I)I'), mappings)
        self.assertNotIn(('org/lwjgl/opengl/GL20C', 'glCreateShader', '(I)I'), mappings)
        self.assertNotIn(('net/minecraft/client/renderer/ShaderInstance', 'glDeleteShader', '(I)V'), mappings)
        for name in ('glAttachShader', 'glDeleteShader'):
            self.assertEqual(scanner.category('com/mojang/blaze3d/platform/GlStateManager', name), 'gl_wrapper_call')
            self.assertIsNone(scanner.category('com/mojang/blaze3d/platform/GlStateManager', name, True))
        self.assertIsNone(scanner.category('com/mojang/blaze3d/platform/GlStateManager', 'glCompileShader'))

    def test_record_budget(self):
        with self.assertRaisesRegex(ValueError,'reference record count limit'):
            scanner.parse_class(handle_class(),max_records=0)
        self.assertEqual(len(scanner.parse_class(handle_class(),max_records=1)['calls']),1)
    def test_non_gl_filter(self):
        self.assertIsNone(scanner.category('java/lang/System','nanoTime'))
        self.assertEqual(scanner.category('org/lwjgl/system/JNI','callPV'), 'native_dispatch')
        self.assertEqual(scanner.category('org/lwjgl/glfw/GLFW','glfwMakeContextCurrent'), 'context_window')

if __name__ == '__main__': unittest.main(verbosity=2)
