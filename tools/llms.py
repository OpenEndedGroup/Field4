"""The one place Field registers LLMs, and says which registration each job uses.

A *registration* is a name for one way of reaching a model. Two kinds:

- a coding-agent CLI Field shells out to (`cli`: `claude`, `codex`, `pi`, or `field`, Field's own
  AI4 through `tools/field_repo_agent.py`), with an optional model, effort and extra arguments;
- an API endpoint AI4 talks to directly (`provider`: `openai`, `openrouter`, `anthropic`, or
  `local`, any OpenAI-compatible server), with a model, an effort and where its key comes from.

A *use* is one job Field gives a model: `agent`, `lander.fixer`, `docs.revise`, `routine.scout`,
`ai4.chat`, `ai4.box-names`, ... The catalog of uses, their parents and the registrations a fresh
machine starts with is `src/commonMain/resources/llms_catalog.json`, which the Field server reads too
(`afield.ai.models.LlmRegistry`). A use with no choice of its own inherits its parent's:
`routine.scout` -> `routines` -> `agent`; `ai4.box-names` -> `ai4.fast` -> `ai4.chat`.

This machine's registrations and choices are one file, `~/.afield/llms.json`
(`AFIELD_LLMS_FILE` names another), edited by this script and by Field's LLMs page
(`/llms.html`). The first read imports the settings that came before it (`~/.afield/agent`,
`ai-provider.txt`, `ai-models.properties`, the Routines page's runner and model per routine);
afterwards only this file is read.

For one run, `FIELD_LLM_<USE>=<registration>` overrides a use (`FIELD_LLM_LANDER_FIXER=codex`,
`FIELD_LLM_ROUTINE_SCOUT=pi`); `FIELD_AGENT=<registration>` is the old name for
`FIELD_LLM_AGENT`.

    uv run python tools/llms.py                       # every use, the registration it gets, and why
    uv run python tools/llms.py list                  # registrations
    uv run python tools/llms.py use lander.fixer codex
    uv run python tools/llms.py use routine.scout --clear
    uv run python tools/llms.py add pi-sol --cli pi --model openai/gpt-6.1-sol --effort high
    uv run python tools/llms.py add gpu --provider local --base-url http://gpu:8081/v1 --model qwen3.8-27b
    uv run python tools/llms.py set-key openai < key.txt
    uv run python tools/llms.py check pi-sol

Stdlib only, so any tool can import it and any Python can run it.
"""

from __future__ import annotations

import argparse
import contextlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Iterator

HERE = Path(__file__).resolve().parent.parent
CATALOG_FILE = HERE / "src" / "commonMain" / "resources" / "llms_catalog.json"
CONFIG_DIR = Path(os.environ.get("AFIELD_CONFIG_DIR") or Path.home() / ".afield").expanduser()
VERSION = 1
NAME = re.compile(r"^[a-z0-9][a-z0-9._-]{0,47}$")
ENV_NAME = re.compile(r"^[A-Za-z_][A-Za-z0-9_]{0,127}$")
MODEL = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._:/@\[\]-]{0,127}$")
CLIS = ("claude", "codex", "pi", "field")
PROVIDERS = ("openai", "openrouter", "anthropic", "local")
EFFORTS = ("off", "minimal", "low", "medium", "high", "xhigh", "max")
INSTALL_DIRS = (Path.home() / ".local" / "bin", Path.home() / ".claude" / "local", Path("/opt/homebrew/bin"),
                Path("/usr/local/bin"))
REPO_AGENT = HERE / "tools" / "field_repo_agent.py"
MIGRATIONS = ("agent", "ai4", "routines")


# ---------------------------------------------------------------------------------------------
# The catalog and the file


@contextlib.contextmanager
def isolated(folder: Path, env: dict | None = None) -> Iterator[Path]:
    """For tests: this module reads and writes *folder* in place of `~/.afield`, with no
    `FIELD_LLM_*` / `FIELD_AGENT` / `AFIELD_LLMS_FILE` from the caller's environment (plus *env*)."""
    global CONFIG_DIR
    saved_dir, saved_env = CONFIG_DIR, dict(os.environ)
    CONFIG_DIR = Path(folder)
    for name in [n for n in os.environ if n.startswith("FIELD_LLM_") or n in ("FIELD_AGENT", "AFIELD_LLMS_FILE")]:
        del os.environ[name]
    os.environ.update(env or {})
    try:
        yield CONFIG_DIR
    finally:
        CONFIG_DIR = saved_dir
        os.environ.clear()
        os.environ.update(saved_env)


def catalog() -> dict:
    return json.loads(CATALOG_FILE.read_text(encoding="utf-8"))


def registry_path() -> Path:
    override = os.environ.get("AFIELD_LLMS_FILE", "").strip()
    return Path(override).expanduser() if override else CONFIG_DIR / "llms.json"


def use_spec(use: str, cat: dict | None = None) -> dict | None:
    """The catalog's entry for *use*; `routine.<name>` matches `routine.*`."""
    cat = cat or catalog()
    for spec in cat["uses"]:
        if spec["use"] == use or (spec["use"].endswith(".*") and use.startswith(spec["use"][:-1])
                                  and NAME.match(use[len(spec["use"]) - 1:])):
            return spec
    return None


def use_chain(use: str, cat: dict | None = None) -> list[str]:
    """*use*, then its parent, then its parent's parent: where an unset use looks next."""
    cat = cat or catalog()
    chain = []
    spec = use_spec(use, cat)
    if spec is None:
        raise ValueError(f"{use!r} is not a use Field knows (tools/llms.py uses lists them)")
    current = use
    while spec is not None and current not in chain:
        chain.append(current)
        current = spec.get("parent", "")
        spec = use_spec(current, cat) if current else None
    return chain


def kind_of(registration: dict) -> str:
    return "cli" if registration.get("cli") else "api"


def env_name(use: str) -> str:
    return "FIELD_LLM_" + re.sub(r"[^A-Z0-9]+", "_", use.upper()).strip("_")


def _lock(path: Path):
    path.parent.mkdir(parents=True, exist_ok=True)
    handle = (path.parent / (path.name + ".lock")).open("a+b")
    try:
        import fcntl  # noqa: PLC0415
        fcntl.flock(handle, fcntl.LOCK_EX)
    except ImportError:  # Windows
        import msvcrt  # noqa: PLC0415
        msvcrt.locking(handle.fileno(), msvcrt.LK_LOCK, 1)
    return handle


@contextlib.contextmanager
def editing() -> Iterator[dict]:
    """The registry, locked for a change; written back when the block ends without an error."""
    path = registry_path()
    handle = _lock(path)
    try:
        data = _read(path)
        if data is None:
            data = _fresh()
        _migrate(data)
        yield data
        _write(path, data)
    finally:
        handle.close()


def load() -> dict:
    """This machine's registry, made (and the old settings imported) on the first read."""
    path = registry_path()
    data = _read(path)
    if data is not None and all(step in data.get("migrated", []) for step in MIGRATIONS):
        return data
    with editing() as data:
        pass
    return data


def _read(path: Path) -> dict | None:
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if not isinstance(data, dict):
        return None
    data.setdefault("version", VERSION)
    data["registrations"] = {k: v for k, v in (data.get("registrations") or {}).items()
                             if isinstance(v, dict) and NAME.match(k)}
    data["uses"] = {k: v for k, v in (data.get("uses") or {}).items() if isinstance(v, str)}
    data.setdefault("migrated", [])
    return data


def _write(path: Path, data: dict) -> None:
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(data, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    temporary.replace(path)


def _fresh() -> dict:
    cat = catalog()
    return {"version": VERSION, "registrations": {k: dict(v) for k, v in cat["seeds"].items()}, "uses": {},
            "migrated": []}


# ---------------------------------------------------------------------------------------------
# Importing what came before


def _read_word(path: Path) -> str:
    try:
        words = path.read_text(encoding="utf-8").split()
    except OSError:
        return ""
    return words[0].strip().lower() if words else ""


def _read_properties(path: Path) -> dict[str, str]:
    """A Java .properties file, as far as Field ever wrote one: `key=value`, `#` comments, `\\:` escapes."""
    props: dict[str, str] = {}
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError:
        return props
    for line in lines:
        line = line.strip()
        if not line or line[0] in "#!" or "=" not in line:
            continue
        key, _, value = line.partition("=")
        props[key.strip()] = re.sub(r"\\(.)", r"\1", value.strip())
    return props


def _normalize_provider(value: str) -> str:
    value = value.strip().lower()
    return {"router": "openrouter", "claude": "anthropic"}.get(value, value if value in PROVIDERS else "openai")


def _migrate(data: dict) -> None:
    done = data.setdefault("migrated", [])
    if "agent" not in done:
        _migrate_agent(data)
        done.append("agent")
    if "ai4" not in done:
        _migrate_ai4(data)
        done.append("ai4")
    if "routines" not in done:
        _migrate_routines(data)
        done.append("routines")
    for name, seed in catalog()["seeds"].items():
        # A seed the catalog gained later (pi did) appears; one the machine deleted stays deleted.
        if name not in data["registrations"] and name not in data.setdefault("removedSeeds", []):
            data["registrations"][name] = dict(seed)


def _migrate_agent(data: dict) -> None:
    word = _read_word(CONFIG_DIR / "agent")
    if word in CLIS:
        data["registrations"].setdefault(word, {"cli": word})
        data["uses"].setdefault("agent", word)


def _migrate_ai4(data: dict) -> None:
    provider_file = CONFIG_DIR / "ai-provider.txt"
    saved = _normalize_provider(_read_word(provider_file)) if provider_file.exists() else ""
    props = _read_properties(CONFIG_DIR / "ai-models.properties")
    defaults = catalog()["providerDefaults"]
    regs = data["registrations"]

    def setting(provider: str, name: str) -> str:
        scoped = props.get(f"{provider}.{name}", "").strip()
        # Settings saved before they were per provider belong to the provider saved beside them.
        return scoped or (props.get(name, "").strip() if provider == (saved or "openai") else "")

    configured = [p for p in PROVIDERS if p == saved or any(k.startswith(p + ".") for k in props)]
    for provider in configured:
        chat = setting(provider, "flagshipModel") or defaults.get(provider, {}).get("chat", "")
        if not chat:
            continue  # a local endpoint nobody chose a model for
        base = {"provider": provider}
        if provider == "local":
            base["baseUrl"] = props.get("local.baseUrl", "").strip() or catalog()["providers"]["local"]["baseUrl"]
            tokens = props.get("local.contextTokens", "").strip()
            if tokens.isdigit():
                base["contextTokens"] = int(tokens)
        if provider == "openrouter":
            url = (props.get("openrouter.baseUrl", "") or props.get("openRouterBaseUrl", "")).strip()
            if url:
                base["baseUrl"] = url.rstrip("/")
        if provider == "anthropic":
            url = props.get("anthropicBaseUrl", "").strip()
            if url:
                base["baseUrl"] = url.rstrip("/")
            profile = _read_word(CONFIG_DIR / "anthropic-profile.txt")
            if profile:
                base["key"] = [{"env": "ANTHROPIC_API_KEY"}, {"env": "ANTHROPIC_AUTH_TOKEN"}, {"ant": profile}]
        effort = setting(provider, "reasoningEffort").lower()
        names = {}
        for role, suffix in (("chat", ""), ("fast", "-fast"), ("fallback", "-fallback")):
            key = {"chat": "flagshipModel", "fast": "fastModel", "fallback": "fallbackModel"}[role]
            model = setting(provider, key) or defaults.get(provider, {}).get(role, "")
            if role != "chat" and (not model or model == chat):
                names[role] = provider
                continue
            name = provider + suffix
            regs[name] = {**base, "model": model, **({"effort": effort} if effort and role == "chat" else {})}
            names[role] = name
        if provider == saved:
            data["uses"].setdefault("ai4.chat", names["chat"])
            data["uses"].setdefault("ai4.fast", names["fast"])
            data["uses"].setdefault("ai4.fallback", names["fallback"])


def _migrate_routines(data: dict) -> None:
    try:
        config = json.loads((CONFIG_DIR / "routines" / "config.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return
    regs = data["registrations"]
    fallback_cli = data["uses"].get("agent", "claude")
    for routine, entry in sorted((config.get("routines") or {}).items()):
        if not isinstance(entry, dict) or not NAME.match(routine):
            continue
        cli = entry.get("runner") if entry.get("runner") in CLIS else ""
        model = str(entry.get("model") or "").strip()
        effort = str(entry.get("effort") or "").strip()
        if not (cli or model or effort):
            continue
        cli = cli or (regs.get(fallback_cli, {}).get("cli") or "claude")
        if cli == "field":
            model = effort = ""
        name = cli_registration(regs, cli, model, effort)
        data["uses"].setdefault(f"routine.{routine}", name)


def cli_registration(regs: dict, cli: str, model: str = "", effort: str = "") -> str:
    """The name of a registration that runs *cli* at *model* and *effort*, added if there is none."""
    for name, reg in sorted(regs.items(), key=lambda item: (item[0] != cli, item[0])):
        if reg.get("cli") == cli and reg.get("model", "") == model and reg.get("effort", "") == effort \
                and not reg.get("args"):
            return name
    # `claude-opus-5-5`, not `claude-claude-opus-5-5`; `codex-gpt-6.1-sol-high`; `pi-high`.
    head = model if model.lower().startswith(cli + "-") else "-".join(p for p in (cli, model) if p)
    name = "-".join(part for part in (head, effort) if part).lower()
    name = stem = re.sub(r"[^a-z0-9._-]+", "-", name)[:44].strip("-")
    counter = 2
    while name in regs:
        name, counter = f"{stem}-{counter}", counter + 1
    regs[name] = {"cli": cli, **({"model": model} if model else {}), **({"effort": effort} if effort else {})}
    return name


# ---------------------------------------------------------------------------------------------
# Which registration a use gets


@dataclass
class Resolved:
    use: str
    name: str
    registration: dict
    source: str
    problems: list[str] = field(default_factory=list)

    @property
    def kind(self) -> str:
        return kind_of(self.registration)

    @property
    def cli(self) -> str:
        return self.registration.get("cli", "")

    @property
    def provider(self) -> str:
        return self.registration.get("provider", "")

    @property
    def model(self) -> str:
        return self.registration.get("model", "")

    @property
    def effort(self) -> str:
        return self.registration.get("effort", "")

    def as_json(self) -> dict:
        return {"use": self.use, "registration": self.name, "kind": self.kind, "source": self.source,
                **{k: v for k, v in self.registration.items() if k != "key"},
                **({"problems": self.problems} if self.problems else {})}


def resolve(use: str, *, suggestion: str = "", data: dict | None = None, env: dict | None = None) -> Resolved:
    """The registration *use* gets, first match:

    1. `FIELD_LLM_<USE>`, then this file's choice, for *use* and each parent below the root;
    2. the root's `FIELD_LLM_<ROOT>` (or, for `agent`, `FIELD_AGENT`);
    3. *suggestion*, a registration (or CLI) the job itself recommends, such as a routine's `runner:`;
    4. this file's choice for the root;
    5. the catalog's default for *use*, else for its nearest parent that has one.

    A name that is not registered, or is the wrong kind for the use, is skipped and reported in
    `problems`.
    """
    data = data if data is not None else load()
    env = os.environ if env is None else env
    cat = catalog()
    chain = use_chain(use, cat)
    kind = use_spec(use, cat)["kind"]
    regs = data["registrations"]
    problems: list[str] = []

    def accept(name: str, where: str) -> Resolved | None:
        name = (name or "").strip()
        if not name:
            return None
        reg = regs.get(name)
        if reg is None:
            problems.append(f"{where} names {name!r}, which is not registered")
            return None
        if kind_of(reg) != kind:
            problems.append(f"{where} names {name!r}, a{'n API' if kind_of(reg) == 'api' else ' CLI'} registration; {use} needs a{'n API' if kind == 'api' else ' CLI'} one")
            return None
        return Resolved(use, name, dict(reg), where, problems)

    *inner, root = chain
    for level in inner:
        inherited = "" if level == use else f" (inherited from {level})"
        found = accept(env.get(env_name(level), ""), env_name(level) + inherited) \
            or accept(data["uses"].get(level, ""), f"llms.json: {level}{inherited}")
        if found:
            return found
    inherited = "" if root == use else f" (inherited from {root})"
    root_env, where = env.get(env_name(root), ""), env_name(root)
    if not root_env.strip() and root == "agent":
        root_env, where = env.get("FIELD_AGENT", ""), "FIELD_AGENT"  # its name before llms.json
    found = accept(root_env.strip().lower(), where + inherited)
    if found:
        return found
    if suggestion:
        found = accept(suggestion, f"suggested by {use}") or (
            accept(cli_name(regs, suggestion), f"suggested by {use}") if suggestion in CLIS else None)
        if found:
            return found
    found = accept(data["uses"].get(root, ""), f"llms.json: {root}{inherited}")
    if found:
        return found
    # Nothing chosen anywhere up the chain: the catalog's default for the nearest level that has one
    # (ai4.fast has its own, so a fresh machine's small jobs do not run on the flagship).
    for level in chain:
        found = accept(cat["defaults"].get(level, ""), "default" + ("" if level == use else f" (inherited from {level})"))
        if found:
            return found
    raise LookupError(f"no {kind.upper()} registration for {use}: " + "; ".join(problems or ["none chosen"]))


def cli_name(regs: dict, cli: str) -> str:
    """The plainest registration of *cli*: the one named for it, else the first without a model."""
    if regs.get(cli, {}).get("cli") == cli:
        return cli
    for name, reg in sorted(regs.items()):
        if reg.get("cli") == cli and not reg.get("model"):
            return name
    return ""


# ---------------------------------------------------------------------------------------------
# Running a CLI registration


def find_executable(name: str) -> str | None:
    """*name* on PATH, or in the usual install places: a process started by launchd or the Dock has a
    PATH without ~/.local/bin (claude), /opt/homebrew/bin (codex) or nvm's bin (pi)."""
    nvm = sorted((Path.home() / ".nvm" / "versions" / "node").glob("*/bin"), reverse=True)
    for candidate in (shutil.which(name), *(str(d / name) for d in (*INSTALL_DIRS, *nvm))):
        if candidate and Path(candidate).is_file() and os.access(candidate, os.X_OK):
            return candidate
    return None


def _effort_for(cli: str, effort: str) -> str:
    if not effort:
        return ""
    allowed = catalog()["clis"].get(cli, {}).get("efforts", [])
    if effort in allowed:
        return effort
    if effort == "max" and "xhigh" in allowed:
        return "xhigh"
    return ""


def model_args(registration: dict) -> list[str]:
    """The flags that give a CLI run this registration's model and effort, for a caller that builds
    the rest of its own command (and its extra arguments, `args`)."""
    cli, model = registration.get("cli", ""), registration.get("model", "")
    effort = _effort_for(cli, registration.get("effort", ""))
    extra = [str(a) for a in registration.get("args", [])]
    if cli == "claude":
        return [*(["--model", model] if model else []), *(["--effort", effort] if effort else []), *extra]
    if cli == "codex":
        return [*(["--model", model] if model else []),
                *(["-c", f"model_reasoning_effort={effort}"] if effort else []), *extra]
    if cli == "pi":
        return [*(["--model", model] if model else []), *(["--thinking", effort] if effort else []), *extra]
    if cli == "field":
        return [*(["--model", model] if model else []), *extra]
    return extra


PI_READ_ONLY_TOOLS = "read,grep,find,ls"


def headless_argv(registration: dict | Resolved, *, edits: bool = False, session_id: str | None = None,
                  claude_tools: str = "Bash Read Edit Write Grep Glob",
                  claude_permission: str = "acceptEdits") -> list[str] | None:
    """A one-shot, non-interactive run that reads its prompt on stdin and prints its answer, or None
    if the CLI is not installed. With [edits] it may edit files and run commands in its working
    directory without asking: there is nobody to ask. With [session_id] the run keeps a session
    under that id, so it can be resumed (claude, pi); codex keeps its own and prints the id.

    For claude with [edits], [claude_permission] `acceptEdits` limits the run to [claude_tools];
    `auto` gives it every tool under the user's own auto-mode rules (`~/.claude/settings.json`),
    which is how an interactive session on this machine runs."""
    reg = registration.registration if isinstance(registration, Resolved) else registration
    cli = reg.get("cli", "")
    if cli == "field":
        # AI4 in a running (or backdoor-started) Field; it reads the prompt on stdin like the others.
        # Confined to the cwd: it reads everything there and, with [edits], writes everything but .git
        # and may run the fixer's named commands (RepoCommandTools.kt).
        return [sys.executable, str(REPO_AGENT), "--root", ".", *model_args(reg),
                *(["--write", "**", "--run", "fixer"] if edits else [])]
    exe = find_executable(cli) if cli else None
    if exe is None:
        return None
    if cli == "codex":
        # `-` reads the prompt from stdin. The fixer runs Gradle, which writes outside the worktree
        # (its user home, the Kotlin daemon), so it gets what Claude's unrestricted Bash gets.
        sandbox = "danger-full-access" if edits else "read-only"
        return [exe, "exec", "--sandbox", sandbox, "--skip-git-repo-check", *model_args(reg), "-"]
    if cli == "pi":
        # pi asks no permissions: with edits it has its default tools (read, bash, edit, write);
        # without, only the ones that read.
        return [exe, "-p", *(["--session-id", session_id] if session_id else ["--no-session"]),
                *([] if edits else ["--tools", PI_READ_ONLY_TOOLS]), *model_args(reg)]
    argv = [exe, "-p", "--output-format", "text"]
    if edits:
        argv += (["--permission-mode", "auto"] if claude_permission == "auto"
                 else ["--permission-mode", "acceptEdits", "--allowedTools", claude_tools])
    if session_id:
        argv += ["--session-id", session_id]
    return argv + model_args(reg)


def interactive_argv(registration: dict | Resolved, prompt: str = "") -> list[str] | None:
    """An interactive session in a terminal, opening with *prompt* if one is given."""
    reg = registration.registration if isinstance(registration, Resolved) else registration
    cli = reg.get("cli", "")
    if cli not in ("claude", "codex", "pi"):
        return None
    exe = find_executable(cli)
    return None if exe is None else [exe, *model_args(reg), *([prompt] if prompt else [])]


def describe(registration: dict | Resolved, name: str = "") -> str:
    """How a tool says who it asked: `claude -p`, `codex exec · gpt-6.1-sol`, `pi · openai/gpt-6.1-sol`."""
    if isinstance(registration, Resolved):
        name, reg = registration.name, registration.registration
    else:
        reg = registration
    head = {"claude": "claude -p", "codex": "codex exec", "pi": "pi", "field": "Field AI4"}.get(
        reg.get("cli", ""), reg.get("provider", "?"))
    detail = " · ".join(x for x in (reg.get("model", ""), reg.get("effort", "")) if x)
    label = head + (f" · {detail}" if detail else "")
    return label if not name or name == reg.get("cli") else f"{name} ({label})"


# ---------------------------------------------------------------------------------------------
# An API registration's key


def key_sources(registration: dict) -> list[dict]:
    if "key" in registration:
        return [s for s in registration["key"] if isinstance(s, dict)]
    return catalog()["providers"].get(registration.get("provider", ""), {}).get("key", [])


def read_key(registration: dict, *, run_commands: bool = True) -> tuple[str, str] | None:
    """(key, where it came from), or None. A local endpoint may need none."""
    for source in key_sources(registration):
        if "env" in source and os.environ.get(source["env"], "").strip():
            return os.environ[source["env"]].strip(), source["env"]
        if "file" in source:
            path = expand(source["file"])
            with contextlib.suppress(OSError):
                text = path.read_text(encoding="utf-8").strip()
                if text:
                    return text, _home_relative(path)
        if not run_commands and "ant" in source and find_executable("ant"):
            return "", "ant auth login" + (f" --profile {source['ant']}" if source["ant"] else "")
        if run_commands and ("command" in source or "ant" in source):
            argv = source.get("command") or ["ant", "auth", "print-credentials", "--access-token",
                                              *(["--profile", source["ant"]] if source.get("ant") else [])]
            exe = find_executable(argv[0])
            if exe is None:
                continue
            with contextlib.suppress(OSError, subprocess.SubprocessError):
                done = subprocess.run([exe, *argv[1:]], capture_output=True, text=True, timeout=30)
                if done.returncode == 0 and done.stdout.strip():
                    return done.stdout.strip().splitlines()[-1].strip(), " ".join(argv)
    return None


def _home_relative(path: Path) -> str:
    """*path* as people write it, `~/...` under the home folder, so a page or log never spells out whose."""
    try:
        return "~/" + str(Path(path).resolve().relative_to(Path.home().resolve()))
    except ValueError:
        return str(path)


def expand(path: str) -> Path:
    """A key file's path: `~/.afield/...` is this registry's folder (`AFIELD_CONFIG_DIR` moves it)."""
    if path.startswith("~/.afield/"):
        return CONFIG_DIR / path[len("~/.afield/"):]
    return Path(path).expanduser()


def base_url(registration: dict) -> str:
    return (registration.get("baseUrl") or catalog()["providers"].get(registration.get("provider", ""), {})
            .get("baseUrl", "")).rstrip("/")


def key_file_for(name: str) -> Path:
    return CONFIG_DIR / "keys" / f"{name}.txt"


# ---------------------------------------------------------------------------------------------
# Checking a registration works


def check(name: str, *, data: dict | None = None, deep: bool = False) -> dict:
    """Whether *name* can run: the CLI is installed and signed in, or the endpoint answers with the
    key it would send. `deep` runs a one-line prompt through a CLI, since `claude auth status` says
    "logged in" for any token string."""
    data = data or load()
    reg = data["registrations"].get(name)
    if reg is None:
        return {"registration": name, "ok": False, "detail": "not registered"}
    out: dict[str, Any] = {"registration": name, "kind": kind_of(reg)}
    if kind_of(reg) == "cli":
        cli = reg["cli"]
        if cli == "field":
            chat = resolve("ai4.chat", data=data)
            inner = check(chat.name, data=data)
            return {**out, "ok": inner["ok"], "detail": f"runs on {chat.name} (AI4 chat): {inner['detail']}"}
        exe = find_executable(cli)
        if exe is None:
            return {**out, "ok": False, "detail": f"{cli} is not installed"}
        out["executable"] = exe
        status = {"claude": [exe, "auth", "status"], "codex": [exe, "login", "status"],
                  "pi": [exe, "auth", "check", *(["--model", reg["model"]] if reg.get("model") else
                                                 ["--provider", _pi_default_provider()])]}[cli]
        try:
            done = subprocess.run(status, capture_output=True, text=True, timeout=60, stdin=subprocess.DEVNULL)
            text = (done.stdout + done.stderr).strip()
            out.update(ok=done.returncode == 0, detail=text.splitlines()[-1] if text else f"exit {done.returncode}")
            if cli == "claude":
                # `claude auth status` answers in JSON, and exits 0 signed in or not.
                with contextlib.suppress(ValueError, AttributeError):
                    status_json = json.loads(done.stdout)
                    method = status_json.get("authMethod") or "?"
                    out.update(ok=bool(status_json.get("loggedIn")),
                               detail=f"signed in ({method})" if status_json.get("loggedIn") else "not signed in: run claude and /login, or claude setup-token")
        except (OSError, subprocess.SubprocessError) as exc:
            return {**out, "ok": False, "detail": str(exc)}
        if deep and out["ok"]:
            argv = headless_argv(reg)
            started = time.monotonic()
            try:
                done = subprocess.run(argv, input="Reply with exactly: PONG", capture_output=True, text=True,
                                      timeout=300, cwd=str(HERE))
                ok = "PONG" in done.stdout
                out.update(ok=ok, detail=f"answered in {time.monotonic() - started:.0f} s" if ok else
                           ((done.stdout + done.stderr).strip().splitlines() or [f"exit {done.returncode}"])[-1])
            except (OSError, subprocess.SubprocessError) as exc:
                out.update(ok=False, detail=str(exc))
        return out
    key = read_key(reg)
    provider = reg.get("provider", "")
    out.update(baseUrl=base_url(reg), keySource=key[1] if key else "")
    if key is None and provider != "local":
        return {**out, "ok": False, "detail": "no key: " + ", ".join(_describe_source(s) for s in key_sources(reg))}
    url = base_url(reg) + ("/v1/models" if provider == "anthropic" else "/models")
    request = urllib.request.Request(url, headers={"Accept": "application/json"})
    if key:
        if provider == "anthropic":
            request.add_header("anthropic-version", "2023-06-01")
            if key[1].startswith("ant ") or key[1] == "ANTHROPIC_AUTH_TOKEN":
                request.add_header("Authorization", f"Bearer {key[0]}")
                request.add_header("anthropic-beta", "oauth-2025-04-20")
            else:
                request.add_header("x-api-key", key[0])
        else:
            request.add_header("Authorization", f"Bearer {key[0]}")
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            models = [m.get("id", "") for m in json.loads(response.read().decode()).get("data", [])]
    except urllib.error.HTTPError as exc:
        return {**out, "ok": False, "detail": f"{url} answered HTTP {exc.code}"}
    except (OSError, ValueError) as exc:
        return {**out, "ok": False, "detail": f"{url}: {exc}"}
    model = reg.get("model", "")
    listed = not model or model in models or provider in ("openrouter",)
    return {**out, "ok": listed, "models": models[:200],
            "detail": f"{len(models)} models listed" + ("" if listed else f"; {model!r} is not one of them")}


def _pi_default_provider() -> str:
    with contextlib.suppress(OSError, ValueError):
        return json.loads((Path.home() / ".pi" / "agent" / "settings.json").read_text()).get("defaultProvider") or "openai"
    return "openai"


def _describe_source(source: dict) -> str:
    if "env" in source:
        return f"${source['env']}"
    if "file" in source:
        return source["file"]
    if "ant" in source:
        return "ant auth login" + (f" --profile {source['ant']}" if source["ant"] else "")
    return " ".join(source.get("command", []))


# ---------------------------------------------------------------------------------------------
# The whole picture, for the page and `tools/llms.py`


def state(data: dict | None = None, *, routines: list[dict] | None = None) -> dict:
    """Everything the LLMs page shows: registrations (keys described, never shown), every use with the
    registration it resolves to and why, and the catalog's CLIs and providers. *routines* adds a
    `routine.<name>` row for each (`{"name", "title", "runner"}`)."""
    data = data or load()
    cat = catalog()
    regs = {}
    for name, reg in sorted(data["registrations"].items()):
        entry = {k: v for k, v in reg.items() if k != "key"}
        entry["kind"] = kind_of(reg)
        if entry["kind"] == "api":
            found = read_key(reg, run_commands=False)
            entry["keySources"] = [_describe_source(s) for s in key_sources(reg)]
            entry["keyFound"] = found[1] if found else ""
            entry["baseUrl"] = base_url(reg)
        entry["usedBy"] = sorted(u for u, n in data["uses"].items() if n == name)
        regs[name] = entry
    uses = []
    rows = [spec for spec in cat["uses"] if not spec["use"].endswith(".*")]
    for routine in routines or []:
        rows.append({"use": f"routine.{routine['name']}", "kind": "cli", "parent": "routines",
                     "title": routine.get("title") or routine["name"], "summary": routine.get("summary", ""),
                     "suggestion": routine.get("runner", "")})
    for spec in rows:
        row = {k: spec[k] for k in ("use", "kind", "title", "summary") if k in spec}
        row["parent"] = spec.get("parent", "")
        row["chosen"] = data["uses"].get(spec["use"], "")
        row["env"] = env_name(spec["use"])
        try:
            resolved = resolve(spec["use"], suggestion=spec.get("suggestion", ""), data=data)
            row.update(registration=resolved.name, source=resolved.source, describe=describe(resolved))
            if resolved.problems:
                row["problems"] = resolved.problems
        except LookupError as exc:
            row.update(registration="", source="", problems=[str(exc)])
        uses.append(row)
    return {"file": _home_relative(registry_path()), "registrations": regs, "uses": uses, "clis": cat["clis"],
            "providers": {k: {"title": v["title"], "baseUrl": v["baseUrl"], "efforts": v["efforts"],
                              "keySources": [_describe_source(s) for s in v["key"]]}
                          for k, v in cat["providers"].items()}}


def _routine_rows() -> list[dict]:
    rows = []
    for path in sorted((HERE / "routines").glob("*/ROUTINE.md")):
        meta = {}
        text = path.read_text(encoding="utf-8")
        if text.startswith("---"):
            for line in text.split("---", 2)[1].splitlines():
                key, _, value = line.partition(":")
                meta[key.strip()] = value.strip()
        if meta.get("kind") == "agent" and NAME.match(path.parent.name):
            rows.append({"name": path.parent.name, "title": meta.get("title", ""), "summary": meta.get("summary", ""),
                         "runner": meta.get("runner", "")})
    return rows


# ---------------------------------------------------------------------------------------------
# Changing it


def set_use(use: str, name: str) -> dict:
    """Give *use* the registration *name*; an empty *name* clears it back to inheriting."""
    spec = use_spec(use)
    if spec is None or spec["use"].endswith(".*") and use == spec["use"]:
        raise SystemExit(f"{use!r} is not a use (tools/llms.py uses lists them)")
    with editing() as data:
        if not name:
            data["uses"].pop(use, None)
            return data
        reg = data["registrations"].get(name)
        if reg is None:
            raise SystemExit(f"{name!r} is not registered (tools/llms.py list)")
        if kind_of(reg) != spec["kind"]:
            raise SystemExit(f"{use} needs a{'n API' if spec['kind'] == 'api' else ' CLI'} registration; {name} is not one")
        data["uses"][use] = name
    return data


def add(name: str, fields: dict, *, replace: bool = False) -> dict:
    """Register *name*, or with *replace* change it. *fields* holds `cli` or `provider` and the rest."""
    if not NAME.match(name):
        raise SystemExit(f"{name!r}: a registration name is lower-case letters, digits, '.', '_' and '-'")
    reg = validate(fields)
    with editing() as data:
        if name in data["registrations"] and not replace:
            raise SystemExit(f"{name} is already registered; --replace changes it")
        old = data["registrations"].get(name)
        if old is not None and kind_of(old) != kind_of(reg) and any(n == name for n in data["uses"].values()):
            raise SystemExit(f"{name} is in use as a{'n API' if kind_of(old) == 'api' else ' CLI'} registration; "
                             "give the new one another name")
        data["registrations"][name] = reg
    return data


def validate(fields: dict) -> dict:
    reg = {k: v for k, v in fields.items() if v not in (None, "", [])}
    cli, provider = reg.get("cli", ""), reg.get("provider", "")
    if bool(cli) == bool(provider):
        raise SystemExit("a registration is a CLI (--cli) or an API endpoint (--provider), one of the two")
    if cli and cli not in CLIS:
        raise SystemExit(f"--cli is one of {', '.join(CLIS)}")
    if provider and provider not in PROVIDERS:
        raise SystemExit(f"--provider is one of {', '.join(PROVIDERS)}")
    if provider == "local" and not reg.get("model"):
        raise SystemExit("an OpenAI-compatible endpoint needs --model: the id it serves")
    if reg.get("model") and not MODEL.match(reg["model"]):
        raise SystemExit(f"{reg['model']!r} is not a model name")
    if reg.get("effort") and reg["effort"] not in EFFORTS:
        raise SystemExit(f"effort is one of {', '.join(EFFORTS)}")
    if reg.get("baseUrl"):
        if not re.match(r"^https?://[^\s/?#@]+(/[^\s?#]*)?$", reg["baseUrl"]):
            raise SystemExit(f"{reg['baseUrl']!r}: an http:// or https:// base URL, such as http://gpu-host:8081/v1")
        reg["baseUrl"] = reg["baseUrl"].rstrip("/")
        if provider == "local" and not re.search(r"https?://[^/]+/.+", reg["baseUrl"]):
            reg["baseUrl"] += "/v1"
    if cli and any(k in reg for k in ("baseUrl", "key", "contextTokens")):
        raise SystemExit("a CLI registration has no base URL, key or context size: the CLI signs itself in")
    if "args" in reg and not (isinstance(reg["args"], list) and all(isinstance(a, str) for a in reg["args"])):
        raise SystemExit("args is a list of strings")
    if "key" in reg:
        for source in reg["key"]:
            if not (isinstance(source, dict) and len(source) == 1 and next(iter(source)) in ("env", "file", "command", "ant")):
                raise SystemExit(f"{source!r}: a key source is {{env|file|command|ant: ...}}")
            # A pasted key in the variable field would be written into llms.json and shown on the page.
            if "env" in source and not ENV_NAME.match(str(source["env"])):
                raise SystemExit("a key variable is the name of an environment variable, such as OPENROUTER_API_KEY; "
                                 "to use a key itself, register first and save it on the registration's card")
    if "contextTokens" in reg:
        reg["contextTokens"] = int(reg["contextTokens"])
    return reg


def remove(name: str) -> dict:
    with editing() as data:
        if name not in data["registrations"]:
            raise SystemExit(f"{name!r} is not registered")
        del data["registrations"][name]
        for use in [u for u, n in data["uses"].items() if n == name]:
            del data["uses"][use]
        if name in catalog()["seeds"]:
            data.setdefault("removedSeeds", []).append(name)
    return data


def set_key(name: str, key: str) -> dict:
    """Save *key* for the API registration *name* in `~/.afield/keys/<name>.txt` (readable only by
    you), and make that file the registration's first key source."""
    key = key.strip()
    if not key or any(c.isspace() for c in key):
        raise SystemExit("the key is blank or has spaces in it")
    with editing() as data:
        reg = data["registrations"].get(name)
        if reg is None or kind_of(reg) != "api":
            raise SystemExit(f"{name!r} is not an API registration")
        path = key_file_for(name)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.touch(mode=0o600, exist_ok=True)
        path.chmod(0o600)
        path.write_text(key + "\n", encoding="utf-8")
        source = {"file": "~/.afield/keys/" + path.name if CONFIG_DIR == Path.home() / ".afield" else str(path)}
        reg["key"] = [source, *[s for s in key_sources(reg) if s != source]]
    return data


# ---------------------------------------------------------------------------------------------
# Command line


def _print_uses(st: dict) -> None:
    width = max(len(row["use"]) for row in st["uses"])
    for row in st["uses"]:
        name = row.get("registration") or "-"
        print(f"{row['use']:<{width}}  {name:<18} {row.get('source', '')}")
        for problem in row.get("problems", []):
            print(f"{'':<{width}}  ! {problem}")


def _print_registrations(st: dict) -> None:
    for name, reg in st["registrations"].items():
        what = describe(reg)
        extra = ""
        if reg["kind"] == "api":
            extra = f"  {reg['baseUrl']}  key: {reg['keyFound'] or 'none found (' + ', '.join(reg['keySources']) + ')'}"
        print(f"{name:<20} {what}{extra}")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0], formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--json", action="store_true")
    sub = parser.add_subparsers(dest="command")
    sub.add_parser("uses", help="every use, the registration it gets, and why (the default)")
    sub.add_parser("list", help="registrations")
    sub.add_parser("state", help="everything, as JSON, for the LLMs page")
    sub.add_parser("migrate", help="import the old settings (done on the first read anyway)")
    p = sub.add_parser("which", help="the registration one use gets")
    p.add_argument("use")
    p.add_argument("--suggestion", default="")
    p = sub.add_parser("use", help="give a use a registration, or --clear it to inherit")
    p.add_argument("use")
    p.add_argument("registration", nargs="?", default="")
    p.add_argument("--clear", action="store_true")
    for verb in ("add", "change"):
        p = sub.add_parser(verb, help="register an LLM" if verb == "add" else "change a registration")
        p.add_argument("name")
        p.add_argument("--cli", choices=CLIS)
        p.add_argument("--provider", choices=PROVIDERS)
        p.add_argument("--model", default="")
        p.add_argument("--effort", default="", choices=("",) + EFFORTS)
        p.add_argument("--base-url", default="")
        p.add_argument("--context-tokens", type=int)
        p.add_argument("--key-env", action="append", default=[], help="an environment variable holding the key")
        p.add_argument("--key-file", action="append", default=[], help="a file holding the key")
        p.add_argument("--key-command", action="append", default=[], help="a command that prints the key")
        p.add_argument("--ant-profile", help="authenticate through `ant auth login` (\"\" for its default profile)")
        p.add_argument("--arg", action="append", default=[], help="an extra argument for the CLI (repeatable)")
        p.add_argument("--note", default="")
        p.add_argument("--from-json", action="store_true", help="read the registration's fields as JSON on stdin")
    p = sub.add_parser("remove", help="unregister; uses that named it inherit again")
    p.add_argument("name")
    p = sub.add_parser("set-key", help="save an API key (read on stdin) for a registration")
    p.add_argument("name")
    p = sub.add_parser("check", help="whether a registration can run")
    p.add_argument("name")
    p.add_argument("--deep", action="store_true", help="send a CLI a one-line prompt")
    args = parser.parse_args(argv)
    command = args.command or "uses"

    if command in ("add", "change"):
        if args.from_json:
            fields = json.loads(sys.stdin.read())
        else:
            key = ([{"env": e} for e in args.key_env] + [{"file": f} for f in args.key_file]
                   + [{"command": c.split()} for c in args.key_command]
                   + ([{"ant": args.ant_profile}] if args.ant_profile is not None else []))
            fields = {"cli": args.cli, "provider": args.provider, "model": args.model, "effort": args.effort,
                      "baseUrl": args.base_url, "contextTokens": args.context_tokens, "key": key,
                      "args": args.arg, "note": args.note}
        if command == "change":
            current = load()["registrations"].get(args.name) or {}
            if args.from_json:
                # The page never sees a registration's key sources (it is shown what they found), so a
                # change from it keeps them unless it sends new ones.
                fields = {**({"key": current["key"]} if "key" in current else {}), **fields}
            else:
                fields = {**current, **{k: v for k, v in fields.items() if v not in (None, "", [])}}
        add(args.name, fields, replace=command == "change")
    elif command == "use":
        set_use(args.use, "" if args.clear else args.registration)
    elif command == "remove":
        remove(args.name)
    elif command == "set-key":
        set_key(args.name, sys.stdin.read())
    elif command == "migrate":
        load()

    if command == "which":
        resolved = resolve(args.use, suggestion=args.suggestion)
        if args.json:
            print(json.dumps(resolved.as_json(), indent=2))
        else:
            print(f"{resolved.use}: {describe(resolved)}  [{resolved.source}]")
            for problem in resolved.problems:
                print(f"  ! {problem}")
        return 0
    if command == "check":
        result = check(args.name, deep=args.deep)
        print(json.dumps(result, indent=2) if args.json else f"{args.name}: {'ok' if result['ok'] else 'NOT OK'} — {result['detail']}")
        return 0 if result["ok"] else 1
    st = state(routines=_routine_rows())
    if args.json or command == "state":
        print(json.dumps(st, indent=2))
    elif command == "list":
        _print_registrations(st)
    else:
        _print_uses(st)
    return 0


if __name__ == "__main__":
    sys.exit(main())
