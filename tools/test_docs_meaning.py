"""Tests for the docs map's meaning layer (`tools/docs_meaning.py`): what text a page and a transcript
contribute, that the LSA backend is deterministic and puts like with like, and that each similar
pair becomes one edge.

Run with:  uv run --project . --group docs python -m unittest tools.test_docs_meaning
"""

import importlib.util
import tempfile
import unittest
from pathlib import Path

from tools.docs_link_graph import Graph, split_fences, strings_in
from tools.docs_meaning import add_meaning, lsa_vectors, page_chunks, transcript_text

HAVE_SCIPY = importlib.util.find_spec("scipy") is not None and importlib.util.find_spec("numpy") is not None


class TextTest(unittest.TestCase):
    def test_a_page_is_cut_at_headings_and_each_section_names_the_page(self) -> None:
        prose = ("An opening paragraph that says what this page is about, at enough length to count as a section.\n\n"
                 "## Drawing lines\n\nHow a line is drawn, with [a link](other.md) whose text stays and whose target goes, "
                 "and enough words to be kept.\n\n## Short\n\nToo short.\n")
        chunks = page_chunks("page:p.md", "A page", prose)
        self.assertEqual([c.text.split("\n")[0] for c in chunks], ["A page", "A page: Drawing lines"])
        self.assertIn("a link whose text stays", chunks[1].text)
        self.assertNotIn("other.md", chunks[1].text)

    def test_fences_are_not_prose(self) -> None:
        prose = split_fences("Words about a thing, and more words about the thing, and still more of them here.\n\n"
                             "```kotlin\nval secretIdentifier = 1\n```\n").prose
        self.assertNotIn("secretIdentifier", " ".join(c.text for c in page_chunks("page:p.md", "P", prose)))

    def test_a_transcript_reads_as_its_description_box_names_and_comments(self) -> None:
        data = {"description": "Draws a spiral.", "operations": [
            {"create": {"box": "b", "name": "1 - the spiral", "properties": {
                "code": "/*\nA spiral that winds outward from the centre of the canvas\n*/\nval x = 1 // a short note here on x\nval y = 2"}}}]}
        text = transcript_text(data, strings_in)
        self.assertIn("Draws a spiral.", text)
        self.assertIn("Boxes: the spiral.", text)
        self.assertIn("A spiral that winds outward", text)
        self.assertIn("a short note here on x", text)
        self.assertNotIn("val y", text)


@unittest.skipUnless(HAVE_SCIPY, "requires the docs dependency group")
class LsaTest(unittest.TestCase):
    TEXTS = ["the cat chased the mouse around the kitchen floor", "a cat and a mouse in the kitchen again",
             "the mouse hid from the cat under the kitchen table", "shaders compile on the graphics card quickly",
             "a fragment shader runs on the graphics card", "the graphics card compiles every shader it gets"]

    def test_same_answer_every_run_and_like_sits_with_like(self) -> None:
        import numpy as np

        a, b = lsa_vectors(self.TEXTS, dimensions=3), lsa_vectors(self.TEXTS, dimensions=3)
        np.testing.assert_allclose(np.abs(a @ a.T), np.abs(b @ b.T))
        s = a @ a.T
        self.assertGreater(s[0, 1], s[0, 4])
        self.assertGreater(s[3, 4], s[3, 1])


@unittest.skipUnless(HAVE_SCIPY, "requires the docs dependency group")
class AddMeaningTest(unittest.TestCase):
    def test_each_close_pair_is_one_similar_edge_with_its_cosine(self) -> None:
        with tempfile.TemporaryDirectory() as root:
            root_path = Path(root)
            graph = Graph()
            for i, text in enumerate(LsaTest.TEXTS):
                (root_path / f"{i}.md").write_text(f"# Page {i}\n\n{text}, said at enough length to be a section of its own.\n")
                graph.node(f"page:{i}.md", kind="page", label=f"Page {i}", path=f"{i}.md", system="S")
            meaning = add_meaning(graph, root_path, root_path / "cache", "lsa", split_fences=split_fences, strings=strings_in,
                                  skip=set(), quiet=True)
            similar = [(s, t) for (s, t), e in graph.edges.items() if "similar" in e["kinds"]]
            self.assertTrue(similar)
            self.assertEqual(len(similar), len({frozenset(p) for p in similar}))
            for s, t in similar:
                self.assertLess(s, t)
                self.assertEqual(graph.edges[(s, t)]["kinds"]["similar"], 1)
                self.assertGreaterEqual(graph.edges[(s, t)]["similarity"], round(meaning.floor, 3))


if __name__ == "__main__":
    unittest.main()
