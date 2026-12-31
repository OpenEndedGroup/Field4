"""Chat-driven exploration: a Claude Agent SDK session per browser connection.

Claude runs through the locally logged-in Claude Code CLI (no API key). Its only tools are ours:
  - server tools: run here against the corpus (STORE, analysis, targets)
  - ui tools:     forwarded over the websocket to the browser, which executes a command against the
                  live interface and replies — so the user watches the interface move.
"""

import asyncio
import base64
import io
import itertools
import json
import os
import traceback
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from . import analysis, config, db, ingest, learned, packs, targets
from .stats import AXES
from .store import STORE

MODEL = os.environ.get("NOVELTY_CHAT_MODEL") or None  # None = the CLI's default
EFFORT = os.environ.get("NOVELTY_CHAT_EFFORT", "medium")

SYSTEM = """You are the exploration partner inside "novelty", an image-corpus explorer used with Field·4. \
Images arrive in dumps (often keyframe-sweep renders of particle systems: abstract, mostly dark, with \
recipes = key.json lanes + parent weights). The goal is to find images that are both NEW (unlike what came \
before) and NOT BORING (not blank, not noise, not stripes), to understand what makes them so, and to package \
"targets" (landmark images + axis ranges + text leanings, with a generated description) that guide the next \
night's automatic exploration.

You drive the live interface: the user is watching it while you talk. Prefer moving the interface to show \
what you mean (sort, filter, switch views, set axes, select images) over describing it. Keep replies short \
and concrete: name images by #id, axes by name, quote numbers. Don't narrate tool use at length.

How to see:
- `state` gives the current interface as JSON: always cheap; call it when unsure what is on screen.
- `look` shows you actual images (a contact sheet) — use it before making claims about how images look.
- `capture` gives a picture of the current view (map, xy, pcp, tree dendrogram, or histograms) — use it \
when the shape of a plot matters.
- `top` lists the first images of the current filtered, sorted ordering.

Axes (numeric columns): raw.* (levels/contrast/colour on the image as-is), norm.* (structure on a \
levels-normalised copy), edge/cover/lum/sat.{left,hmid,right,top,vmid,bottom} (regional), boring.* gates, \
nov.<space> (mean distance to 5 nearest), front.<space> (distance to the nearest image from an EARLIER batch = new ground when its batch arrived; empty for the first batch), \
score.<pack> (a model added by a pack, e.g. score.aesthetic), learned.<name> (0..1, a small model trained on images the \
user liked and disliked and on saved targets' landmarks: the closest thing here to the user's own taste, as far as its \
held-out AUC says it can be trusted; 0.5 is chance), \
recipe fields lane.* parent.* sweep.* meta.*, plus user expression axes and query axes (≈… similarity, ▢… \
patch, text…, target*). Spaces: clip (semantic, enables text), dino, dino_norm (structure regardless of \
colour/exposure — usually the best default), lpips (perceptual), palette (colour only), stats.

Expression language for add_axis (whole-column): e.g. `interest = (1 - boring) * rank(front.dino_norm)`, \
`z(d(clip, #12)) - z(d(clip, #40))`, `dmin(dino_norm, sel)`, `if(norm.coverage > 0.3, norm.edge, nan)`. \
Functions: d dmin sim rank z norm abs log log1p exp sqrt sign floor pow min max clip if isnan fill mean std pct.

Metric language for tree views: `dino_norm + 0.5*clip + 2*|norm.edge|`, `max(palette, lpips)`; methods \
ward average complete single divisive emeans.

Each user message starts with a <ui> digest of the interface at that moment. Ingest and export ask the user \
to confirm in the chat; if they decline, accept it."""


# ---------------------------------------------------------------- helpers

def _img_block(im: Image.Image, fmt="JPEG", quality=85):
    buf = io.BytesIO()
    im.convert("RGB").save(buf, format=fmt, quality=quality)
    return {"type": "image", "data": base64.b64encode(buf.getvalue()).decode(), "mimeType": f"image/{fmt.lower()}"}


def _text(obj):
    return {"type": "text", "text": obj if isinstance(obj, str) else json.dumps(obj, default=_jsonable, separators=(",", ":"))}


def _jsonable(o):
    if isinstance(o, (np.floating, np.integer)):
        return o.item()
    if isinstance(o, np.ndarray):
        return o.tolist()
    return str(o)


def _r(v, d=4):
    try:
        v = float(v)
    except (TypeError, ValueError):
        return v
    return None if not np.isfinite(v) else float(f"{v:.{d}g}")


def contact_sheet(ids, cols=None, cell=220):
    ids = [int(i) for i in ids][:48]
    if not ids:
        raise ValueError("no ids")
    cols = cols or min(6, len(ids))
    rows = (len(ids) + cols - 1) // cols
    ch = int(cell * 0.78)
    sheet = Image.new("RGB", (cols * cell, rows * (ch + 14)), (20, 20, 20))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.load_default(size=12)
    except TypeError:
        font = ImageFont.load_default()
    for k, i in enumerate(ids):
        p = config.THUMBS / f"{i}.jpg"
        x, y = (k % cols) * cell, (k // cols) * (ch + 14)
        if p.exists():
            im = Image.open(p).convert("RGB")
            im.thumbnail((cell - 4, ch - 4))
            sheet.paste(im, (x + (cell - im.width) // 2, y + (ch - im.height) // 2))
        draw.text((x + 3, y + ch), f"#{i}", fill=(0, 229, 255), font=font)
    return sheet


def _columns():
    """Every numeric column the interface has (bar user expressions): stored measures, nov.* and front.*
    per space, target.<name> per saved target, and the default `interest`."""
    cols = dict(STORE.table()["num"])
    with config.GPU_LOCK:
        for s in STORE.spaces():
            cols[f"nov.{s}"], cols[f"front.{s}"] = STORE.novelty(s)
        for tg in db.targets():
            try:
                cols[f"target.{tg['name']}"] = np.asarray(targets.components(tg)["total"], dtype=np.float64)
            except Exception:
                pass
        cols.update(learned.columns())
        if (v := learned.interest()) is not None:
            cols["interest"] = v
    return {k: np.asarray(v, dtype=np.float64) for k, v in cols.items()}


def _axis_summary(name, col):
    c = col[np.isfinite(col)]
    lab = learned.meaning(name[8:]) if name.startswith("learned.") else AXES.get(name)
    out = {"axis": name}
    if lab:
        out.update(label=lab[0], low=lab[1], high=lab[2])
    if len(c):
        q = np.quantile(c, [0.05, 0.5, 0.95])
        out.update(p05=_r(q[0]), p50=_r(q[1]), p95=_r(q[2]), n=int(len(c)))
    return out


def _zprofile(rows_idx, k=12):
    tab = STORE.table()
    out = []
    for a in list(AXES):
        col = tab["num"].get(a)
        if col is None or a.startswith("boring.") or a == "aspect":
            continue
        c = col[np.isfinite(col)]
        if not len(c):
            continue
        v = col[rows_idx]
        v = v[np.isfinite(v)]
        if not len(v):
            continue
        z = (v.mean() - c.mean()) / (c.std() + 1e-9)
        out.append((abs(z), a, z))
    out.sort(reverse=True)
    return [{"axis": a, "z": _r(z, 3), "means": AXES[a][2] if z > 0 else AXES[a][1]} for _, a, z in out[:k]]


def _learned_brief(r):
    return {k: v for k, v in r.items() if k not in ("labels", "C", "seconds")}


def _drivers(name, k=8):
    """The measures learned.<name> follows most over the corpus."""
    c = learned.column(name)
    if c is None:
        return []
    num, out = STORE.table()["num"], []
    for ax in list(AXES):
        v = num.get(ax)
        m = None if v is None else np.isfinite(v)
        if m is None or m.sum() < 8 or np.nanstd(v) < 1e-9:
            continue
        rho = np.corrcoef(targets._rank(v[m]), targets._rank(c[m]))[0, 1]
        out.append((abs(rho), {"axis": ax, "rho": _r(rho, 2), "means": AXES[ax][2] if rho > 0 else AXES[ax][1]}))
    return [d for _, d in sorted(out, key=lambda x: -x[0])[:k]]


# ---------------------------------------------------------------- tool table

def tool_specs():
    """(name, description, json schema, kind) — kind is 'server' or 'ui'."""
    S = lambda props, req=(): {"type": "object", "properties": props, "required": list(req)}
    ids = {"type": "array", "items": {"type": "integer"}, "description": "image ids"}
    return [
        ("overview", "Corpus summary: counts, sources/batches, spaces, saved targets, running jobs.", S({}), "server"),
        ("axes", "List numeric axes with meaning (low/high phrases) and corpus quantiles. Optional substring filter.",
         S({"filter": {"type": "string"}}), "server"),
        ("look", "See images: returns a contact sheet (labelled #id) of up to 48 image ids. Use this before describing how images look.",
         S({"ids": ids}, ["ids"]), "server"),
        ("image_info", "One image: path, size, source, recipe summary, and its most distinctive axes (z vs corpus).",
         S({"id": {"type": "integer"}}, ["id"]), "server"),
        ("neighbours", "Nearest images to one image in a space. exact=true re-ranks with exact LPIPS (space must be lpips).",
         S({"id": {"type": "integer"}, "space": {"type": "string"}, "k": {"type": "integer"}, "exact": {"type": "boolean"}}, ["id"]), "server"),
        ("group_profile", "What distinguishes a set of images from the corpus: top axes by z, and recipe fields that differ.",
         S({"ids": ids}, ["ids"]), "server"),
        ("clusters", "Cut a hierarchy into k clusters and summarise each (size, distinctive axes, representative ids). "
         "metric is an optional metric-language expression; method one of ward average complete single divisive emeans. "
         "ids: report which cluster each of these falls in (`contains`); members=true lists every member (up to 500).",
         S({"space": {"type": "string"}, "metric": {"type": "string"}, "method": {"type": "string"}, "k": {"type": "integer"},
            "ids": ids, "members": {"type": "boolean"}}), "server"),
        ("learned", "The scores learned from the user's likes, dislikes and target landmarks: counts, held-out AUC (and what the "
         "fixed `interest` gets on the same examples), inputs, and `drivers`, the measures each score follows most (Spearman rho). "
         "Give name with spaces, axes or targets to change what it learns from: axes are 'stats' (all measures), single measures, or "
         "score.<pack>; targets is 'all' or the ids of saved targets whose landmarks count as examples.",
         S({"name": {"type": "string"}, "spaces": {"type": "array", "items": {"type": "string"}},
            "axes": {"type": "array", "items": {"type": "string"}},
            "targets": {"description": "'all' or a list of target ids"}}), "server"),
        ("label", "Record that the user likes (w=1) or dislikes (w=-1) images, or take that back (w=0), and retrain learned.<name> "
         "(default 'like'). These are the user's judgements: only pass on what they said, never your own guess (asks the user to confirm).",
         S({"ids": ids, "w": {"type": "integer", "enum": [1, -1, 0]}, "name": {"type": "string"}}, ["ids", "w"]), "server"),
        ("ingest", "Ingest a folder or Field keyframe-sweep archive (asks the user to confirm). watch=true rescans every 30 s.",
         S({"path": {"type": "string"}, "watch": {"type": "boolean"}}, ["path"]), "server"),
        ("export_target", "Export a SAVED target (by id, from `target` with save=true) as a package for an agent (asks the user to confirm).",
         S({"target_id": {"type": "integer"}}, ["target_id"]), "server"),
        ("targets", "Saved targets with their definitions and live descriptions.", S({}), "server"),
        ("score_target", "Score images on disk against a SAVED target. paths: files, folders or sweep archives. ingest=true "
         "(default) adds them to the corpus and ranks them in context (asks to confirm); false scores them against the "
         "target alone. Each result has score, rank, components and range advice. n caps the list (default 40).",
         S({"target_id": {"type": "integer"}, "paths": {"type": "array", "items": {"type": "string"}},
            "ingest": {"type": "boolean"}, "source": {"type": "string"}, "n": {"type": "integer"}}, ["target_id", "paths"]), "server"),
        # ---- headless (MCP only; the chat has the interface versions: search, top, filter)
        ("find", "Rank the corpus by a query, without the interface. kind: similar (ids [, negatives], space), text "
         "(prompt, CLIP), patch (id, box [x0,y0,x1,y1] in 0..1; each result has its best-matching box). n (default 24).",
         S({"kind": {"type": "string"}, "ids": ids, "negatives": ids, "space": {"type": "string"}, "prompt": {"type": "string"},
            "id": {"type": "integer"}, "box": {"type": "array", "items": {"type": "number"}}, "n": {"type": "integer"}}, ["kind"]), "headless"),
        ("rank", "Top n images by an axis (default `interest` = (1 - boring) * rank(nov.dino_norm)), without the interface. "
         "where: range filters [{axis, lo, hi, inverse}] in raw units; ids: restrict to these; desc (default true); "
         "axes: extra columns to report.",
         S({"axis": {"type": "string"}, "desc": {"type": "boolean"}, "n": {"type": "integer"}, "ids": ids,
            "where": {"type": "array", "items": {"type": "object", "properties": {"axis": {"type": "string"}, "lo": {"type": "number"},
                      "hi": {"type": "number"}, "inverse": {"type": "boolean"}}, "required": ["axis"]}},
            "axes": {"type": "array", "items": {"type": "string"}}}), "headless"),
        # ---- ui
        ("state", "The interface right now: view, space, sort, colour, filters, transforms, pinned axes, selection, "
         "visible count and first ids, view-specific settings (map/xy/tree clusters), target, user/query axes.", S({}), "ui"),
        ("view", "Switch view and/or set its options. view: grid map xy pcp tree. space: embedding space. "
         "map: {method: umap|tsne|pca, dim: 2|3, img, points, contours}. xy: {x, y, z (a third axis makes it a 3D box; null or empty for 2D), contours, points, img}. "
         "tree: {metric, method, k}. pcp_axes: axes to show in parallel coordinates (replaces pinned set). "
         "frame: all | selection zooms the map or xy view to fit the visible images or the selection. "
         "side: inspect | target | chat opens that side tab, none folds the side away; rail: false folds the axis rail away.",
         S({"view": {"type": "string"}, "space": {"type": "string"}, "map": {"type": "object"}, "xy": {"type": "object"},
            "tree": {"type": "object"}, "pcp_axes": {"type": "array", "items": {"type": "string"}},
            "frame": {"type": "string", "enum": ["all", "selection"]},
            "side": {"type": "string", "enum": ["inspect", "target", "chat", "none"]}, "rail": {"type": "boolean"}}), "ui"),
        ("axes_config", "Sort (axis, desc), colour-by axis, per-axis display transforms {axis: lin|log|rank}, pin/unpin axes.",
         S({"sort": {"type": "string"}, "desc": {"type": "boolean"}, "color": {"type": "string"},
            "transforms": {"type": "object"}, "pin": {"type": "array", "items": {"type": "string"}},
            "unpin": {"type": "array", "items": {"type": "string"}}}), "ui"),
        ("filter", "Set range filters (brushes, raw axis units; omit lo or hi for open-ended; inverse=true excludes the range), "
         "and/or an id-set filter, and/or clear filters (clear: 'all' | 'brushes' | 'sets' | [axes]).",
         S({"brushes": {"type": "array", "items": {"type": "object", "properties": {
             "axis": {"type": "string"}, "lo": {"type": "number"}, "hi": {"type": "number"}, "inverse": {"type": "boolean"}}, "required": ["axis"]}},
            "ids": ids, "ids_label": {"type": "string"}, "ids_inverse": {"type": "boolean"},
            "clear": {"description": "'all' | 'brushes' | 'sets' | list of axes"}}), "ui"),
        ("add_axis", "Add a computed axis from the expression language ('name = expr'); returns its summary. Set sort=true to sort by it.",
         S({"expr": {"type": "string"}, "sort": {"type": "boolean"}}, ["expr"]), "ui"),
        ("search", "Create a query axis and sort by it. kind: similar (ids [, negatives], space), text (prompt, CLIP), "
         "patch (id, box [x0,y0,x1,y1] in 0..1 of that image — structure-matched regions elsewhere).",
         S({"kind": {"type": "string"}, "ids": ids, "negatives": ids, "space": {"type": "string"}, "prompt": {"type": "string"},
            "id": {"type": "integer"}, "box": {"type": "array", "items": {"type": "number"}}}, ["kind"]), "ui"),
        ("select", "Select images (highlighted everywhere); focus opens one in the inspector. label: a short name for "
         "this selection in the user's selection history. history: back | forward steps through earlier selections.",
         S({"ids": ids, "focus": {"type": "integer"}, "label": {"type": "string"},
            "history": {"type": "string", "enum": ["back", "forward"]}}), "ui"),
        ("top", "First n images of the current filtered, sorted order with values for the sort axis and any extra axes.",
         S({"n": {"type": "integer"}, "axes": {"type": "array", "items": {"type": "string"}}}), "ui"),
        ("capture", "Picture of the current view (what=view), or of histograms for a list of axes (what=histograms).",
         S({"what": {"type": "string"}, "axes": {"type": "array", "items": {"type": "string"}}}), "ui"),
        ("target", "Edit the working target and get its live description. Fields (all optional): name, notes, space, "
         "add_landmarks [{id, w: 1|-1}], remove_landmarks [ids], ranges {axis: [lo, hi]} (merged), remove_ranges [axes], "
         "ranges_from_filters (copy current brushes), add_text [{t, w}], clear (start fresh), mix {sim, ranges, text, learned} "
         "(learned is 0 unless set), learned (which learned.<name> that weighs), "
         "rank (sort by target score), save (returns target_id).",
         S({"name": {"type": "string"}, "notes": {"type": "string"}, "space": {"type": "string"},
            "add_landmarks": {"type": "array", "items": {"type": "object"}}, "remove_landmarks": ids,
            "ranges": {"type": "object"}, "remove_ranges": {"type": "array", "items": {"type": "string"}},
            "ranges_from_filters": {"type": "boolean"}, "add_text": {"type": "array", "items": {"type": "object"}},
            "clear": {"type": "boolean"}, "mix": {"type": "object"}, "learned": {"type": "string"}, "rank": {"type": "boolean"}, "save": {"type": "boolean"}}), "ui"),
    ]


CONFIRM = {"ingest", "export_target", "score_target", "label"}


# ---------------------------------------------------------------- server tools

async def run_tool(name, a, ctx):
    """Run a server-side tool. ctx has async send(dict) (notes for a watching page), async confirm(text)
    -> bool, and host (base url for links in exports)."""
    th = asyncio.to_thread
    if name == "overview":
        tab = STORE.table()
        batches = [dict(r) for r in db.q("SELECT id, source, count, created FROM batches ORDER BY id")]
        return [_text({"images": len(tab["ids"]), "spaces": STORE.spaces(),
                       "sources": {s: tab["cat"]["source"].count(s) for s in sorted(set(tab["cat"]["source"]))},
                       "batches": batches[-12:], "targets": [{"id": t["id"], "name": t["name"]} for t in db.targets()],
                       "learned": [_learned_brief(r) for r in await th(lambda: [learned.report(n) for n in learned.names()])],
                       "packs": await th(packs.report),
                       "with_recipes": int(np.nansum(tab["num"].get("recipe", np.zeros(1))))})]
    if name == "learned":
        def run():
            if a.get("name") and any(a.get(k) is not None for k in ("spaces", "axes", "targets")):
                learned.define(a["name"], spaces=a.get("spaces"), axes=a.get("axes"), targets=a.get("targets"))
            return [{**_learned_brief(learned.report(n)), "drivers": _drivers(n)}
                    for n in ([a["name"]] if a.get("name") else learned.names())]
        return [_text(await th(run))]
    if name == "label":
        n, w = learned.check_name(a.get("name") or learned.DEFAULT), int(a["w"])
        what = {1: "like", -1: "dislike", 0: "clear"}[w]
        if not await ctx.confirm(f"{what} {', '.join('#' + str(int(i)) for i in a['ids'])} in learned.{n}?"):
            return [_text("user declined")]
        try:
            await th(learned.label, n, a["ids"], w)
        except KeyError as e:
            raise ValueError(f"no image #{e}") from None
        return [_text(_learned_brief(await th(learned.report, n)))]
    if name == "axes":
        f = (a.get("filter") or "").lower()
        rows = [_axis_summary(k, v) for k, v in (await th(_columns)).items() if not f or f in k.lower()]
        return [_text(rows[:120])]
    if name == "look":
        sheet = await th(contact_sheet, a["ids"])
        await ctx.send({"type": "show", "ids": [int(i) for i in a["ids"]][:48]})
        return [_img_block(sheet), _text(f"{min(48, len(a['ids']))} images, labelled by id")]
    if name == "image_info":
        r = db.get_image(int(a["id"]))
        if r is None:
            raise ValueError("no such image")
        k = STORE.index_of(int(a["id"]))
        rec = json.loads(r["recipe"]) if r["recipe"] else None
        man = (rec or {}).get("manifest") or {}
        info = {"id": r["id"], "name": r["name"], "path": r["path"], "size": [r["width"], r["height"]], "source": r["source"],
                "batch": r["batch"], "distinctive": _zprofile([k]),
                "novelty": {s: {"nov": _r(STORE.novelty(s)[0][k]), "front": _r(STORE.novelty(s)[1][k])} for s in STORE.spaces()},
                "scores": {c: _r(v[k]) for c, v in {**{c: v for c, v in STORE.table()["num"].items() if c.startswith("score.")},
                                                    **await th(learned.columns)}.items()},
                "meta": {kk: v for kk, v in json.loads(r["meta"] or "{}").items() if v not in (None, "")}}
        if man.get("parents"):
            info["recipe"] = {"parents": [[p["key"], _r(p["weight"], 3)] for p in man["parents"]], "anchor": man.get("anchor"),
                              "pole": man.get("extrapolationPole"), "gain": man.get("extrapolationGain")}
        return [_text(info)]
    if name == "neighbours":
        space = a.get("space") or "dino_norm"
        nb = await th(lambda: _locked(analysis.neighbours, int(a["id"]), space, int(a.get("k") or 12)))
        if a.get("exact") and space == "lpips":
            ex = await th(lambda: _locked(analysis.lpips_rerank, int(a["id"]), [j for j, _ in nb]))
            nb = sorted([(j, e) for (j, _), e in zip(nb, ex)], key=lambda x: x[1])
        return [_text([{"id": j, "d": _r(d)} for j, d in nb])]
    if name == "group_profile":
        idx = [STORE.index_of(int(i)) for i in a["ids"]]
        prof = {"n": len(idx), "distinctive": _zprofile(idx, 14)}
        tab = STORE.table()
        rec = []
        for kname, col in tab["num"].items():
            if kname.startswith(("lane.", "parent.", "sweep.")):
                c = col[np.isfinite(col)]
                v = col[idx]
                v = v[np.isfinite(v)]
                if len(c) > 4 and len(v):
                    z = (v.mean() - c.mean()) / (c.std() + 1e-9)
                    if abs(z) > 0.5:
                        rec.append({"field": kname, "group_mean": _r(v.mean()), "corpus_mean": _r(c.mean()), "z": _r(z, 3)})
        for kname, col in tab["cat"].items():
            if kname.startswith(("lane.", "sweep.")):
                vals = [col[i] for i in idx if col[i] is not None]
                if vals:
                    top = max(set(vals), key=vals.count)
                    rec.append({"field": kname, "mode": top, "share": _r(vals.count(top) / len(vals), 2),
                                "corpus_share": _r(col.count(top) / max(1, sum(x is not None for x in col)), 2)})
        prof["recipe"] = sorted(rec, key=lambda x: -abs(x.get("z", 0) or 0))[:12]
        return [_text(prof)]
    if name == "clusters":
        space = a.get("space") or "dino_norm"
        k = int(a.get("k") or 8)
        h = await th(lambda: analysis.tree(space, a.get("metric") or "", a.get("method") or "ward"))
        nl = h["n_leaves"]
        node = {n["id"]: n for n in h["nodes"]}
        fr = {h["nodes"][-1]["id"]} if h["nodes"] else {0}
        while len(fr) < k:
            cand = [f for f in fr if f >= nl]
            if not cand:
                break
            top = max(cand, key=lambda f: node[f]["height"])
            fr.remove(top)
            fr |= {node[top]["left"], node[top]["right"]}
        leaf_members = {}
        for i, l in enumerate(h["leaf_of"]):
            leaf_members.setdefault(l, []).append(i)

        def members(x):
            out, st = [], [x]
            while st:
                y = st.pop()
                if y < nl:
                    out += leaf_members.get(y, [])
                else:
                    st += [node[y]["left"], node[y]["right"]]
            return out
        X = STORE.matrix(space if space in STORE.spaces() else "dino_norm")
        want = {STORE.index_of(int(i)): int(i) for i in a.get("ids") or []}
        out = []
        for f in fr:
            m = members(f)
            Xm = np.nan_to_num(X[m])
            c = Xm.mean(0)
            rep = [int(STORE.ids[m[j]]) for j in np.argsort(((Xm - c) ** 2).sum(1))[:6]]
            c_out = {"cluster": int(f), "size": len(m), "representatives": rep, "distinctive": _zprofile(m, 5)}
            if want:
                c_out["contains"] = [want[j] for j in m if j in want]
            if a.get("members"):
                c_out["members"] = [int(STORE.ids[j]) for j in m][:500]
            out.append(c_out)
        out.sort(key=lambda c: -c["size"])
        return [_text({"space": space, "metric": a.get("metric") or "", "method": a.get("method") or "ward", "clusters": out})]
    if name == "ingest":
        p = str(Path(a["path"]).expanduser())
        if not Path(p).exists():
            raise ValueError("path not found")
        kind, items = await th(ingest.discover, p)
        if not await ctx.confirm(f"ingest {len(items)} images ({kind}) from {p}{' and watch it' if a.get('watch') else ''}?"):
            return [_text("user declined")]
        from .app import JOBS
        if a.get("watch") is not None:
            rp = str(Path(p).resolve())
            db.x("INSERT OR IGNORE INTO sources(path, name, watch) VALUES (?,?,0)", (rp, Path(p).name))
            db.x("UPDATE sources SET watch=? WHERE path=?", (1 if a["watch"] else 0, rp))
        JOBS.submit(f"ingest {Path(p).name}", lambda pr: ingest.ingest_path(p, None, pr))
        return [_text(f"queued: {len(items)} candidate images; progress shows in the interface, the corpus reloads when done")]
    if name == "export_target":
        t = db.get_target(int(a["target_id"]))
        if t is None:
            raise ValueError("no such target (save it first)")
        if not await ctx.confirm(f"export target “{t['name']}”?"):
            return [_text("user declined")]
        out = await th(lambda: _locked(targets.export, t, ctx.host))
        rel = out.relative_to(config.EXPORTS)
        await ctx.send({"type": "link", "href": f"/exports/{rel}.zip", "text": f"{rel}.zip"})
        return [_text({"dir": str(out), "zip": f"/exports/{rel}.zip", "readme": (out / "README.md").read_text()[:4000]})]
    if name == "targets":
        out = []
        for t in db.targets():
            d = await th(lambda t=t: _locked(lambda: targets.describe(t, targets.components(t))))
            out.append({"id": t["id"], "name": t["name"], "landmarks": t.get("landmarks"), "ranges": t.get("ranges"),
                        "text": t.get("text"), "space": t.get("space"), "description": d["text"]})
        return [_text(out)]
    if name == "score_target":
        t = db.get_target(int(a["target_id"]))
        if t is None:
            raise ValueError("no such target")
        paths = [str(Path(p).expanduser()) for p in a["paths"]]
        missing = [p for p in paths if not Path(p).exists()]
        if missing:
            raise ValueError(f"not found: {missing}")
        ing = a.get("ingest", True)
        if ing and not await ctx.confirm(f"ingest and score {len(paths)} path(s) against “{t['name']}”?"):
            return [_text("user declined")]
        from .app import score_paths
        res = await th(score_paths, t, paths, ing, a.get("source"))
        res["scored"] = res["scored"][: int(a.get("n") or 40)]
        return [_text(res)]
    if name == "find":
        kind, n = a["kind"], int(a.get("n") or 24)
        boxes = None
        if kind == "similar":
            col = await th(lambda: _locked(analysis.similar, a.get("space") or "dino_norm", [int(i) for i in a["ids"]],
                                           [int(i) for i in a.get("negatives") or []]))
        elif kind == "text":
            col = await th(lambda: _locked(analysis.text, [a["prompt"]], None))
        elif kind == "patch":
            col, boxes = await th(lambda: _locked(analysis.patch_search, int(a["id"]), a["box"]))
        else:
            raise ValueError("kind is similar | text | patch")
        order = [k for k in np.argsort(-np.nan_to_num(col, nan=-np.inf)) if np.isfinite(col[k])][:n]
        out = [{"id": int(STORE.ids[k]), "score": _r(col[k])} for k in order]
        if boxes is not None:
            for o, k in zip(out, order):
                o["box"] = [_r(v, 3) for v in boxes[k]]
        return [_text(out)]
    if name == "rank":
        tab = STORE.table()
        cols = await th(_columns)
        ax = a.get("axis") or "interest"
        if ax not in cols:
            raise ValueError(f"no axis {ax}; see `axes`")
        mask = np.ones(len(tab["ids"]), bool)
        for b in a.get("where") or []:
            c = cols.get(b["axis"])
            if c is None:
                raise ValueError(f"no axis {b['axis']}")
            m = np.isfinite(c)
            if b.get("lo") is not None:
                m &= c >= b["lo"]
            if b.get("hi") is not None:
                m &= c <= b["hi"]
            mask &= ~m if b.get("inverse") else m
        if a.get("ids"):
            keep = {int(i) for i in a["ids"]}
            mask &= np.array([i in keep for i in tab["ids"]])
        v = cols[ax]
        sgn = -1 if a.get("desc", True) else 1
        idx = [k for k in np.argsort(sgn * np.nan_to_num(v, nan=np.inf * -sgn)) if mask[k] and np.isfinite(v[k])]
        extra = [x for x in a.get("axes") or [] if x in cols]
        out = [{"id": int(tab["ids"][k]), ax: _r(v[k]), **{x: _r(cols[x][k]) for x in extra}} for k in idx[: int(a.get("n") or 24)]]
        return [_text({"axis": ax, "matching": int(len(idx)), "of": len(tab["ids"]), "top": out})]
    raise ValueError(f"unknown tool {name}")




class ChatSession:
    """One conversation, bound to one browser websocket."""

    _ids = itertools.count(1)

    def __init__(self, send):
        self.send = send              # async fn(dict) -> None
        self.pending: dict[str, asyncio.Future] = {}
        self.client = None
        self.session_id = None
        self.busy = False
        self.host = ""
        self.page_id = None           # the page's own id (?page= in its url, else one per browser tab)
        self.embed = False            # shown inside a Field box (?embed=1)

    # ------------------------------------------------ bridge to the browser
    async def ui(self, command, args, timeout=120):
        rid = f"u{next(self._ids)}"
        fut = asyncio.get_running_loop().create_future()
        self.pending[rid] = fut
        await self.send({"type": "ui_call", "id": rid, "command": command, "args": args})
        try:
            return await asyncio.wait_for(fut, timeout)
        finally:
            self.pending.pop(rid, None)

    async def confirm(self, text):
        r = await self.ui("confirm", {"text": text}, timeout=600)
        return bool(r.get("ok"))

    def resolve(self, rid, payload):
        fut = self.pending.get(rid)
        if fut and not fut.done():
            fut.set_result(payload)

    async def run_server(self, name, a):
        return await run_tool(name, a, self)

    # ------------------------------------------------ tool dispatch (both kinds)
    async def call(self, name, kind, args):
        await self.send({"type": "tool", "name": name, "args": args})
        try:
            if kind == "server":
                content = await self.run_server(name, args)
            else:
                content = ui_content(await self.ui(name, args))
            return {"content": content}
        except Exception as e:
            traceback.print_exc()
            await self.send({"type": "tool_error", "name": name, "error": str(e)})
            return {"content": [_text(f"error: {e}")], "is_error": True}

    def _server(self):
        from claude_agent_sdk import create_sdk_mcp_server, tool
        tools = []
        for name, desc, schema, kind in tool_specs():
            if kind == "headless":
                continue
            async def handler(args, _n=name, _k=kind):
                return await self.call(_n, _k, args or {})
            tools.append(tool(name, desc, schema)(handler))
        return create_sdk_mcp_server("novelty", tools=tools)

    async def ensure_client(self, resume=None):
        if self.client is not None:
            return
        from claude_agent_sdk import ClaudeAgentOptions, ClaudeSDKClient
        names = [f"mcp__novelty__{n}" for n, _, _, k in tool_specs() if k != "headless"]
        opts = ClaudeAgentOptions(
            tools=[], mcp_servers={"novelty": self._server()}, allowed_tools=names, strict_mcp_config=True,
            setting_sources=[], system_prompt=SYSTEM, include_partial_messages=True, effort=EFFORT,
            thinking={"type": "adaptive", "display": "summarized"}, model=MODEL, resume=resume, cwd=str(config.DATA),
        )
        self.client = ClaudeSDKClient(options=opts)
        await self.client.connect()

    async def turn(self, text, digest):
        from claude_agent_sdk import ResultMessage, StreamEvent, SystemMessage
        self.busy = True
        try:
            await self.ensure_client()
            await self.client.query(f"<ui>{json.dumps(digest, separators=(',', ':'))}</ui>\n{text}")
            async for m in self.client.receive_response():
                if isinstance(m, StreamEvent):
                    ev = m.event or {}
                    if ev.get("type") == "content_block_delta":
                        d = ev.get("delta") or {}
                        if d.get("type") == "text_delta":
                            await self.send({"type": "delta", "text": d.get("text", "")})
                        elif d.get("type") == "thinking_delta":
                            await self.send({"type": "thinking", "text": d.get("thinking", "")})
                    elif ev.get("type") == "content_block_start" and (ev.get("content_block") or {}).get("type") == "text":
                        await self.send({"type": "text_start"})
                elif isinstance(m, SystemMessage) and m.subtype == "init":
                    self.session_id = (m.data or {}).get("session_id") or self.session_id
                    await self.send({"type": "session", "id": self.session_id})
                elif isinstance(m, ResultMessage):
                    self.session_id = m.session_id or self.session_id
                    await self.send({"type": "done", "cost": m.total_cost_usd, "turns": m.num_turns, "error": m.is_error,
                                     "session": self.session_id, "subtype": m.subtype})
        except Exception as e:
            traceback.print_exc()
            await self.send({"type": "done", "error": True, "message": str(e)})
        finally:
            self.busy = False

    async def interrupt(self):
        if self.client is not None and self.busy:
            await self.client.interrupt()

    async def close(self):
        for f in self.pending.values():
            if not f.done():
                f.cancel()
        if self.client is not None:
            try:
                await self.client.disconnect()
            except Exception:
                pass
            self.client = None


def ui_content(r):
    """A page's reply to a ui command -> tool content blocks."""
    if not r.get("ok"):
        raise ValueError(r.get("error") or "failed")
    content = []
    if r.get("image"):
        head, b64 = r["image"].split(",", 1)
        content.append({"type": "image", "data": b64, "mimeType": head.split(";")[0].split(":")[1]})
    content.append(_text(r.get("result", {})))
    return content


MCP_INSTRUCTIONS = SYSTEM.split("You drive the live interface")[0] + """\
These tools reach a running novelty explorer. Server tools (overview, axes, look, image_info, neighbours, \
group_profile, clusters, targets, learned, label, score_target, ingest, export_target, find, rank) work without a browser. \
Interface tools (state, view, axes_config, filter, add_axis, search, select, top, capture, target) drive one \
explorer page: the page this connection is bound to (a Field box's own explorer, say), else the page most recently \
used in a browser. They fail when none is open; the user is probably watching that page. \
Name images by #id. Use `look` before claiming how images look. A nightly loop is typically: ingest or \
score_target the new renders against a saved target, look at the best, then adjust the next sweep.

""" + SYSTEM[SYSTEM.index("Axes (numeric columns)"):SYSTEM.index("Each user message starts")]


def _locked(fn, *a):
    with config.GPU_LOCK:
        return fn(*a)
