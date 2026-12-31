"""`novelty find` on a synthetic sweep: exit codes, what gets measured and remembered, and agreement with the explorer.

The model-free spaces (stats, palette) are computed for real, on the CPU. The learned ones are stood in for by a
fake that records which images it was given, so nothing is downloaded and laziness can be asserted.
"""

import contextlib
import io
import json
import os
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.request
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
TMP = Path(tempfile.mkdtemp(prefix="novelty-find-test-"))
unittest.addModuleCleanup(shutil.rmtree, TMP, ignore_errors=True)
ENV = {"NOVELTY_DATA": str(TMP / "data"), "NOVELTY_DEVICE": "cpu", "NOVELTY_SPACES": "stats,palette", "NOVELTY_WORKER": "",
       "NOVELTY_URL": "http://127.0.0.1:9"}  # nothing answers there
os.environ.update(ENV)

import numpy as np  # noqa: E402
from PIL import Image  # noqa: E402

from novelty import config, features, find, findcache  # noqa: E402
from novelty.synth import sweep_archive  # noqa: E402

SWEEP, EARLIER = TMP / "sweep", TMP / "earlier"
N = 16
KEPT = 15  # of those, the renders with boring < 0.5 at this seed; the blank one added below makes N + 1
measured = []  # (stage, how many images) per call that did any work
_compute = features.compute


def fake_compute(arrs, spaces, want_stats=True, want_patches=True):
    measured.append((spaces[0] if spaces else "stats", len(arrs)))
    if set(spaces) <= {"palette", "stats"}:
        return _compute(arrs, spaces, want_stats, want_patches)
    v = np.stack([np.resize(a.astype(np.float32).mean((0, 1)) + 1, 8) for a in arrs])
    return {"stats": None, "emb": {spaces[0]: v / np.linalg.norm(v, axis=1, keepdims=True)}, "patches": None}


def setUpModule():
    with contextlib.redirect_stdout(io.StringIO()):
        sweep_archive(SWEEP, N, 3)
        sweep_archive(EARLIER, 12, 4)
    blank = SWEEP / "renders" / "zz-blank"
    blank.mkdir()
    Image.new("RGB", (64, 48), (3, 3, 3)).save(blank / "still.png")
    (blank / "manifest.json").write_text(json.dumps({"status": "done", "artifacts": [{"file": "still.png"}]}))
    mock.patch.object(features, "compute", fake_compute).start()
    unittest.addModuleCleanup(mock.patch.stopall)


def run(*args, cwd=TMP):
    """(exit code, stdout, stderr)"""
    out, err = io.StringIO(), io.StringIO()
    measured.clear()
    with contextlib.chdir(cwd), contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        try:
            code = find.main([str(a) for a in args])
        except SystemExit as e:  # argparse
            code = e.code
    return code, out.getvalue(), err.getvalue()


def rows(*args):
    code, out, err = run(*args, "--json")
    assert code in (0, 1), err
    return json.loads(out)


class Fresh(unittest.TestCase):
    """Each test starts with an empty cache and this process's own model settings."""

    def setUp(self):
        for f in config.CACHE.glob("find.sqlite*"):
            f.unlink()
        findcache.version.cache_clear()


class ExitCodes(Fresh):
    def test_match_no_match_and_error(self):
        self.assertEqual(run("sweep", "boring < 0.5")[0], 0)
        self.assertEqual(run("sweep", "boring > 2")[0], 1)
        self.assertEqual(run("sweep", "boring > 2", "-c")[:2], (1, "0\n"))

    def test_errors_are_2_and_say_what_to_do(self):
        for args, says in {
            ("sweep", "borng < 1"): "did you mean boring",
            ("sweep", "boring <"): "incomplete",
            ("nowhere", "boring < 1"): "no such file",
            ("sweeep",): "no paths to search",
            ("sweep",): "no expression",
            ("sweep", "nov.palette > 0"): "unavailable.*no explorer answers.*--against",
            ("sweep", "target > 0"): "needs --target",
            ("sweep", "--like", "gone.png"): "no such image",
            ("sweep", "lane.palette > 0"): "is text",
            ("sweep", "boring < 1", "--target", "sweep"): "not a target package",
            ("sweep", "boring < 1", "--contact-sheet", "x.txt"): "name a .jpg",
            ("sweep", "boring < 1", "--top", "0"): "positive",
            ("sweep", "boring < 1", "--nonsense"): "unrecognized",
        }.items():
            with self.subTest(args):
                code, out, err = run(*args)
                self.assertEqual((code, out), (2, ""))
                self.assertRegex(err, f"(?s){says}")

    def test_a_crash_is_not_mistaken_for_no_match(self):
        with mock.patch.object(find, "run", side_effect=RuntimeError("boom")):
            self.assertEqual(run("sweep", "boring < 1")[0], 2)

    def test_an_unreadable_image_is_reported_and_skipped(self):
        d = TMP / "damaged"
        d.mkdir()
        self.addCleanup(shutil.rmtree, d)
        good = next(SWEEP.glob("renders/000000-*/still.png")).read_bytes()
        (d / "good.png").write_bytes(good)
        (d / "half.png").write_bytes(good[:len(good) // 2])
        code, out, err = run("damaged", "boring < 0.5 || isnan(boring)", "-l")
        self.assertEqual((code, out), (0, "damaged/good.png\n"))
        self.assertIn("half.png", err)
        (d / "good.png").unlink()
        self.assertEqual(run("damaged", "boring < 0.5")[0], 2)


class Output(Fresh):
    def test_shapes(self):
        q = "boring < 0.5 && norm.edge > 0.02"
        paths = run("sweep", q, "-l")[1].splitlines()
        self.assertTrue(paths)
        self.assertTrue(all((TMP / p).is_file() for p in paths))
        self.assertEqual(run("sweep", q, "-c")[1], f"{len(paths)}\n")
        listed = rows("sweep", q)
        self.assertEqual([r["path"] for r in listed], paths)
        self.assertEqual(set(listed[0]["values"]), {"boring", "norm.edge"})
        self.assertTrue(all(r["values"]["boring"] < 0.5 and r["values"]["norm.edge"] > 0.02 for r in listed))
        lines = run("sweep", q, "--jsonl", "--top", "2", "--show", "raw.*")[1].splitlines()
        self.assertEqual(len(lines), 2)
        self.assertIn("raw.sat", json.loads(lines[0])["values"])

    def test_arguments_in_any_order(self):
        want = run("sweep", "earlier", "boring < 0.5", "-c", "--top", "3")
        self.assertEqual(run("-c", "sweep", "--top", "3", "earlier", "boring < 0.5"), want)
        self.assertEqual(run("sweep", "--top", "3", "earlier", "-c", "-e", "boring < 0.5"), want)

    def test_sort_and_recipe_fields(self):
        r = rows("sweep", "lane.count > 3000", "--sort", "norm.edge / (1 + boring)", "--top", "4")
        s = [x["score"] for x in r]
        self.assertEqual(s, sorted(s, reverse=True))
        self.assertTrue(all(x["values"]["lane.count"] > 3000 for x in r))

    def test_a_query_on_recipes_measures_nothing(self):
        self.assertEqual(run("sweep", "lane.count > 3000", "-l")[0], 0)
        self.assertEqual(measured, [])

    def test_contact_sheet(self):
        self.assertEqual(run("sweep", "boring < 0.5", "--top", "3", "-l", "--contact-sheet", "s.jpg")[0], 0)
        with Image.open(TMP / "s.jpg") as im:
            self.assertEqual(im.size[0], 3 * 220)
        code, _, err = run("sweep", "boring > 2", "--contact-sheet", "none.jpg")
        self.assertEqual(code, 1)
        self.assertIn("not written", err)
        self.assertFalse((TMP / "none.jpg").exists())

    def test_explain(self):
        code, out, err = run("sweep", "boring < 0.5 && (norm.edge > 9 || d(dino, 'sweep/renders/zz-blank/still.png') < 9)", "--explain")
        self.assertEqual(code, 0)
        blank = out[out.index("FAIL  sweep/renders/zz-blank"):]
        self.assertRegex(blank, r"✗ boring < 0.5 +boring = [\d.]+  \(off by [\d.]+\)")
        self.assertRegex(blank, r"· +d\(dino.*not needed: already settled")
        self.assertRegex(out, r"✓ any of\n +✗ +norm.edge > 9 ")
        self.assertRegex(err, rf"{KEPT} of {N + 1} matched")
        r = rows("sweep", "boring < 0.5 && norm.edge > 0", "--explain")
        self.assertEqual(len(r), N + 1)
        self.assertEqual({t["result"] for x in r if not x["match"] for t in x["terms"]}, {"fail", "pass"})


class Laziness(Fresh):
    def test_stats_queries_load_no_model(self):
        run("sweep", "boring < 0.3 && norm.edge > 0.01")
        self.assertEqual({s for s, _ in measured}, {"stats"})

    def test_a_model_runs_only_for_images_that_pass_the_cheap_terms(self):
        blank = "sweep/renders/zz-blank/still.png"
        for q in (f"boring < 0.5 && d(dino, '{blank}') < 9", f"d(dino, '{blank}') < 9 && boring < 0.5"):
            self.setUp()
            run("sweep", q)
            self.assertEqual(measured[0], ("stats", N + 1))
            self.assertEqual(measured[1:], [("dino", KEPT), ("dino", 1)])  # the survivors, and the one asked about

    def test_only_the_spaces_named(self):
        run("sweep", "boring < 0.5", "--like", next(SWEEP.glob("renders/000001-*/still.png")), "--space", "clip")
        self.assertEqual({s for s, _ in measured}, {"stats", "clip"})

    def test_a_cached_query_never_imports_torch(self):
        run("sweep", "boring < 0.5", "-c")
        code = "import sys; from novelty import cli; c = cli.main(['find', 'sweep', 'boring < 0.5', '-c']); print('torch' in sys.modules, c)"
        r = subprocess.run([sys.executable, "-c", code], cwd=TMP, env={**os.environ, "PYTHONPATH": str(ROOT)}, capture_output=True, text=True)
        self.assertEqual(r.stdout, f"{KEPT}\nFalse 0\n", r.stderr)


class GpuTrouble(Fresh):
    def test_a_dropped_batch_is_retried_and_then_done_on_the_cpu(self):
        import torch
        want = run("sweep", "norm.edge > 0.03", "-l")[1]
        for failures, warned in ((1, False), (2, True)):
            self.setUp()
            left = [failures]

            def flaky(*a, **k):
                if left[0]:
                    left[0] -= 1
                    raise RuntimeError("MPS command buffer execution failed")
                return fake_compute(*a, **k)

            with mock.patch.object(features, "compute", flaky), mock.patch.dict(os.environ), \
                    mock.patch.object(config, "device", lambda: torch.device("mps")):
                code, out, err = run("sweep", "norm.edge > 0.03", "-l")
            self.assertEqual((code, out), (0, want))
            self.assertEqual("carrying on with the CPU" in err, warned)


class Caching(Fresh):
    REF = "sweep/renders/zz-blank/still.png"

    def everything(self):
        """A query that needs stats, clip, dino and dino_norm for every image."""
        d = " + ".join(f"d({s}, '{self.REF}')" for s in ("clip", "dino", "dino_norm"))
        run("sweep", f"norm.edge + {d} > -1", "-c")
        return {s for s, _ in measured}

    def test_a_second_run_measures_nothing(self):
        self.assertEqual(self.everything(), {"stats", "clip", "dino", "dino_norm"})
        self.assertEqual(self.everything(), set())
        run("sweep", "boring < 0.5", "--no-cache")
        self.assertEqual(measured, [("stats", N + 1)])

    def test_changing_a_model_invalidates_only_its_spaces(self):
        self.everything()
        with mock.patch.object(config, "DINO_MODEL", "vit_base_patch14_dinov2.lvd142m"):
            findcache.version.cache_clear()
            self.assertEqual(self.everything(), {"dino", "dino_norm"})
        with mock.patch.object(config, "CLIP_MODEL", "ViT-L-14:laion2b_s32b_b82k"):
            findcache.version.cache_clear()
            self.assertEqual(self.everything(), {"clip"})
        findcache.version.cache_clear()
        self.assertEqual(self.everything(), set())  # back to the first models: still there

    def test_changing_the_code_invalidates_only_what_it_computes(self):
        before = {s: findcache.version(s) for s in findcache.CODE}
        real = findcache._definitions

        def edited(where, what):
            defs = lambda n: {**real(n), what: real(n)[what] + "\n# changed"} if n == where else real(n)
            with mock.patch.object(findcache, "_definitions", defs):
                findcache.version.cache_clear()
                return {s for s in before if findcache.version(s) != before[s]}

        self.assertEqual(edited("embed.py", "clip_image"), {"clip"})
        self.assertEqual(edited("embed.py", "dino"), {"dino", "dino_norm"})
        self.assertEqual(edited("stats.py", "palette"), {"palette"})
        self.assertEqual(edited("stats.py", "compute"), {"stats"})
        self.assertEqual(edited("sources.py", "load"), set(before))

    def test_comments_and_formatting_do_not_count(self):
        src = (ROOT / "novelty/embed.py").read_text()
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / "embed.py").write_text(src.replace("def clip_image(x):", "# a remark\ndef clip_image( x ):"))
            with mock.patch.object(findcache, "HERE", Path(d)):
                self.assertEqual(findcache._definitions.__wrapped__("embed.py"), findcache._definitions("embed.py"))

    def test_content_is_the_key(self):
        d = TMP / "moving"
        shutil.copytree(SWEEP / "renders", d)
        self.addCleanup(shutil.rmtree, d)
        for j in d.rglob("*.json"):
            j.unlink()
        run("moving", "boring < 0.5")
        self.assertEqual(measured, [("stats", N + 1)])
        a, b = sorted(d.glob("0*/still.png"))[:2]
        a.rename(d / "renamed.png")
        run("moving", "boring < 0.5")
        self.assertEqual(measured, [])
        Image.effect_noise((64, 64), 80).convert("RGB").save(b)
        run("moving", "boring < 0.5")
        self.assertEqual(measured, [("stats", 1)])


class LikeTheExplorer(Fresh):
    """The same numbers as the explorer computes for the same pictures."""

    @classmethod
    def setUpClass(cls):
        from novelty import db, ingest
        from novelty.store import STORE
        cls.STORE = STORE
        with contextlib.redirect_stdout(io.StringIO()):
            ingest.ingest_path(str(SWEEP))
        t = STORE.table()
        cls.path = [r["path"] for r in db.q("SELECT path FROM images ORDER BY id")]
        cls.stats = t["num"]

    def by_path(self, r):
        m = {str((TMP / x["path"]).resolve()): x for x in r}
        return [m[p] for p in self.path]

    def test_measures(self):
        r = self.by_path(rows("sweep", "boring > -1", "--show", "*"))
        for a in ("boring", "norm.edge", "norm.blobs", "cover.left", "aspect", "width", "lane.count"):
            np.testing.assert_allclose([np.nan if x["values"][a] is None else x["values"][a] for x in r], self.stats[a], rtol=1e-5, err_msg=a)

    def test_novelty_against_the_corpus_and_against_the_folder(self):
        for space in ("palette", "stats"):
            want, _ = self.STORE.novelty(space)
            for place in ("sweep", "data"):
                r = self.by_path(rows("sweep", f"nov.{space} > -1", "--against", place))
                np.testing.assert_allclose([x["values"][f"nov.{space}"] for x in r], want, atol=2e-3, err_msg=f"{space} {place}")

    def test_front_is_the_nearest_and_never_itself(self):
        r = rows("sweep", "front.palette > -1 && nov.palette > -1", "--against", "earlier", "--against", "sweep")
        self.assertTrue(all(0 < x["values"]["front.palette"] <= x["values"]["nov.palette"] for x in r))

    def test_target_package(self):
        from novelty import targets
        ids = self.STORE.ids.tolist()
        t = {"name": "t", "space": "palette", "landmarks": [{"id": ids[0], "w": 1}, {"id": ids[3], "w": -1}],
             "ranges": {"norm.edge": [0.04, 0.05], "raw.sat": [0, 0.1]}}
        pkg = targets.export(t)
        files = [Path(p) for p in self.path]
        want = [x["score"] for x in targets.score_spec(*targets.load_spec(pkg), targets.load_arrays(files))]
        for p in (pkg, f"{pkg}.zip"):
            r = rows("sweep", "--target", p)
            self.assertEqual([x["score"] for x in r], sorted((x["score"] for x in r), reverse=True))
            np.testing.assert_allclose([x["score"] for x in self.by_path(r)], want, rtol=1e-4)
        self.assertRegex(r[-1]["target"]["advice"], "σ")
        self.assertEqual(run("sweep", "target > 1e9", "--target", pkg)[0], 1)

    def test_a_running_explorer_is_the_default_reference(self):
        with socket.socket() as s:
            s.bind(("127.0.0.1", 0))
            port = s.getsockname()[1]
        url = f"http://127.0.0.1:{port}"
        server = subprocess.Popen([sys.executable, "-m", "novelty.cli", "serve", "--port", str(port)], cwd=ROOT, env=os.environ,
                                  stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self.addCleanup(lambda: (server.kill(), server.wait()))
        for _ in range(240):
            with contextlib.suppress(OSError), urllib.request.urlopen(f"{url}/api/health", timeout=1):
                break
            time.sleep(0.25)
        for space in ("palette", "stats"):
            q = ("earlier", f"nov.{space} > -1 && front.{space} > -1")
            want = rows(*q, "--against", "data")
            with mock.patch.dict(os.environ, NOVELTY_URL=url):
                got = rows(*q)
            for a in (f"nov.{space}", f"front.{space}"):
                np.testing.assert_allclose([x["values"][a] for x in got], [x["values"][a] for x in want], atol=1e-5)
        code, _, err = run("earlier", "nov.dino > 0", "--against", url)
        self.assertEqual(code, 2)
        self.assertIn("no dino embeddings", err)
        with mock.patch.object(config, "CLIP_MODEL", "other"):
            findcache.version.cache_clear()
            code, _, err = run("earlier", "nov.clip > 0", "--against", url)
        self.assertEqual(code, 2)
        self.assertIn("these from other", err)


if __name__ == "__main__":
    unittest.main()
