"""Which coding agent a Field tool hands work to, for one *use* (`lander.fixer`, `lander.ask`,
`docs.revise`, `handoff`, `routine.<name>`, ...; `agent` when nothing more specific applies).

The choice lives in the LLM registry (`tools/llms.py`, `~/.afield/llms.json`, Field's LLMs page):
a use names a CLI registration — `claude` (Claude Code), `codex` (Codex CLI), `pi` (Pi), or `field`
(Field's own AI4, through `tools/field_repo_agent.py`: repo tools confined to the working directory,
no shell; with edits, a bounded allow-list of named commands to reproduce and confirm a fix) — with
its model, effort and extra arguments. `FIELD_LLM_<USE>` overrides one use for a run, and
`FIELD_AGENT` the root `agent`.

This module keeps the small interface the tools grew up with. Stdlib only, so any tool can import it.
"""

from __future__ import annotations

import sys
from pathlib import Path

# Imported both as `field_agent` (beside it on sys.path) and as `tools.field_agent` (refactor_pass).
if str(Path(__file__).resolve().parent) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parent))
import llms  # noqa: E402

AGENTS = llms.CLIS


def find_executable(name: str) -> str | None:
    """`llms.find_executable`, looked up at call time so a test that patches it there patches this."""
    return llms.find_executable(name)


def resolved(use: str = "agent", *, suggestion: str = "") -> llms.Resolved:
    return llms.resolve(use, suggestion=suggestion)


def configured_agent(use: str = "agent") -> str:
    """The CLI (`claude`, `codex`, `pi`, `field`) *use* runs."""
    return resolved(use).cli


def registration(agent: str | None = None, use: str = "agent") -> dict:
    """*agent* as a registration: a registered name, a bare CLI name (its plainest registration), or,
    with None, whatever *use* resolves to."""
    if not agent:
        return resolved(use).registration
    regs = llms.load()["registrations"]
    if agent in regs and llms.kind_of(regs[agent]) == "cli":
        return regs[agent]
    if agent in llms.CLIS:
        return regs.get(llms.cli_name(regs, agent)) or {"cli": agent}
    raise ValueError(f"{agent!r} is not a CLI registration (tools/llms.py list)")


def headless_argv(agent: str | None = None, *, edits: bool = False, use: str = "agent") -> list[str] | None:
    """A one-shot, non-interactive run that reads its prompt on stdin and prints its answer, or None if
    the agent is not installed; see `llms.headless_argv`."""
    return llms.headless_argv(registration(agent, use), edits=edits)


def describe(agent: str | None = None, use: str = "agent") -> str:
    """`claude -p`, `codex exec · gpt-6.1-sol`, `pi · openai/gpt-6.1-sol`: how the tools say who they asked."""
    if agent:
        return llms.describe(registration(agent, use))
    return llms.describe(resolved(use))
