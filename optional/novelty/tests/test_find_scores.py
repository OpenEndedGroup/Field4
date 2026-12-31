"""`novelty find` on packs' scores and spaces and on scores learned from picks, against what the explorer has."""
import contextlib
import io
import json
import shutil
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from scratch import corpus  # noqa: E402  (first: it sets novelty's environment)

import numpy as np  # noqa: E402
from PIL import Image  # noqa: E402

from novelty import app, config, find, learned, packs, targets  # noqa: E402
from novelty import ingest, reference  # noqa: E402
from novelty.store import STORE  # noqa: E402

SCORE = """
format = "novelty.pack/1"
name = "bright"
kind = "scalar"
version = "{version}"
license = "MIT"
[input]
size = 16
[model]
runtime = "python"
callable = "scorer:load"
batch = 5
"""
SPACE = SCORE.replace("bright", "tint").replace('"scalar"', '"embedding"').replace("{version}", "1") + "[output]\ndim = 3\n"
CODE = """
from pathlib import Path
def load(files, device):
    def run(x):
        with open(Path(__file__).with_name("calls"), "a") as f:
            f.write(f"{len(x)}\\n")
        return x.mean(DIMS)
    return run
"""


def install(name, text, dims):
    d = packs.home() / name
    shutil.rmtree(d, ignore_errors=True)
    d.mkdir(parents=True)
    (d / "pack.toml").write_text(text)
    (d / "scorer.py").write_text(CODE.replace("DIMS", dims))


def run(*args):
    out, err = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        code = find.main([str(a) for a in args])
    return code, out.getvalue(), err.getvalue()


class Scores(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = corpus(cls)
        cls.src, rng = cls.root / "images-in", np.random.default_rng(0)
        cls.src.mkdir()
        for k in range(24):
            a = rng.random((48, 64, 3)) * (40 + 4 * k)
            a[..., 0 if k % 2 else 2] += 100
            Image.fromarray(a.astype(np.uint8)).save(cls.src / f"{k:02d}.png")
        install("bright", SCORE.replace("{version}", "1"), "(1, 2, 3)")
        install("tint", SPACE, "(2, 3)")
        with contextlib.redirect_stdout(io.StringIO()):
            ingest.ingest_path(str(cls.src), "test")
        ids = STORE.ids.tolist()
        learned.label("like", ids[1:12:2], 1)
        learned.label("like", ids[0:12:2], -1)
        learned.define("like", spaces=["palette", "tint"], axes=["stats", "score.bright"])
        learned.label("plain", ids[1:12:2], 1)
        learned.define("plain", spaces=["palette"], axes=[])
        cls.t = {"name": "picks", "space": "tint", "landmarks": [{"id": ids[1], "w": 1}, {"id": ids[0], "w": -1}],
                 "ranges": {"score.bright": [0.3, 0.4], "learned.like": [0.5, 1]}, "mix": {"learned": 1.0}}
        cls.pkg = targets.export(cls.t)

    def setUp(self):
        for f in config.CACHE.glob("find.sqlite*"):
            f.unlink()
        self.calls("bright"), self.calls("tint")

    def calls(self, name):
        """How many images the pack ran on since the last time this was asked."""
        f = packs.home() / name / "calls"
        n = sum(map(int, f.read_text().split())) if f.is_file() else 0
        f.unlink(missing_ok=True)
        return n

    def values(self, axis, *args):
        code, out, err = run(self.src, f"{axis} > -9", *args, "--json")
        self.assertEqual(code, 0, err)
        r = {Path(x["path"]).name: x for x in json.loads(out)}
        self.assertEqual(len(r), 24)
        return [r[k]["values"][axis] for k in sorted(r)]

    def test_a_score_and_a_space_agree_with_the_explorer(self):
        np.testing.assert_allclose(self.values("score.bright"), STORE.table()["num"]["score.bright"], atol=1e-6)
        want = STORE.novelty("tint")[0]
        for place in (self.src, config.DATA):
            np.testing.assert_allclose(self.values("nov.tint", "--against", place), want, atol=1e-5)
        code, out, _ = run(self.src, "--like", self.src / "03.png", "--space", "tint", "--top", 1, "-l")
        self.assertEqual((code, Path(out.strip()).name), (0, "03.png"))
        self.assertEqual(run(self.src, f"d(tint, '{self.src / '03.png'}') < 1e-6", "-c")[1], "1\n")

    def test_a_pack_runs_last_once_and_again_only_when_it_changes(self):
        bright = f"raw.lum > {np.median(STORE.table()['num']['raw.lum'])}"
        n = int(run(self.src, bright, "-c")[1])
        self.assertTrue(0 < n < 24)
        run(self.src, f"score.bright > 0 && {bright}")
        self.assertEqual(self.calls("bright"), n)
        run(self.src, "score.bright > 0")
        self.assertEqual(self.calls("bright"), 24 - n)
        self.addCleanup(install, "bright", SCORE.replace("{version}", "1"), "(1, 2, 3)")
        install("bright", SCORE.replace("{version}", "2"), "(1, 2, 3)")
        run(self.src, "score.bright > 0")
        self.assertEqual(self.calls("bright"), 24)
        self.values("score.bright", "--show", "*")
        self.assertEqual((self.calls("bright"), self.calls("tint")), (0, 0))

    def test_learned_scores_come_with_the_package(self):
        for axis in ("learned.like", "learned.plain"):
            np.testing.assert_allclose(self.values(axis, "--target", self.pkg), learned.column(axis[8:]), atol=1e-4)
        self.setUp()
        run(self.src, "learned.plain > 0.5", "--target", self.pkg, "--sort", "learned.plain")
        self.assertEqual((self.calls("bright"), self.calls("tint")), (0, 0))  # this one needs neither pack

    def test_a_target_scores_as_everywhere_else(self):
        files = sorted(self.src.glob("*.png"))
        live = targets.components(self.t)["total"]
        offline = targets.score_spec(*targets.load_spec(self.pkg), files)
        code, out, err = run(self.src, "--target", f"{self.pkg}.zip", "--json")
        self.assertEqual(code, 0, err)
        r = {Path(x["path"]).name: x for x in json.loads(out)}
        np.testing.assert_allclose([r[f.name]["score"] for f in files], live, atol=2e-3)
        np.testing.assert_allclose([x["score"] for x in offline], live, atol=2e-3)
        self.assertEqual(set(r["00.png"]["target"]["scores"]), {"learned.like", "score.bright"})
        self.assertEqual(set(r["00.png"]["target"]["components"]), {"sim", "ranges", "learned"})

    def test_a_target_keeps_to_the_pack_it_was_made_with(self):
        self.addCleanup(install, "bright", SCORE.replace("{version}", "1"), "(1, 2, 3)")
        install("bright", SCORE.replace("{version}", "2"), "(1, 2, 3)")
        code, _, err = run(self.src, "--target", self.pkg)
        self.assertEqual(code, 2)
        self.assertRegex(err, "made with pack bright 1 .*novelty packs add")

    def test_what_is_missing_is_said(self):
        for args, says in {
            ("score.aesthetic > 1",): "not installed; `novelty packs add aesthetic`",
            ("score.nope > 1",): "no such pack",
            ("learned.like > 0.5",): "needs --target",
            ("learned.nope > 0.5", "--target", self.pkg): "carries learned.like, learned.plain",
            ("boring < 1", "--like", self.src / "00.png", "--space", "nope"): "the spaces are .*tint",
        }.items():
            with self.subTest(args):
                code, out, err = run(self.src, *args)
                self.assertEqual((code, out), (2, ""))
                self.assertRegex(err, says)

    def test_a_reference_from_another_model_is_refused(self):
        with self.assertRaisesRegex(reference.Unavailable, "come from code, and these from other"):
            reference.read_corpus(config.DATA, "palette", "other")

    def test_the_explorer_answers_for_a_pack_space_of_the_same_version_only(self):
        import asyncio
        Q = STORE.emb["tint"][:2]

        async def ask(space, model):
            buf = io.BytesIO()
            np.savez(buf, vectors=Q, sha1=np.array(["a", "b"]), space=space, model=model)
            r = await app.app.test_client().post("/api/reference", data=buf.getvalue())
            return r.status_code, await r.get_json()

        status, a = asyncio.run(ask("tint", STORE.packs["tint"].key))
        self.assertEqual((status, a["images"]), (200, 24))
        self.assertAlmostEqual(a["front"][0], 0, places=5)
        self.assertEqual(asyncio.run(ask("tint", "0" * 16))[0], 409)
        self.assertIn("no lpips", asyncio.run(ask("lpips", "alex"))[1]["error"])


if __name__ == "__main__":
    unittest.main()
