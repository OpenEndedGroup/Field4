import asyncio
import json
import math
import queue
import threading
import time
import traceback
from pathlib import Path

import numpy as np
from quart import Quart, Response, jsonify, request, send_file, websocket

from . import analysis, atlas, config, db, features, findcache, ingest, learned, packs, reference, targets
from . import progress as progress_mod
from .axes import AXES, SPACES, STATS_SPACE_AXES, reference_meaning
from .store import STORE

STATIC = Path(__file__).parent / "static"
app = Quart(__name__, static_folder=str(STATIC), static_url_path="/static")
app.config["MAX_CONTENT_LENGTH"] = 4 << 30
app.config["SEND_FILE_MAX_AGE_DEFAULT"] = 0  # static assets: always revalidate


# ---------------------------------------------------------------- background jobs

class Jobs:
    def __init__(self):
        self.q = queue.Queue()
        self.state = {"state": "idle"}
        self.history = []
        threading.Thread(target=self._run, daemon=True).start()

    def submit(self, label, fn):
        self.q.put((label, fn))
        return {"queued": label, "pending": self.q.qsize()}

    def _run(self):
        while True:
            label, fn = self.q.get()
            self.state = {"state": "running", "label": label, "done": 0, "total": 0, "started": time.time()}

            try:
                with progress_mod.task(label) as tk:
                    def progress(done, total):
                        self.state.update(done=done, total=total)
                        tk.update(done, total)
                    res = fn(progress)
                self.history.insert(0, {"label": label, "ok": True, "result": res, "t": time.time()})
            except Exception as e:
                traceback.print_exc()
                self.history.insert(0, {"label": label, "ok": False, "error": str(e), "t": time.time()})
            self.history = self.history[:20]
            self.state = {"state": "idle"}
            if self.q.empty():
                try:
                    warm()
                except Exception:
                    traceback.print_exc()


JOBS = Jobs()


def warm():
    """Precompute novelty for every space so the next table fetch is quick, and the far atlas tier."""
    spaces = STORE.spaces()
    with progress_mod.task("novelty", len(spaces)) as t, config.GPU_LOCK:
        for k, s in enumerate(spaces):
            STORE.novelty(s)
            t.update(k + 1)
    with progress_mod.task("atlas") as t:
        atlas.prebuild(lambda d, n: t.update(d, n))


def fill(progress, retry=False):
    """Compute what packs and changed models are missing."""
    r = packs.fill(progress, retry)
    if r["failed"]:
        raise RuntimeError("; ".join(f"{n}: {w}" for n, w in r["failed"].items()))
    return r


def watcher():
    while True:
        time.sleep(30)
        try:
            if JOBS.state["state"] != "idle" or not JOBS.q.empty():
                continue
            if packs.stale():
                JOBS.submit("packs", fill)
                continue
            for r in db.q("SELECT path, name FROM sources WHERE watch=1"):
                JOBS.submit(f"rescan {r['name']}", lambda pr, p=r["path"], n=r["name"]: ingest.ingest_path(p, n, pr))
        except Exception:
            traceback.print_exc()


async def blocking(fn, *a, gpu=True):
    def run():
        if gpu:
            with config.GPU_LOCK:
                return fn(*a)
        return fn(*a)
    return await asyncio.to_thread(run)


def _clean(arr, digits=5):
    out = []
    for v in np.asarray(arr, dtype=np.float64).tolist():
        out.append(None if not math.isfinite(v) else float(f"{v:.{digits}g}"))
    return out


# ---------------------------------------------------------------- pages and files

@app.get("/")
async def index():
    # asset urls carry their mtime, so a browser never runs a stale app.js against a newer server
    html = (STATIC / "index.html").read_text()
    for f in ("style.css", "render.js", "app.js", "chat.js"):
        html = html.replace(f'"/static/{f}"', f'"/static/{f}?v={int((STATIC / f).stat().st_mtime)}"')
    return Response(html, mimetype="text/html", headers={"Cache-Control": "no-cache"})


@app.get("/api/atlas")
async def atlas_index():
    tile = int(request.args.get("tile", atlas.TILES[0]))
    if tile not in atlas.TILES:
        return jsonify({"error": f"tile is one of {atlas.TILES}"}), 400
    return jsonify(await asyncio.to_thread(atlas.index, tile))


@app.get("/atlas/<int:tile>/<int:k>/<h>.jpg")
async def atlas_page(tile, k, h):
    if tile not in atlas.TILES:
        return Response(status=404)
    path = await asyncio.to_thread(atlas.page_file, tile, k, h)
    if path is None:
        return Response(status=404)
    r = await send_file(path, mimetype="image/jpeg")
    r.headers["Cache-Control"] = "public, max-age=31536000, immutable"
    return r


@app.get("/thumb/<int:i>")
async def thumb(i):
    r = await send_file(config.THUMBS / f"{i}.jpg")
    r.headers["Cache-Control"] = "max-age=31536000, immutable"
    return r


@app.get("/image/<int:i>")
async def image(i):
    r = db.get_image(i)
    if r is None or not Path(r["path"]).exists():
        return await send_file(config.THUMBS / f"{i}.jpg")
    return await send_file(r["path"])


@app.get("/exports/<path:p>")
async def exports(p):
    f = (config.EXPORTS / p).resolve()
    if config.EXPORTS.resolve() not in f.parents:
        return "", 404
    return await send_file(f, as_attachment=f.suffix == ".zip")


# ---------------------------------------------------------------- state

@app.get("/api/status")
async def status():
    return jsonify({
        "version": STORE.version, "n": len(STORE.ids), "spaces": STORE.spaces(), "job": JOBS.state,
        "pending": JOBS.q.qsize(), "history": JOBS.history[:5], "worker": config.WORKER or None,
        "tasks": progress_mod.snapshot(), "learned": learned.revision(),
        "device": str(config.device()),
        "sources": [dict(r) for r in db.q("SELECT * FROM sources ORDER BY last_scan DESC")],
    })


@app.get("/api/table")
async def table():
    def build():
      with progress_mod.task("table"):
        t = STORE.table()
        num = {k: _clean(v) for k, v in t["num"].items()}
        for s in STORE.spaces():
            nov, front = STORE.novelty(s)
            num[f"nov.{s}"] = _clean(nov)
            num[f"front.{s}"] = _clean(front)
        for tg in db.targets():
            try:
                num[f"target.{tg['name']}"] = _clean(targets.components(tg)["total"])
            except Exception:
                traceback.print_exc()
        axes = {k: {"label": v[0], "low": v[1], "high": v[2]} for k, v in AXES.items()}
        for s in STORE.spaces():
            for k in (f"nov.{s}", f"front.{s}"):
                axes[k] = dict(zip(("label", "low", "high"), reference_meaning(k)))
        for p in STORE.packs.values():
            if p.kind == "scalar":
                axes[p.axis]["label"] += f" · {p.name} {p.version} · {p.license}"
        heads = _learned()
        for h in heads:
            if h.get("column"):
                num[h["axis"]], axes[h["axis"]] = h.pop("column"), h.pop("meaning")
        failed = {n: why for n, (_, why) in packs.FAILED.items()} | {Path(d).name: why for d, why in packs.scan()[1].items()}
        return {"version": STORE.version, "ids": t["ids"], "num": num, "cat": t["cat"], "axes": axes,
                "learned": heads, "learned_rev": learned.revision(), "failed_packs": failed}

    return jsonify(await blocking(build))


# ---------------------------------------------------------------- learned scores and packs

def _learned(name=None):
    """Reports, each with its column and axis meaning when there is one."""
    out = []
    for n in [name] if name else learned.names():
        r, c = learned.report(n), learned.column(n)
        if c is not None:
            label, low, high = learned.meaning(n)
            r.update(column=_clean(c), meaning={"label": label, "low": low, "high": high})
        out.append(r)
    return out


@app.get("/api/learned")
async def list_learned():
    return jsonify({"rev": learned.revision(), "learned": await blocking(_learned)})


@app.post("/api/learned")
async def set_learned():
    """{name, ids, w: 1 | -1 | 0} labels images; {name, spaces, axes, targets} says what to learn from. Both in one
    call is fine. Answers with the retrained score: its report, column and axis meaning."""
    q = await request.get_json()
    name = q.get("name") or learned.DEFAULT

    def run():
        if any(q.get(k) is not None for k in ("spaces", "axes", "targets")):
            learned.define(name, spaces=q.get("spaces"), axes=q.get("axes"), targets=q.get("targets"))
        if q.get("ids"):
            learned.label(name, q["ids"], int(q.get("w", 1)))
        return {"rev": learned.revision(), "learned": _learned(name)}
    try:
        return jsonify(await blocking(run))
    except KeyError as e:
        return jsonify({"error": f"no image {e}"}), 400
    except ValueError as e:
        return jsonify({"error": str(e)}), 400


@app.delete("/api/learned/<name>")
async def delete_learned(name):
    learned.forget(name)
    return jsonify({"ok": True})


@app.get("/api/packs")
async def list_packs():
    return jsonify(await asyncio.to_thread(packs.report))


@app.post("/api/packs/run")
async def run_packs():
    """Look for packs now, and try again the ones that failed."""
    return jsonify(JOBS.submit("packs", lambda pr: fill(pr, True)))


@app.get("/api/image/<int:i>")
async def image_info(i):
    r = db.get_image(i)
    if r is None:
        return jsonify({"error": "no such image"}), 404
    d = dict(r)
    for k in ("meta", "recipe", "stats"):
        d[k] = json.loads(d[k]) if d[k] else None
    return jsonify(d)


@app.get("/api/neighbours/<int:i>")
async def neighbours(i):
    space = request.args.get("space", "dino_norm")
    k = int(request.args.get("k", 24))
    res = await blocking(analysis.neighbours, i, space, k)
    if request.args.get("lpips") and "lpips" in STORE.emb:
        exact = await blocking(analysis.lpips_rerank, i, [j for j, _ in res])
        res = sorted([(j, d, e) for (j, d), e in zip(res, exact)], key=lambda x: x[2])
        return jsonify([{"id": j, "d": d, "lpips": e} for j, d, e in res])
    return jsonify([{"id": j, "d": d} for j, d in res])


@app.post("/api/query")
async def query():
    q = await request.get_json()
    kind = q.get("kind")
    try:
        if kind == "similar":
            col = await blocking(analysis.similar, q.get("space", "dino_norm"), q["positives"], q.get("negatives", []))
            return jsonify({"column": _clean(col)})
        if kind == "text":
            col = await blocking(analysis.text, q["prompts"], q.get("weights"))
            return jsonify({"column": _clean(col)})
        if kind == "patch":
            col, boxes = await blocking(analysis.patch_search, q["id"], q["box"])
            return jsonify({"column": _clean(col), "boxes": boxes})
    except KeyError as e:
        return jsonify({"error": f"missing {e}"}), 400
    return jsonify({"error": "unknown kind"}), 400


@app.get("/api/layout")
async def layout():
    space = request.args.get("space", "dino_norm")
    method = request.args.get("method", "umap")
    dim = int(request.args.get("dim", 2))
    Y = await blocking(analysis.layout, space, method, dim, gpu=False)
    return jsonify({"version": STORE.version, "coords": np.round(Y, 4).tolist()})


@app.get("/api/hierarchy")
async def hierarchy():
    space = request.args.get("space", "dino_norm")
    metric = (request.args.get("metric") or "").strip()
    method = request.args.get("method", "ward")
    if method not in ("ward", "average", "complete", "single", "divisive", "emeans"):
        return jsonify({"error": f"unknown method {method}"}), 400
    try:
        return jsonify(await blocking(analysis.tree, space, metric, method, gpu=False))
    except ValueError as e:
        return jsonify({"error": str(e)}), 400


@app.post("/api/distance")
async def distance():
    q = await request.get_json()
    try:
        col = await blocking(analysis.distance, q.get("space", "dino_norm"), q["ids"], q.get("agg", "mean"))
    except KeyError as e:
        return jsonify({"error": f"no image {e}"}), 400
    return jsonify({"column": _clean(col)})


def corpus_vectors(space):
    """(sha1s, vectors) of the corpus, as reference.nearest wants them: for `stats`, the raw axis values."""
    with STORE.lock:
        if space == "stats":
            t = STORE.table()
            ids, blank = t["ids"], np.full(len(t["ids"]), np.nan)
            X = np.stack([t["num"].get(a, blank) for a in STATS_SPACE_AXES], 1).astype(np.float32)
        elif space in STORE.emb:
            ids, X = STORE.ids.tolist(), STORE.emb[space]
        else:
            raise reference.Unavailable(f"it has no {space} embeddings")
    sha = {r["id"]: r["sha1"] for r in db.q("SELECT id, sha1 FROM images")}
    return [sha.get(i) for i in ids], X


@app.post("/api/reference")
async def reference_distances():
    """`novelty find`'s nov.* and front.*: how far vectors measured elsewhere are from this corpus."""
    def model_of(space):
        if space in STORE.packs:
            return STORE.packs[space].key
        if space not in ("stats", *SPACES):
            raise reference.Unavailable(f"it has no {space} embeddings")
        return findcache.model(space)

    blob = await request.get_data()
    try:
        return jsonify(await blocking(reference.answer, blob, model_of, corpus_vectors, gpu=False))
    except reference.Unavailable as e:
        return jsonify({"error": str(e)}), 409


# ---------------------------------------------------------------- ingest

@app.post("/api/ingest")
async def api_ingest():
    q = await request.get_json()
    path = str(Path(q["path"]).expanduser())
    if not Path(path).exists():
        return jsonify({"error": "path not found"}), 400
    if q.get("watch") is not None:
        db.x("INSERT OR IGNORE INTO sources(path, name, watch) VALUES (?,?,0)", (str(Path(path).resolve()), q.get("source") or Path(path).name))
        db.x("UPDATE sources SET watch=? WHERE path=?", (1 if q["watch"] else 0, str(Path(path).resolve())))
    return jsonify(JOBS.submit(f"ingest {Path(path).name}", lambda pr: ingest.ingest_path(path, q.get("source"), pr)))


@app.post("/api/upload")
async def upload():
    files = await request.files
    form = await request.form
    source = form.get("source") or "upload"
    meta = json.loads(form.get("meta") or "{}")
    items = []
    for f in files.getlist("files"):
        data = f.read()
        p = ingest.save_upload(data, f.filename)
        m = meta.get(f.filename, {}) if isinstance(meta, dict) else {}
        items.append((p, ingest._flat(m) if m else {"upload.name": f.filename}, m or None))
    return jsonify(JOBS.submit(f"upload {len(items)}", lambda pr: ingest.ingest(items, source, "upload", pr)))


@app.post("/api/sources")
async def sources():
    q = await request.get_json()
    if q.get("rescan"):
        r = db.q("SELECT * FROM sources WHERE path=?", (q["path"],))
        if r:
            JOBS.submit(f"rescan {r[0]['name']}", lambda pr: ingest.ingest_path(r[0]["path"], r[0]["name"], pr))
    if "watch" in q:
        db.x("UPDATE sources SET watch=? WHERE path=?", (1 if q["watch"] else 0, q["path"]))
    return jsonify({"ok": True})


@app.post("/api/remove")
async def remove():
    q = await request.get_json()
    await blocking(STORE.remove, q["ids"])
    return jsonify({"ok": True, "n": len(STORE.ids)})


# ---------------------------------------------------------------- targets

@app.get("/api/targets")
async def list_targets():
    return jsonify(db.targets())


@app.post("/api/targets")
async def save_target():
    t = await request.get_json()
    tid = db.save_target(t)
    STORE._table = STORE._table  # target columns are recomputed per table fetch
    return jsonify(db.get_target(tid))


@app.delete("/api/targets/<int:tid>")
async def delete_target(tid):
    db.x("DELETE FROM targets WHERE id=?", (tid,))
    return jsonify({"ok": True})


@app.post("/api/targets/preview")
async def preview_target():
    """Score + describe an unsaved definition (live editing)."""
    t = await request.get_json()

    def run():
        with progress_mod.task("target"):
            c = targets.components(t)
            d = targets.describe(t, c)
        return {"columns": {k: _clean(v) for k, v in c.items() if not k.startswith("_")}, "description": d["text"], "facts": d["facts"]}

    return jsonify(await blocking(run))


@app.post("/api/targets/<int:tid>/export")
async def export_target(tid):
    t = db.get_target(tid)
    host = request.host_url.rstrip("/")
    out = await blocking(lambda: _export(t, host))
    rel = out.relative_to(config.EXPORTS)
    return jsonify({"dir": str(out), "zip": f"/exports/{rel}.zip", "readme": f"/exports/{rel}/README.md"})


def _export(t, host):
    with progress_mod.task(f"export {t.get('name')}"):
        return targets.export(t, host)


@app.post("/api/targets/<int:tid>/score")
async def score_target(tid):
    """For agents: {paths: [files or dirs], ingest: bool}. With ingest the images join the corpus
    (and are ranked in context); without, they are scored against the target alone."""
    q = await request.get_json()
    t = db.get_target(tid)
    if t is None:
        return jsonify({"error": "no such target"}), 404
    return jsonify(await asyncio.to_thread(score_paths, t, q.get("paths", []), q.get("ingest", True), q.get("source")))


def score_paths(t, paths, do_ingest=True, source=None):
    """With do_ingest the images join the corpus and are ranked in context; without, they are scored
    against the target alone."""
    if do_ingest:
        new_ids = set()
        for p in paths:
            before = set(STORE.ids.tolist())
            ingest.ingest_path(p, source)
            new_ids |= set(STORE.ids.tolist()) - before
        with config.GPU_LOCK:
            c = targets.components(t)
            tab = STORE.table()
            cols, unscored = targets.range_columns(t)
            scores = {**{a: v for a, v in tab["num"].items() if a.startswith("score.")}, **learned.columns()}
            spec_axes = {a: targets.axis_info(a, col) for a, col in cols.items()}
        total = c["total"]
        rank = np.argsort(np.argsort(-np.nan_to_num(total, nan=-1e9)))
        names = {Path(p).name for p in paths}
        out = []
        for k, i in enumerate(tab["ids"]):
            if i in new_ids or (not new_ids and tab["cat"]["name"][k] in names):
                rep = targets.range_report(spec_axes, t.get("ranges") or {}, {a: float(v[k]) for a, v in cols.items()})
                out.append({"id": i, "name": tab["cat"]["name"][k], "score": float(total[k]), "rank": int(rank[k]) + 1,
                            "of": len(total), "components": {n: float(v[k]) for n, v in c.items() if not n.startswith("_")},
                            "scores": {a: float(v[k]) for a, v in scores.items() if np.isfinite(v[k])}, "misses": rep, "advice": targets.advice(rep, t.get("ranges") or {}, unscored)})
        out.sort(key=lambda r: -r["score"])
        return {"scored": out, "corpus": len(total), "unscored": unscored}
    files = []
    for p in paths:
        pp = Path(p)
        files += sorted(x for x in pp.rglob("*") if x.suffix.lower() in config.IMAGE_EXT) if pp.is_dir() else [pp]
    with config.GPU_LOCK:
        spec, vec, _ = targets.build_spec(t)

        def nearest(space, Q, q_sha):
            sha, X = corpus_vectors(space)
            return reference.nearest(space, Q, X, q_sha, sha)
        res = targets.score_spec(spec, vec, files, nearest)
    return {"unscored": sorted({a for r in res for a in r["unscored"]}), "scored": [{"path": str(f), "score": r["score"], "components": r["components"], "scores": r["scores"], "misses": r["misses"], "advice": r["advice"]}
                       for f, r in zip(files, res)]}


# ---------------------------------------------------------------- chat

PAGES = []  # chat sessions of open explorer pages, most recently used last


def _touch(sess):
    if sess in PAGES:
        PAGES.remove(sess)
    PAGES.append(sess)


def _page_list():
    return [{"page": s.page_id, "embed": s.embed, "busy": s.busy} for s in reversed(PAGES)]


async def _page(page_id=None, wait=8.0):
    """The page an outside call drives: the one called page_id (waiting a moment for it to connect, since an
    embedded page may be loading or reconnecting), else the page used most recently. None if there is none."""
    if not page_id:
        return PAGES[-1] if PAGES else None
    for _ in range(int(wait / 0.25) + 1):
        hit = [s for s in PAGES if s.page_id == page_id]
        if hit:
            return hit[-1]
        await asyncio.sleep(0.25)
    return None


class AgentCtx:
    """Context for tool calls arriving from outside (MCP, Field): notes go to the targeted page, or the page in
    use; no in-page confirm, since the calling agent's own host asks its user for permission."""

    def __init__(self, host, page=None):
        self.host = host
        self.page = page

    async def send(self, obj):
        page = self.page or (PAGES[-1] if PAGES else None)
        if page is not None:
            try:
                await page.send({**obj, "agent": True})
            except Exception:
                pass

    async def confirm(self, text):
        return True


@app.get("/api/health")
async def health():
    return jsonify({"ok": True, "service": "novelty", "version": STORE.version, "images": len(STORE.ids),
                    "device": str(config.device()), "pages": _page_list()})


@app.get("/api/pages")
async def pages():
    return jsonify(_page_list())


@app.get("/api/tools")
async def api_tools():
    from .chat import MCP_INSTRUCTIONS, tool_specs
    return jsonify({"instructions": MCP_INSTRUCTIONS, "pages": _page_list(),
                    "tools": [{"name": n, "description": d, "inputSchema": sc, "kind": k} for n, d, sc, k in tool_specs()]})


@app.post("/api/tool/<name>")
async def api_tool(name):
    """One tool call for an outside agent (the MCP bridge, a Field box): {content: [...], is_error}.
    `?page=<id>` (or an X-Novelty-Page header) sends interface tools and notes to that page; without it they go
    to the page used most recently."""
    from .chat import _text, run_tool, tool_specs, ui_content
    kinds = {n: k for n, _, _, k in tool_specs()}
    args = (await request.get_json(silent=True)) or {}
    page_id = request.args.get("page") or request.headers.get("X-Novelty-Page")
    host = request.host_url.rstrip("/")
    ctx = AgentCtx(host)
    try:
        if name not in kinds:
            raise ValueError(f"unknown tool {name}")
        page = await _page(page_id, wait=8.0 if kinds[name] == "ui" else 0)
        if page_id and page is None and kinds[name] == "ui":
            open_ = ", ".join(p["page"] or "?" for p in _page_list()) or "none"
            raise ValueError(f"the explorer page '{page_id}' is not open (open pages: {open_}); show it again, "
                             "e.g. by running the box that embeds it")
        ctx.page = page
        if kinds[name] == "ui":
            if page is None:
                raise ValueError(f"no explorer page is open: open {host} in a browser to use interface tools "
                                 "(find, rank and the other server tools work without one)")
            await ctx.send({"type": "tool", "name": name, "args": args})
            content = ui_content(await page.ui(name, args))
        else:
            await ctx.send({"type": "tool", "name": name, "args": args})
            content = await run_tool(name, args, ctx)
        return jsonify({"content": content})
    except Exception as e:
        traceback.print_exc()
        await ctx.send({"type": "tool_error", "name": name, "error": str(e)})
        return jsonify({"content": [_text(f"error: {e}")], "is_error": True})


@app.websocket("/ws/chat")
async def ws_chat():
    from .chat import ChatSession

    ws = websocket._get_current_object()  # not the context proxy: MCP calls send from HTTP requests

    async def send(obj):
        await ws.send(json.dumps(obj, default=str))

    sess = ChatSession(send)
    sess.host = f"http://{websocket.headers.get('host', '127.0.0.1:8077')}"
    _touch(sess)
    task = None
    try:
        while True:
            msg = json.loads(await websocket.receive())
            kind = msg.get("type")
            if kind != "ui_result":
                _touch(sess)
            if kind == "focus":
                if msg.get("page"):
                    sess.page_id = str(msg["page"])[:80]
                    sess.embed = bool(msg.get("embed"))
                continue
            if kind == "user":
                if sess.busy:
                    await send({"type": "busy"})
                    continue
                if msg.get("resume") and sess.client is None:
                    try:
                        await sess.ensure_client(resume=msg["resume"])
                    except Exception:
                        sess.client = None
                task = asyncio.create_task(sess.turn(msg.get("text", ""), msg.get("digest") or {}))
            elif kind == "ui_result":
                sess.resolve(msg.get("id"), msg)
            elif kind == "interrupt":
                await sess.interrupt()
            elif kind == "reset":
                if task and not task.done():
                    await sess.interrupt()
                await sess.close()
                sess.session_id = None
                await send({"type": "reset"})
    finally:
        if sess in PAGES:
            PAGES.remove(sess)
        if task and not task.done():
            task.cancel()
        await sess.close()


# ---------------------------------------------------------------- remote worker

@app.post("/worker/features")
async def worker_features():
    import io
    blob = await request.get_data()
    arrs = list(np.load(io.BytesIO(blob))["images"])
    spaces = (request.args.get("spaces") or ",".join(config.SPACES)).split(",")
    res = await asyncio.to_thread(features.compute_local, arrs, spaces)
    return Response(features.pack(res), mimetype="application/octet-stream")


@app.before_serving
async def startup():
    if app.config.get("WORKER_ONLY"):
        return
    await asyncio.to_thread(STORE.load)
    threading.Thread(target=watcher, daemon=True).start()
    if packs.stale() or any(STORE.missing(sp) for sp in config.SPACES):
        JOBS.submit("packs", fill)
    JOBS.submit("warm", lambda pr: warm() or {"spaces": STORE.spaces()})
