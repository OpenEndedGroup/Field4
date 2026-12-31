"""The score learned from likes and dislikes, and what of it travels in a target package."""
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from scratch import corpus  # noqa: E402  (first: it sets novelty's environment)

import numpy as np  # noqa: E402
from PIL import Image  # noqa: E402

from novelty import db, ingest, learned, packs, targets  # noqa: E402
from novelty.store import STORE  # noqa: E402

PACK = """
format = "novelty.pack/1"
name = "bright"
kind = "scalar"
version = "1"
license = "MIT"
[input]
size = 16
[model]
runtime = "python"
callable = "scorer:load"
"""


def picture(rng, warm):
    a = rng.random((48, 64, 3)) * 90
    a[..., 0 if warm else 2] += 120
    return Image.fromarray(a.astype(np.uint8))


class Learned(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        root = corpus(cls)
        d = packs.home() / "bright"
        d.mkdir(parents=True)
        (d / "pack.toml").write_text(PACK)
        (d / "scorer.py").write_text("def load(files, device):\n    return lambda x: x.mean((1, 2, 3))\n")
        src, rng = root / "images-in", np.random.default_rng(0)
        src.mkdir()
        for k in range(40):
            picture(rng, k % 2 == 0).save(src / f"{k:02d}.png")
        cls.new = root / "tonight"
        cls.new.mkdir()
        for k in range(6):
            picture(rng, k < 3).save(cls.new / f"{k}.png")
        ingest.ingest_path(str(src), "test")
        cls.warm, cls.cool = STORE.ids[::2].tolist(), STORE.ids[1::2].tolist()

    def setUp(self):
        for t in ("labels", "learned", "targets"):
            db.x(f"DELETE FROM {t}")

    def test_too_few_examples_make_no_axis(self):
        learned.label("like", self.warm[:1], 1)
        self.assertIsNone(learned.column("like"))
        self.assertEqual(learned.report("like")["waiting"], "needs 2 likes")

    def test_it_learns_generalises_and_says_so(self):
        learned.label("like", self.warm[:6], 1)
        learned.label("like", self.cool[:6], -1)
        c, r = learned.column("like"), learned.report("like")
        self.assertGreater(c[12::2].min(), c[13::2].max())  # the unlabelled ones, in the right order
        self.assertGreater(r["auc"], 0.9)
        self.assertEqual((r["likes"], r["dislikes"], r["against"]), (6, 6, "dislikes"))

    def test_the_held_out_check_does_not_flatter_a_meaningless_taste(self):
        rng, got = np.random.default_rng(3), []
        for _ in range(6):
            db.x("DELETE FROM labels")
            ids = rng.permutation(STORE.ids)[:24].tolist()
            learned.label("like", ids[:12], 1)
            learned.label("like", ids[12:], -1)
            got.append(learned.report("like")["auc"])
        self.assertLess(np.mean(got), 0.68)

    def test_it_retrains_when_a_label_changes_and_not_otherwise(self):
        learned.label("like", self.warm[:4], 1)
        learned.label("like", self.cool[:4], -1)
        h, rev = learned.head("like"), learned.revision()
        self.assertIs(learned.head("like"), h)
        learned.label("like", self.cool[:1], 0)
        self.assertIsNot(learned.head("like"), h)
        self.assertNotEqual(learned.revision(), rev)
        self.assertEqual(learned.report("like")["dislikes"], 3)

    def test_target_landmarks_are_examples_until_told_otherwise(self):
        db.save_target({"name": "t", "landmarks": [{"id": i, "w": 1} for i in self.warm[:3]] + [{"id": self.cool[0], "w": -1}]})
        r = learned.report("like")
        self.assertEqual((r["likes"], r["dislikes"], r["from_landmarks"]), (3, 1, 4))
        learned.label("like", self.warm[:1], -1)  # a verdict of its own outranks the landmark
        r = learned.report("like")
        self.assertEqual((r["likes"], r["dislikes"], r["from_landmarks"]), (2, 2, 3))
        learned.define("like", targets=[])
        self.assertEqual(learned.report("like")["likes"], 0)

    def test_inputs_are_checked(self):
        learned.define("like", axes=["norm.edge", "score.bright"], spaces=["palette"])
        for bad in ({"spaces": ["nope"]}, {"axes": ["nov.clip"]}, {"axes": [], "spaces": []}):
            with self.assertRaises(ValueError):
                learned.define("like", **bad)
        with self.assertRaises(ValueError):
            learned.label("no spaces", self.warm[:1], 1)
        with self.assertRaises(KeyError):
            learned.label("like", [10 ** 6], 1)

    def test_a_package_scores_new_images_as_the_corpus_would(self):
        learned.label("like", self.warm[:6], 1)
        learned.label("like", self.cool[:6], -1)
        learned.define("like", spaces=["palette"], axes=["stats", "score.bright"])
        t = {"name": "picks", "space": "palette", "landmarks": [{"id": self.warm[0], "w": 1}], "learned": "like",
             "ranges": {"learned.like": [0.5, 1.0], "score.bright": [0.0, 1.0]}, "mix": {"learned": 1.0}}
        out = targets.export(t)
        self.assertTrue((out / "packs/bright/pack.toml").is_file())
        spec, vec = targets.load_spec(out)
        json.dumps(spec)
        self.assertIn("held-out AUC", (out / "README.md").read_text())

        known = db.get_image(self.warm[7])
        live = targets.components(t)
        k = STORE.index_of(self.warm[7])
        got = targets.score_spec(spec, vec, [known["path"]])[0]
        self.assertAlmostEqual(got["scores"]["learned.like"], learned.column("like")[k], places=4)
        self.assertAlmostEqual(got["score"], live["total"][k], places=3)

        res = targets.score_spec(spec, vec, sorted(self.new.glob("*.png")))
        s = [r["scores"]["learned.like"] for r in res]
        self.assertGreater(min(s[:3]), max(s[3:]))
        self.assertIn("more like your picks", res[5]["advice"])

    def test_a_package_names_the_pack_it_is_missing(self):
        t = {"name": "b", "space": "palette", "landmarks": [], "ranges": {"score.bright": [0.0, 1.0]}}
        spec, vec, _ = targets.build_spec(t)
        spec["packs"]["bright"]["key"] = "0" * 16
        with self.assertRaisesRegex(RuntimeError, "novelty packs add"):
            targets.score_spec(spec, vec, [str(self.new / "0.png")])

    def test_packages_from_before_learned_scores_still_work(self):
        t = {"name": "old", "space": "palette", "landmarks": [{"id": self.warm[0], "w": 1}], "ranges": {}}
        spec, vec, _ = targets.build_spec(t)
        for k in ("heads", "packs", "learned"):
            del spec[k]
        spec["mix"].pop("learned")
        self.assertIn("sim", targets.score_spec(spec, vec, [str(self.new / "0.png")])[0]["components"])


if __name__ == "__main__":
    unittest.main()
