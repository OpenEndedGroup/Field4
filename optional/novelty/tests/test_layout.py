"""Layouts asked for at the same time: UMAP's Numba code aborts the process when two threads enter it, so they take turns,
and one that is already being computed is waited for."""
import json
import os
import shutil
import subprocess
import sys
import threading
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from scratch import corpus  # noqa: E402  (first: it sets novelty's environment)

import numpy as np  # noqa: E402
from PIL import Image  # noqa: E402

from novelty import analysis, ingest  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]

# In a process of its own, since the failure is an abort. Prints what was computed and what each request got.
SERVER = """
import asyncio, json, sys
from novelty import analysis
from novelty.app import app
from novelty.store import STORE
STORE.load()
ran, layout = [], analysis._layout
analysis._layout = lambda *a: (ran.append(a), layout(*a))[1]
async def main():
    client = app.test_client()
    rs = await asyncio.gather(*[client.get(f"/api/layout?space=stats&method=umap&dim={d}") for d in (2, 2, 3, 2, 3)])
    print(json.dumps({"ran": ran, "got": [(await r.get_json())["coords"] for r in rs]}))
asyncio.run(main())
"""


class AtTheSameTime(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.root = corpus(cls)
        src = cls.root / "images-in"
        src.mkdir()
        rng = np.random.default_rng(0)
        for k in range(40):
            Image.fromarray((rng.random((40, 60, 3)) * 6 * (k + 1)).astype(np.uint8)).save(src / f"{k:02d}.png")
        ingest.ingest_path(str(src), "test")

    def test_the_server_survives_and_computes_each_layout_once(self):
        r = subprocess.run([sys.executable, "-c", SERVER], capture_output=True, text=True, timeout=300, cwd=ROOT,
                           env={**os.environ, "NOVELTY_DATA": str(self.root)})
        self.assertEqual(r.returncode, 0, r.stderr[-2000:])
        out = json.loads(r.stdout.splitlines()[-1])
        self.assertEqual(sorted(out["ran"]), [["stats", "umap", 2], ["stats", "umap", 3]])
        a, b, c, d, e = out["got"]
        self.assertEqual(np.shape(a), (40, 2))
        self.assertEqual(np.shape(c), (40, 3))
        self.assertEqual((a, a, c), (b, d, e))


class Cached(unittest.TestCase):
    def setUp(self):
        self.addCleanup(analysis._cache.clear)

    def start(self, key, fn):
        """Call _cached in a thread; returns (thread, where its result or error lands)."""
        out = []

        def run():
            try:
                out.append(analysis._cached(key, fn))
            except Exception as e:
                out.append(e)
        t = threading.Thread(target=run, daemon=True)
        t.start()
        return t, out

    def together(self, fn, n=4):
        """n callers of one key, the later ones arriving while the first computes."""
        inside, go, calls = threading.Event(), threading.Event(), []

        def slow():
            calls.append(1)
            inside.set()
            go.wait(10)
            return fn()
        ts = [self.start(("k",), slow)]
        self.assertTrue(inside.wait(10))
        ts += [self.start(("k",), slow) for _ in range(n - 1)]
        other, got = self.start(("other",), lambda: "other")  # another key doesn't wait
        other.join(10)
        self.assertEqual(got, ["other"])
        go.set()
        for t, _ in ts:
            t.join(10)
        return calls, [out[0] for _, out in ts]

    def test_later_callers_get_the_first_ones_result(self):
        calls, got = self.together(object)
        self.assertEqual(len(calls), 1)
        self.assertEqual(len({id(x) for x in got}), 1)

    def test_a_failure_reaches_who_waited_and_is_not_kept(self):
        def fail():
            raise ValueError("no")
        _, got = self.together(fail)
        self.assertEqual([str(x) for x in got], ["no"] * 4)
        self.assertEqual(analysis._running, {})
        self.assertEqual(analysis._cached(("k",), lambda: 5), 5)


# app.js's own mapLayout and the head of its drawMap, over a server that answers when told to.
PAGE = """
const S = { space: 'stats', view: 'map', layouts: {} }, M = { method: 'umap', dim: 2 };
const asked = [], drawn = [], busy = new Set();
const $ = () => ({ classList: { toggle: (c, on) => on ? busy.add(c) : busy.delete(c), remove: c => busy.delete(c) } });
const api = url => new Promise((ok, no) => asked.push({ url, ok, no }));
%s  drawn.push(coords);
}
const settle = () => new Promise(r => setTimeout(r, 1)), quiet = p => p.catch(e => e.message);
const now = () => ({ asked: asked.length, drawn: drawn.splice(0), busy: busy.size });
(async () => {
  const out = {};
  const first = [1, 2, 3, 4, 5].map(() => drawMap()); out.waiting = now();
  asked[0].ok({ coords: 'umap' }); await Promise.all(first); out.arrived = now();
  await drawMap(); out.kept = now();
  M.method = 'tsne'; drawMap(); M.method = 'umap'; await drawMap(); out.back = now();
  asked[1].ok({ coords: 'tsne' }); await settle(); out.late = now();
  S.layouts = {}; drawMap(); S.layouts = {}; drawMap(); asked[2].ok({ coords: 'old table' }); await settle(); out.reloaded = now();
  asked[3].ok({ coords: 'new table' }); await settle(); out.fresh = now();
  S.layouts = {}; const failed = [drawMap(), drawMap()].map(quiet); asked[4].no(new Error('500')); out.failed = [await Promise.all(failed), now()];
  drawMap(); out.again = now();
  console.log(JSON.stringify(out));
})();
"""


class Page(unittest.TestCase):
    @unittest.skipUnless(shutil.which("node"), "needs node to run static/app.js")
    def test_redraws_share_one_request_and_one_draw(self):
        js = (ROOT / "novelty/static/app.js").read_text()
        layout = js[js.index("function mapLayout("):js.index("function thumbImg(")]
        draw = js[js.index("async function drawMap("):js.index("  if (!mapPlot)")]
        r = subprocess.run(["node", "-e", PAGE % (layout + draw)], capture_output=True, text=True, timeout=60)
        self.assertEqual(r.returncode, 0, r.stderr)
        at = lambda asked, drawn=(), busy=0: {"asked": asked, "drawn": list(drawn), "busy": busy}
        self.assertEqual(json.loads(r.stdout), {
            "waiting": at(1, busy=1),
            "arrived": at(1, ["umap"]),
            "kept": at(1, ["umap"]),
            "back": at(2, ["umap"]),          # a layout that is here doesn't wait for one that isn't
            "late": at(2, ["umap"]),          # and the late one doesn't replace it on show
            "reloaded": at(4, busy=1),        # an answer for the table before stays out of the new one
            "fresh": at(4, ["new table"]),
            "failed": [["500", "500"], at(5)],
            "again": at(6, busy=1),
        })


if __name__ == "__main__":
    unittest.main()
