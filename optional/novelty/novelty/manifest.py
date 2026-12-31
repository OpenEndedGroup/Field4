"""Pack manifests: a directory with a pack.toml that adds an embedding space or a per-image score.

Standard library only, so the format can be read and tested without the model environment. packs.py
runs them; the format is documented in optional/novelty/README.md ("Packs").
"""

import hashlib
import json
import re
import tomllib
from dataclasses import dataclass, field
from pathlib import Path

FORMAT = "novelty.pack/1"
FILENAME = "pack.toml"
RESERVED = {"clip", "dino", "dino_norm", "lpips", "palette", "stats", "patches", "sel", "lm"}
KINDS = ("scalar", "embedding")
RUNTIMES = ("onnx", "torch", "python")

_NAME = re.compile(r"[a-z][a-z0-9_]{0,39}")
_FILE = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]*")
_SHA = re.compile(r"[0-9a-f]{64}")
_CALLABLE = re.compile(r"([A-Za-z_]\w*):([A-Za-z_]\w*)")

# table -> key -> (types, required)
_TOP = {"format": (str, True), "name": (str, True), "kind": (str, True), "version": (str, True), "license": (str, True),
        "license_url": (str, False), "source": (str, False), "label": (str, False), "low": (str, False), "high": (str, False),
        "input": (dict, True), "model": (dict, True), "output": (dict, False), "files": (list, False)}
_INPUT = {"size": (int, True), "fit": (str, False), "interpolation": (str, False), "levels": (bool, False),
          "mean": (list, False), "std": (list, False)}
_MODEL = {"runtime": (str, True), "file": (str, False), "callable": (str, False), "batch": (int, False)}
_OUTPUT = {"dim": (int, False), "metric": (str, False), "weights": (list, False)}
_FILES = {"name": (str, True), "sha256": (str, True), "url": (str, False), "license": (str, False)}


class ManifestError(ValueError):
    """Every problem found, one per line."""


@dataclass(frozen=True)
class Pack:
    dir: Path
    name: str
    kind: str
    version: str
    license: str
    spec: dict = field(repr=False)
    key: str = ""

    @property
    def axis(self):
        """The axis a scalar pack adds."""
        return f"score.{self.name}"

    @property
    def cosine(self):
        return self.kind == "embedding" and self.spec["output"].get("metric", "cosine") == "cosine"

    @property
    def files(self):
        return {f["name"]: f for f in self.spec["files"]}

    @property
    def meaning(self):
        """(label, low phrase, high phrase), as in stats.AXES."""
        s = self.spec
        return s.get("label", self.name), s.get("low", f"lower {self.name}"), s.get("high", f"higher {self.name}")


def _check(table, schema, where, errors):
    for k in table:
        if k not in schema:
            errors.append(f"{where}{k}: unknown key")
    for k, (typ, required) in schema.items():
        if k not in table:
            if required:
                errors.append(f"{where}{k}: missing")
        elif not isinstance(table[k], typ) or (typ is int and isinstance(table[k], bool)):
            errors.append(f"{where}{k}: expected {typ.__name__}")


def _numbers(v, n=None):
    return isinstance(v, list) and v and (n is None or len(v) == n) and all(
        isinstance(x, (int, float)) and not isinstance(x, bool) for x in v)


def validate(spec: dict) -> list[str]:
    """Every problem with a parsed manifest, as `where: what`. Empty when it is usable."""
    errors = []
    _check(spec, _TOP, "", errors)
    inp, model, out, files = (spec.get(k) if isinstance(spec.get(k), t) else t()
                              for k, t in (("input", dict), ("model", dict), ("output", dict), ("files", list)))
    _check(inp, _INPUT, "input.", errors)
    _check(model, _MODEL, "model.", errors)
    _check(out, _OUTPUT, "output.", errors)

    if isinstance(spec.get("format"), str) and spec["format"] != FORMAT:
        errors.append(f"format: {spec['format']!r}, this novelty reads {FORMAT!r}")
    name = spec.get("name")
    if isinstance(name, str):
        if not _NAME.fullmatch(name):
            errors.append("name: lower-case letters, digits and _ only, starting with a letter")
        elif name in RESERVED:
            errors.append(f"name: {name!r} is built in")
    for k in ("version", "license"):
        if isinstance(spec.get(k), str) and not spec[k].strip():
            errors.append(f"{k}: empty")

    size = inp.get("size")
    if isinstance(size, int) and not 8 <= size <= 2048:
        errors.append("input.size: between 8 and 2048")
    for k, allowed in (("fit", ("stretch", "crop", "pad")), ("interpolation", ("bilinear", "bicubic", "lanczos"))):
        if isinstance(inp.get(k), str) and inp[k] not in allowed:
            errors.append(f"input.{k}: one of {', '.join(allowed)}")
    for k in ("mean", "std"):
        if k in inp and not _numbers(inp[k], 3):
            errors.append(f"input.{k}: three numbers")
    if _numbers(inp.get("std"), 3) and not all(x > 0 for x in inp["std"]):
        errors.append("input.std: must be positive")

    names = []
    for i, f in enumerate(files):
        where = f"files[{i}]."
        if not isinstance(f, dict):
            errors.append(f"files[{i}]: expected a table")
            continue
        _check(f, _FILES, where, errors)
        fn = f.get("name")
        if isinstance(fn, str):
            if not _FILE.fullmatch(fn):
                errors.append(f"{where}name: a plain file name, without directories")
            if fn in names:
                errors.append(f"{where}name: {fn!r} appears twice")
            names.append(fn)
        if isinstance(f.get("sha256"), str) and not _SHA.fullmatch(f["sha256"]):
            errors.append(f"{where}sha256: 64 lower-case hex digits")
        if isinstance(f.get("url"), str) and not f["url"].startswith("https://"):
            errors.append(f"{where}url: https only")

    kind = spec.get("kind")
    if isinstance(kind, str) and kind not in KINDS:
        errors.append(f"kind: one of {', '.join(KINDS)}")
    rt = model.get("runtime")
    if isinstance(rt, str):
        if rt not in RUNTIMES:
            errors.append(f"model.runtime: one of {', '.join(RUNTIMES)}")
        elif rt == "python":
            if not _CALLABLE.fullmatch(str(model.get("callable", ""))):
                errors.append("model.callable: a python runtime needs module:function")
            if "file" in model:
                errors.append("model.file: python code gets every [[files]] entry; leave this out")
        else:
            if "callable" in model:
                errors.append(f"model.callable: only for the python runtime, not {rt}")
            if model.get("file") not in names:
                errors.append("model.file: must name an entry in [[files]], which carries its checksum")
    if isinstance(model.get("batch"), int) and model["batch"] < 1:
        errors.append("model.batch: at least 1")

    if kind == "embedding":
        if not isinstance(out.get("dim"), int) or out["dim"] < 1:
            errors.append("output.dim: an embedding needs its length")
        if out.get("metric", "cosine") not in ("cosine", "l2"):
            errors.append("output.metric: cosine or l2")
        if "weights" in out:
            errors.append("output.weights: only for a scalar")
    elif kind == "scalar":
        for k in ("dim", "metric"):
            if k in out:
                errors.append(f"output.{k}: only for an embedding")
        if "weights" in out and not _numbers(out["weights"]):
            errors.append("output.weights: a list of numbers")
    return errors


def fingerprint(spec: dict, code: dict[str, bytes]) -> str:
    """The identity of a pack's results. Anything that can change a value is in it: the version, the
    preprocessing, the model's checksums and runtime, the output mapping, and a python pack's code.
    Labels, licences, download addresses and the batch size are not."""
    ident = {"kind": spec["kind"], "version": spec["version"], "input": spec["input"],
             "model": {k: v for k, v in spec["model"].items() if k != "batch"},
             "output": spec.get("output", {}),
             "files": sorted([f["name"], f["sha256"]] for f in spec.get("files", [])),
             "code": sorted([n, hashlib.sha256(b).hexdigest()] for n, b in code.items())}
    return hashlib.sha256(json.dumps(ident, sort_keys=True).encode()).hexdigest()[:16]


def load(d: Path) -> Pack:
    """Read and check the pack in directory d. Raises ManifestError listing everything wrong with it."""
    d = Path(d)
    try:
        spec = tomllib.loads((d / FILENAME).read_text(encoding="utf-8"))
    except FileNotFoundError:
        raise ManifestError(f"no {FILENAME} in {d}") from None
    except (tomllib.TOMLDecodeError, UnicodeDecodeError) as e:
        raise ManifestError(f"{FILENAME}: {e}") from None
    errors = validate(spec)
    if not errors and spec["model"]["runtime"] == "python":
        mod = spec["model"]["callable"].split(":")[0]
        if not (d / f"{mod}.py").is_file():
            errors.append(f"model.callable: no {mod}.py beside {FILENAME}")
    for i, f in enumerate(spec.get("files") or []):
        if not errors and "url" not in f and not (d / f["name"]).is_file():
            errors.append(f"files[{i}]: {f['name']} is not in the pack and has no url")
    if errors:
        raise ManifestError("\n".join(errors))
    spec = {**spec, "output": spec.get("output", {}), "files": spec.get("files", [])}
    code = {p.relative_to(d).as_posix(): p.read_bytes() for p in sorted(d.rglob("*.py"))
            if "__pycache__" not in p.parts} if spec["model"]["runtime"] == "python" else {}
    return Pack(d, spec["name"], spec["kind"], spec["version"], spec["license"], spec, fingerprint(spec, code))
