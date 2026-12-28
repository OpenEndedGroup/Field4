"""Tests for tools/box_style.py and the pages it reads: links, rule names, sizes, and who points at them."""

from __future__ import annotations

import asyncio
import contextlib
import io
import re
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import box_style  # noqa: E402
import check_box_idioms as idioms  # noqa: E402

# Mechanical rewrites whose message already says everything; a page would only repeat it.
SELF_EXPLANATORY = {"spaced-fragment-marker", "key-pairs", "starting-value-cast", "compute-barrier", "wall-projection"}
# Every rule the checker can report, as its source spells it.
RULES = set(re.findall(r',\s*"([a-z]+(?:-[a-z]+)+)",', Path(idioms.__file__).read_text(encoding="utf-8")))
# Characters, at about four to a token: the root is read before every box, a topic only when asked for.
ROOT_BUDGET, TOPIC_BUDGET = 2800, 3000


class Pages(unittest.TestCase):
    def setUp(self):
        self.topics = box_style.load()

    def test_every_topic_is_named_on_the_root_page_and_every_name_is_a_topic(self):
        named = set(re.findall(r"\[([a-z]+(?:-[a-z]+)+)\](?!\()", self.topics["index"].body))
        self.assertEqual(named, set(self.topics) - {"index"})

    def test_cross_references_are_topics(self):
        for topic in self.topics.values():
            named = set(re.findall(r"\[([a-z]+(?:-[a-z]+)+)\](?!\()", topic.body)) | set(topic.see)
            self.assertEqual(named - set(self.topics), set(), topic.id)

    def test_every_checker_rule_is_explained_once_or_explains_itself(self):
        self.assertGreater(len(RULES), 15, sorted(RULES))
        explained = [rule for topic in self.topics.values() for rule in topic.checks]
        self.assertEqual(len(explained), len(set(explained)), explained)
        self.assertEqual(set(explained) - RULES, set(), "rules the checker does not have")
        self.assertEqual(RULES - set(explained), SELF_EXPLANATORY)

    def test_docs_links_resolve_from_the_repository_root(self):
        for topic in self.topics.values():
            for path, anchor in re.findall(r"\]\((public/[^)#]+)(?:#([\w-]+))?\)", topic.body):
                page = box_style.REPO_ROOT / path
                self.assertTrue(page.is_file(), f"{topic.id}: {path}")
                if anchor:
                    self.assertIn(anchor, anchors(page.read_text(encoding="utf-8")), f"{topic.id}: {path}")
            self.assertNotIn("](../", topic.body, topic.id)

    def test_pages_stay_small(self):
        for topic in self.topics.values():
            budget = ROOT_BUDGET if topic.id == "index" else TOPIC_BUDGET
            self.assertLessEqual(len(topic.body), budget, topic.id)


def anchors(markdown: str) -> set[str]:
    out = set(re.findall(r"\{\s*#([\w-]+)", markdown))
    for heading in re.findall(r"^#+ (.*)$", markdown, re.M):
        text = re.sub(r"\{\s*#.*?\}", "", heading).lower()
        out.add(re.sub(r"[\s-]+", "-", re.sub(r"[^\w\s-]", "", text)).strip("-"))
    return out


class Lookup(unittest.TestCase):
    def test_no_names_is_the_root_page(self):
        self.assertTrue(box_style.read([]).startswith("# Box style"))

    def test_a_topic_comes_once_whether_named_by_id_or_rule(self):
        text = box_style.read(["redundant-renderer", "[renderer-in-scope]"])
        self.assertEqual(text, box_style.load()["renderer-in-scope"].body)

    def test_an_unknown_name_lists_the_topics(self):
        with self.assertRaisesRegex(box_style.UnknownTopic, "'nope'. Topics: .*plain-vars"):
            box_style.read(["nope"])


class Pointers(unittest.TestCase):
    def check(self, code: str) -> tuple[int, str]:
        with tempfile.TemporaryDirectory() as d:
            page = Path(d) / "public/docs/x.md"
            page.parent.mkdir(parents=True)
            page.write_text(f"```kotlin\n{code}\n```\n", encoding="utf-8")
            out = io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(io.StringIO()):
                status = idioms.main(["--root", d, "--paths", "public/docs/x.md"])
            return status, out.getvalue()

    def test_findings_end_with_one_command_for_their_topics(self):
        status, out = self.check("val renderer: Renderer = fromContext()\nval a = Box.context.get()!!\nval b = Box.context.get()!!")
        self.assertEqual(status, 1, out)
        self.assertEqual(out.count("box_style.py"), 1, out)
        self.assertIn("python3 tools/box_style.py implicit-box renderer-in-scope\n", out)

    def test_a_clean_page_says_nothing_about_style(self):
        status, out = self.check("val a = 1")
        self.assertEqual((status, "box_style.py" in out), (0, False), out)


class Mcp(unittest.TestCase):
    def call(self, arguments: dict) -> dict:
        try:
            import field_mcp
        except ImportError as e:  # the bridge needs the backdoor dependency group
            self.skipTest(str(e))
        server = field_mcp.FieldMcpServer(port=1, timeout=0.1)
        request = {"id": 1, "method": "tools/call", "params": {"name": "field_box_style", "arguments": arguments}}
        return asyncio.run(server.handle_request(request))["result"]

    def test_it_answers_with_no_field_running(self):
        result = self.call({"topics": ["plain-vars"]})
        self.assertFalse(result["isError"])
        self.assertEqual(result["content"][0]["text"], box_style.read(["plain-vars"]))

    def test_an_unknown_topic_is_an_error_the_model_can_act_on(self):
        result = self.call({"topics": ["nope"]})
        self.assertTrue(result["isError"])
        self.assertIn("Topics:", result["content"][0]["text"])


if __name__ == "__main__":
    unittest.main()
