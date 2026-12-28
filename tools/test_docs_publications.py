from __future__ import annotations

import contextlib
import io
import json
import subprocess
import hashlib
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import AsyncMock, patch
from types import SimpleNamespace

import docs_publications as publications


class DocsPublicationsTest(unittest.TestCase):
    def test_capture_uses_shared_managed_node_when_path_node_cannot_start(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            broken = root/'broken/bin/node'
            node = root/'home/.gradle/nodejs/node-v24.0.0/bin/node'
            for path, body in ((broken, 'exit 1'), (node, 'echo v24.0.0')):
                path.parent.mkdir(parents=True)
                path.write_text(f'#!/bin/sh\n{body}\n')
                path.chmod(0o755)
            env = {'PATH': str(broken.parent), 'HOME': str(root/'home'), 'NVM_DIR': str(root/'nvm')}
            with patch.multiple(publications, ROOT=root/'repo'), \
                 patch.dict(publications.os.environ, env, clear=True), \
                 patch('verification_runtime.HOMEBREW_NODES', ()), \
                 patch('verification_runtime.Path.home', return_value=root/'home'):
                self.assertEqual(publications.publication_node(), str(node))

    def test_native_recipes_reuse_real_docs_captures_without_executing_compile_only(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root/'src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt'
            source.parent.mkdir(parents=True)
            source.write_text('internal val EXECUTE = setOf()\ninternal val COMPILE_ONLY = setOf("gpu")')
            docs = root/'public/docs'
            document = docs/'assets/agent_transcripts/gpu/metadata.edn'
            document.parent.mkdir(parents=True)
            document.write_text('authored document')
            transcript = root/'dev_docs/agents/transcripts/gpu.yaml'
            transcript.parent.mkdir(parents=True)
            transcript.write_text('operations: []')
            image = docs/'assets/gpu.png'
            image.write_bytes(b'real runner image fixture')
            (docs/'graphics.md').write_text('```diffstatic_runner {capture="native-window" '
                'capture-profile="linux-nvidia" screenshot="assets/gpu.png" '
                'macro-file="../../dev_docs/agents/transcripts/gpu.yaml" capture-box="renderer"}\n```')
            with patch.multiple(publications, ROOT=root, DOCS=docs):
                recipe, = publications.recipes('gallery')
                self.assertTrue(recipe['retainedNative'])
                self.assertEqual(recipe['nativeCaptures'][0]['uid'], 'renderer')
                before = publications.recipe_sources(recipe)
                self.assertIn('public/docs/assets/gpu.png', before)
                image.write_bytes(b'refreshed real capture fixture')
                self.assertNotEqual(publications.recipe_sources(recipe), before)

    def test_native_capture_depends_on_its_fence_not_the_rest_of_the_page(self):
        """A new starting point on the gallery page leaves every other native publication fresh;
        changing the capture's own fence (its alt text, its box) still invalidates it."""
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root/'src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt'
            source.parent.mkdir(parents=True)
            source.write_text('internal val EXECUTE = setOf()\ninternal val COMPILE_ONLY = setOf("gpu")')
            docs = root/'public/docs'
            (docs/'assets/agent_transcripts/gpu').mkdir(parents=True)
            (docs/'assets/agent_transcripts/gpu/metadata.edn').write_text('authored document')
            (root/'dev_docs/agents/transcripts').mkdir(parents=True)
            (root/'dev_docs/agents/transcripts/gpu.yaml').write_text('operations: []')
            (docs/'assets/gpu.png').write_bytes(b'real runner image fixture')
            fence = ('```diffstatic_runner {capture="native-window" screenshot="assets/gpu.png" alt="ALT" '
                     'macro-file="../../dev_docs/agents/transcripts/gpu.yaml" capture-box="BOX"}\n'
                     '// body\n```\n')
            page = docs/'agent_transcripts.md'

            def write(prose='', alt='A glowing sphere', box='renderer'):
                page.write_text('### gpu\n\n' + fence.replace('ALT', alt).replace('BOX', box)
                                + '\n### other\n\nAnother starting point.\n' + prose)

            key = 'public/docs/agent_transcripts.md#capture-box=renderer'
            with patch.multiple(publications, ROOT=root, DOCS=docs):
                write()
                recipe, = publications.recipes('gallery')
                before = publications.recipe_sources(recipe)
                self.assertIn(key, before)
                self.assertNotIn('public/docs/agent_transcripts.md', before)

                write(prose='\n### new_entry\n\nA brand new starting point.\n')
                recipe, = publications.recipes('gallery')
                self.assertEqual(publications.recipe_sources(recipe), before)

                write(alt='A dim sphere')
                recipe, = publications.recipes('gallery')
                self.assertNotEqual(publications.recipe_sources(recipe)[key], before[key])

                write(box='other_renderer')
                self.assertIsNone(publications.source_digest(key))
                recipe, = publications.recipes('gallery')
                self.assertNotIn(key, publications.recipe_sources(recipe))

    def test_classification_accepts_multiple_names_on_a_line_and_ignores_comments(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root/'src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt'
            source.parent.mkdir(parents=True)
            source.write_text('internal val EXECUTE = setOf("one", "two", // "not_a_recipe"\n "three", "morpho_circuit_search")\n'
                              'internal val COMPILE_ONLY = setOf("native")')
            docs = root/'public/docs'
            for name in ('one', 'two', 'three', 'morpho_circuit_search', 'not_a_recipe', 'native'):
                path = docs/f'assets/agent_transcripts/{name}/metadata.edn'
                path.parent.mkdir(parents=True)
                path.write_text('document')
            with patch.multiple(publications, ROOT=root, DOCS=docs):
                recipes = publications.recipes('gallery')
                self.assertEqual([r['name'] for r in recipes], ['one', 'two', 'three', 'morpho_circuit_search'])
                self.assertFalse(recipes[0]['longCompute'])
                self.assertTrue(recipes[-1]['longCompute'])

    def test_shared_runtime_and_source_invalidation(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            docs = root / 'public/docs'
            storage = docs / 'assets/web_publications'
            source = docs / 'assets/example/metadata.edn'
            source.parent.mkdir(parents=True)
            source.write_text('source document')
            loose = source.with_name('box_code_.kt')
            loose.write_text('println(1)')
            archive = root / 'capture.zip'
            manifest = {'version': 1, 'capturedAt': '2026-10-28T00:00:00Z', 'outputs': [
                {'uid': 'a', 'channel': 'lines', 'path': 'outputs/0.html', 'kinds': ['svg'], 'warnings': []}]}
            with zipfile.ZipFile(archive, 'w') as out:
                out.writestr('document/metadata.edn', 'captured document')
                out.writestr('document/outputs.json', json.dumps(manifest))
                out.writestr('outputs/0.html', '<script src="../publication-font.js"></script><svg/>')
                out.writestr('publication-font.js', 'shared font runtime')
            with patch.multiple(publications, ROOT=root, DOCS=docs, PUBLICATIONS=storage, CATALOG=storage/'catalog.json'):
                sources = publications.source_files('assets/example/metadata.edn')
                self.assertIn('public/docs/assets/example/box_code_.kt', sources)
                for name in ('first', 'second'):
                    folder = docs/'assets'/name
                    folder.mkdir()
                    (folder/'metadata.edn').write_text(source.read_text())
                    (folder/loose.name).write_text(loose.read_text())
                    source_path = f'assets/{name}/metadata.edn'
                    publications.install(archive, name=name, source=source_path,
                                         sources=publications.source_files(source_path))
                self.assertEqual(len(list((storage/'runtime').rglob('*.js'))), 1)
                html = (storage/'first/outputs/0.html').read_text()
                self.assertIn('../../runtime/', html)
                self.assertNotIn('../publication-font.js', html)
                self.assertEqual(len(publications.registry()['documents']), 2)
                (docs/'assets/first'/loose.name).write_text('println(2)')
                with self.assertRaisesRegex(ValueError, 'Stale publication.*box_code_'):
                    publications.registry()

    def test_capture_failure_keeps_previous_publication(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            target = root/'sample'
            target.mkdir()
            (target/'keep').write_text('previous capture')
            archive = root/'bad.zip'
            with zipfile.ZipFile(archive, 'w') as out:
                out.writestr('document/outputs.json', json.dumps({'outputs': [
                    {'channel': 'missing', 'warnings': ['No rendered output']}]}))
            with patch.multiple(publications, PUBLICATIONS=root, CATALOG=root/'catalog.json'):
                with self.assertRaisesRegex(ValueError, 'no captured'):
                    publications.install(archive, name='sample', source='assets/sample/metadata.edn', sources={})
            self.assertEqual((target/'keep').read_text(), 'previous capture')

    def test_gitignored_runtime_state_is_not_a_source(self):
        # 2026-11-01: five gitignored backups/*.before-inline-* copies, written when Field opened the
        # document in the primary checkout, made canonical_graphics stale there and the docs build fail.
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            subprocess.run(['git', 'init', '-q', str(root)], check=True)
            (root/'.gitignore').write_text('**/backups/\n')
            folder = root/'public/docs/assets/example'
            (folder/'backups').mkdir(parents=True)
            (folder/'metadata.edn').write_text('document')
            (folder/'box_code_.kt').write_text('println(1)')
            (folder/'backups/box_code_.kt.before-inline-1').write_text('println(0)')
            with patch.multiple(publications, ROOT=root, DOCS=root/'public/docs'):
                sources = publications.source_files('assets/example/metadata.edn')
            self.assertIn('public/docs/assets/example/box_code_.kt', sources)  # untracked but not ignored
            self.assertNotIn('public/docs/assets/example/backups/box_code_.kt.before-inline-1', sources)


class PublicationRefreshTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.docs = self.root/'public/docs'
        self.storage = self.docs/'assets/web_publications'
        self.source = 'assets/example/metadata.edn'
        self.file = self.docs/self.source
        self.file.parent.mkdir(parents=True)
        self.file.write_text('example')
        self.recipe = {'name': 'example', 'source': self.source}
        self.enterContext(patch.multiple(publications, ROOT=self.root, DOCS=self.docs,
                                        PUBLICATIONS=self.storage, CATALOG=self.storage/'catalog.json'))
        self.enterContext(patch.object(publications, 'capture_digest', return_value='publisher-v1'))
        self.enterContext(patch.object(publications, 'recipes', side_effect=lambda group: [self.recipe] if group == 'gallery' else []))

    def record(self):
        publications.record_empty(self.recipe, publications.recipe_sources(self.recipe))

    def test_new_document_runs_once_and_empty_result_is_cached(self):
        async def capture(recipes, **kwargs):
            self.assertEqual(recipes, [self.recipe])
            self.record()
            return [{'name': 'example', 'ok': True, 'channels': 0}]
        with patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)) as runner:
            self.assertEqual(publications.sync_publications()['refreshed'], 1)
            self.assertEqual(publications.sync_publications()['refreshed'], 0)
            self.assertEqual(runner.await_count, 1)

    def test_freshness_tracks_new_sidecars_and_publisher_changes(self):
        self.record()
        self.assertEqual(publications.pending_recipes([self.recipe], mode='strict'), [])
        self.file.with_name('new_code_.kt').write_text('display("new", 1)')
        self.assertEqual(publications.pending_recipes([self.recipe], mode='incremental'), [self.recipe])
        self.record()
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'):
            self.assertEqual(publications.pending_recipes([self.recipe], mode='strict'), [self.recipe])

    def test_capture_free_check_is_read_only_and_missing_recipe_fails(self):
        with patch.object(publications, 'capture', new=AsyncMock()) as runner:
            with self.assertRaisesRegex(ValueError, 'need refresh'):
                publications.sync_publications(mode='never')
            self.record()
            before = publications.CATALOG.stat().st_mtime_ns
            publications.sync_publications(mode='never')
            self.assertEqual(publications.CATALOG.stat().st_mtime_ns, before)
            runner.assert_not_awaited()

    def test_failure_preserves_previous_record_and_fails_build(self):
        self.record()
        before = publications.CATALOG.read_bytes()
        self.file.write_text('changed')
        with patch.object(publications, 'capture', new=AsyncMock(return_value=[
                {'name': 'example', 'ok': False, 'error': 'real run failed'}])):
            with self.assertRaisesRegex(ValueError, 'real run failed'):
                publications.sync_publications()
        self.assertEqual(publications.CATALOG.read_bytes(), before)

    def test_capture_timeout_gets_one_fresh_session_retry(self):
        calls = []
        async def capture(recipes, **kwargs):
            calls.append(recipes)
            if len(calls) == 1:
                return [{'name': 'example', 'ok': False, 'error': 'Output capture exceeded 30 seconds'}]
            self.record()
            return [{'name': 'example', 'ok': True, 'channels': 0}]
        with patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)):
            self.assertEqual(publications.sync_publications()['refreshed'], 1)
        self.assertEqual(len(calls), 2)

    def test_a_dropped_websocket_gets_one_fresh_session_retry(self):
        calls = []
        async def capture(recipes, **kwargs):
            calls.append(recipes)
            if len(calls) == 1:
                return [{'name': 'example', 'ok': False,
                         'error': 'ConnectionClosedError: no close frame received or sent [code=1006]'}]
            self.record()
            return [{'name': 'example', 'ok': True, 'channels': 0}]
        with patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)):
            self.assertEqual(publications.sync_publications()['refreshed'], 1)
        self.assertEqual(len(calls), 2)

    def test_a_bare_backdoor_timeout_gets_one_fresh_session_retry(self):
        calls = []
        async def capture(recipes, **kwargs):
            calls.append(recipes)
            if len(calls) == 1:
                return [{'name': 'example', 'ok': False, 'error': 'TimeoutError'}]
            self.record()
            return [{'name': 'example', 'ok': True, 'channels': 0}]
        with patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)):
            self.assertEqual(publications.sync_publications()['refreshed'], 1)
        self.assertEqual(len(calls), 2)

    def fake_backdoor(self, collisions: int):
        import field_backdoor as fb
        started = []
        class Backdoor:
            def __init__(self, *, port, **_kwargs):
                self.port, self.managed_process = port, object()
                started.append(self)
            async def ensure_server(self):
                if len(started) <= collisions:
                    raise fb.BackdoorError(f"Port {self.port} {publications.PORT_COLLISION}: the server belongs to elsewhere")
            async def connect(self): pass
            async def close(self): pass
        class Log:
            def __init__(self, *_args): pass
            def close(self): pass
        ports = iter(range(9620, 9640))
        fakes = contextlib.ExitStack()
        fakes.enter_context(patch.multiple(fb, FieldBackdoor=Backdoor, SessionLogger=Log))
        fakes.enter_context(patch.object(publications, 'publication_port', lambda: next(ports)))
        return started, fakes

    def test_a_port_taken_by_another_checkout_starts_on_the_next_free_port(self):
        import asyncio
        started, fakes = self.fake_backdoor(collisions=1)
        with fakes, patch.object(publications, 'publication_node', return_value=None):
            self.assertEqual(asyncio.run(publications.capture([], port=None, force=True)), [])
        self.assertEqual([b.port for b in started], [9620, 9621])

    def test_an_explicit_port_or_a_port_that_stays_taken_still_fails(self):
        import asyncio
        import field_backdoor as fb
        for port, collisions, attempts in ((9600, 1, 1), (None, 99, publications.PORT_COLLISION_ATTEMPTS)):
            started, fakes = self.fake_backdoor(collisions=collisions)
            with fakes, patch.object(publications, 'publication_node', return_value=None):
                with self.assertRaisesRegex(fb.BackdoorError, 'did not start'):
                    asyncio.run(publications.capture([], port=port, force=True))
            self.assertEqual(len(started), attempts)

    def test_a_real_failure_is_not_retried(self):
        with patch.object(publications, 'capture', new=AsyncMock(return_value=[
                {'name': 'example', 'ok': False, 'error': 'Box interrupted: compile error'}])) as runner:
            with self.assertRaisesRegex(ValueError, 'compile error'):
                publications.sync_publications()
            self.assertEqual(runner.await_count, 1)

    def test_persistent_capture_timeout_fails_after_one_retry(self):
        with patch.object(publications, 'capture', new=AsyncMock(return_value=[
                {'name': 'example', 'ok': False, 'error': 'Output capture exceeded 30 seconds'}])) as runner:
            with self.assertRaisesRegex(ValueError, 'Output capture exceeded'):
                publications.sync_publications()
            self.assertEqual(runner.await_count, 2)

    def test_removing_recipe_retires_its_record(self):
        self.record()
        with patch.object(publications, 'recipes', return_value=[]):
            with self.assertRaisesRegex(ValueError, 'removed recipes'):
                publications.sync_publications(mode='never')
            publications.sync_publications()
        self.assertEqual(publications.catalog()['emptyDocuments'], {})

    def test_always_mode_refreshes_unchanged_documents(self):
        self.record()
        self.assertEqual(publications.pending_recipes([self.recipe], mode='always'), [self.recipe])

    def test_missing_channel_or_runtime_needs_repair(self):
        folder = self.storage/'example'
        (folder/'document').mkdir(parents=True)
        (folder/'outputs').mkdir()
        (folder/'document/metadata.edn').write_text('captured document')
        (folder/'document/outputs.json').write_text(json.dumps({'version': 1, 'outputs': [{'path': 'outputs/0.html'}]}))
        entry = {'file': 'assets/web_publications/example/document/metadata.edn',
                 'outputs': 'assets/web_publications/example/document/outputs.json', 'channels': 1,
                 'sources': publications.recipe_sources(self.recipe), 'captureDigest': 'publisher-v1'}
        publications.write_catalog({'version': 1, 'documents': {self.source: entry}})
        self.assertIn('missing captured channel', publications.publication_problem(entry))
        self.assertEqual(publications.pending_recipes([self.recipe], mode='incremental'), [self.recipe])
        runtime_hash = hashlib.sha256(b'font runtime').hexdigest()[:20]
        (folder/'outputs/0.html').write_text(f'<script src="../../runtime/{runtime_hash}/font.js"></script>')
        self.assertIn('missing runtime', publications.publication_problem(entry))
        runtime = self.storage/f'runtime/{runtime_hash}/font.js'
        runtime.parent.mkdir(parents=True)
        runtime.write_text('font runtime')
        self.assertIsNone(publications.publication_problem(entry))
        self.assertEqual(publications.pending_recipes([self.recipe], mode='incremental'), [])
        entry['files'] = publications.snapshot_hashes(entry)
        publications.write_catalog({'version': 1, 'documents': {self.source: entry}})
        (folder/'outputs/0.html').write_text('changed during merge')
        self.assertIn('captured file changed', publications.publication_problem(entry))
        self.assertEqual(publications.pending_recipes([self.recipe], mode='incremental'), [self.recipe])
        self.file.with_name('added_code_.kt').write_text('println(1)')
        with self.assertRaisesRegex(ValueError, 'source file set changed'):
            publications.registry()



class DigestOnlyFailuresKeepTheirCapture(unittest.TestCase):
    """2026-11-16..17: every viewer change recaptured all 227 publications and bounced on whichever
    untouched page stalled. A page pending only for the capture digest that fails keeps its
    previous capture, recorded as deferred."""

    setUp = PublicationRefreshTest.setUp
    record = PublicationRefreshTest.record

    def failing(self):
        return patch.object(publications, 'capture', new=AsyncMock(return_value=[
            {'name': 'example', 'ok': False, 'error': "Uncaptured channels: ['fit: No rendered output']"}]))

    def test_a_digest_only_failure_keeps_the_record_and_check_accepts_the_deferral(self):
        self.record()
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'):
            with self.failing():
                publications.sync_publications()
            index = publications.catalog()
            self.assertEqual(index['emptyDocuments'][self.source]['captureDigest'], 'publisher-v1')
            self.assertEqual(index['deferred'][self.source]['captureDigest'], 'publisher-v2')
            self.assertIn('No rendered output', index['deferred'][self.source]['error'])
            publications.sync_publications(mode='never')

    def test_the_next_sync_retries_the_deferred_page_and_success_clears_it(self):
        self.record()
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'):
            with self.failing():
                publications.sync_publications()
            async def capture(recipes, **kwargs):
                self.assertEqual(recipes, [self.recipe])
                self.record()
                return [{'name': 'example', 'ok': True, 'channels': 0}]
            with patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)):
                publications.sync_publications()
            self.assertNotIn('deferred', publications.catalog())

    def test_a_deferral_for_an_older_digest_does_not_satisfy_check(self):
        self.record()
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'), self.failing():
            publications.sync_publications()
        with patch.object(publications, 'capture_digest', return_value='publisher-v3'):
            with self.assertRaisesRegex(ValueError, 'need refresh'):
                publications.sync_publications(mode='never')

    def test_a_page_whose_sources_changed_still_fails(self):
        self.record()
        self.file.write_text('changed')
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'), self.failing():
            with self.assertRaisesRegex(ValueError, 'No rendered output'):
                publications.sync_publications()
        self.assertNotIn('deferred', publications.catalog())

    def test_too_many_deferrals_is_the_machine_and_fails(self):
        self.record()
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'), self.failing(), \
                patch.object(publications, 'MAX_DEFERRED', 0):
            with self.assertRaisesRegex(ValueError, 'No rendered output'):
                publications.sync_publications()


class LandingDefersAndTheCatchUpRecaptures(unittest.TestCase):
    """A landing defers digest-only pages without capturing them; `catch-up` recaptures them in
    bounded chunks while the lander's queue is empty."""

    setUp = PublicationRefreshTest.setUp
    record = PublicationRefreshTest.record

    def test_a_landing_captures_nothing_for_a_digest_only_page_and_check_passes(self):
        self.record()
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'), \
                patch.object(publications, 'capture', new=AsyncMock()) as capture:
            self.assertEqual(publications.sync_publications(defer_digest_only=True)['refreshed'], 0)
            capture.assert_not_called()
            deferral = publications.catalog()['deferred'][self.source]
            self.assertEqual((deferral['captureDigest'], deferral['attempts']), ('publisher-v2', 0))
            self.assertEqual(deferral['error'], publications.LANDING_DEFERRAL)
            publications.sync_publications(mode='never')

    def test_a_landing_still_captures_a_page_whose_sources_changed(self):
        self.record()
        self.file.write_text('changed')
        async def capture(recipes, **kwargs):
            self.record()
            return [{'name': 'example', 'ok': True, 'channels': 0}]
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'), \
                patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)) as mock:
            publications.sync_publications(defer_digest_only=True)
            mock.assert_called_once()
        self.assertNotIn('deferred', publications.catalog())

    def test_catch_up_recaptures_a_deferred_page_and_clears_the_deferral(self):
        self.record()
        async def capture(recipes, **kwargs):
            self.assertEqual(recipes, [self.recipe])
            self.record()
            return [{'name': 'example', 'ok': True, 'channels': 0}]
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'):
            publications.sync_publications(defer_digest_only=True)
            with patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)):
                summary = publications.sync_publications(catch_up=5)
        self.assertNotIn('deferred', publications.catalog())
        self.assertEqual((summary['recaptured'], summary['remaining'], summary['retryable']), (['example'], 0, 0))
        self.assertEqual(json.loads((self.root/publications.CATCH_UP_REPORT).read_text())['recaptured'], ['example'])

    def test_catch_up_failures_never_fail_and_stop_after_the_attempt_limit(self):
        self.record()
        failing = AsyncMock(return_value=[{'name': 'example', 'ok': False, 'error': 'No rendered output'}])
        with patch.object(publications, 'capture_digest', return_value='publisher-v2'), \
                patch.object(publications, 'capture', new=failing):
            publications.sync_publications(defer_digest_only=True)
            for _ in range(publications.CATCH_UP_ATTEMPTS):
                publications.sync_publications(catch_up=5)
            self.assertEqual(publications.catalog()['deferred'][self.source]['attempts'], publications.CATCH_UP_ATTEMPTS)
            summary = publications.sync_publications(catch_up=5)
            self.assertEqual(failing.await_count, publications.CATCH_UP_ATTEMPTS)
            self.assertEqual((summary['remaining'], summary['retryable']), (1, 0))
            publications.sync_publications(mode='never')
        # A new digest is a new chance.
        with patch.object(publications, 'capture_digest', return_value='publisher-v3'), \
                patch.object(publications, 'capture', new=failing):
            publications.sync_publications(defer_digest_only=True)
            self.assertEqual(publications.catalog()['deferred'][self.source]['attempts'], 0)

    def test_catch_up_respects_its_limit(self):
        recipes = [{'name': f'page{n}', 'source': f'assets/page{n}/metadata.edn'} for n in range(3)]
        for recipe in recipes:
            (self.docs/recipe['source']).parent.mkdir(parents=True)
            (self.docs/recipe['source']).write_text(recipe['name'])
            publications.record_empty(recipe, publications.recipe_sources(recipe))
        seen = []
        async def capture(selected, **kwargs):
            seen.extend(r['name'] for r in selected)
            for r in selected:
                publications.record_empty(r, publications.recipe_sources(r))
            return [{'name': r['name'], 'ok': True, 'channels': 0} for r in selected]
        with patch.object(publications, 'recipes', side_effect=lambda group: recipes if group == 'gallery' else []), \
                patch.object(publications, 'capture_digest', return_value='publisher-v2'), \
                patch.object(publications, 'capture', new=AsyncMock(side_effect=capture)):
            publications.sync_publications(defer_digest_only=True)
            self.assertEqual(publications.sync_publications(catch_up=2)['remaining'], 1)
            self.assertEqual(len(seen), 2)
            publications.sync_publications(catch_up=2)
        self.assertEqual(sorted(seen), ['page0', 'page1', 'page2'])
        self.assertNotIn('deferred', publications.catalog())


class CaptureDigestFollowsWhatAPageShows(unittest.TestCase):
    """Only a page with Three.js output depends on the viewer files."""

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        for name in publications.CAPTURE_CORE + publications.CAPTURE_THREE:
            (self.root/name).parent.mkdir(parents=True, exist_ok=True)
            (self.root/name).write_text(name)
        self.enterContext(patch.object(publications, 'ROOT', self.root))

    def test_a_viewer_change_leaves_pages_without_three_output_fresh(self):
        svg = {'kinds': ['svg'], 'captureDigest': publications.capture_digest(['svg'])}
        three = {'kinds': ['three', 'svg'], 'captureDigest': publications.capture_digest(['three'])}
        still = {'kinds': ['three-image'], 'captureDigest': publications.capture_digest(['three-image'])}
        (self.root/'src/commonMain/resources/threejs_viewer.html').write_text('changed')
        self.assertTrue(publications.digest_fresh(svg))
        self.assertFalse(publications.digest_fresh(three))
        self.assertFalse(publications.digest_fresh(still))

    def test_a_core_change_reaches_every_page(self):
        svg = {'kinds': ['svg'], 'captureDigest': publications.capture_digest(['svg'])}
        (self.root/publications.CAPTURE_CORE[0]).write_text('changed')
        self.assertFalse(publications.digest_fresh(svg))

    def test_an_entry_with_the_old_single_digest_is_fresh_until_a_capture_file_changes(self):
        old = {'kinds': ['svg'], 'captureDigest': publications.legacy_capture_digest()}
        self.assertTrue(publications.digest_fresh(old))
        (self.root/'src/commonMain/resources/threejs_viewer.html').write_text('changed')
        self.assertFalse(publications.digest_fresh(old))

    def test_the_legacy_digest_is_the_one_entries_carry(self):
        # Byte-for-byte the pre-split capture_digest(): its file order, concatenated.
        names = ('publication-capture.js', 'publication-three.js', 'publishDocument.js', 'threejs_viewer.html',
                 'threejs_tools.js', 'threejs_shot.js', 'threejs_camera_link.js')
        paths = [self.root/'src/commonMain/resources'/n for n in names]
        paths.append(self.root/'src/jvmMain/kotlin/afield/document/workspace/WebPublication.kt')
        expected = hashlib.sha256(b''.join(p.read_bytes() for p in paths)).hexdigest()
        self.assertEqual(publications.legacy_capture_digest(), expected)


class PublicationPortsDifferPerCheckout(unittest.TestCase):
    def test_two_checkouts_start_their_scan_at_different_ports(self):
        starts = set()
        with patch('verification_runtime.automation_port_is_available', return_value=True):
            for root in ('/Users/a/field4', '/Users/a/field4-worktrees/lander', '/Users/a/field4-avp'):
                with patch.object(publications, 'ROOT', Path(root)):
                    port = publications.publication_port()
                self.assertTrue(publications.PUBLICATION_PORT_START <= port
                                < publications.PUBLICATION_PORT_START + publications.PUBLICATION_PORT_SPAN)
                starts.add(port)
        self.assertGreater(len(starts), 1)

    def test_a_taken_port_moves_on_and_wraps_around(self):
        with patch.object(publications, 'ROOT', Path('/Users/a/field4')):
            with patch('verification_runtime.automation_port_is_available', return_value=True):
                first = publications.publication_port()
            with patch('verification_runtime.automation_port_is_available', side_effect=lambda p: p != first):
                second = publications.publication_port()
        span = publications.PUBLICATION_PORT_SPAN
        self.assertEqual((second - publications.PUBLICATION_PORT_START) % span,
                         (first - publications.PUBLICATION_PORT_START + 1) % span)


class LongComputeNamesRealRecipes(unittest.TestCase):
    """Against the real tree: a LONG_COMPUTE entry that names no recipe protects nothing."""

    def test_every_long_compute_name_is_a_gallery_recipe_with_the_long_budget(self):
        recipes = {r['name']: r for r in publications.recipes('gallery')}
        for name in sorted(publications.LONG_COMPUTE):
            with self.subTest(name=name):
                self.assertIn(name, recipes, f'{name} is no longer a publication recipe; drop it from LONG_COMPUTE')
                self.assertTrue(recipes[name]['longCompute'])


class SyncExitClassifiesMachineState(unittest.TestCase):
    """2026-11-14: unrelated branches bounced on refresh timeouts, a port a sibling worktree took,
    and a full disk; `sync` exits MACHINE_STATE_EXIT for those so the lander retries."""

    def setUp(self):
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.multiple(publications, ROOT=self.root))
        self.enterContext(patch('traceback.print_exc'))

    def failing(self, error, report=None):
        if report is not None:
            (self.root / 'build').mkdir()
            (self.root / publications.REFRESH_REPORT).write_text(json.dumps(report))
        def run():
            raise error
        return publications.sync_exit(run)

    def test_capture_timeouts_and_watchdog_stops_are_machine_state(self):
        report = [{'name': 'flow_lenia', 'ok': False, 'error': 'TimeoutError'},
                  {'name': 'uncrossed_leapers', 'ok': False, 'error': 'Box interrupted: Runloop stalled 30073 ms (watchdog)'}]
        self.assertEqual(self.failing(ValueError('Publication capture failed: ...'), report),
                         publications.MACHINE_STATE_EXIT)

    def test_one_real_failure_among_timeouts_is_not(self):
        report = [{'name': 'flow_lenia', 'ok': False, 'error': 'TimeoutError'},
                  {'name': 'fit', 'ok': False, 'error': "Uncaptured channels: ['fit: No rendered output']"}]
        self.assertEqual(self.failing(ValueError('Publication capture failed: ...'), report), 1)

    def test_a_port_taken_mid_build_is_machine_state_and_reported(self):
        error = RuntimeError('Port 9479 is answered by a Field this session did not start')
        self.assertEqual(self.failing(error), publications.MACHINE_STATE_EXIT)
        written = json.loads((self.root / publications.REFRESH_REPORT).read_text())
        self.assertIn('9479', written[0]['machine'])

    def test_a_jvm_that_missed_its_start_budget_is_machine_state(self):
        # 2026-11-16: avp-threejs-viewer bounced on this at load ~100, in a refresh it never touched.
        error = RuntimeError('Field server did not become healthy on https://localhost:9620/health: Gradle '
                             'reached :runJvm 121s ago and the JVM did not answer within its 120s start budget')
        self.assertEqual(self.failing(error), publications.MACHINE_STATE_EXIT)

    def test_an_output_frame_that_never_loaded_is_machine_state(self):
        report = [{'name': 'three_output_gallery', 'ok': False, 'error': "Uncaptured channels: "
                   "['three-output-path-trace/main: Output frame did not finish loading before publication']"}]
        self.assertEqual(self.failing(ValueError('Publication capture failed: ...'), report),
                         publications.MACHINE_STATE_EXIT)

    def test_a_full_disk_is_machine_state(self):
        self.assertEqual(self.failing(OSError(28, 'No space left on device')), publications.MACHINE_STATE_EXIT)

    def test_publication_ports_avoid_the_shared_automation_ranges(self):
        span = range(publications.PUBLICATION_PORT_START,
                     publications.PUBLICATION_PORT_START + publications.PUBLICATION_PORT_SPAN)
        for shared in (range(9477, 9477 + 60), range(9490, 9490 + 60)):
            self.assertFalse(set(span) & set(shared))


class ArgumentsAreParsedBeforeTheLock(unittest.TestCase):
    """`--help` once waited behind two docs builds for a machine slot, to print its usage."""

    def test_help_and_a_bad_argument_never_take_the_lock(self):
        for argv, code in ((['--help'], 0), (['no-such-action'], 2)):
            with self.subTest(argv=argv), patch('verification_runtime.verification_lock') as lock, \
                    contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
                with self.assertRaises(SystemExit) as stopped:
                    publications.main(argv)
                self.assertEqual(stopped.exception.code, code)
                lock.assert_not_called()

    def test_an_action_runs_inside_the_lock(self):
        events = []

        @contextlib.contextmanager
        def lock(*_args, **_kwargs):
            events.append('locked')
            yield
            events.append('released')

        with patch('verification_runtime.verification_lock', lock), \
                patch.object(publications, 'sync_publications', lambda **_kwargs: events.append('ran')):
            self.assertEqual(publications.main(['check']), 0)
        self.assertEqual(events, ['locked', 'ran', 'released'])


class PersistentPropertyListIsNotACaptureInput(unittest.TestCase):
    """2026-11-14: a new persistent property (`ai4_garden`) rewrote the list at the end of every
    materialized transcript, and every landing that rematerialized them recaptured all ~200
    publications for an hour, then bounced on a slow page."""

    SOURCE = 'public/docs/assets/agent_transcripts/demo/metadata.edn'
    OLD = b'{"version" 2 "boxes" [{"id" "a"}] "persistentProperties" ["frame" "code"]}'

    def setUp(self):
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        git = lambda *a: subprocess.run(['git', *a], cwd=self.root, check=True, capture_output=True)
        git('init', '-q')
        (self.root / self.SOURCE).parent.mkdir(parents=True)
        (self.root / self.SOURCE).write_bytes(self.OLD)
        git('add', '-A')
        git('-c', 'user.name=t', '-c', 'user.email=t@t', '-c', 'commit.gpgsign=false', 'commit', '-q', '-m', 'base')
        self.index = {'documents': {'assets/agent_transcripts/demo/metadata.edn': {
            'sources': {self.SOURCE: hashlib.sha256(self.OLD).hexdigest()}}}}
        self.enterContext(patch.multiple(publications, ROOT=self.root))

    def rematerialize(self, text: bytes) -> list[str]:
        (self.root / self.SOURCE).write_bytes(text)
        return publications.adopt_persistent_list_changes(self.index)

    def recorded(self) -> str:
        return self.index['documents']['assets/agent_transcripts/demo/metadata.edn']['sources'][self.SOURCE]

    def test_a_new_persistent_property_is_recorded_without_a_recapture(self):
        new = self.OLD.replace(b'"code"]', b'"code" "ai4_garden"]')
        self.assertEqual(self.rematerialize(new), [self.SOURCE])
        self.assertEqual(self.recorded(), hashlib.sha256(new).hexdigest())

    def test_a_change_to_the_document_itself_still_makes_it_stale(self):
        new = self.OLD.replace(b'"a"', b'"b"').replace(b'"code"]', b'"code" "ai4_garden"]')
        self.assertEqual(self.rematerialize(new), [])
        self.assertEqual(self.recorded(), hashlib.sha256(self.OLD).hexdigest())

    def test_a_record_that_is_not_the_committed_file_is_left_alone(self):
        self.index['documents']['assets/agent_transcripts/demo/metadata.edn']['sources'][self.SOURCE] = 'f' * 64
        self.assertEqual(self.rematerialize(self.OLD.replace(b'"code"]', b'"code" "x"]')), [])
        self.assertEqual(self.recorded(), 'f' * 64)


if __name__ == '__main__':
    unittest.main()
