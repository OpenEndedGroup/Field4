import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from field_inspection import export_review_evidence, inspection_script

class ReviewExportTest(unittest.TestCase):
    def test_export_preserves_reference_and_checks_image_identity(self):
        png = b'\x89PNG\r\n\x1a\nfixture'
        digest = hashlib.sha256(png).hexdigest()
        note = dict(id='annotation', evidence={kind: dict(sha256=digest) for kind in ('context', 'crop')})
        inbox = dict(notes=[dict(id='older-note'), note])
        with tempfile.TemporaryDirectory() as directory:
            files = export_review_evidence(inbox, directory, lambda _: png)
            self.assertEqual(len(files), 1)
            self.assertEqual(json.loads(Path(files[0]['note']).read_text()), note)
            self.assertEqual(Path(files[0]['crop']).read_bytes(), png)
            with self.assertRaises(ValueError):
                export_review_evidence(inbox, directory, lambda _: b'wrong image')
            note['evidence']['crop']['sha256'] = '../secret'
            with self.assertRaises(ValueError):
                export_review_evidence(inbox, directory, lambda _: png)

    def test_script_keeps_manual_publish_disabled(self):
        script = inspection_script('view', pick=dict(x=.2, y=.3, kind='point'))
        self.assertIn('api.pick(request.pick.x,request.pick.y,request.pick.kind', script)
        self.assertNotIn('publish:true', script)


class ReviewReplyClientTest(unittest.IsolatedAsyncioTestCase):
    async def test_reply_uses_bounded_note_api_and_read_only_sessions_cannot_write(self):
        from field_inspection import reply_review_note
        from types import SimpleNamespace
        from unittest.mock import patch
        import io
        captured=[]
        def open_request(request, **kwargs):
            captured.append(request)
            return io.BytesIO(b'{"ok":true,"note":{"version":3}}')
        args=dict(note_id='note-id',text='Persistent finding',actor='test-agent',checked_revision='r',expected_version=2)
        with patch('urllib.request.urlopen',side_effect=open_request):
            answer=await reply_review_note(SimpleNamespace(port=9811,read_only=False),'view',**args)
            self.assertTrue(answer['ok'])
            self.assertEqual(json.loads(captured[0].data)['reply'],'Persistent finding')
            self.assertEqual(captured[0].method,'POST')
            self.assertIn('/three-review-note?',captured[0].full_url)
            answer=await reply_review_note(SimpleNamespace(port=9811,read_only=True),'view',**args)
            self.assertFalse(answer['ok'])
            self.assertEqual(len(captured),1)


class XrayInspectionTest(unittest.IsolatedAsyncioTestCase):
    async def test_inbox_read_rejects_xray_mutation_before_opening_browser(self):
        from field_inspection import inspect_view
        for kwargs in ({"xray": False}, {"xray_opacity": .2}):
            with self.assertRaisesRegex(ValueError, "cannot also change"):
                await inspect_view(None, 'view', received=True, **kwargs)

    def test_xray_parameters_are_explicit_and_do_not_publish_a_note(self):
        script = inspection_script('view', xray=False, xray_opacity=.2)
        request = json.loads(script.split('const request = ', 1)[1].split(';', 1)[0])
        self.assertFalse(request['xray'])
        self.assertEqual(request['xrayOpacity'], .2)
        self.assertNotIn('publish:true', script)


class ViewResolutionTest(unittest.TestCase):
    """`inspect-view` names a view by the iframe's uid or by its box; run the page script for real."""

    HARNESS = r"""
const views = JSON.parse(process.argv[1]);
const calls = [];
function viewer(uid) {
    return { location: { href: 'https://localhost/threejs?uid=' + encodeURIComponent(uid) },
        document: { querySelectorAll: () => [] },
        FieldInspector: { snapshot: () => ({ partIds: ['p'] }),
            sectionAt: (r) => calls.push(['sectionAt', r]),
            sectionLoops: (o) => { calls.push(['sectionLoops', o]); return { parts: [] }; },
            frameSection: (w, o) => { calls.push(['frameSection', w]); return { window: w }; } } };
}
globalThis.window = { location: { href: 'https://localhost/index.html' },
    document: { querySelectorAll: () => views.map(uid => ({ contentWindow: viewer(uid) })) } };
const body = require('fs').readFileSync(0, 'utf8');
const AsyncFunction = Object.getPrototypeOf(async function () {}).constructor;
new AsyncFunction(body)().then(
    r => console.log(JSON.stringify({ ok: true, r, calls })),
    e => console.log(JSON.stringify({ ok: false, error: e.message })));
"""

    BOX = '9ca4f1c1-02b9-4a14-8d68-c52e688179c1'
    VIEW = '51a71e04-dbfe-30f2-ba0b-3f1e457980ea_' + BOX + '_three'

    def run_script(self, views, view_id, **kwargs):
        import shutil, subprocess
        if not shutil.which('node'):
            self.skipTest('node is not installed')
        script = inspection_script(view_id, wait_ms=200, **kwargs)
        out = subprocess.run(['node', '-e', self.HARNESS, json.dumps(views)], input=script,
                             capture_output=True, text=True, timeout=30)
        self.assertEqual(out.returncode, 0, out.stderr)
        return json.loads(out.stdout.strip().splitlines()[-1])

    def test_a_box_uid_names_its_one_view(self):
        answer = self.run_script([self.VIEW, 'other_box_three'], self.BOX)
        self.assertTrue(answer['ok'], answer)
        self.assertEqual(answer['r']['viewId'], self.VIEW)

    def test_the_full_view_id_still_works(self):
        self.assertTrue(self.run_script([self.VIEW], self.VIEW)['ok'])

    def test_an_ambiguous_box_lists_its_views_and_a_channel_settles_it(self):
        views = [self.VIEW, self.VIEW.replace('_three', '_plan')]
        answer = self.run_script(views, self.BOX)
        self.assertFalse(answer['ok'])
        self.assertIn('ambiguous', answer['error'])
        self.assertIn(views[1], answer['error'])
        self.assertEqual(self.run_script(views, self.BOX, channel='plan')['r']['viewId'], views[1])

    def test_a_missing_view_lists_what_is_rendered(self):
        answer = self.run_script([self.VIEW], 'no-such-box')
        self.assertFalse(answer['ok'])
        self.assertIn('Rendered views on this page: ' + self.VIEW, answer['error'])

    def test_section_calls_are_passed_through_in_order(self):
        answer = self.run_script([self.VIEW], self.BOX, section_at={'normal': [1, 0, 0], 'offset': 10000},
                                 frame_section={'window': {'u': [0, 1], 'v': [0, 1]}}, section_loops=True)
        self.assertTrue(answer['ok'], answer)
        self.assertEqual([c[0] for c in answer['calls']], ['sectionAt', 'frameSection', 'sectionLoops'])
        self.assertEqual(answer['calls'][0][1]['offset'], 10000)
        self.assertIn('sectionLoops', answer['r'])
