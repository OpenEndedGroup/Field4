import argparse
import json
import sys
from pathlib import Path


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
        res = targets.score_spec(spec, vec, targets.load_arrays(files))
        rows = [{"path": str(f), "score": r["score"], "components": r["components"], "advice": r["advice"], "misses": r["misses"]}
                for f, r in zip(files, res)]
        rows.sort(key=lambda r: -r["score"])
        if a.json:
            print(json.dumps(rows, indent=1))
        else:
            for r in rows:
                print(f"{r['score']:+7.2f}  {r['path']}  {r['advice']}")
    elif a.cmd == "synth-sweep":
        from .synth import sweep_archive
        sweep_archive(Path(a.out), a.count, a.seed)


if __name__ == "__main__":
    sys.exit(main())
