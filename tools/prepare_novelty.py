#!/usr/bin/env python3
"""Prepare the optional novelty explorer and prove a real ingest on the CPU; starts no server.

The proof writes a small synthetic keyframe-sweep archive and ingests it with the two embedding spaces
that need no model weights (stats, palette), into a scratch data directory, and then the package's own tests
(packs, cached results, learned scores), which need none either. CLIP, DINOv2 and LPIPS weights download the
first time a real corpus is ingested.
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PROJECT = ROOT / "optional/novelty"


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--verify-only", action="store_true", help="Use the existing environment")
    args = parser.parse_args(argv)
    if not args.verify_only:
        subprocess.run(["uv", "sync", "--project", str(PROJECT), "--frozen", "--python", "3.12"], check=True)
    novelty = PROJECT / ".venv" / ("Scripts/novelty.exe" if os.name == "nt" else "bin/novelty")
    if not novelty.is_file():
        parser.error(f"No novelty at {novelty}; run preparation without --verify-only")
    with tempfile.TemporaryDirectory(prefix="novelty-proof-") as scratch:
        sweep = Path(scratch) / "sweep"
        env = {**os.environ, "NOVELTY_DATA": str(Path(scratch) / "data"), "NOVELTY_SPACES": "stats,palette",
               "NOVELTY_DEVICE": "cpu", "NOVELTY_WORKER": ""}
        subprocess.run([str(novelty), "synth-sweep", str(sweep), "--count", "24"], cwd=scratch, env=env, check=True)
        result = subprocess.run([str(novelty), "ingest", str(sweep), "--source", "proof"], cwd=scratch, env=env,
                                capture_output=True, text=True, check=True)
    report = json.loads(result.stdout.strip().splitlines()[-1])
    added = report.get("added", report.get("new", 0)) if isinstance(report, dict) else 0
    if not added:
        raise RuntimeError(f"novelty ingested nothing from the synthetic sweep: {result.stdout.strip()[-400:]}")
    print(f"Verified a CPU ingest of {added} synthetic sweep renders (stats and palette spaces)")
    python = novelty.with_name("python.exe" if os.name == "nt" else "python")
    subprocess.run([str(python), "-m", "unittest", "discover", "-s", "tests"], cwd=PROJECT, check=True)
    print("Verified packs and learned scores")
    print(f"Start when needed: {PROJECT / 'start-background.sh'}   (or {novelty} serve; http://127.0.0.1:8077)")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except subprocess.CalledProcessError as error:
        if error.stderr:
            print(error.stderr, file=sys.stderr)
        raise SystemExit(error.returncode) from error
