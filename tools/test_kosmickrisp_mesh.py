"""Offline checks for the Field direct mesh patch set."""
import hashlib
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = ROOT / 'optional/kosmickrisp-mesh'


class MeshPackageTests(unittest.TestCase):
    def test_starting_point_uses_launcher_sources(self):
        if __package__:
            from .arc_survey_transcript import TRANSCRIPT, transcript
        else:
            from arc_survey_transcript import TRANSCRIPT, transcript
        self.assertEqual(TRANSCRIPT.read_text(), transcript(), "Regenerate with tools/arc_survey_transcript.py")

    def test_pin_covers_every_patch_in_order(self):
        pin = json.loads((PACKAGE / 'pin.json').read_text())
        for key in ('revision', 'patchedTree'):
            self.assertRegex(pin[key], '^[0-9a-f]{40}$')
        files = sorted((PACKAGE / 'patches').glob('*.patch'))
        self.assertTrue(files)
        self.assertEqual([f.name for f in files], [p['file'] for p in pin['patches']])
        for path, entry in zip(files, pin['patches']):
            self.assertEqual(hashlib.sha256(path.read_bytes()).hexdigest(), entry['sha256'])
            self.assertIn('Generated-by: LLM', path.read_text().split('diff --git')[0])
            for line in path.read_text().splitlines():
                if line.startswith('diff --git '):
                    self.assertTrue(line.startswith('diff --git a/src/kosmickrisp/'), line)
                    self.assertIn(' b/src/kosmickrisp/', line)

    def test_arc_stages_share_a_payload_and_bindings(self):
        sources = [(PACKAGE / 'arc-survey' / (stage + '.glsl')).read_text()
                   for stage in ('mesh', 'task')]
        self.assertEqual(*(source.split('taskPayloadSharedEXT Tree tree;')[0] for source in sources))
        for source in sources:
            self.assertIn('taskPayloadSharedEXT Tree tree;', source)
            self.assertIn('readonly buffer Paths', source)


if __name__ == '__main__':
    unittest.main()
