"""Trust-boundary tests for per-class coverage comparison; no Java/GPU/dependencies."""
import importlib.util
from pathlib import Path
import tempfile
import unittest
import sys
sys.dont_write_bytecode = True

spec=importlib.util.spec_from_file_location('coverage',Path(__file__).with_name('compare_gl33_coverage.py'))
coverage=importlib.util.module_from_spec(spec)
spec.loader.exec_module(coverage)

class CoverageComparisonRegression(unittest.TestCase):
    def parse(self,text):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/'report.log'
            path.write_text(text,encoding='utf-8-sig')
            return coverage.parse(path)

    def test_partial_report_is_not_success(self):
        with self.assertRaisesRegex(ValueError,'no completed TOTAL'):
            self.parse('  [REWRITTEN] fixture.Draw\n')
        with self.assertRaisesRegex(ValueError,'every candidate'):
            self.parse('TOTAL candidates=2 convert=2 incomplete=0 mappings=208\n')

    def test_duplicate_class_occurrences_retained(self):
        doc=self.parse('  [REWRITTEN] fixture.Draw\n  [INCOMPLETE] fixture.Draw missing=[glMissing()V]\nTOTAL candidates=2 convert=1 incomplete=1 mappings=208\n')
        self.assertEqual(2,len(doc['classes']['fixture.Draw']))
        result=coverage.compare(doc,doc)
        self.assertEqual(2,len(result['rows']))
        self.assertTrue(all(row['change']=='unchanged' for row in result['rows']))

    def test_unblocking_and_remaining_blocker_changes_distinguished(self):
        before=self.parse('  [INCOMPLETE] fixture.Unblocked missing=[glOld()V]\n  [INCOMPLETE] fixture.StillBlocked missing=[glA()V, glB()V]\nTOTAL candidates=2 convert=0 incomplete=2 mappings=208\n')
        after=self.parse('  [REWRITTEN] fixture.Unblocked\n  [INCOMPLETE] fixture.StillBlocked missing=[glB()V]\nTOTAL candidates=2 convert=1 incomplete=1 mappings=250\n')
        result=coverage.compare(before,after)
        rows={row['class_name']:row for row in result['rows']}
        self.assertEqual('conversion changed',rows['fixture.Unblocked']['change'])
        self.assertEqual('blocking signatures changed',rows['fixture.StillBlocked']['change'])
        self.assertIn('glB()V',coverage.render(result))

    def test_added_removed_candidates_not_hidden(self):
        before=self.parse('  [REWRITTEN] fixture.Old\nTOTAL candidates=1 convert=1 incomplete=0 mappings=208\n')
        after=self.parse('  [NO_GL] fixture.New\nTOTAL candidates=1 convert=1 incomplete=0 mappings=250\n')
        result=coverage.compare(before,after)
        self.assertEqual({'added candidate','removed candidate'},{row['change'] for row in result['rows']})

if __name__=='__main__': unittest.main(verbosity=2)
