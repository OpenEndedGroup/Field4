"""The map and xy layers when the browser drops their WebGL contexts: rebuilt when given back or replaced, from new objects only."""
import json
import shutil
import subprocess
import unittest
from pathlib import Path

RENDER = Path(__file__).resolve().parents[1] / "novelty/static/render.js"

# A canvas whose WebGL objects know which life of the context made them. Using one from an earlier life is recorded.
HARNESS = """
const stale = []; let made = 0, clock = 5000, refuse = false;
performance.now = () => clock;
class Canvas {
  constructor() { this.on = {}; this.id = ++made; this.parentElement = { insertBefore() {} }; this.clientWidth = 400; this.clientHeight = 300; }
  addEventListener(k, f) { this.on[k] = f; }
  replaceWith(c) { this.replacedBy = c; }
  getContext(kind) { return refuse && !this.ctx ? null : this.ctx ??= kind === 'webgl2' ? gl(this) : new Proxy({ canvas: this }, { get: (o, k) => o[k] ?? (() => {}) }); }
  lose() { this.lost = true; let kept = false; this.on.webglcontextlost({ preventDefault() { kept = true; } }); return kept; }
  restore() { this.lost = false; this.life++; this.uploads = 0; this.drawn = 0; this.on.webglcontextrestored({}); }
}
function gl(cv) {
  Object.assign(cv, { life: 1, uploads: 0, drawn: 0 });
  return new Proxy({}, { get: (_, k) => {
    if (k === 'isContextLost') return () => !!cv.lost;
    if (/^[A-Z]/.test(k)) return k;
    return (...a) => {
      for (const x of a) if (x?.life && (x.life !== cv.life || x.cv !== cv.id)) stale.push(k);
      if (cv.lost) return null;
      if (k === 'texSubImage3D') cv.uploads++;
      if (k === 'bufferSubData' && a[2]?.length === 16 && a.length === 3 && a[2] instanceof Float32Array) cv.aspects = [1, 5, 9, 13].map(i => a[2][i]);
      if (k.startsWith('drawArrays')) cv.drawn++;
      if (/^create|^getUniformLocation/.test(k)) return { life: cv.life, cv: cv.id };
      if (k === 'getAttribLocation') return 0;
      return true;
    };
  } });
}
globalThis.document = { createElement: () => new Canvas() };
globalThis.devicePixelRatio = 1;
let gate = Promise.resolve();
globalThis.createImageBitmap = async () => ({});
globalThis.fetch = async url => {
  if (url.startsWith('/api/atlas')) return { json: async () => ({ n: 4, per_page: 2, cols: 2, pages: ['p0', 'p1'], aspect: [1, 2, 1, 0.5] }) };
  await gate; return { blob: async () => ({}) };
};
const settle = () => new Promise(r => setTimeout(r, 5));
let asked = 0;
const P = new Plot(new Canvas(), () => { asked++; });
const xs = Float32Array.of(10, 20, 30, 40);
function draw() {
  P.begin(); P.background(0, 0, 1);
  P.sprites({ key: 'k', order: [0, 1, 2, 3], kind: [2, 2, 2, 2], aspect: P.t32.idx?.aspect, rgba: new Uint8Array(16), px: xs, py: xs, thumb: 60 });
}
const now = () => ({ bg: P.bgCv.drawn, sprites: P.glCv.drawn, uploads: P.glCv.uploads, resident: P.t32.page2layer.size + P.t128.page2layer.size });
(async () => {
  const out = {};
  draw(); await P.atlas(4); draw(); await settle(); draw();
  out.first = now(); out.aspects = P.glCv.aspects;
  out.kept = [P.bgCv.lose(), P.glCv.lose()];
  draw(); out.whileLost = now();
  asked = 0; P.bgCv.restore(); P.glCv.restore(); out.asked = asked;
  draw(); await settle(); draw();
  out.back = now();
  // a page on its way when the context goes, and arriving after it is back
  let open; P.glCv.lose(); P.glCv.restore(); gate = new Promise(r => { open = r; });
  draw(); P.glCv.lose(); P.glCv.restore(); open(); await settle(); draw(); await settle();
  out.late = now();
  // never given back: left alone at first, then replaced on the next draw, however late the old one returns
  const old = P.glCv; old.lose(); draw(); out.waits = P.glCv === old;
  clock += 1500; refuse = true; draw(); out.refused = P.glCv === old; refuse = false;
  clock += 1500; draw(); await settle(); draw();
  out.replaced = [P.glCv !== old, old.replacedBy === P.glCv]; out.anew = now();
  asked = 0; old.restore(); out.ignored = asked === 0; draw(); out.stale = stale;
  console.log(JSON.stringify(out));
})();
"""


@unittest.skipUnless(shutil.which("node"), "needs node")
class LostContext(unittest.TestCase):
    def test_everything_is_made_again(self):
        r = subprocess.run(["node", "-e", RENDER.read_text() + HARNESS], capture_output=True, text=True, timeout=60)
        self.assertEqual(r.returncode, 0, r.stderr)
        o = json.loads(r.stdout)
        self.assertEqual(o["first"], {"bg": 3, "sprites": 3, "uploads": 4, "resident": 4})
        self.assertEqual(o["aspects"], [1, 2, 1, 0.5])  # though the first draw came before the atlas index
        self.assertEqual(o["kept"], [True, True])
        self.assertEqual((o["whileLost"]["bg"], o["whileLost"]["sprites"]), (3, 3))
        self.assertEqual(o["asked"], 2)
        self.assertEqual(o["back"], {"bg": 2, "sprites": 2, "uploads": 4, "resident": 4})
        self.assertEqual((o["late"]["uploads"], o["late"]["resident"]), (4, 4))
        self.assertEqual((o["waits"], o["refused"], o["replaced"], o["ignored"]), (True, True, [True, True], True))
        self.assertEqual((o["anew"]["sprites"], o["anew"]["uploads"], o["anew"]["resident"]), (2, 4, 4))
        self.assertEqual(o["stale"], [])


if __name__ == "__main__":
    unittest.main()
