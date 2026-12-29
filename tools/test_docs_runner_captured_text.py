"""`text=` saves what a box printed beside its still, and `captured-text=` shows it as selectable code.

A generated listing of a few hundred lines is unreadable as a picture and stale as a paste, so the
page shows the text the capture run itself produced (closures_on_the_gpu.md, the painting's shader).
"""

import base64
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "public"))

import docs_hooks  # noqa: E402

REPO_ROOT = Path(__file__).resolve().parent.parent
PAGE = REPO_ROOT / "public" / "docs" / "closures_on_the_gpu.md"
LISTING = """#define X
float s_k(int at) { return k[at]; }
float s_shape0(vec2 p, int o) {
    if (p.x > 0.0) {
        return 1.0;
    }
    return s_k(o + 0);
}
float s_shape(int i, vec2 p) {
    return s_shape0(p, i);
}
"""


def _options(attrs: str) -> "docs_hooks.RunnerOptions":
    return docs_hooks.parse_runner_options(
        runner_name="diffstatic_runner",
        open_line="```diffstatic_runner {data-lang=kotlin " + attrs + "}",
        page_path=PAGE,
        line_number=1,
        block_index=0,
    )


class CapturedTextTests(unittest.TestCase):

    def test_the_capture_asks_for_the_text_and_the_digest_knows(self):
        plain = _options('capture="box" screenshot="assets/x.png"')
        self.assertNotIn("text", docs_hooks.options_digest_payload(plain))
        options = _options('capture="box" screenshot="assets/x.png" text="assets/x.glsl" text-from="b:GLSL"')
        self.assertEqual(["assets/x.glsl", "b:GLSL"], docs_hooks.options_digest_payload(options)["text"])
        commands = docs_hooks.build_backdoor_command(
            repo_root=REPO_ROOT, page_path=PAGE, block_index=0, screenshot_path=Path("/tmp/x.png"), options=options,
        ).backdoor_commands
        self.assertEqual(1, sum("captured-text:" in c and "b:GLSL" in c for c in commands))

    def test_half_a_request_is_refused(self):
        for attrs in ('screenshot="assets/x.png" text="assets/x.glsl"', 'screenshot="assets/x.png" text-from="b:GLSL"',
                      'video="assets/x.mp4" text="assets/x.glsl" text-from="b:GLSL"'):
            with self.subTest(attrs=attrs), self.assertRaises(RuntimeError):
                _options('capture="box" ' + attrs)

    def test_reads_the_text_out_of_the_backdoors_output(self):
        sent = base64.b64encode("a < b → \"c\"\n    }".encode()).decode()
        echo = docs_hooks.CAPTURED_TEXT_SCRIPT  # the backdoor repeats the command it ran
        self.assertEqual("a < b → \"c\"\n    }\n", docs_hooks.captured_text(f'{{"command": "{echo}", "value": "captured-text:{sent}"}}'))
        with self.assertRaises(RuntimeError):
            docs_hooks.captured_text(echo)

    def test_fills_whole_listings_and_single_functions_at_any_indent(self):
        with tempfile.TemporaryDirectory() as tmp:
            page = Path(tmp) / "page.md"
            (Path(tmp) / "x.glsl").write_text(LISTING)
            markdown = (
                'before\n\n```diffstatic {data-lang=glsl captured-text="x.glsl" functions="s_shape0"}\n// note\n```\n\n'
                '??? example "all"\n\n    ```diffstatic {data-lang=glsl captured-text="x.glsl"}\n    // note\n    ```\n\nafter\n'
            )
            filled = docs_hooks.fill_captured_text(markdown, page)
            one = LISTING[LISTING.index("float s_shape0"):LISTING.index("float s_shape(")]
            self.assertIn("```diffstatic {data-lang=glsl}\n" + one + "```\n", filled)
            self.assertIn("    ```diffstatic {data-lang=glsl}\n    #define X\n", filled)
            self.assertIn("    float s_shape(int i, vec2 p) {\n        return s_shape0(p, i);\n    }\n    ```\n\nafter\n", filled)
            self.assertNotIn("// note", filled)
            for attrs in ('captured-text="missing.glsl"', 'captured-text="x.glsl" functions="s_shape9"'):
                with self.subTest(attrs=attrs), self.assertRaises(RuntimeError):
                    docs_hooks.fill_captured_text("```diffstatic {data-lang=glsl " + attrs + "}\n// note\n```\n", page)

    def test_shows_a_transcript_boxs_own_source(self):
        with tempfile.TemporaryDirectory() as tmp:
            page = Path(tmp) / "page.md"
            (Path(tmp) / "t.yaml").write_text(
                "operations:\n  - create:\n      box: b\n      properties:\n        code: |\n"
                "          val a = 1\n\n          for (i in 1..a) {\n              go(i)\n          }\n\n          show()\n"
                "        compute: |\n          void main() {}\n"
            )

            def fence(attrs):
                return docs_hooks.fill_box_text(
                    '```diffstatic {data-lang=kotlin transcript-text="t.yaml" ' + attrs + "}\n// note\n```\n", page)

            self.assertEqual("```diffstatic {data-lang=kotlin}\nvoid main() {}\n```\n", fence('box="b" property="compute"'))
            self.assertEqual(
                "```diffstatic {data-lang=kotlin}\nfor (i in 1..a) {\n    go(i)\n}\n```\n", fence('box="b" from="for (" until="show"'))
            for attrs in ('box="c"', 'box="b" property="mesh"', 'box="b" from="nowhere"', 'box="b" from="show" until="val a"'):
                with self.subTest(attrs=attrs), self.assertRaises(RuntimeError):
                    fence(attrs)


if __name__ == "__main__":
    unittest.main()
