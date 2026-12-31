"""Running packs, and the cached results their keys guard. Needs the novelty environment, no model weights:

    .venv/bin/python -m unittest discover -s tests
"""
import base64
import hashlib
import shutil
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from scratch import corpus  # noqa: E402  (first: it sets novelty's environment)

import numpy as np  # noqa: E402
from PIL import Image  # noqa: E402

from test_manifest import CODE, scalar  # noqa: E402

from novelty import config, embed, ingest, packs, store  # noqa: E402
from novelty.store import STORE  # noqa: E402

# mean over x and y of a (n,3,8,8) image: three numbers
ONNX = base64.b64decode("CAg6awoyCgF4EgF5IgpSZWR1Y2VNZWFuKg0KBGF4ZXNAAkADoAEHKg8KCGtlZXBkaW1zGACgAQISAW1aHAoBeBIXChUIARIRCgMSAW4KAggDCgII"
                        "CAoCCAhiFAoBeRIPCg0IARIJCgMSAW4KAggDQgQKABAN")


def install(name, text, **files):  # scorer__py=... writes scorer.py
    d = packs.home() / name
    shutil.rmtree(d, ignore_errors=True)
    d.mkdir(parents=True)
    (d / "pack.toml").write_text(text)
    for f, body in files.items():
        (d / f.replace("__", ".")).write_bytes(body if isinstance(body, bytes) else body.encode())
    return d


VECTOR = "def load(files, device):\n    return lambda x: x.mean((2, 3))\n"


class Results(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = corpus(cls)
        src = cls.root / "images-in"
        src.mkdir()
        rng = np.random.default_rng(0)
        for k in range(12):
            Image.fromarray((rng.random((40, 60, 3)) * 20 * (k + 1)).astype(np.uint8)).save(src / f"{k:02d}.png")
        ingest.ingest_path(str(src), "test")

    def setUp(self):
        shutil.rmtree(packs.home(), ignore_errors=True)
        shutil.rmtree(config.DATA / "scores", ignore_errors=True)
        packs.fill()
        self.calls = []
        run = packs.run
        packs.run = lambda p, images: (self.calls.append((p.name, len(images))), run(p, images))[1]
        self.addCleanup(setattr, packs, "run", run)

    def count(self):
        got = {}
        for n, k in self.calls:
            got[n] = got.get(n, 0) + k
        self.calls.clear()
        return got

    def test_a_scalar_adds_an_axis(self):
        install("bright", scalar(), scorer__py=CODE)
        self.assertTrue(packs.stale())
        self.assertEqual(packs.fill()["computed"], {"bright": 12})
        self.assertFalse(packs.stale())
        v = STORE.table()["num"]["score.bright"]
        self.assertTrue((np.diff(v) > 0).all())  # the images get brighter

    def test_an_embedding_adds_a_space_with_novelty(self):
        text = scalar(name="tint").replace('"scalar"', '"embedding"') + "\n[output]\ndim = 3"
        install("tint", text, scorer__py=VECTOR)
        packs.fill()
        self.assertIn("tint", STORE.spaces())
        self.assertIn("tint", store.COSINE)
        np.testing.assert_allclose(np.linalg.norm(STORE.emb["tint"], axis=1), 1, atol=1e-5)
        self.assertTrue(np.isfinite(STORE.novelty("tint")[0]).all())

    def test_a_changed_model_recomputes_only_its_own_results(self):
        install("bright", scalar(), scorer__py=CODE)
        install("other", scalar(name="other"), scorer__py=CODE)
        packs.fill()
        self.assertEqual(self.count(), {"bright": 12, "other": 12})
        palette = STORE.emb["palette"].copy()
        packs.fill()
        self.assertEqual(self.count(), {})
        install("bright", scalar(version="2"), scorer__py=CODE.replace("mean((1, 2, 3))", "amax((1, 2, 3))"))
        before = STORE.table()["num"]["score.bright"].copy()
        self.assertTrue(packs.stale())
        packs.fill()
        self.assertEqual(self.count(), {"bright": 12})
        self.assertFalse(np.allclose(before, STORE.table()["num"]["score.bright"]))
        np.testing.assert_array_equal(palette, STORE.emb["palette"])
        install("bright", scalar(), scorer__py=CODE)  # and back: the first results are still there
        packs.fill()
        self.assertEqual(self.count(), {})
        np.testing.assert_allclose(before, STORE.table()["num"]["score.bright"])

    def test_prune_keeps_what_is_in_use(self):
        install("bright", scalar(), scorer__py=CODE)
        packs.fill()
        install("bright", scalar(version="2"), scorer__py=CODE)
        packs.fill()
        self.assertEqual(len(packs.prune()), 1)
        self.assertEqual(len(packs.cached_ids(packs.scan()[0]["bright"])), 12)

    def test_only_new_images_are_computed(self):
        install("bright", scalar(), scorer__py=CODE)
        packs.fill()
        self.count()
        more = self.root / "more"
        more.mkdir()
        Image.new("RGB", (50, 50), (9, 200, 30)).save(more / "new.png")
        ingest.ingest_path(str(more), "more")
        self.assertEqual(self.count(), {"bright": 1})
        self.assertTrue(np.isfinite(STORE.table()["num"]["score.bright"]).all())
        STORE.remove([int(STORE.ids[-1])])
        self.assertEqual(len(STORE.scores["bright"]), 12)

    def test_a_broken_pack_is_reported_and_harms_nothing_else(self):
        install("bright", scalar(), scorer__py=CODE)
        install("broken", scalar(name="broken"), scorer__py="def load(files, device):\n    raise OSError('no weights')\n")
        r = packs.fill()
        self.assertIn("no weights", r["failed"]["broken"])
        self.assertIn("score.bright", STORE.table()["num"])
        self.assertNotIn("score.broken", STORE.table()["num"])
        self.assertFalse(packs.stale())  # not tried again until it changes

    def test_onnx_with_weights_and_checksum(self):
        text = scalar(name="green", size=8).replace('runtime = "python"\ncallable = "scorer:load"', 'runtime = "onnx"\nfile = "m.onnx"')
        text += f'\n[output]\nweights = [0, 1, 0]\n[[files]]\nname = "m.onnx"\nsha256 = "{hashlib.sha256(ONNX).hexdigest()}"\n'
        install("green", text, m__onnx=ONNX)
        self.assertEqual(packs.fill()["failed"], {})
        im = Image.new("RGB", (30, 30), (0, 51, 0))
        self.assertAlmostEqual(float(packs.run(packs.scan()[0]["green"], [im])[0]), 0.2, places=5)
        install("green", text.replace('version = "1"', 'version = "2"'), m__onnx=ONNX + b"\0")
        self.assertIn("sha256 is", packs.fill()["failed"]["green"])

    def test_a_torch_model(self):
        import torch
        net = torch.nn.Sequential(torch.nn.AdaptiveAvgPool2d(1), torch.nn.Flatten())
        x = torch.zeros(2, 3, 16, 16)
        for name, save in (("m.pt", lambda f: torch.jit.trace(net, x).save(f)),
                           ("m.pt2", lambda f: torch.export.save(torch.export.export(net, (x,), dynamic_shapes=({0: torch.export.Dim("n")},)), f))):
            f = self.root / name
            save(str(f))
            text = scalar(name="mean3").replace('"scalar"', '"embedding"').replace('runtime = "python"\ncallable = "scorer:load"', f'runtime = "torch"\nfile = "{name}"')
            text += f'\n[output]\ndim = 3\nmetric = "l2"\n[[files]]\nname = "{name}"\nsha256 = "{hashlib.sha256(f.read_bytes()).hexdigest()}"\n'
            install("mean3", text, **{name.replace(".", "__"): f.read_bytes()})
            self.assertEqual(packs.fill()["failed"], {}, name)
            self.assertNotIn("mean3", store.COSINE)
            v = packs.run(packs.scan()[0]["mean3"], [Image.new("RGB", (9, 9), (51, 102, 0))] * 3)
            np.testing.assert_allclose(v, [[0.2, 0.4, 0]] * 3, atol=1e-5)

    def test_a_built_in_space_restarts_when_its_model_changes(self):
        ids, kept, was = STORE.ids.tolist(), STORE.emb["palette"].copy(), embed.model_id
        self.assertEqual(STORE.missing("palette"), [])
        try:
            store.model_id = lambda s: "2" if s == "palette" else was(s)
            STORE.load()
            self.assertEqual(STORE.missing("palette"), ids)
            self.assertTrue((config.EMB / "palette@1").is_dir())
            self.assertEqual(packs.fill()["computed"], {"palette": len(ids)})
            self.assertEqual(STORE.missing("palette"), [])
        finally:
            store.model_id = was
        STORE.load()  # and back: the first vectors return
        np.testing.assert_array_equal(STORE.emb["palette"], kept)
        self.assertEqual(packs.fill()["computed"], {})


if __name__ == "__main__":
    unittest.main()
