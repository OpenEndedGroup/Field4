import argparse
import json
import sys
from pathlib import Path


def _packs(ap, do, what):
    from . import packs
    if do in ("add", "remove", "check") and not what:
        ap.error(f"packs {do} needs a pack")
    try:
        if do == "add":
            p = packs.add(what)
            print(f"{p.name} {p.version}  {p.license}  {p.dir}")
        elif do == "remove":
            packs.remove(what)
        elif do == "check":
            d = Path(what).expanduser()
            p = packs.load(d if (d / packs.FILENAME).is_file() else packs.SHIPPED / what)
            for f, at in packs.weights(p).items():
                print(f"ok  {f}  {at}")
            print(f"{p.name} {p.version}  {p.kind}  {p.license}  {p.key}")
        elif do == "prune":
            print("\n".join(packs.prune()))
        elif do == "run":
            from .store import STORE
            STORE.load()
            r = packs.fill(lambda d, t: print(f"\r{d}/{t}", end="", file=sys.stderr))
            print(json.dumps(r, indent=1))
            if r["failed"]:
                sys.exit(1)
        else:
            for r in packs.report():
                if "name" not in r:
                    print(f"×  {r['dir']}\n   " + r["error"].replace("\n", "\n   "))
                    continue
                print(f"{r.get('axis') or r['space']}  {r['version']}  {r['license']}  {r['computed']}/{r['images']}  {r['dir']}")
                if r.get("error"):
                    print(f"   × {r['error']}")
            here = {r.get("name") for r in packs.report()}
            for d in sorted(packs.SHIPPED.glob(f"*/{packs.FILENAME}")):
                if d.parent.name not in here:
                    print(f"{d.parent.name}  available: novelty packs add {d.parent.name}")
    except packs.ManifestError as e:
        sys.exit(f"{what or ''}: {e}")


def main(argv=None):
    argv = sys.argv[1:] if argv is None else argv
    if argv[:1] == ["find"]:  # its own parser: paths, options and the expression come in any order
        from .find import main as find
        return find(argv[1:])
    ap = argparse.ArgumentParser(prog="novelty")
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("serve", help="run the explorer")
    s.add_argument("--host", default="127.0.0.1")
    s.add_argument("--port", type=int, default=8077)
    w = sub.add_parser("worker", help="run a feature worker (for a GPU box); point NOVELTY_WORKER at it")
    w.add_argument("--host", default="0.0.0.0")
    w.add_argument("--port", type=int, default=8765)
    i = sub.add_parser("ingest", help="ingest a folder / sweep archive without the server")
    i.add_argument("path")
    i.add_argument("--source")
    sc = sub.add_parser("score", help="score images against an exported target package, offline")
    sc.add_argument("package")
    sc.add_argument("images", nargs="+")
    sc.add_argument("--json", action="store_true")
    sub.add_parser("find", help="query folders of images by expression, similarity or target, with no server and no ingest")
    m = sub.add_parser("mcp", help="stdio MCP server bridging Claude Code / Codex to a running explorer")
    m.add_argument("--url", help="explorer base url (default $NOVELTY_URL or http://127.0.0.1:8077)")
    m.add_argument("--page", help="drive this explorer page (default $NOVELTY_PAGE, else the page used most recently)")
    pk = sub.add_parser("packs", help="embedding spaces and scores added by a manifest: list, add, remove, check, run, prune")
    pk.add_argument("do", nargs="?", default="list", choices=["list", "add", "remove", "check", "run", "prune"],
                    help="add: install a pack directory, or a shipped pack by name; check: read a manifest and verify its files; "
                         "run: compute what is missing now (a running explorer does it by itself); prune: delete unused results")
    pk.add_argument("what", nargs="?", help="a pack directory or name")
    sy = sub.add_parser("synth-sweep", help="write a fake keyframe-sweep archive of particle images (testing)")
    sy.add_argument("out")
    sy.add_argument("--count", type=int, default=120)
    sy.add_argument("--seed", type=int, default=1)
    a = ap.parse_args(argv)

    if a.cmd == "serve":
        from .app import app
        app.run(host=a.host, port=a.port)
    elif a.cmd == "mcp":
        from .mcp_server import run
        run(a.url, a.page)
    elif a.cmd == "worker":
        from .app import app
        app.config["WORKER_ONLY"] = True
        app.run(host=a.host, port=a.port)
    elif a.cmd == "ingest":
        from . import ingest
        from .store import STORE
        STORE.load()
        print(json.dumps(ingest.ingest_path(a.path, a.source, lambda d, t: print(f"\r{d}/{t}", end="", file=sys.stderr))))
    elif a.cmd == "score":
        from . import config, targets
        from .targetscore import open_package
        files = []
        for p in a.images:
            pp = Path(p)
            files += sorted(x for x in pp.rglob("*") if x.suffix.lower() in config.IMAGE_EXT) if pp.is_dir() else (
                [pp] if pp.suffix.lower() in config.IMAGE_EXT else [])
        spec, vec = open_package(Path(a.package))
        res = targets.score_spec(spec, vec, files)
        rows = [{"path": str(f), "score": r["score"], "components": r["components"], "scores": r["scores"], "advice": r["advice"], "misses": r["misses"],
                 "unscored": r["unscored"]}
                for f, r in zip(files, res)]
        rows.sort(key=lambda r: -r["score"])
        lost, far = {a for r in rows for a in r["unscored"]}, targets.reference_axes(spec)
        if there := sorted(lost & set(far)):
            print(f"novelty: not scored: {', '.join(there)}, distances to a reference set; `novelty find PATH --target {a.package} "
                  "--against WHERE` scores them", file=sys.stderr)
        if gone := sorted(lost - set(far)):
            print(f"novelty: not scored: {', '.join(gone)}, which these images or the package have no values for", file=sys.stderr)
        if a.json:
            print(json.dumps(rows, indent=1))
        else:
            for r in rows:
                extra = "".join(f"  {k}={v:.3g}" for k, v in sorted(r["scores"].items()))
                print(f"{r['score']:+7.2f}{extra}  {r['path']}  {r['advice']}")
    elif a.cmd == "packs":
        _packs(ap, a.do, a.what)
    elif a.cmd == "synth-sweep":
        from .synth import sweep_archive
        sweep_archive(Path(a.out), a.count, a.seed)


if __name__ == "__main__":
    sys.exit(main())
