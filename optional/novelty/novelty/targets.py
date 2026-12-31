"""Targets: landmarks + axis ranges + text leanings -> a score column, a description, a package.

A target definition:
  {name, notes, space, landmarks: [{id, w: +1|-1}], ranges: {axis: [lo, hi]},
   text: [{t, w}], learned: name, mix: {sim, ranges, text, learned}}
"""

import json
import re
import shutil
import time
from pathlib import Path

import numpy as np
from PIL import Image

from . import analysis, config, db, embed, features, learned, packs, stats
from .axes import COSINE, SPACES, STATS_SPACE_AXES, reference_meaning, reference_space
from .sources import sha1_file
from .store import STORE
from .targetscore import (DEFAULT_MIX, NO_VALUE, advice, complete, head_of, join as _join, load_spec, needs, range_report,  # noqa: F401  (re-exported)
                          reference_axes, score_measures, wanted)


def _z(v):
    v = np.asarray(v, np.float64)
    mu, sd = np.nanmean(v), np.nanstd(v) + 1e-9
    return (v - mu) / sd, float(mu), float(sd)


def axis_column(name):
    """A column a range can be set on: a measure, a recipe field, score.<pack>, learned.<name>, nov.<space> or
    front.<space>. None for the rest: the page's own expressions and searches, and other targets' scores."""
    if name.startswith("learned."):
        return learned.column(name[8:])
    if space := reference_space(name):
        if space not in STORE.spaces():
            return None
        with config.GPU_LOCK:
            c = STORE.novelty(space)[0 if name.startswith("nov.") else 1].astype(np.float64)
        return np.where(np.isfinite(c), c, np.nan)
    return STORE.table()["num"].get(name)


def range_columns(t: dict) -> tuple[dict, list]:
    """({axis: column} for the ranges that can be scored, the axes of those that can't)."""
    cols = {a: axis_column(a) for a in t.get("ranges") or {}}
    good = {a: c for a, c in cols.items() if c is not None and np.isfinite(c).any()}
    return good, [a for a in cols if a not in good]


def axis_info(name, col):
    if name.startswith("learned."):
        label, low, high = learned.meaning(name[8:])
    elif reference_space(name):
        label, low, high = reference_meaning(name)
    else:
        label, low, high = stats.AXES.get(name, (name, f"lower {name}", f"higher {name}"))
    c = col[np.isfinite(col)]
    if not len(c):
        return {"label": label, "low": low, "high": high}
    q = np.quantile(c, [0.05, 0.25, 0.5, 0.75, 0.95])
    return {"label": label, "low": low, "high": high, "mean": float(c.mean()), "std": float(c.std() + 1e-9),
            "p05": float(q[0]), "p25": float(q[1]), "p50": float(q[2]), "p75": float(q[3]), "p95": float(q[4])}


def components(t: dict) -> dict:
    tab = STORE.table()
    n = len(tab["ids"])
    mix = {**DEFAULT_MIX, **(t.get("mix") or {})}
    out = {}
    total = np.zeros(n)
    pos = [l["id"] for l in t.get("landmarks", []) if l.get("w", 1) > 0 and l["id"] in set(tab["ids"])]
    neg = [l["id"] for l in t.get("landmarks", []) if l.get("w", 1) < 0 and l["id"] in set(tab["ids"])]
    space = t.get("space") or "dino_norm"
    if pos:
        s = analysis.similar(space, pos, neg)
        z, mu, sd = _z(s)
        out["sim"] = z
        out["_sim_raw"] = (mu, sd)
        total += mix["sim"] * z
    pen = np.zeros(n)
    cols, _ = range_columns(t)
    for axis, col in cols.items():
        lo, hi = t["ranges"][axis]
        sd = np.nanstd(col) + 1e-9
        o = np.maximum(0, np.maximum(lo - col, col - hi)) / sd
        pen += np.nan_to_num(o, nan=NO_VALUE)
    if cols:
        out["ranges"] = -pen
        total += mix["ranges"] * -pen
    if t.get("text") and "clip" in STORE.emb:
        s = analysis.text([x["t"] for x in t["text"]], [x.get("w", 1) for x in t["text"]])
        z, mu, sd = _z(s)
        out["text"] = z
        out["_text_raw"] = (mu, sd)
        total += mix["text"] * z
    h = learned.head(t.get("learned") or learned.DEFAULT) if mix["learned"] else None
    if h is not None:
        z, mu, sd = _z(h["logit"])
        out["learned"] = z
        total += mix["learned"] * z
    out["total"] = total
    return out


# ---------------------------------------------------------------- language

def _rel(delta):
    a = abs(delta)
    return "slightly " if a < 0.6 else ("" if a < 1.5 else "much ")


def describe(t: dict, comps: dict | None = None) -> dict:
    tab = STORE.table()
    ids = tab["ids"]
    pos_of = {i: k for k, i in enumerate(ids)}
    comps = comps or components(t)
    lms = [l for l in t.get("landmarks", []) if l["id"] in pos_of]
    pos = [l["id"] for l in lms if l.get("w", 1) > 0]
    neg = [l["id"] for l in lms if l.get("w", 1) < 0]
    pi = [pos_of[i] for i in pos]
    parts, facts = [], {}

    def nm(i):
        return f"#{i} ({tab['cat']['name'][pos_of[i]]})"

    if pos:
        parts.append(f"Just like {'this image' if len(pos) == 1 else f'these {len(pos)} images'}: " + ", ".join(nm(i) for i in pos))
    else:
        parts.append("No landmark images; defined by " + _join([w for w, on in (
            ("ranges", t.get("ranges") or "learned" not in comps), ("the learned score", "learned" in comps)) if on]) + " alone")
    # what makes the landmarks distinctive against the corpus
    if pi:
        dist = []
        for a in list(stats.AXES):
            col = tab["num"].get(a)
            if col is None or a.startswith("boring") or a == "aspect":
                continue
            info = axis_info(a, col)
            if "std" not in info:
                continue
            z = (np.nanmean(col[pi]) - info["mean"]) / info["std"]
            dist.append((abs(z), z, a, info))
        dist.sort(reverse=True)
        traits = [f"{_rel(z)}{info['high'] if z > 0 else info['low']} ({z:+.1f}σ)" for _, z, a, info in dist[:7] if abs(z) > 0.7]
        if traits:
            parts.append("Against the whole corpus they are " + ", ".join(traits))
        facts["landmark_traits"] = [{"axis": a, "z": float(z)} for _, z, a, _ in dist[:12]]
    # the adjustments
    adj = []
    cols, facts["unscored"] = range_columns(t)
    for axis, col in cols.items():
        lo, hi = t["ranges"][axis]
        info = axis_info(axis, col)
        c = 0.5 * (lo + hi)
        at = col[pi][np.isfinite(col[pi])]  # the first batch, for one, has no front.*
        ref = float(at.mean()) if len(at) else info["p50"]
        d = (c - ref) / info["std"]
        if abs(d) < 0.25:
            adj.append(("keep", f"keeping {info['label']} where {'they are' if len(at) else 'it typically is'}"))
        else:
            adj.append(("move", f"{_rel(d)}{info['high'] if d > 0 else info['low']}" + (" than is typical" if pi and not len(at) else "")))
        facts.setdefault("ranges", []).append({"axis": axis, "lo": lo, "hi": hi, "landmark_mean": ref if len(at) else None, "shift_sigma": float(d), **info})
    moves = [s for k, s in adj if k == "move"]
    keeps = [s for k, s in adj if k == "keep"]
    if moves:
        parts.append(("but " if pos else "") + _join(moves) + ("" if pi else " than is typical"))
    if keeps:
        parts.append(_join(keeps))
    if neg:
        parts.append("and unlike " + ", ".join(nm(i) for i in neg))
    if t.get("text"):
        parts.append("leaning towards " + ", ".join(f"“{x['t']}”" if x.get("w", 1) > 0 else f"away from “{x['t']}”" for x in t["text"]))
    if "learned" in comps:
        n = t.get("learned") or learned.DEFAULT
        parts.append(f"and close to the user's own picks (learned.{n}, {learned.meaning(n)[0]})")
    if facts["unscored"]:
        parts.append(f"Not scored: {'the range' if len(facts['unscored']) == 1 else 'the ranges'} on " + _join(facts["unscored"]))
    # what in the recipes moves the score
    total = comps["total"]
    corr = recipe_correlations(total)
    if corr["numeric"]:
        top = corr["numeric"][:5]
        parts.append("Across the corpus the score rises with " + _join(
            [f"{c['field']} (ρ={c['rho']:+.2f})" for c in top if c["rho"] > 0]
            + [f"lower {c['field']} (ρ={c['rho']:+.2f})" for c in top if c["rho"] < 0]))
    if corr["categorical"]:
        c = corr["categorical"][0]
        parts.append(f"in the recipes, {c['field']}={c['value']} scores best (mean {c['mean']:+.2f} vs {c['others']:+.2f})")
    facts["recipe_correlations"] = corr
    order = np.argsort(-np.nan_to_num(total, nan=-1e9))
    facts["best"] = [{"id": ids[k], "name": tab["cat"]["name"][k], "score": float(total[k])} for k in order[:16]]
    text = ". ".join(p[0].upper() + p[1:] for p in parts if p) + "."
    if t.get("notes"):
        text += "\n\n" + t["notes"].strip()
    return {"text": text, "facts": facts}


def _rank(v):
    o = np.argsort(v)
    r = np.empty(len(v))
    r[o] = np.arange(len(v))
    return r


def recipe_correlations(score) -> dict:
    tab = STORE.table()
    num, cat = [], []
    for k, col in tab["num"].items():
        if not k.startswith(("lane.", "parent.", "sweep.", "meta.")):
            continue
        m = np.isfinite(col) & np.isfinite(score)
        if m.sum() < 8 or np.nanstd(col[m]) < 1e-12:
            continue
        rho = np.corrcoef(_rank(col[m]), _rank(score[m]))[0, 1]
        if np.isfinite(rho) and abs(rho) > 0.15:
            num.append({"field": k, "rho": float(rho), "n": int(m.sum())})
    for k, col in tab["cat"].items():
        if not k.startswith(("lane.", "sweep.", "meta.", "folder")):
            continue
        vals = {}
        for v, s in zip(col, score):
            if v is not None and np.isfinite(s):
                vals.setdefault(v, []).append(s)
        if len(vals) < 2:
            continue
        allm = np.nanmean(score)
        for v, ss in vals.items():
            if len(ss) >= 3:
                cat.append({"field": k, "value": v, "mean": float(np.mean(ss)), "others": float(allm), "n": len(ss),
                            "lift": float(np.mean(ss) - allm)})
    num.sort(key=lambda c: -abs(c["rho"]))
    cat.sort(key=lambda c: -c["lift"])
    return {"numeric": num[:16], "categorical": [c for c in cat if c["lift"] > 0][:8]}


# ---------------------------------------------------------------- export

def _slug(s):
    return re.sub(r"[^a-zA-Z0-9]+", "-", s).strip("-").lower() or "target"


def build_spec(t: dict, host: str = "") -> tuple[dict, dict, dict]:
    """(spec, vectors, description) for a target, without touching disk."""
    comps = components(t)
    desc = describe(t, comps)
    tab = STORE.table()
    pos_of = {i: k for k, i in enumerate(tab["ids"])}
    space = t.get("space") or "dino_norm"
    landmarks, vecs = [], {}
    for l in t.get("landmarks", []):
        r = db.get_image(l["id"])
        if r is None or l["id"] not in pos_of:
            continue
        k = pos_of[l["id"]]
        stem = f"{l['id']}_{Path(r['name']).stem}"
        rec = json.loads(r["recipe"]) if r["recipe"] else None
        landmarks.append({
            "id": l["id"], "weight": l.get("w", 1), "name": r["name"], "path": r["path"], "thumb": f"landmarks/{stem}.jpg",
            "source": r["source"], "meta": json.loads(r["meta"] or "{}"), "recipe": rec,
            "stats": json.loads(r["stats"] or "{}"),
        })
        for s in STORE.spaces():
            if s == "stats":
                continue
            vecs.setdefault(f"{s}__{'pos' if l.get('w', 1) > 0 else 'neg'}", []).append(STORE.emb[s][k])
    if t.get("text") and "clip" in STORE.emb:
        vecs["text"] = embed.clip_text([x["t"] for x in t["text"]])
        vecs["text_w"] = np.array([x.get("w", 1) for x in t["text"]], np.float32)
    vecs = {k: np.asarray(v, np.float32) for k, v in vecs.items()}
    axes = {a: axis_info(a, tab["num"][a]) for a in list(stats.AXES) if a in tab["num"]}
    axes |= {a: axis_info(a, c) for a, c in range_columns(t)[0].items()}
    heads = {}
    for n in learned.names():
        h = learned.head(n)
        if h is None:
            continue
        for s, b in h["spaces"].items():
            vecs[f"learned/{n}/{s}/mean"], vecs[f"learned/{n}/{s}/coef"] = b["mean"], b["coef"]
        _, mu, sd = _z(h["logit"])
        heads[n] = {"axis": f"learned.{n}", "meaning": learned.meaning(n), "report": h["report"], "logit": [mu, sd],
                    "intercept": h["intercept"], "spaces": {s: b["scale"] for s, b in h["spaces"].items()}, "axes": h["axes"],
                    **({k: np.asarray(h[k], np.float64).tolist() for k in ("mean", "sd", "coef")} if h["axes"] else {})}
    spec = {
        "format": "novelty.target/1",
        "name": t.get("name"), "notes": t.get("notes", ""), "created": time.strftime("%Y-%m-%dT%H:%M:%S"),
        "description": desc["text"],
        "space": space, "mix": {**DEFAULT_MIX, **(t.get("mix") or {})},
        "ranges": t.get("ranges") or {}, "text": t.get("text") or [],
        "normalisation": {"sim": comps.get("_sim_raw"), "text": comps.get("_text_raw")},
        "learned": t.get("learned") or learned.DEFAULT, "heads": heads,
        "landmarks": landmarks, "axes": axes, "facts": desc["facts"],
        "corpus": {"images": len(tab["ids"]), "sources": sorted(set(tab["cat"]["source"]))},
        "server": {"url": host, "target_id": t.get("id")},
    }
    spec["packs"] = {p.name: {"key": p.key, "version": p.version, "license": p.license, "source": p.spec.get("source")}
                     for p in STORE.packs.values() if p.name in needs(spec)[1] | set(reference_axes(spec).values())}
    return spec, vecs, desc


def export(t: dict, host: str = "") -> Path:
    spec, vecs, desc = build_spec(t, host)
    out = config.EXPORTS / f"{_slug(t.get('name', 'target'))}-{time.strftime('%Y%m%d-%H%M%S')}"
    (out / "landmarks").mkdir(parents=True)
    (out / "best").mkdir()
    for l in spec["landmarks"]:
        shutil.copy(config.THUMBS / f"{l['id']}.jpg", out / l["thumb"])
        if l["recipe"] and l["recipe"].get("key"):
            (out / l["thumb"].replace(".jpg", ".key.json")).write_text(json.dumps(l["recipe"]["key"], indent=1))
    for f in desc["facts"]["best"][:16]:
        shutil.copy(config.THUMBS / f"{f['id']}.jpg", out / "best" / f"{f['id']}.jpg")
    for n in spec["packs"]:
        shutil.copytree(STORE.packs[n].dir, out / "packs" / n, ignore=shutil.ignore_patterns("__pycache__"))
    np.savez(out / "vectors.npz", **vecs)
    (out / "target.json").write_text(json.dumps(spec, indent=1, default=float))
    (out / "README.md").write_text(_readme(spec, desc))
    shutil.make_archive(str(out), "zip", out)
    return out


def _readme(spec, desc):
    f = desc["facts"]
    L = [f"# Target: {spec['name']}", "", desc["text"], "", "## Landmarks", ""]
    for l in spec["landmarks"]:
        par = ""
        man = (l.get("recipe") or {}).get("manifest") or {}
        if man.get("parents"):
            par = " — blend of " + ", ".join(f"{p['key']}×{p['weight']:.2f}" for p in man["parents"])
            if man.get("extrapolationGain"):
                par += f", pushed ×{man['extrapolationGain']:.2f} away from {man.get('extrapolationPole')}"
        L.append(f"- {'+' if l['weight'] > 0 else '−'} `{l['name']}` ![]({l['thumb']}){par}  \n  `{l['path']}`")
    if spec["ranges"]:
        L += ["", "## Ranges (raw axis units)", "", "| axis | meaning | lo | hi | corpus p05–p95 | landmarks |", "|---|---|---|---|---|---|"]
        for r in f.get("ranges", []):
            lm = f"{r['landmark_mean']:.4g}" if r.get("landmark_mean") is not None else "—"
            L.append(f"| `{r['axis']}` | {r['low']} ↔ {r['high']} | {r['lo']:.4g} | {r['hi']:.4g} | {r.get('p05', 0):.4g}–{r.get('p95', 0):.4g} | {lm} |")
    if f["unscored"]:
        L += ["", "Not scored: " + ", ".join(f"`{a}`" for a in f["unscored"]) + "."]
    if far := reference_axes(spec):
        L += ["", ", ".join(f"`{a}`" for a in far) + ": distances to a reference set, which this package doesn't hold. `novelty score` leaves "
              "them out and says so. This counts them, against the images you name:", "",
              "```bash", "novelty find path/to/new --target . --against path/to/earlier", "```"]
    if spec["heads"]:
        L += ["", "## Learned from the user's picks", ""]
        for n, h in spec["heads"].items():
            r = h["report"]
            how = ("not enough examples for a held-out check" if r["auc"] is None else
                   f"held-out AUC {r['auc']:.2f} against {'the dislikes' if r['against'] == 'dislikes' else 'the rest of the corpus'}"
                   + (f", where the fixed `interest` gets {r['interest_auc']:.2f}" if "interest_auc" in r else ""))
            L.append(f"- `learned.{n}`, 0 to 1: {r['likes']} likes, {r['dislikes']} dislikes; {how}."
                     + ("" if n in wanted(spec) else " Reported for each image, not part of this target's score."))
        L += ["", "An AUC of 0.5 is chance and 1 is perfect: weigh the learned score accordingly."]
    if spec["packs"]:
        L += ["", "## Packs", "", "Scoring needs these; `novelty packs add packs/<name>` installs one that is missing.", ""]
        L += [f"- `{n}` {p['version']} ({p['license']}) {p['source'] or ''}".rstrip() for n, p in spec["packs"].items()]
    rc = f.get("recipe_correlations", {})
    if rc.get("numeric") or rc.get("categorical"):
        L += ["", "## Recipe fields that move the score", ""]
        for c in rc.get("numeric", []):
            L.append(f"- `{c['field']}` ρ={c['rho']:+.2f} (n={c['n']})")
        for c in rc.get("categorical", []):
            L.append(f"- `{c['field']}` = `{c['value']}`: mean {c['mean']:+.2f} vs corpus {c['others']:+.2f} (n={c['n']})")
    L += ["", "## Best current matches", ""] + [f"- #{b['id']} `{b['name']}` {b['score']:+.2f} ![](best/{b['id']}.jpg)" for b in f["best"][:16]]
    L += ["", "## Scoring new images", "",
          "Score is `sim·z(similarity to landmarks) − ranges·Σ(σ outside each range) + text·z(clip text)"
          + (f" + learned·z(learned.{spec['learned']})" if spec["mix"].get("learned") else "") + "`; higher is closer.",
          "Each result also lists, per range axis, which way and how far an image misses it.", "",
          "Offline, from this directory (no server needed):", "",
          "```bash", "novelty score . path/to/new/*.png", "```", ""]
    if spec["server"]["url"]:
        L += ["Against the live corpus (ingests, then ranks the new images):", "", "```bash",
              f"curl -s -X POST {spec['server']['url']}/api/targets/{spec['server']['target_id']}/score -H 'content-type: application/json' "
              "-d '{\"paths\": [\"/abs/path/to/tonights/archive\"], \"ingest\": true}'", "```", ""]
    L += ["Files: `target.json` (everything above, machine-readable, plus per-axis corpus statistics), "
          "`vectors.npz` (landmark embeddings per space), `landmarks/` (thumbnails, recipe `key.json`s), `best/`.", ""]
    return "\n".join(L)


# ---------------------------------------------------------------- scoring outside the corpus

def score_spec(spec: dict, vectors: dict, paths: list, reference=None) -> list[dict]:
    """Score image files against an exported spec, without the corpus. reference(space, vectors, sha1s) -> (nov, front)
    measures the ranges on nov.* and front.*; without it they are left out, and each result names them in `unscored`."""
    spec = complete(spec)
    far = reference_axes(spec) if reference else {}
    # heads the score doesn't depend on are reported too, when their packs are here
    heads = wanted(spec)
    used = packs.resolve(spec, needs(spec, heads)[1] | (set(far.values()) - {*SPACES, "stats"}))
    for n in spec["heads"]:
        if n not in heads:
            try:
                used |= packs.resolve(spec, needs(spec, [n])[1])
                heads.append(n)
            except packs.Missing:
                pass
    spaces = sorted((needs(spec, heads)[0] | set(far.values())) & set(SPACES))
    heads = {n: head_of(spec, vectors, n) for n in heads}
    side = max([p.spec["input"]["size"] for p in used.values()], default=0)
    out = []
    for k in range(0, len(paths), 32):
        images = load_images(paths[k:k + 32], side)
        res = features.compute([np.asarray(im.resize((256, 256), Image.BILINEAR)) for im in images], spaces)
        for n, p in used.items():
            v = packs.run_split(p, images)
            if p.kind == "embedding":
                res["emb"][n] = v
                if p.cosine:
                    COSINE.add(n)
            else:
                for st, x in zip(res["stats"], v):
                    st[p.axis] = float(x)
        if far:
            sha = [sha1_file(Path(p)) for p in paths[k:k + 32]]
            raw = np.array([[st.get(a, np.nan) for a in STATS_SPACE_AXES] for st in res["stats"]], np.float32)
            dist = {s: reference(s, raw if s == "stats" else res["emb"][s], sha) for s in set(far.values())}
            for a, s in far.items():
                for st, v in zip(res["stats"], dist[s][0 if a.startswith("nov.") else 1]):
                    st[a] = float(v)
        out += [score_measures(spec, vectors, st, {s: m[i] for s, m in res["emb"].items()}, heads) for i, st in enumerate(res["stats"])]
    return out


def load_images(paths, at_least=0):
    from .ingest import load
    return [load(Path(p), at_least)[0] for p in paths]
