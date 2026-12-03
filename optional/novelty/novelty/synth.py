"""A fake KeyframeSweep archive: particle renders whose look is a function of a blended key.
Same on-disk layout as Field's (sweep.json, index.jsonl, renders/<id>/{key.json,manifest.json,still.png})."""

import json
import time
from pathlib import Path

import numpy as np
from PIL import Image

POOL = {
    "drift-cool": {"count": 4000, "spread": 0.35, "swirl": 0.2, "hue": 0.55, "size": 1.2, "trail": 6, "bias_x": 0.0, "palette": "cool"},
    "storm-warm": {"count": 12000, "spread": 0.8, "swirl": 1.6, "hue": 0.05, "size": 0.8, "trail": 14, "bias_x": 0.3, "palette": "warm"},
    "sparse-acid": {"count": 800, "spread": 0.6, "swirl": 0.0, "hue": 0.25, "size": 2.5, "trail": 2, "bias_x": -0.4, "palette": "acid"},
    "ring": {"count": 6000, "spread": 0.5, "swirl": 3.0, "hue": 0.85, "size": 1.0, "trail": 20, "bias_x": 0.0, "palette": "warm"},
}


def hsv(h, s, v):
    i = int(h * 6) % 6
    f = h * 6 - int(h * 6)
    p, q, t = v * (1 - s), v * (1 - f * s), v * (1 - (1 - f) * s)
    return [(v, t, p), (q, v, p), (p, v, t), (p, q, v), (t, p, v), (v, p, q)][i]


def render(p, rng, W=384, H=288):
    img = np.zeros((H, W, 3), np.float32)
    n = max(1, int(p["count"]))
    ang = rng.uniform(0, 2 * np.pi, n)
    rad = np.abs(rng.normal(0, p["spread"], n))
    x = p["bias_x"] + rad * np.cos(ang)
    y = rad * np.sin(ang) * 0.75
    col = np.array(hsv(p["hue"] % 1, 0.8, 1.0), np.float32)
    for step in range(max(1, int(p["trail"]))):
        r = np.sqrt(x * x + y * y) + 1e-3
        a = p["swirl"] * 0.05 / (r + 0.2)
        x, y = x * np.cos(a) - y * np.sin(a), x * np.sin(a) + y * np.cos(a)
        x += rng.normal(0, 0.004, n)
        y += rng.normal(0, 0.004, n)
        px = ((x * 0.5 + 0.5) * W).astype(int)
        py = ((y * 0.5 + 0.5) * H).astype(int)
        ok = (px >= 0) & (px < W) & (py >= 0) & (py < H)
        np.add.at(img, (py[ok], px[ok]), col * 0.08 * p["size"])
    img = 1 - np.exp(-img * 3)
    return (np.clip(img, 0, 1) * 255).astype(np.uint8)


def sweep_archive(out: Path, count=120, seed=1):
    rng = np.random.default_rng(seed)
    out.mkdir(parents=True, exist_ok=True)
    keys = list(POOL)
    index = []
    for i in range(count):
        k = int(rng.integers(2, 4))
        parts = list(rng.choice(keys, k, replace=False))
        w = rng.dirichlet(np.ones(k) * 0.7)
        gain = None
        pole = None
        if rng.random() < 0.3:
            pole = parts[int(rng.integers(k))]
            gain = float(rng.uniform(1.2, 2.0))
            j = parts.index(pole)
            rest = 1 - w[j]
            if rest > 0.1:
                new_pole = 1 - gain
                w = np.array([new_pole if q == j else w[q] * (1 - new_pole) / rest for q in range(k)])
        anchor = parts[int(np.argmax(w))]
        blend = {}
        for lane in ("count", "spread", "swirl", "hue", "size", "trail", "bias_x"):
            blend[lane] = float(sum(wi * POOL[pk][lane] for wi, pk in zip(w, parts)))
        blend["count"] = max(50, blend["count"])
        blend["spread"] = max(0.05, blend["spread"])
        blend["palette"] = POOL[anchor]["palette"]
        rid = f"{i:06d}-{rng.integers(0, 16**6):06x}"
        d = out / "renders" / rid
        d.mkdir(parents=True, exist_ok=True)
        key = {"schemaVersion": 1, "values": {
            **{n: {"type": "num", "kind": "FLOAT", "value": v} for n, v in blend.items() if n != "palette" and n not in ("count", "trail")},
            "count": {"type": "num", "kind": "INT", "value": round(blend["count"])},
            "trail": {"type": "num", "kind": "INT", "value": round(blend["trail"])},
            "palette": {"type": "string", "value": blend["palette"]},
        }}
        (d / "key.json").write_text(json.dumps(key))
        Image.fromarray(render(blend, rng)).save(d / "still.png")
        man = {"format": 1, "index": i, "id": rid, "seed": seed * 100000 + i, "status": "done",
               "startedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ"), "durationMs": 40,
               "parents": [{"key": pk, "weight": float(wi), "schemaVersion": 1, "filled": []} for pk, wi in zip(parts, w)],
               "anchor": anchor, "extrapolationPole": pole, "extrapolationGain": gain if pole else None,
               "discreteLanes": {"palette": anchor}, "laneCount": len(key["values"]),
               "artifacts": [{"kind": "still", "file": "still.png", "bytes": (d / "still.png").stat().st_size}]}
        (d / "manifest.json").write_text(json.dumps(man))
        index.append(man)
    (out / "index.jsonl").write_text("\n".join(json.dumps(m) for m in index) + "\n")
    (out / "sweep.json").write_text(json.dumps({"format": 1, "config": {"seed": seed, "count": count}, "pool": "synthetic", "completed": count}))
    print(f"wrote {count} renders to {out}")
