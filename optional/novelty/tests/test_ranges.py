"""Target ranges on nov.<space> and front.<space>: in the live score, the description and an exported package."""
import contextlib
import io
import itertools
import json
import os
import sys
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).parent))
from scratch import corpus  # noqa: E402  (first: it sets novelty's environment)

import numpy as np  # noqa: E402
from PIL import Image  # noqa: E402

from test_find_scores import SPACE, install, run  # noqa: E402

from novelty import app, cli, config, ingest, packs, reference, targets  # noqa: E402
from novelty.store import STORE  # noqa: E402

N = 12  # images per batch
COUNT = itertools.count()  # exports made in the same second need different names


def expected(axis, lo, hi):
    """-(σ outside the range), with 3σ for an image that has no value."""
    nov, front = STORE.novelty(axis.split(".", 1)[1])
    c = (nov if axis.startswith("nov.") else front).astype(float)
    return -np.nan_to_num(np.maximum(0, np.maximum(lo - c, c - hi)) / np.nanstd(c), nan=3.0)


def middle(axis):
    """A range that some of the corpus misses on either side."""
    nov, front = STORE.novelty(axis.split(".", 1)[1])
    return [float(x) for x in np.nanquantile(nov if axis.startswith("nov.") else front, [0.4, 0.6])]


def build(cls):
    cls.root = corpus(cls)
    packs.close()  # another corpus's tint would be found again by its key
    install("tint", SPACE, "(2, 3)")
    rng = np.random.default_rng(0)
    cls.dirs = [cls.root / d for d in ("first", "second", "tonight")]
    for j, d in enumerate(cls.dirs):
        d.mkdir()
        for k in range(N):
            a = rng.random((48, 64, 3)) * rng.uniform(30, 130, 3) + rng.uniform(0, 100 + 10 * j, 3)
            Image.fromarray(a.astype(np.uint8)).save(d / f"{j}-{k:02d}.png")
    with contextlib.redirect_stdout(io.StringIO()):
        for d in cls.dirs[:2]:
            ingest.ingest_path(str(d), d.name)


def target(*axes, **more):
    return {"name": f"t{next(COUNT)}", "space": "palette", "landmarks": [], "ranges": {a: middle(a) for a in axes}, **more}


class Ranges(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        build(cls)

    def test_the_live_score_counts_them(self):
        for axis in ("nov.palette", "front.palette", "nov.stats", "nov.tint"):
            with self.subTest(axis):
                t = target(axis)
                c = targets.components(t)
                np.testing.assert_allclose(c["ranges"], expected(axis, *t["ranges"][axis]), atol=1e-4)
                np.testing.assert_allclose(c["total"], c["ranges"])
                self.assertGreater(np.ptp(c["total"]), 0.1)

    def test_the_description_and_the_statistics_have_them(self):
        t = target("nov.palette", "front.palette")
        t["ranges"]["nov.palette"] = [1.0, 2.0]  # further away than anything here
        spec, _, d = targets.build_spec(t)
        self.assertIn("further from other images in palette", d["text"])
        self.assertEqual({r["axis"] for r in d["facts"]["ranges"]}, set(t["ranges"]))
        for a in t["ranges"]:
            self.assertGreater(spec["axes"][a]["std"], 0)

    def test_landmarks_from_the_first_batch_have_no_front(self):
        t = target("front.palette", landmarks=[{"id": int(STORE.ids[0]), "w": 1}])
        t["ranges"]["front.palette"] = [1.0, 2.0]
        d = targets.describe(t)
        self.assertIn("further from earlier images in palette than is typical", d["text"])
        self.assertIsNone(d["facts"]["ranges"][0]["landmark_mean"])

    def test_what_cannot_be_scored_is_said_and_costs_nothing(self):
        t = target("nov.palette")
        want = targets.components(t)["total"]
        more = {"target.other": [0, 1], "interest": [0.5, 1], "nov.nope": [0, 1]}
        t["ranges"] |= more
        c = targets.components(t)
        np.testing.assert_allclose(c["total"], want)
        d = targets.describe(t, c)
        self.assertEqual(d["facts"]["unscored"], list(more))
        self.assertIn("Not scored: the ranges on target.other, interest and nov.nope", d["text"])
        self.assertNotIn("ranges", targets.components({**t, "ranges": more}))

    def score(self, pkg, *args):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            cli.main(["score", str(pkg), str(self.dirs[2]), "--json", *args])
        return json.loads(out.getvalue()), err.getvalue()

    def find(self, where, pkg, *args, code=0):
        got, out, err = run(where, "--target", pkg, "--json", *args)
        self.assertEqual(got, code, err)
        return {Path(r["path"]).name: r for r in json.loads(out)} if out else {}, err

    def test_a_package_scores_them_against_a_reference_as_the_corpus_does(self):
        for axis in ("nov.palette", "nov.stats", "nov.tint"):
            with self.subTest(axis):
                t = target(axis)
                t["ranges"]["raw.lum"] = [60, 90]
                pkg, live = targets.export(t), targets.components(t)["total"]
                r = {}
                for d in self.dirs[:2]:
                    r |= self.find(d, pkg, "--against", config.DATA)[0]
                np.testing.assert_allclose([r[n]["score"] for n in STORE.table()["cat"]["name"]], live, atol=5e-3)
        self.assertEqual(set(json.loads((pkg / "target.json").read_text())["packs"]), {"tint"})

    def test_new_images_score_the_same_from_the_explorer_and_from_a_shell(self):
        t = target("nov.palette", "front.palette", "nov.stats", "nov.tint")
        a = app.score_paths(t, [str(self.dirs[2])], False)
        self.assertEqual(a["unscored"], [])
        r, _ = self.find(self.dirs[2], targets.export(t), "--against", config.DATA)
        self.assertEqual(len(r), N)
        for x in a["scored"]:
            self.assertAlmostEqual(r[Path(x["path"]).name]["score"], x["score"], places=3)
        self.assertGreater(np.ptp([x["score"] for x in a["scored"]]), 0.1)

    def test_without_a_reference_they_are_left_out_and_named(self):
        t = target("nov.tint", "front.palette")
        t["ranges"]["raw.lum"] = [60, 90]
        pkg = targets.export(t)
        self.assertRegex((pkg / "README.md").read_text(), "`nov.tint`, `front.palette`: distances to a reference set")
        plain = targets.export({**target(), "ranges": {"raw.lum": [60, 90]}})
        plain = {Path(r["path"]).name: r["score"] for r in self.score(plain)[0]}
        rows, err = self.score(pkg)
        self.assertRegex(err, "not scored: front.palette, nov.tint, distances to a reference set; `novelty find")
        self.assertEqual({Path(r["path"]).name: r["score"] for r in rows}, plain)
        self.assertEqual(rows[0]["unscored"], ["nov.tint", "front.palette"])
        self.assertNotIn("within every range", {r["advice"] for r in rows})
        with mock.patch.dict(os.environ, NOVELTY_URL="http://127.0.0.1:9"):  # nothing answers there
            r, err = self.find(self.dirs[2], pkg)
        self.assertRegex(err, "not scored: nov.tint, front.palette, .*no explorer answers.*--against")
        self.assertEqual(r["2-00.png"]["target"]["unscored"], ["nov.tint", "front.palette"])
        for n, v in plain.items():
            self.assertAlmostEqual(r[n]["score"], v, places=4)

    def test_an_explorer_that_cannot_measure_a_space_is_no_reference_for_it(self):
        pkg = targets.export(target("nov.tint"))
        no = mock.patch.object(reference, "ask_server", side_effect=reference.Unavailable("it has no tint embeddings"))
        with no, mock.patch.object(reference, "server_images", return_value=5):
            r, err = self.find(self.dirs[2], pkg)
            self.assertIn("not scored: nov.tint", err)
            self.assertEqual(r["2-00.png"]["target"]["unscored"], ["nov.tint"])
            self.find(self.dirs[2], pkg, "--against", "http://127.0.0.1:9", code=2)  # asked for by name

    def test_a_package_from_before_has_no_statistics_for_them(self):
        pkg = targets.export(target("nov.palette"))
        spec = json.loads((pkg / "target.json").read_text())
        del spec["axes"]["nov.palette"]
        (pkg / "target.json").write_text(json.dumps(spec))
        rows, err = self.score(pkg)
        self.assertIn("not scored: nov.palette", err)
        self.assertEqual({r["advice"] for r in rows}, {"no range scored"})
        r, err = self.find(self.dirs[2], pkg, "--against", self.dirs[0])
        self.assertIn("no statistics for nov.palette", err)
        self.assertEqual(r["2-00.png"]["score"], 0)


class Changing(unittest.TestCase):
    """A corpus of its own, since these change it."""

    @classmethod
    def setUpClass(cls):
        build(cls)

    def test_ingested_images_are_told_which_ranges_they_miss(self):
        t = target("nov.palette", "front.palette")
        with contextlib.redirect_stdout(io.StringIO()):
            res = app.score_paths(t, [str(self.dirs[2])])
        self.assertEqual((len(res["scored"]), res["unscored"]), (N, []))
        want = targets.components(t)["total"]
        for r in res["scored"]:
            self.assertAlmostEqual(r["score"], want[STORE.index_of(r["id"])], places=6)
            self.assertAlmostEqual(-sum(m["miss_sigma"] for m in r["misses"]), r["components"]["ranges"], places=4)
        self.assertTrue(any(m["axis"] == "front.palette" for r in res["scored"] for m in r["misses"]))
        self.assertIn("other images in palette", " ".join(r["advice"] for r in res["scored"]))
        json.dumps(res, allow_nan=False)

    def test_z_front_means_nothing_with_one_batch(self):
        STORE.remove([int(i) for i, b in zip(STORE.ids, STORE.table()["num"]["batch"]) if b != STORE.table()["num"]["batch"].min()])
        t = {"name": "t", "landmarks": [], "ranges": {"front.palette": [0, 1]}}
        c = targets.components(t)
        self.assertNotIn("ranges", c)
        self.assertEqual(targets.describe(t, c)["facts"]["unscored"], ["front.palette"])


if __name__ == "__main__":
    unittest.main()
