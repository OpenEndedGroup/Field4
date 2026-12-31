"""The pack.toml format. Standard library only: Field's `checkPythonTools` runs this too, without Torch
(tools/test_novelty_manifest.py)."""
import sys
import tempfile
import textwrap
import tomllib
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from novelty import manifest  # noqa: E402

SHIPPED = ROOT / "packs"


def scalar(name="bright", version="1", size=16, extra=""):
    return textwrap.dedent(f"""
        format = "novelty.pack/1"
        name = "{name}"
        kind = "scalar"
        version = "{version}"
        license = "MIT"
        [input]
        size = {size}
        [model]
        runtime = "python"
        callable = "scorer:load"
        {extra}""")


CODE = "def load(files, device):\n    return lambda x: x.mean((1, 2, 3))\n"


def install(d, text, scorer__py=None):
    (d / "pack.toml").write_text(text)
    if scorer__py is not None:
        (d / "scorer.py").write_text(scorer__py)
    return d


class Manifest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.dir = Path(tmp.name)

    def errors(self, text):
        return manifest.validate(tomllib.loads(text))

    def test_a_good_one(self):
        self.assertEqual(self.errors(scalar()), [])

    def test_the_shipped_packs_are_valid(self):
        shipped = sorted(SHIPPED.glob("*/pack.toml"))
        self.assertTrue(shipped)
        for p in shipped:
            self.assertTrue(manifest.load(p.parent).license)

    def test_every_problem_is_reported_at_once(self):
        got = "\n".join(self.errors(scalar(name="Bad Name", size=4).replace('license = "MIT"\n', "") + "\ntypo = 1"))
        for part in ("name: lower-case", "input.size: between", "license: missing", "model.typo: unknown key"):
            self.assertIn(part, got)

    def test_built_in_names_are_refused(self):
        self.assertIn("built in", "\n".join(self.errors(scalar(name="clip"))))

    def test_model_files_need_a_checksum_and_a_plain_name(self):
        base = scalar().replace('runtime = "python"\ncallable = "scorer:load"', 'runtime = "onnx"\nfile = "m.onnx"')
        self.assertIn("model.file: must name an entry", "\n".join(self.errors(base)))
        self.assertIn("files[0].sha256: missing", self.errors(base + '\n[[files]]\nname = "m.onnx"'))
        got = "\n".join(self.errors(base + '\n[[files]]\nname = "../m.onnx"\nsha256 = "xyz"\nurl = "http://a/b"'))
        for part in ("without directories", "64 lower-case hex", "https only"):
            self.assertIn(part, got)

    def test_an_embedding_needs_its_length(self):
        self.assertIn("output.dim: an embedding needs its length", self.errors(scalar().replace('"scalar"', '"embedding"')))

    def test_wrong_types(self):
        got = self.errors(scalar().replace("size = 16", 'size = "big"').replace('version = "1"', "version = 1"))
        self.assertIn("version: expected str", got)
        self.assertIn("input.size: expected int", got)

    def test_missing_code_and_files(self):
        d = install(self.dir, scalar())
        with self.assertRaisesRegex(manifest.ManifestError, "no scorer.py"):
            manifest.load(d)

    def test_the_key_moves_with_what_changes_values_and_nothing_else(self):
        d = install(self.dir, scalar(), scorer__py=CODE)
        key = manifest.load(d).key
        for text, code, same in ((scalar(version="2"), CODE, False), (scalar(size=24), CODE, False), (scalar(), CODE + "# \n", False),
                                 (scalar().replace("MIT", "BSD"), CODE, True), (scalar(extra="batch = 4"), CODE, True)):
            install(self.dir, text, scorer__py=code)
            self.assertEqual(manifest.load(d).key == key, same, text)


if __name__ == "__main__":
    unittest.main()
