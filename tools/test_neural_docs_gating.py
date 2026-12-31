"""Keep hardware reference images out of automatic docs recapture on unsupported hosts.

These pages mix fences with a `capture-profile` (ray tracing, NVIDIA-only neural tools), which must be
retained here, with ordinary fences that run on any host (path_tracing.md's neural-clouds figures),
which may capture.
"""
import os
from pathlib import Path
import sys
from types import SimpleNamespace
import tempfile
import unittest
from unittest.mock import Mock, patch

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'public'))
import docs_hooks

PAGES=('direct_lighting','neural_reconstruction','ray_reconstruction','optical_flow',
       'learned_shader','reconstruction_plumbing','path_tracing','ray_tracing_examples',
       'path_traced_reconstruction','computed_ray_geometry','gpu_shader_learning')


def refuse_profiled_capture(*args, options, **kwargs):
    if options.capture_profile:
        raise AssertionError(f'{options.capture_profile} capture attempted: {options.screenshot or options.video}')


class HardwareDocsGatingTest(unittest.TestCase):
    def state(self,docs):
        return SimpleNamespace(docs_dir=docs,repo_root=ROOT,runner_mode='always',runner_media='all',
            config={'site_dir':str(ROOT/'build/test-doc-site'),'use_directory_urls':True},
            assets_reused=0,missing_assets=0,continue_on_error=False,
            ensure_screenshot=Mock(),ensure_video=Mock(),ensure_audio=Mock(),ensure_ui_drive=Mock(),
            capture_with_environment=Mock(side_effect=refuse_profiled_capture))

    def test_mac_always_mode_retains_all_hardware_pages_even_with_profile_requested(self):
        state=self.state(ROOT/'public/docs')
        with patch.object(docs_hooks.sys,'platform','darwin'),patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':'linux-nvidia'}),patch.object(docs_hooks,'register_generated_file'):
            for name in PAGES:
                page=state.docs_dir/(name+'.md')
                with self.subTest(page=name):
                    docs_hooks.process_markdown(markdown=page.read_text(),page_path=page,state=state,files=[])
        self.assertEqual([c.kwargs['options'].capture_profile for c in state.capture_with_environment.call_args_list],
                         [None]*state.capture_with_environment.call_count)
        self.assertEqual(state.assets_reused,21)
        self.assertEqual(state.missing_assets,0)

    def test_linux_always_mode_also_requires_explicit_opt_in(self):
        state=self.state(ROOT/'public/docs')
        with patch.object(docs_hooks.sys,'platform','linux'),patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':''}),patch.object(docs_hooks,'register_generated_file'):
            for name in ('path_tracing','ray_tracing_examples'):
                page=state.docs_dir/(name+'.md')
                docs_hooks.process_markdown(markdown=page.read_text(),page_path=page,state=state,files=[])
        self.assertEqual([c.kwargs['options'].capture_profile for c in state.capture_with_environment.call_args_list],
                         [None]*state.capture_with_environment.call_count)
        self.assertEqual(state.assets_reused,16)

    def test_arc_survey_needs_an_explicit_mac_mesh_capture(self):
        for os_name, request, expected in [
            ("linux", "macos-kk-mesh", False), ("darwin", "macos-native", False),
            ("darwin", "", False), ("darwin", "macos-kk-mesh", True),
        ]:
            with patch.object(docs_hooks.sys, "platform", os_name), patch.dict(
                    os.environ, {"FIELD_DOCS_CAPTURE_PROFILES": request}):
                self.assertEqual(docs_hooks.capture_profile_enabled("macos-kk-mesh"), expected)

    def test_profile_is_explicit_and_unknown_names_fail(self):
        with patch.object(docs_hooks.sys,'platform','linux'),patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':'linux-nvidia'}):
            self.assertTrue(docs_hooks.capture_profile_enabled('linux-nvidia'))
            self.assertTrue(docs_hooks.capture_profile_enabled(None))
            with self.assertRaisesRegex(RuntimeError,'Unknown docs capture profile'):
                docs_hooks.capture_profile_enabled('misspelled-profile')

    def test_live_wivrn_profile_is_separate_from_ordinary_gpu_recaptures(self):
        with patch.object(docs_hooks.sys, 'platform', 'linux'):
            with patch.dict(os.environ, {'FIELD_DOCS_CAPTURE_PROFILES': 'linux-nvidia'}):
                self.assertFalse(docs_hooks.capture_profile_enabled('linux-wivrn-live'))
            with patch.dict(os.environ, {'FIELD_DOCS_CAPTURE_PROFILES': 'linux-wivrn-live'}):
                self.assertTrue(docs_hooks.capture_profile_enabled('linux-wivrn-live'))
        with patch.object(docs_hooks.sys, 'platform', 'darwin'), patch.dict(os.environ, {'FIELD_DOCS_CAPTURE_PROFILES': 'linux-wivrn-live'}):
            self.assertFalse(docs_hooks.capture_profile_enabled('linux-wivrn-live'))

    def test_live_native_capture_never_uses_a_resettable_warm_session(self):
        page = ROOT / 'public/docs/body_tracking.md'
        options = docs_hooks.parse_runner_options(
            runner_name='diffstatic_runner',
            open_line='```diffstatic_runner {capture="native-window" document="body_one" capture-box="body1_preview_capture" macro-file="../../dev_docs/agents/transcripts/docs_capture/body_one_live.yaml" capture-profile="linux-wivrn-live" screenshot="assets/body_tracking/headset.png"}',
            page_path=page, line_number=1, block_index=1,
        )
        invocation = docs_hooks.build_backdoor_command(repo_root=ROOT, page_path=page,
            block_index=1, screenshot_path=ROOT/'build/body-test.png', options=options, code='// live capture')
        self.assertFalse(invocation.session_eligible)
        self.assertEqual(invocation.document, 'body_one')

    def test_macos_electron_profile_needs_darwin_and_the_request(self):
        with patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':'macos-electron'}):
            with patch.object(docs_hooks.sys,'platform','darwin'):
                self.assertTrue(docs_hooks.capture_profile_enabled('macos-electron'))
            with patch.object(docs_hooks.sys,'platform','linux'):
                self.assertFalse(docs_hooks.capture_profile_enabled('macos-electron'))
        with patch.object(docs_hooks.sys,'platform','darwin'),patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':''}):
            self.assertFalse(docs_hooks.capture_profile_enabled('macos-electron'))

    def test_electron_profile_runs_on_macos_and_linux_when_requested(self):
        with patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':'electron'}):
            for host in ('darwin','linux'):
                with self.subTest(host=host), patch.object(docs_hooks.sys,'platform',host):
                    self.assertTrue(docs_hooks.capture_profile_enabled('electron'))
            with patch.object(docs_hooks.sys,'platform','win32'):
                self.assertFalse(docs_hooks.capture_profile_enabled('electron'))
        with patch.object(docs_hooks.sys,'platform','linux'),patch.dict(os.environ,{'FIELD_DOCS_CAPTURE_PROFILES':''}):
            self.assertFalse(docs_hooks.capture_profile_enabled('electron'))

    def test_electron_profile_captures_through_electron(self):
        page = ROOT / 'public/docs/web.md'
        options = docs_hooks.parse_runner_options(
            runner_name='diffstatic_runner',
            open_line='```diffstatic_runner {capture="box" capture-profile="electron" screenshot="assets/web/test.png"}',
            page_path=page, line_number=1, block_index=1,
        )
        invocation = docs_hooks.build_backdoor_command(repo_root=ROOT, page_path=page,
            block_index=1, screenshot_path=ROOT/'build/web-test.png', options=options, code='web("example.com")')
        self.assertIn('playwright-open --electron', invocation.backdoor_commands)

    def test_optional_patchy_capture_needs_request_on_every_host(self):
        for host in ('darwin', 'linux', 'win32'):
            with self.subTest(host=host), patch.object(docs_hooks.sys, 'platform', host):
                with patch.dict(os.environ, {'FIELD_DOCS_CAPTURE_PROFILES': ''}):
                    self.assertFalse(docs_hooks.capture_profile_enabled('patchy-web'))
                with patch.dict(os.environ, {'FIELD_DOCS_CAPTURE_PROFILES': 'patchy-web'}):
                    self.assertTrue(docs_hooks.capture_profile_enabled('patchy-web'))

    def test_missing_protected_asset_fails_without_attempting_replacement(self):
        with tempfile.TemporaryDirectory() as temporary:
            docs=Path(temporary);page=docs/'test.md';state=self.state(docs)
            markdown='```diffstatic_runner {capture-profile="linux-nvidia" screenshot="missing.png"}\nprintln("gpu")\n```\n'
            with patch.object(docs_hooks.sys,'platform','darwin'),self.assertRaisesRegex(RuntimeError,'Missing retained'):
                docs_hooks.process_markdown(markdown=markdown,page_path=page,state=state,files=[])
            state.capture_with_environment.assert_not_called()
            self.assertFalse((docs/'missing.png').exists())


if __name__=='__main__':unittest.main()
