#!/usr/bin/env python3
"""Field's scheduled routines: list them, show how each last went, and adopt them into a scheduler.

A routine is a folder `routines/<name>/` holding a `ROUTINE.md`: a frontmatter block saying what it
is, when to run it and what it needs, then the instructions a run follows. Agent routines (the
nightly self-improvement loop, nightly CI, the weekly What's New) are followed by a coding agent;
command routines (the feel benchmark, the worktree reaper) are a script a scheduler can run with no
agent at all. The format is described in `routines/README.md`.

Field can dispatch its own routines from a single scheduler tick. External integrations are also
available:

  prompt    a paste-able request for any agent with a scheduling tool (Claude Code's scheduled
            tasks, Codex, ...): "create a task at this time whose prompt is ..."
  launchd   a macOS LaunchAgent that runs `tools/routines.py run <name>` (`--apply` installs it)
  cron      the crontab line that does the same

`run <name>` is what launchd and cron call: a command routine runs its command, an agent routine is
handed to the configured agent (`tools/field_agent.py`) as a one-shot unattended session. Each run's
output is kept in `~/.afield/routines/<name>/`, which `status` reads alongside each routine's own
reports (journal branches, report files, commits on main).

Stdlib only, so the Field server can run it with any Python (`/routines.html`).

    python3 tools/routines.py list
    python3 tools/routines.py status [--json]
    python3 tools/routines.py install <name> --harness prompt|launchd|cron [--apply] [--json]
    python3 tools/routines.py run <name> [--dry-run] [--runner R] [--model M] [--effort E]
    python3 tools/routines.py check

Field's own scheduler keeps this machine's choices in `~/.afield/routines/config.json`: which
routines it dispatches, a schedule that replaces the suggested one, the runner, model and effort,
and a standing note added to every run's prompt. `/routines.html` edits it through:

    python3 tools/routines.py configure <name> [--enabled yes|no] [--schedule CRON] [--runner R] ...
    python3 tools/routines.py detail <name> --json      # prompt, definition, runs, mailbox
    python3 tools/routines.py start <name> | stop <name>
    python3 tools/routines.py mail inbox|post|reply|list|archive <name> ...
    python3 tools/routines.py propose-edit <name> --file ROUTINE.md < new-text
"""

from __future__ import annotations

import argparse
import datetime as dt
import glob
import json
import math
import os
import plistlib
import re
import shlex
import shutil
import signal
import subprocess
import sys
import time
import uuid
from contextlib import contextmanager
from zoneinfo import ZoneInfo

from verification_resources import KeepAwake, lock_file
from dataclasses import dataclass, field
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
HERE = TOOLS.parent
RUN_LOGS = Path.home() / ".afield" / "routines"
LAUNCH_AGENTS = Path.home() / "Library" / "LaunchAgents"
CLAUDE_TASKS = Path.home() / ".claude" / "scheduled-tasks"
LABEL_PREFIX = "com.field4.routine."
SCHEDULER_LABEL = "com.field4.scheduler"
NAME = re.compile(r"^[a-z][a-z0-9-]{1,40}$")
HARNESSES = ("prompt", "launchd", "cron")
KINDS = ("agent", "command")
REQUIRED = ("name", "title", "summary", "kind", "schedule", "runtime-hours", "needs", "cost", "reports")
KNOWN = set(REQUIRED) | {"command", "disk-gib", "quiet", "journal", "verdict", "status-command",
                         "runner", "claude-model", "codex-model", "pi-model", "effort", "lands",
                         "branches"}
RUNNERS = ("claude", "codex", "pi", "field")
EFFORTS = ("low", "medium", "high", "xhigh", "max")
MODEL = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._:/@\[\]-]{0,127}$")
MESSAGE_ID = re.compile(r"^\d{8}-\d{6}-\d{6}-(routine|marc|lander)$")
# Who writes to a routine. Marc and the lander (tools/land.py, telling a routine its branch bounced)
# write *to* it: their messages wait `unread` for the next run's `mail inbox`.
SENDERS = ("routine", "marc", "lander")
INBOUND = ("marc", "lander")
RECENT = 7
HISTORY = 30
LOG_DAYS = 30


# ---------------------------------------------------------------------------------------------
# Reading routines


@dataclass
class Routine:
    name: str
    folder: Path
    meta: dict[str, str]
    body: str
    errors: list[str] = field(default_factory=list)

    def get(self, key: str, default: str = "") -> str:
        return self.meta.get(key, default)

    @property
    def kind(self) -> str:
        return self.get("kind")

    @property
    def runtime_hours(self) -> float:
        try:
            return float(self.get("runtime-hours", "0"))
        except ValueError:
            return 0.0


def parse_routine(path: Path) -> Routine:
    """`---` frontmatter of flat `key: value` lines, then Markdown. Values are kept as strings;
    a regex value is taken literally, so nothing in it needs quoting."""
    return parse_routine_text(path.parent.name, path.parent, path.read_text(encoding="utf-8"))


def parse_routine_text(name: str, folder: Path, text: str) -> Routine:
    """`parse_routine` on text read some other way, such as main's copy through `git show`."""
    routine = Routine(name, folder, {}, text)
    lines = text.splitlines()
    if not lines or lines[0].strip() != "---":
        routine.errors.append("no frontmatter (the file must begin with ---)")
        return routine
    try:
        end = next(i for i in range(1, len(lines)) if lines[i].strip() == "---")
    except StopIteration:
        routine.errors.append("frontmatter is not closed with ---")
        return routine
    for number, line in enumerate(lines[1:end], start=2):
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        key, sep, value = line.partition(":")
        if not sep:
            routine.errors.append(f"line {number}: not `key: value`")
            continue
        routine.meta[key.strip()] = value.strip()
    routine.body = "\n".join(lines[end + 1:]).lstrip("\n")
    return routine


def discover(repo: Path = HERE) -> list[Routine]:
    return [parse_routine(p) for p in sorted((repo / "routines").glob("*/ROUTINE.md"))]


def branch_owner(branch: str, routines: list[Routine]) -> str | None:
    """The routine whose `branches` regex matches the start of *branch*, so a bounce can be told to
    it even when someone else enqueued the branch (a `lands: no` routine's, landed after review)."""
    for routine in routines:
        try:
            if routine.get("branches") and re.match(routine.get("branches"), branch):
                return routine.name
        except re.error:
            continue
    return None


def find(name: str, repo: Path = HERE) -> Routine:
    if not NAME.match(name):
        raise SystemExit(f"not a routine name: {name!r}")
    path = repo / "routines" / name / "ROUTINE.md"
    if not path.is_file():
        known = ", ".join(r.name for r in discover(repo)) or "none"
        raise SystemExit(f"no routine {name!r} (known: {known})")
    return parse_routine(path)


# ---------------------------------------------------------------------------------------------
# Paths a run is told about


def primary_checkout(repo: Path) -> Path:
    """The main working tree of the repository *repo* belongs to: a scheduler should name the
    checkout `main` lives in, not whichever worktree this tool happened to be run from."""
    try:
        common = subprocess.run(["git", "-C", str(repo), "rev-parse", "--path-format=absolute", "--git-common-dir"],
                                capture_output=True, text=True, timeout=10).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return repo
    path = Path(common)
    return path.parent if common and path.name == ".git" else repo


def worktree_base(repo: Path) -> Path:
    configured = os.environ.get("FIELD_WORKTREE_BASE", "").strip()
    return Path(configured).expanduser() if configured else repo.parent / f"{repo.name}-worktrees"


def workspace(repo: Path) -> Path:
    """The workspace `./field.sh` would open: this checkout's record, then the machine-wide one,
    then the default (the same order as the launcher)."""
    configured = os.environ.get("FIELD_WORKSPACE", "").strip()
    if configured:
        return Path(configured).expanduser()
    for record in (repo / ".afield-local" / "last-workspace.txt", Path.home() / ".afield" / "last-workspace.txt"):
        try:
            value = record.read_text(encoding="utf-8").strip()
        except OSError:
            continue
        if value:
            return Path(value).expanduser()
    return Path.home() / "Documents" / "AFieldWorkspace"


def run_paths(repo: Path) -> dict[str, str]:
    repo = primary_checkout(repo)
    return {"REPO": str(repo), "WORKTREE_BASE": str(worktree_base(repo)), "WORKSPACE": str(workspace(repo))}


# ---------------------------------------------------------------------------------------------
# Schedules


def cron_fields(schedule: str) -> list[str] | None:
    parts = schedule.split()
    return parts if len(parts) == 5 else None


def _valid_cron_field(value: str, low: int, high: int) -> bool:
    for item in value.split(","):
        base, separator, step = item.partition("/")
        if separator and (not step.isdigit() or int(step) == 0):
            return False
        if base == "*":
            continue
        start, _, stop = base.partition("-")
        if stop and start.isdigit() and stop.isdigit() and int(start) > int(stop):
            return False
        for bound in (start, stop) if stop else (start,):
            if not bound.isdigit() or not low <= int(bound) <= high:
                return False
    return True


def cron_valid(schedule: str) -> bool:
    parts = cron_fields(schedule)
    limits = ((0, 59), (0, 23), (1, 31), (1, 12), (0, 7))
    return parts is not None and all(_valid_cron_field(v, lo, hi) for v, (lo, hi) in zip(parts, limits))


DAYS = ("Sundays", "Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")


def describe_schedule(schedule: str) -> str:
    parts = cron_fields(schedule)
    if not parts:
        return schedule
    minute, hour, dom, month, dow = parts
    if minute.isdigit() and hour.isdigit() and dom == "*" and month == "*":
        at = f"{int(hour):02d}:{int(minute):02d}"
        if dow == "*":
            return f"every day at {at}"
        if dow.isdigit():
            return f"{DAYS[int(dow)]} at {at}"
    if minute.isdigit() and hour.startswith("*/") and dom == month == dow == "*":
        return f"every {hour[2:]} hours, at :{int(minute):02d}"
    return f"cron {schedule}"


def daily_start(schedule: str) -> int | None:
    """Minute of the day a daily (or weekly) schedule starts, or None for anything else."""
    parts = cron_fields(schedule)
    if parts and parts[0].isdigit() and parts[1].isdigit() and parts[2] == parts[3] == "*":
        return int(parts[1]) * 60 + int(parts[0])
    return None


def conflicts(routines: list[Routine]) -> list[str]:
    """A `quiet: yes` routine whose window overlaps another routine's: the benchmark would measure
    the other routine. Only daily and weekly schedules are compared (a weekly one as if daily)."""
    windows = []
    for r in routines:
        start = daily_start(r.get("schedule"))
        if start is not None and r.runtime_hours > 0:
            windows.append((r, start, start + int(r.runtime_hours * 60)))
    found = []
    for quiet, qs, qe in windows:
        if quiet.get("quiet").lower() not in ("yes", "true"):
            continue
        for other, os_, oe in windows:
            if other is quiet:
                continue
            for shift in (-1440, 0, 1440):
                if qs < oe + shift and os_ + shift < qe:
                    found.append(f"{quiet.name} needs a quiet machine but its window "
                                 f"({_hhmm(qs)}-{_hhmm(qe)}) overlaps {other.name} ({_hhmm(os_)}-{_hhmm(oe)})")
                    break
    return found


def _hhmm(minutes: int) -> str:
    minutes %= 1440
    return f"{minutes // 60:02d}:{minutes % 60:02d}"


# ---------------------------------------------------------------------------------------------
# What a scheduler is given


def stub_prompt(routine: Routine, paths: dict[str, str], note: str = "") -> str:
    """The whole prompt a scheduler holds. Everything else lives in the repository, so changing a
    routine is a commit, not a re-scheduling. *note* is this machine's standing note from Marc
    (`configure --note`), which only Field's own runner knows about."""
    tool = f"python3 {paths['REPO']}/tools/routines.py"
    text = (
        f'Run the Field·4 routine "{routine.get("title")}". You are unattended: nobody is awake to answer '
        f"questions, so make the best call and record your reasoning.\n\n"
        f"$REPO = {paths['REPO']}\n$WORKTREE_BASE = {paths['WORKTREE_BASE']}\n$WORKSPACE = {paths['WORKSPACE']}\n\n"
        f"Read {paths['REPO']}/routines/{routine.name}/ROUTINE.md in full and follow it exactly, using the "
        f"paths above wherever it says $REPO, $WORKTREE_BASE or $WORKSPACE. If that file is missing or "
        f"unreadable, change nothing and reply with one line saying so.\n\n"
        f"Mailbox: before starting, run `{tool} mail inbox {routine.name}` for Marc's messages since the "
        f"last run, and the lander's word on any branch of this routine's that bounced; where Marc's conflict with the routine's defaults, they win. To leave Marc something "
        f"only he can decide, run `{tool} mail post {routine.name} --subject \"...\"` with the message "
        f"on stdin; his answer reaches a later run's inbox ($REPO/routines/MAILBOX.md)."
    )
    if note.strip():
        text += f"\n\nStanding note from Marc for this routine on this machine:\n{note.strip()}"
    return text


def python_for_schedulers() -> str:
    """A python3 that will still be there at 3 am: the system one where it exists, since the
    interpreter running this may be a uv or virtualenv build that is gone next week. The tool is
    stdlib-only, so any python3 will do."""
    import shutil  # noqa: PLC0415
    for candidate in ("/usr/bin/python3", shutil.which("python3"), sys.executable):
        if candidate and Path(candidate).is_file() and os.access(candidate, os.X_OK) and "/.cache/" not in candidate:
            return candidate
    return "python3"


def run_argv(routine: Routine, repo: Path) -> list[str]:
    return [python_for_schedulers(), str(repo / "tools" / "routines.py"), "run", routine.name]


def render_install(routine: Routine, harness: str, repo: Path = HERE) -> dict[str, str]:
    paths = run_paths(repo)
    checkout = Path(paths["REPO"])
    schedule = routine.get("schedule")
    when = describe_schedule(schedule)
    if harness == "prompt":
        stub = stub_prompt(routine, paths)
        text = (
            f'Please create a recurring scheduled task named "field4-{routine.name}" that runs {when} '
            f"(cron `{schedule}`, local time), titled \"{routine.get('title')}\". Its prompt is everything "
            f"between the lines below, verbatim. It works in {paths['REPO']} and must be allowed to edit "
            f"files and run commands there without asking.\n\n-----\n{stub}\n-----\n"
        )
        return {"harness": harness, "text": text, "prompt": stub, "schedule": schedule}
    argv = run_argv(routine, checkout)
    log = RUN_LOGS / routine.name / "scheduler.log"
    if harness == "cron":
        line = f"{schedule} cd {shlex.quote(str(checkout))} && {shlex.join(argv)} >> {shlex.quote(str(log))} 2>&1"
        text = (f"# {routine.get('title')}: {when}. Add this line with `crontab -e`:\n{line}\n"
                f"# cron runs it with a minimal PATH; `routines.py run` finds uv, claude and codex in the usual places.\n")
        return {"harness": harness, "text": text, "line": line, "schedule": schedule}
    if harness == "launchd":
        label = LABEL_PREFIX + routine.name
        plist = launchd_plist(routine, label, argv, checkout, log)
        path = LAUNCH_AGENTS / f"{label}.plist"
        body = plistlib.dumps(plist).decode()
        text = (f"<!-- {routine.get('title')}: {when}. Install with\n"
                f"     python3 tools/routines.py install {routine.name} --harness launchd --apply\n"
                f"     Remove with: launchctl bootout gui/$(id -u)/{label} && rm {path} -->\n{body}")
        return {"harness": harness, "text": text, "path": str(path), "label": label, "schedule": schedule}
    raise SystemExit(f"unknown harness {harness!r} (one of {', '.join(HARNESSES)})")


def launchd_plist(routine: Routine, label: str, argv: list[str], checkout: Path, log: Path) -> dict:
    # An agent routine's builds take the machine slot (tools/machine_loads.py), and at macOS
    # background priority they crawl while every other heavy job waits on them: on 2026-12-04 a
    # consolidate compile held the slot for 2.5 hours on 89 s of CPU. Commands such as the reaper
    # take no slot, so they can stay in the background.
    process_type = "Background" if routine.kind == "command" else "Standard"
    plist: dict = {"Label": label, "ProgramArguments": argv, "WorkingDirectory": str(checkout),
                   "StandardOutPath": str(log), "StandardErrorPath": str(log), "ProcessType": process_type}
    parts = cron_fields(routine.get("schedule")) or []
    minute, hour, _dom, _month, dow = parts if parts else ("0", "0", "*", "*", "*")
    if minute.isdigit() and hour.startswith("*/") and hour[2:].isdigit():
        plist["StartCalendarInterval"] = [{"Hour": h, "Minute": int(minute)} for h in range(0, 24, int(hour[2:]))]
    else:
        entry: dict = {}
        if minute.isdigit():
            entry["Minute"] = int(minute)
        if hour.isdigit():
            entry["Hour"] = int(hour)
        if dow.isdigit():
            entry["Weekday"] = int(dow) % 7
        plist["StartCalendarInterval"] = entry
    if routine.kind == "command":
        plist["LowPriorityIO"] = True
    return plist


def apply_launchd(rendered: dict[str, str], routine: Routine) -> str:
    path = Path(rendered["path"])
    (RUN_LOGS / routine.name).mkdir(parents=True, exist_ok=True)
    body = rendered["text"].split("-->\n", 1)[1]
    load_launch_agent(path, rendered["label"], body.encode())
    return f"installed {path} ({describe_schedule(routine.get('schedule'))})"


def load_launch_agent(path: Path, label: str, body: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    # Owner-only: a job's EnvironmentVariables can hold a token, and LaunchAgents is world-readable.
    temporary = path.with_name(path.name + ".tmp")
    handle = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(handle, "wb") as out:
        out.write(body)
    os.chmod(temporary, 0o600)
    temporary.replace(path)
    domain = f"gui/{os.getuid()}"
    subprocess.run(["launchctl", "bootout", f"{domain}/{label}"], capture_output=True)
    done = subprocess.run(["launchctl", "bootstrap", domain, str(path)], capture_output=True, text=True)
    if done.returncode != 0:
        raise SystemExit(f"wrote {path}, but launchctl bootstrap failed: {done.stderr.strip() or done.returncode}")


# ---------------------------------------------------------------------------------------------
# Running


def local_clock() -> dt.datetime:
    """Use a real timezone where available so weekly/DST diagnostics retain their offset."""
    name = os.environ.get("FIELD_ROUTINE_TIMEZONE")
    if name:
        return dt.datetime.now(ZoneInfo(name))
    target = str(Path("/etc/localtime").resolve())
    for marker in ("zoneinfo/", "zoneinfo.default/"):
        if marker in target:
            return dt.datetime.now(ZoneInfo(target.split(marker, 1)[1]))
    return dt.datetime.now().astimezone()


def latest_slot(routine: Routine, now: dt.datetime) -> dt.datetime | None:
    """Daily, weekly and every-N-hours schedules; unsupported expressions stay explicit.

    Walk actual instants, so the spring gap has no slot and the autumn fold has
    two. A dated external report can only establish a run day, not an exact slot.
    """
    parts = cron_fields(routine.get("schedule"))
    if not parts or not cron_valid(routine.get("schedule")):
        return None
    minute, hour, dom, month, dow = parts
    if not minute.isdigit() or dom != "*" or month != "*" or not (dow == "*" or dow.isdigit()):
        return None
    if hour.isdigit():
        hours = {int(hour)}
    elif re.fullmatch(r"\*/[1-9][0-9]*", hour):
        hours = set(range(0, 24, int(hour[2:])))
    else:
        return None
    instant = now.astimezone(dt.timezone.utc).replace(second=0, microsecond=0)
    for offset in range(8 * 24 * 60):
        candidate = (instant - dt.timedelta(minutes=offset)).astimezone(now.tzinfo)
        weekday = (candidate.weekday() + 1) % 7
        if candidate.minute == int(minute) and candidate.hour in hours and (dow == "*" or weekday == int(dow) % 7):
            return candidate
    return None


def _running(name: str) -> bool:
    path = RUN_LOGS / name / "run.lock"
    if not path.exists():
        return False
    try:
        with path.open("r+b") as handle:
            try:
                lock_file(handle, blocking=False)
            except (BlockingIOError, OSError):
                return True
    except FileNotFoundError:
        pass
    return False


def schedule_health(routine: Routine, recent: list[dict], scheduled: bool, *, now=None,
                    check_running=True, journal_locks=()) -> dict:
    now = now or local_clock()
    slot = latest_slot(routine, now)
    result = {"state": "unknown", "checkedAt": now.isoformat(), "timezone": str(now.tzinfo),
              "expectedAt": slot.isoformat() if slot else None, "evidence": None,
              "scheduleSource": "routine definition; installed scheduler timing is unverified"}
    if not scheduled:
        result.update(state="unscheduled", message="No scheduler found on this machine")
        return result
    if slot is None:
        result.update(message="Schedule health is supported for daily, weekly and every-N-hours schedules")
        return result
    if not math.isfinite(routine.runtime_hours) or routine.runtime_hours <= 0:
        result.update(message="Routine runtime-hours must be finite and positive")
        return result
    deadline = (slot.astimezone(dt.timezone.utc) +
                dt.timedelta(hours=max(routine.runtime_hours, 1))).astimezone(now.tzinfo)
    result["deadlineAt"] = deadline.isoformat()
    if check_running and _running(routine.name):
        result.update(state="running", message="A routine runner holds the run lock")
        return result
    # A stale lock blocks nothing: the next run deletes it.
    for lock in live_journal_locks(routine, journal_locks):
        result.update(state="unknown", message=f"Journal lock exists; an external run may be active: {lock}",
                      evidence=str(lock))
        return result
    try:
        state = json.loads((RUN_LOGS / routine.name / "last-run.json").read_text())
        started = dt.datetime.fromisoformat(state["startedAt"])
        if started.tzinfo is None:
            raise ValueError("run timestamp lacks timezone")
        if slot.timestamp() <= started.timestamp() <= now.timestamp():
            result["evidence"] = state.get("log")
            result.update(state=("recorded" if state.get("exit") == 0 else "failed") if "exit" in state else "interrupted",
                          message=(f"Runner exited {state['exit']}" if "exit" in state else
                                   "Runner disappeared without a completion record"))
            picked = state.get("pickedUp")
            if result["state"] != "recorded" and isinstance(picked, dict):
                # Someone has it; the alarm has done its job. Not a claim that the work succeeded.
                result.update(state="picked-up", message=f"{result['message']}; picked up {picked.get('at', '')} ({picked.get('by', '')})")
            return result
    except (OSError, ValueError, KeyError, TypeError):
        pass
    # External agent schedulers bypass `run`. A dated report establishes an
    # attempt, including an explicit skip, but cannot prove the scheduler time.
    for report in recent:
        if slot.date().isoformat() <= report.get("date", "") <= now.date().isoformat():
            source = str(report.get("source", ""))
            if source.endswith(".log"):
                try:
                    text = Path(source).read_text(encoding="utf-8", errors="replace")
                    header = re.search(r"(?m)^# routine \S+ at (\S+) in ", text)
                    if not header:
                        continue
                    started = dt.datetime.fromisoformat(header.group(1))
                    if started.tzinfo is None:
                        started = started.replace(tzinfo=now.tzinfo)
                    if not slot.timestamp() <= started.timestamp() <= now.timestamp():
                        continue
                    exit_line = re.search(r"(?m)^# exit (-?\d+)\s*$", text)
                    if not exit_line:
                        result.update(state="unknown", message="An older runner log has no completion record",
                                      evidence=source)
                    else:
                        code = int(exit_line.group(1))
                        result.update(state="recorded" if code == 0 else "failed",
                                      message=f"Runner log records exit {code}", evidence=source)
                    return result
                except (OSError, ValueError):
                    continue
            if len((cron_fields(routine.get("schedule")) or ["", ""])[1].split("/")) > 1:
                result.update(state="unknown", message="Dated report cannot establish which hourly slot ran")
                return result
            result.update(state="recorded", message="Report found (day precision; timing unverified)",
                          evidence=report.get("source"))
            return result
    if routine.get("reports").startswith("log:"):
        result.update(state="unknown", message="Commit history cannot prove that a no-change run was missed")
        return result
    result.update(state="overdue" if now.timestamp() > deadline.timestamp() else "awaiting",
                  message="No run report found for the expected slot")
    return result


def journal_lock_paths(routine: Routine, repo: Path) -> list[Path]:
    branch = routine.get("journal")
    if not branch:
        return []
    journal = worktree_base(primary_checkout(repo)) / branch.rsplit("/", 1)[-1]
    return [journal / ".lock", journal / ".ci-lock"]


# The nightly-ci playbook takes over a `.ci-lock` older than this; the runner never gives up on a
# lock the playbook itself would take over.
JOURNAL_LOCK_FLOOR_HOURS = 6.0


def journal_lock_stale_hours(routine: Routine) -> float:
    """How old a journal lock must be before no run can still hold it: the longest a scheduled run
    lives (its runtime-hours and any wait for a usage limit, after which the runner ends it), and
    never less than the playbook's own takeover age."""
    hours = routine.runtime_hours + usage_limit_allowance(routine)
    return max(hours if math.isfinite(hours) and hours > 0 else 0.0, JOURNAL_LOCK_FLOOR_HOURS)


def lock_age_hours(lock: Path) -> float | None:
    try:
        return (dt.datetime.now().timestamp() - lock.stat().st_mtime) / 3600
    except OSError:
        return None


def live_journal_locks(routine: Routine, locks) -> list[Path]:
    """The journal locks young enough that a run may still hold them."""
    limit = journal_lock_stale_hours(routine)
    return [lock for lock in locks if (age := lock_age_hours(lock)) is not None and age < limit]


def clear_stale_journal_locks(routine: Routine, locks) -> list[str]:
    """Delete the journal locks too old for any run to hold, and say what went. A run the runner
    ended at its runtime-hours never reaches the playbook step that deletes its lock; left there,
    that lock stopped every later night (2026-12-05: about 200 silent dispatches)."""
    limit = journal_lock_stale_hours(routine)
    cleared = []
    for lock in locks:
        age = lock_age_hours(lock)
        if age is None or age < limit:
            continue
        try:
            lock.unlink()
        except OSError:
            continue
        cleared.append(f"cleared stale journal lock {lock} ({age:.1f} h old; no run outlives {limit:g} h)")
    return cleared


def clear_own_journal_locks(locks, since: float) -> list[str]:
    """Delete the journal locks written since *since*: the run that just ended without finishing
    wrote them, and nothing else will delete them."""
    cleared = []
    for lock in locks:
        try:
            if lock.stat().st_mtime < since:
                continue
            lock.unlink()
        except OSError:
            continue
        cleared.append(f"cleared journal lock {lock}, left by this run")
    return cleared


@contextmanager
def routine_lock(name: str):
    folder = RUN_LOGS / name
    folder.mkdir(parents=True, exist_ok=True)
    with (folder / "run.lock").open("a+b") as handle:
        if handle.tell() == 0:
            handle.write(b" ")
            handle.flush()
        try:
            lock_file(handle, blocking=False)
        except (BlockingIOError, OSError) as exc:
            raise RuntimeError(f"{name}: another routine runner is active") from exc
        yield


def scheduler_plist(repo: Path, names: list[str], agent: str | None, env: dict | None = None) -> dict:
    checkout = primary_checkout(repo)
    log = RUN_LOGS / "scheduler.log"
    job = {
        "Label": SCHEDULER_LABEL,
        "ProgramArguments": [python_for_schedulers(), str(checkout / "tools/routines.py"),
                             "tick", *names],
        "WorkingDirectory": str(checkout),
        "StartInterval": 60,
        "RunAtLoad": True,
        "StandardOutPath": str(log),
        "StandardErrorPath": str(log),
        # Every run the tick starts inherits this, agents and their builds included; see launchd_plist.
        "ProcessType": "Standard",
    }
    variables = dict(env or {})
    if agent:
        variables["FIELD_AGENT"] = agent
    if variables:
        job["EnvironmentVariables"] = variables
    return job


ENV_NAME = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")


def scheduler_environment() -> dict:
    """The variables the installed dispatcher job hands to every run it starts (a reinstall keeps
    them): `CLAUDE_CODE_OAUTH_TOKEN` from `claude setup-token`, for one, since launchd passes no
    shell environment on."""
    try:
        variables = plistlib.loads(scheduler_path().read_bytes()).get("EnvironmentVariables") or {}
    except (OSError, ValueError, AttributeError):
        return {}
    return {k: str(v) for k, v in variables.items()} if isinstance(variables, dict) else {}


def with_job_environment(env: dict, *, job_wins: bool = False) -> dict:
    """*env* plus the variables the dispatcher's job hands its runs (never FIELD_AGENT, which picks
    the runner). With *job_wins*, the job's value replaces the caller's: a sign-in check should try
    what the night will use, not whatever this process happened to inherit."""
    for name, value in scheduler_environment().items():
        if name == "FIELD_AGENT":
            continue
        if job_wins:
            env[name] = value
        else:
            env.setdefault(name, value)
    return env


def read_env_value(name: str) -> str:
    """One secret from the terminal without echo, or the first line of a piped stdin."""
    if sys.stdin.isatty():
        import getpass
        value = getpass.getpass(f"{name} (not echoed): ")
    else:
        value = sys.stdin.readline()
    value = value.strip()
    if not value:
        raise SystemExit(f"no value for {name}")
    return value


def scheduler_path() -> Path:
    return LAUNCH_AGENTS / f"{SCHEDULER_LABEL}.plist"


def installed_scheduler(repo: Path) -> dict | None:
    """The dispatcher job installed for *repo*'s checkout, or None. `names` is the fixed list an
    older install passed on the command line, or None when the job reads `config.json` instead."""
    try:
        job = plistlib.loads(scheduler_path().read_bytes())
        argv = job["ProgramArguments"]
        if argv[1:3] != [str(repo / "tools/routines.py"), "tick"]:
            return None
        names = [a for a in argv[3:] if not a.startswith("-")]
        variables = job.get("EnvironmentVariables") or {}
        return {"path": str(scheduler_path()), "names": names or None, "agent": variables.get("FIELD_AGENT"),
                "env": sorted(k for k in variables if k != "FIELD_AGENT")}
    except (OSError, ValueError, KeyError, TypeError, AttributeError):
        return None


def scheduled_names(repo: Path) -> set[str]:
    job = installed_scheduler(repo)
    if job is None:
        return set()
    if job["names"] is not None:
        return set(job["names"])
    return enabled_names(load_config(repo))


def factory_routines(names: list[str], repo: Path) -> list[Routine]:
    now = local_clock()
    config = load_config(repo)
    routines = [with_overrides(find(name, repo), config) for name in dict.fromkeys(names)]
    for routine in routines:
        if latest_slot(routine, now) is None or not 0 < routine.runtime_hours < math.inf:
            raise SystemExit(f"{routine.name}: dispatcher needs a supported schedule and positive runtime-hours")
    return routines


# ---------------------------------------------------------------------------------------------
# This machine's choices: config.json


def config_path() -> Path:
    return RUN_LOGS / "config.json"


def load_config(repo: Path = HERE) -> dict:
    """`{"version": 1, "routines": {name: entry}}`. An entry may hold `enabled` (Field's scheduler
    dispatches it), `schedule` (replaces the suggested one), `runner`, `model`, `effort` and `note`.
    With no file yet, an installed dispatcher's fixed list is what this machine already runs."""
    try:
        data = json.loads(config_path().read_text(encoding="utf-8"))
    except (OSError, ValueError):
        data = None
    if isinstance(data, dict) and isinstance(data.get("routines"), dict):
        data["routines"] = {k: v for k, v in data["routines"].items() if NAME.match(k) and isinstance(v, dict)}
        return data
    data = {"version": 1, "routines": {}}
    job = installed_scheduler(primary_checkout(repo)) if scheduler_path().exists() else None
    if job and job["names"]:
        for name in job["names"]:
            data["routines"][name] = {"enabled": True, **({"runner": job["agent"]} if job["agent"] in RUNNERS else {})}
    return data


@contextmanager
def config_lock():
    RUN_LOGS.mkdir(parents=True, exist_ok=True)
    with (RUN_LOGS / ".config.lock").open("a+b") as handle:
        lock_file(handle, blocking=True)
        yield


def save_config(config: dict) -> None:
    RUN_LOGS.mkdir(parents=True, exist_ok=True)
    temporary = config_path().with_suffix(".tmp")
    temporary.write_text(json.dumps(config, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    temporary.replace(config_path())


def enabled_names(config: dict) -> set[str]:
    return {name for name, entry in config["routines"].items() if entry.get("enabled")}


def entry_for(config: dict, name: str) -> dict:
    return dict(config["routines"].get(name, {}))


def with_overrides(routine: Routine, config: dict) -> Routine:
    """*routine* as this machine runs it: the configured schedule in place of the suggested one."""
    schedule = entry_for(config, routine.name).get("schedule")
    if not schedule:
        return routine
    meta = dict(routine.meta, schedule=schedule)
    return Routine(routine.name, routine.folder, meta, routine.body, list(routine.errors))


def recommendation(routine: Routine) -> dict:
    """What the routine's own definition suggests: `runner`, `claude-model`, `codex-model`, `effort`."""
    if routine.kind == "command":
        return {"runner": "command", "models": {}, "effort": ""}
    runner = routine.get("runner")
    return {"runner": runner if runner in RUNNERS else "",
            "models": {r: routine.get(f"{r}-model") for r in ("claude", "codex", "pi") if routine.get(f"{r}-model")},
            "effort": routine.get("effort") if routine.get("effort") in EFFORTS else ""}


def runner_choice(routine: Routine, entry: dict, runner: str | None = None, model: str | None = None,
                  effort: str | None = None) -> dict:
    """Who runs an agent routine: *runner* for this run (a registration, or a bare CLI), else the
    registration `tools/llms.py` resolves for `routine.<name>` — its own choice, `FIELD_LLM_ROUTINE_<NAME>`,
    then `routines`, `FIELD_AGENT`, the routine's suggested `runner:`, then `agent`. The model and
    effort are the registration's, else the routine's `<cli>-model` and `effort`. *entry* (this
    machine's routine settings) no longer chooses the runner: that moved into llms.json."""
    if routine.kind == "command":
        return {"runner": "command", "registration": "", "model": "", "effort": "", "args": [], "source": "definition"}
    sys.path.insert(0, str(TOOLS))
    import field_agent  # noqa: PLC0415
    suggested = recommendation(routine)
    if runner:
        name, reg, source = runner, field_agent.registration(runner), "this run"
    else:
        resolved = field_agent.resolved(f"routine.{routine.name}", suggestion=suggested["runner"])
        name, reg, source = resolved.name, resolved.registration, resolved.source
    cli = reg["cli"]
    if cli == "field":
        return {"runner": cli, "registration": name, "model": "", "effort": "", "args": [], "source": source}
    return {"runner": cli, "registration": name,
            "model": model or reg.get("model") or suggested["models"].get(cli, ""),
            "effort": effort or reg.get("effort") or suggested["effort"],
            "args": list(reg.get("args", [])), "source": source}


def agent_argv(choice: dict, *, scheduled: bool, session_id: str | None = None) -> list[str] | None:
    sys.path.insert(0, str(TOOLS))
    import llms  # noqa: PLC0415
    registration = {"cli": choice["runner"], "model": choice["model"], "effort": choice["effort"],
                    "args": choice.get("args", [])}
    if choice["runner"] == "claude":
        argv = llms.interactive_argv(registration)
        return [argv[0], "--bg", "--permission-mode", "auto", *argv[1:]] if argv else None
    return llms.headless_argv(registration, edits=True, session_id=session_id if choice["runner"] == "pi" else None)


def configure(name: str, repo: Path, *, enabled: bool | None = None, schedule: str | None = None,
              runner: str | None = None, model: str | None = None, effort: str | None = None,
              note: str | None = None, paused_elsewhere: str | None = None,
              resumed_elsewhere: str | None = None) -> dict:
    """Change this machine's entry for *name*. An empty string clears a field back to the routine's
    own suggestion. Returns the entry and anything the caller should be warned about.

    *paused_elsewhere* records that another scheduler Field found (one of `adopted`, such as a
    Claude scheduled task) is paused, which Field cannot see for itself; *resumed_elsewhere*
    takes that back."""
    routine = find(name, repo)
    for label in (paused_elsewhere, resumed_elsewhere):
        if label is not None and (label == "Field scheduler" or len(label) > 200 or "\n" in label):
            raise SystemExit(f"{label!r} is not another scheduler of {name}")
    if paused_elsewhere is not None and paused_elsewhere not in adopted(routine, primary_checkout(repo)):
        raise SystemExit(f"{paused_elsewhere!r} does not schedule {name} on this machine")
    if schedule and schedule.strip():
        probe = Routine(name, routine.folder, dict(routine.meta, schedule=schedule.strip()), routine.body)
        if not cron_valid(schedule.strip()) or latest_slot(probe, local_clock()) is None:
            raise SystemExit(f"{schedule!r}: Field's scheduler runs daily, weekly and every-N-hours cron schedules")
    if (runner or model or effort) and routine.kind == "command":
        raise SystemExit(f"{name}: a command routine has no runner")
    if model and not MODEL.match(model):
        raise SystemExit(f"{model!r} is not a model name")
    if effort and effort not in EFFORTS:
        raise SystemExit(f"effort must be one of {', '.join(EFFORTS)}")
    if note is not None and len(note) > 4000:
        raise SystemExit("a standing note is at most 4000 characters")
    if runner is not None or model is not None or effort is not None:
        choose_registration(routine, runner, model, effort)
    with config_lock():
        config = load_config(repo)
        entry = entry_for(config, name)
        for key in ("runner", "model", "effort"):
            entry.pop(key, None)  # chosen in llms.json now, which imported these on its first read
        for key, value in (("schedule", schedule), ("note", note)):
            if value is None:
                continue
            if value.strip():
                entry[key] = value.strip()
            else:
                entry.pop(key, None)
        if enabled is not None:
            entry["enabled"] = enabled
        paused = [x for x in entry.get("pausedElsewhere", []) if x != resumed_elsewhere]
        if paused_elsewhere is not None and paused_elsewhere not in paused:
            paused.append(paused_elsewhere)
        if paused:
            entry["pausedElsewhere"] = sorted(paused)
        else:
            entry.pop("pausedElsewhere", None)
        if entry:
            config["routines"][name] = entry
        else:
            config["routines"].pop(name, None)
        save_config(config)
    warnings = []
    checkout = primary_checkout(repo)
    if entry.get("enabled"):
        others = [where for where in active_schedulers(routine, checkout, entry) if where != "Field scheduler"]
        if others:
            warnings.append(f"also scheduled by {', '.join(others)}: retire that schedule, or both will run it")
        job = installed_scheduler(checkout)
        if job is None:
            warnings.append("Field's scheduler is not installed on this machine, so nothing dispatches it yet")
        elif job["names"] is not None:
            warnings.append("the installed scheduler runs a fixed list; reinstall it so it reads this configuration")
    return {"name": name, "entry": entry, "warnings": warnings}


def choose_registration(routine: Routine, runner: str | None, model: str | None, effort: str | None) -> str:
    """Point `routine.<name>` in llms.json at a registration: *runner* names one (or a bare CLI), and a
    *model* or *effort* given with it picks, or adds, the registration of that CLI at that model and
    effort; an empty *model* or *effort* drops that from the choice. An empty *runner* with no model
    or effort clears the routine's choice, so it inherits `routines` again. Returns the
    registration's name, or "" when cleared."""
    sys.path.insert(0, str(TOOLS))
    import llms  # noqa: PLC0415
    use = f"routine.{routine.name}"
    if runner == "" and not model and not effort:
        llms.set_use(use, "")
        return ""
    current = runner_choice(routine, {})
    with llms.editing() as data:
        regs = data["registrations"]
        if runner and runner not in regs and runner not in llms.CLIS:
            raise SystemExit(f"{runner!r} is neither a registration nor one of {', '.join(llms.CLIS)} (tools/llms.py list)")
        base = regs.get(runner) if runner in regs else regs.get(current["registration"], {})
        if base and llms.kind_of(base) != "cli":
            raise SystemExit(f"{runner} is an API registration; a routine runs a coding-agent CLI")
        cli = runner if runner in llms.CLIS and runner not in regs else (base or {}).get("cli", current["runner"])
        if runner in regs and model is None and effort is None:
            chosen = runner
        else:
            chosen = llms.cli_registration(regs, cli, (model if model is not None else base.get("model", "")).strip(),
                                           (effort if effort is not None else base.get("effort", "")).strip())
        data["uses"][use] = chosen
    return chosen


def next_slot(routine: Routine, now: dt.datetime) -> dt.datetime | None:
    """The first slot after *now*, for the schedules `latest_slot` understands."""
    parts = cron_fields(routine.get("schedule"))
    if not parts or latest_slot(routine, now) is None:
        return None
    minute, hour, _dom, _month, dow = parts
    hours = {int(hour)} if hour.isdigit() else set(range(0, 24, int(hour[2:])))
    instant = now.astimezone(dt.timezone.utc).replace(second=0, microsecond=0)
    for offset in range(1, 8 * 24 * 60):
        candidate = (instant + dt.timedelta(minutes=offset)).astimezone(now.tzinfo)
        weekday = (candidate.weekday() + 1) % 7
        if candidate.minute == int(minute) and candidate.hour in hours and (dow == "*" or weekday == int(dow) % 7):
            return candidate
    return None


def heartbeat() -> None:
    """When the dispatcher last woke, so the page can say whether anything is listening."""
    try:
        RUN_LOGS.mkdir(parents=True, exist_ok=True)
        temporary = RUN_LOGS / "scheduler-heartbeat.tmp"
        temporary.write_text(json.dumps({"at": local_clock().isoformat(), "pid": os.getpid()}) + "\n")
        temporary.replace(RUN_LOGS / "scheduler-heartbeat.json")
    except OSError:
        pass


def scheduler_state(repo: Path) -> dict:
    job = installed_scheduler(repo)
    try:
        beat = json.loads((RUN_LOGS / "scheduler-heartbeat.json").read_text())
    except (OSError, ValueError):
        beat = {}
    return {"installed": job is not None, "mode": None if job is None else ("fixed" if job["names"] else "config"),
            "names": (job or {}).get("names"), "agent": (job or {}).get("agent"), "env": (job or {}).get("env") or [],
            "path": str(scheduler_path()),
            "lastTick": beat.get("at"), "platform": sys.platform}


UNATTENDED_TOKEN = "CLAUDE_CODE_OAUTH_TOKEN"


def _last_run_failure(name: str, since: float) -> str | None:
    """When this routine's last run could not sign in, and the failure is newer than *since*."""
    try:
        last = json.loads((RUN_LOGS / name / "last-run.json").read_text())
        log = Path(last["log"])
        if last.get("exit") in (None, 0) or log.stat().st_mtime < since:
            return None
        return last.get("startedAt") if sign_in_failure(_read_tail(log, 8000)) else None
    except (OSError, ValueError, KeyError, TypeError):
        return None


def machine_state(repo: Path, routines: list[Routine], config: dict) -> dict:
    """What this machine needs before the routines it runs can run unattended, per runner: is it
    installed, does the dispatcher's job hold a sign-in that lasts, did a recent run fail to sign
    in. Cheap enough for every page load; `check-sign-in` is the real test."""
    sys.path.insert(0, str(TOOLS))
    import field_agent  # noqa: PLC0415
    owned = scheduled_names(repo)
    env = scheduler_environment()
    try:
        stored_at = scheduler_path().stat().st_mtime if UNATTENDED_TOKEN in env else 0.0
    except OSError:
        stored_at = 0.0
    runners: dict[str, dict] = {}
    for r in routines:
        if r.kind != "agent" or r.name not in owned:
            continue
        runner = runner_choice(r, entry_for(config, r.name))["runner"]
        info = runners.setdefault(runner, {"runner": runner, "usedBy": [], "failedSignIn": []})
        info["usedBy"].append(r.name)
        failed = _last_run_failure(r.name, stored_at)
        if failed:
            info["failedSignIn"].append({"name": r.name, "at": failed})
    for runner, info in runners.items():
        path = None if runner == "field" else field_agent.find_executable(runner)
        info["installed"] = runner == "field" or path is not None
        info["path"] = path
        if runner == "claude":
            info["tokenStored"] = UNATTENDED_TOKEN in env
        if runner != "field":
            info["lastCheck"] = last_sign_in_check(runner)
    return {"runners": sorted(runners.values(), key=lambda i: i["runner"])}


def sign_in_record(runner: str) -> Path:
    return RUN_LOGS / "sign-in" / f"{runner}.json"


def _job_changed_at() -> float:
    try:
        return scheduler_path().stat().st_mtime
    except OSError:
        return 0.0


def last_sign_in_check(runner: str) -> dict | None:
    """The last `check-sign-in` for *runner*, while it still describes this job: a token stored
    or removed since makes a Claude check stale."""
    try:
        record = json.loads(sign_in_record(runner).read_text())
    except (OSError, ValueError):
        return None
    if runner == "claude" and record.get("jobChangedAt") != _job_changed_at():
        return None
    return record


def check_sign_in(runner: str) -> dict:
    """`_ask_sign_in`, remembered, so the page still says a token was refused after a reload."""
    result = _ask_sign_in(runner)
    record = dict(result, at=local_clock().isoformat(), jobChangedAt=_job_changed_at())
    path = sign_in_record(runner)
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        temporary = path.with_suffix(".tmp")
        temporary.write_text(json.dumps(record, indent=2) + "\n")
        temporary.replace(path)
    except OSError:
        pass
    return result


def _ask_sign_in(runner: str) -> dict:
    """Ask *runner* for one word the way a scheduled run would ask it (headless, with the
    dispatcher's environment, from an empty folder): the only test of a sign-in that does not
    take its word for it. `claude auth status` says "logged in" for any token string."""
    sys.path.insert(0, str(TOOLS))
    import field_agent  # noqa: PLC0415
    import tempfile  # noqa: PLC0415
    argv = field_agent.headless_argv(runner, edits=False)
    if argv is None:
        return {"runner": runner, "ok": False, "message": f"{runner} is not installed on this machine"}
    env = dict(os.environ)
    env["PATH"] = os.pathsep.join([env.get("PATH", "")] + [str(Path.home() / ".local" / "bin"), "/opt/homebrew/bin", "/usr/local/bin"])
    with_job_environment(env, job_wins=True)
    with tempfile.TemporaryDirectory(prefix="routine-sign-in-") as folder:
        try:
            done = subprocess.run(argv, cwd=folder, env=env, input="Reply with the single word OK.\n",
                                  capture_output=True, text=True, timeout=120)
        except subprocess.TimeoutExpired:
            return {"runner": runner, "ok": False, "message": f"{runner} gave no answer in 120 s"}
        except OSError as error:
            return {"runner": runner, "ok": False, "message": str(error)}
    text = re.sub(r"\x1b\[[0-9;]*[A-Za-z]", "", "\n".join(part for part in (done.stdout, done.stderr) if part)).strip()
    lines = []
    for line in text.splitlines():
        if line.strip() and line.strip() not in lines:  # codex repeats its refusal on every retry
            lines.append(line.strip())
    ok = done.returncode == 0 and not SIGN_IN_FAILURE.search(text)
    return {"runner": runner, "ok": ok, "exit": done.returncode, "usingToken": UNATTENDED_TOKEN in env,
            "message": _clip("\n".join(lines[-4:]) if lines else f"exit {done.returncode}, no output", 1200)}


def uninstall_scheduler() -> str:
    path = scheduler_path()
    if not path.exists():
        return "Field's scheduler is not installed"
    subprocess.run(["launchctl", "bootout", f"gui/{os.getuid()}/{SCHEDULER_LABEL}"], capture_output=True)
    retired = path.with_name(f"{path.name}.retired-{local_clock().strftime('%Y-%m-%d-%H%M%S')}")
    path.replace(retired)
    return f"stopped Field's scheduler; its job file is kept as {retired}"


def _claimed(name: str, slot: dt.datetime) -> bool:
    try:
        return float((RUN_LOGS / name / "last-scheduled-slot").read_text()) >= slot.timestamp()
    except (OSError, ValueError):
        return False


def dispatch(routine: Routine, repo: Path, slot: dt.datetime) -> int:
    """`run <name> --scheduled-slot` in a process of its own, so one wake can start routines whose
    windows overlap (nightly CI, consolidation and self-improvement all run through the small
    hours). The child claims the slot under the routine's own lock, as an in-process run does."""
    folder = RUN_LOGS / routine.name
    folder.mkdir(parents=True, exist_ok=True)
    argv = [python_for_schedulers(), str(TOOLS / "routines.py"), "--repo", str(repo), "run", routine.name,
            "--scheduled-slot", slot.isoformat()]
    with (folder / "start.out").open("ab") as out:
        process = subprocess.Popen(argv, cwd=primary_checkout(repo), stdin=subprocess.DEVNULL, stdout=out,
                                   stderr=subprocess.STDOUT, start_new_session=True)
    print(f"{routine.name}: dispatched slot {slot.isoformat()} (pid {process.pid})")
    return process.pid


def tick(routines: list[Routine], repo: Path, dry_run: bool, detach: bool = False) -> int:
    """Start each routine whose latest slot is still inside its window and not yet claimed. With
    *detach* (what the scheduler's job does) each starts in its own process and the wake returns at
    once, so overlapping routines run side by side; a `quiet: yes` routine waits while any other
    runs, and nothing else starts while it does. Without, they run here one after another."""
    now = local_clock()
    result = 0
    if not dry_run:
        heartbeat()
    try:
        with routine_lock(".scheduler"):
            if detach:
                everyone = [r.name for r in discover(repo)]
                quiet_running = any(_running(n) and find(n, repo).get("quiet").lower() in ("yes", "true") for n in everyone)
            for routine in routines:
                current = now if dry_run else local_clock()
                slot = latest_slot(routine, current)
                if slot is None or current.timestamp() >= slot.timestamp() + routine.runtime_hours * 3600:
                    continue
                if dry_run:
                    print(f"{routine.name}: slot {slot.isoformat()}")
                elif detach:
                    if _running(routine.name) or _claimed(routine.name, slot) or quiet_running:
                        continue
                    if routine.get("quiet").lower() in ("yes", "true") and any(_running(n) for n in everyone):
                        continue
                    dispatch(routine, repo, slot)
                    if routine.get("quiet").lower() in ("yes", "true"):
                        quiet_running = True
                else:
                    code = run(routine, repo, scheduled_slot=slot)
                    if code == 130:
                        return code
                    result = max(result, code if code >= 0 else 128 - code)
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        return 2
    return result


def run_bounded(argv, *, timeout, **kwargs) -> int:
    stdin = kwargs.pop("input")
    def interrupt(_signum, _frame):
        raise KeyboardInterrupt

    previous = signal.signal(signal.SIGTERM, interrupt)
    try:
        return _communicate_bounded(argv, stdin, timeout, kwargs)
    finally:
        signal.signal(signal.SIGTERM, previous)


def descendants(pid: int) -> list[int]:
    """Every process below *pid*, by parent, whatever its process group or session: an agent's
    shell tool runs each command in a group of its own, so killing the run's group misses them."""
    try:
        listing = subprocess.run(["ps", "-axo", "pid=,ppid="], capture_output=True, text=True, timeout=10).stdout
    except (OSError, subprocess.SubprocessError):
        return []
    children: dict[int, list[int]] = {}
    for line in listing.splitlines():
        fields = line.split()
        if len(fields) == 2 and fields[0].isdigit() and fields[1].isdigit():
            children.setdefault(int(fields[1]), []).append(int(fields[0]))
    found, todo = [], list(children.get(pid, []))
    while todo:
        child = todo.pop()
        if child not in found:
            found.append(child)
            todo.extend(children.get(child, []))
    return found


def _signal_all(group: int, pids: list[int], sig: int) -> None:
    for kill, target in [(os.killpg, group)] + [(os.kill, p) for p in pids]:
        try:
            kill(target, sig)
        except (ProcessLookupError, PermissionError):
            pass


def _communicate_bounded(argv, stdin, timeout, kwargs):
    with subprocess.Popen(argv, stdin=subprocess.PIPE if stdin is not None else subprocess.DEVNULL,
                          start_new_session=True, **kwargs) as proc:
        try:
            proc.communicate(stdin, timeout=timeout)
        except (subprocess.TimeoutExpired, KeyboardInterrupt):
            # Taken before anything dies: once the agent exits, its commands' shells are
            # reparented to launchd and nothing leads back to this run. On 2026-12-04 consolidate's
            # Gradle build outlived its capped run and held the machine slot for hours.
            tree = descendants(proc.pid)
            _signal_all(proc.pid, tree, signal.SIGTERM)
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                pass
            finally:
                # The leader can leave children behind when it exits on SIGTERM.
                _signal_all(proc.pid, tree, signal.SIGKILL)
                proc.wait()
            raise
        return proc.returncode


def run(routine: Routine, repo: Path = HERE, dry_run: bool = False, catch_up: bool = False,
        *, scheduled_slot: dt.datetime | None = None, runner: str | None = None, model: str | None = None,
        effort: str | None = None) -> int:
    paths = run_paths(repo)
    checkout = Path(paths["REPO"])
    env = dict(os.environ, FIELD_REPO=paths["REPO"], FIELD_WORKTREE_BASE=paths["WORKTREE_BASE"],
               FIELD_WORKSPACE=paths["WORKSPACE"])
    env["PATH"] = os.pathsep.join([env.get("PATH", "")] + [str(Path.home() / ".local" / "bin"), "/opt/homebrew/bin", "/usr/local/bin"])
    # A run started from the page or a shell gets what the dispatcher's job gives its runs (the
    # Claude token), so "Run now" signs in the way the night does. The caller's own value wins.
    with_job_environment(env)
    stdin = None
    entry = entry_for(load_config(repo), routine.name)
    choice = runner_choice(routine, entry, runner, model, effort)
    agent = choice["runner"]
    if agent == "claude":
        wait_out_usage_limits(env)
    session_id = None
    if routine.kind == "command":
        argv = shlex.split(routine.get("command"))
    else:
        session_id = str(uuid.uuid4()) if agent == "pi" else None
        argv = agent_argv(choice, scheduled=scheduled_slot is not None, session_id=session_id)
        if argv is None and scheduled_slot is None:
            print(f"no agent installed for {agent!r} (registration {choice['registration']!r}: tools/llms.py, or Field's LLMs page)", file=sys.stderr)
            return 2
        stdin = stub_prompt(routine, paths, entry.get("note", ""))
    if dry_run:
        print("cwd:  " + str(checkout))
        print(f"runner: {agent} [{choice['registration']}]" + (f" · model {choice['model']}" if choice["model"] else "")
              + (f" · effort {choice['effort']}" if choice["effort"] else "") + f" (from {choice['source']})")
        print("argv: " + shlex.join(argv or []))
        if stdin:
            print("stdin:\n" + stdin)
        return 0
    try:
        with routine_lock(routine.name):
            # Under the routine's own lock no other run of it is alive, so a journal lock older
            # than any run can live is an orphan: delete it rather than let it stop this night.
            journal_locks = journal_lock_paths(routine, checkout)
            cleared = clear_stale_journal_locks(routine, journal_locks)
            if catch_up:
                health = schedule_health(routine, recent_runs(routine, checkout), True, check_running=False,
                                         journal_locks=journal_locks)
                if health["state"] == "unknown":
                    print(health["message"], file=sys.stderr)
                    return 2
                if health["state"] != "overdue":
                    print(f"{routine.name}: no missing slot to catch up ({health['state']})")
                    return 0
                env["FIELD_ROUTINE_CATCH_UP"] = "1"
            logs = RUN_LOGS / routine.name
            started = local_clock()
            blocked = None
            if scheduled_slot is not None:
                claim = logs / "last-scheduled-slot"
                if claim.exists() and float(claim.read_text()) >= scheduled_slot.timestamp():
                    return 0
                # Claimed even when a journal lock stops the run: an unclaimed slot is dispatched
                # again on every scheduler wake until its window closes.
                temporary = claim.with_suffix(".tmp")
                temporary.write_text(str(scheduled_slot.timestamp()) + "\n")
                temporary.replace(claim)
                live = live_journal_locks(routine, journal_locks)
                if live:
                    blocked = (f"# not run: journal lock {live[0]} is {lock_age_hours(live[0]) or 0:.1f} h old, under "
                               f"{journal_lock_stale_hours(routine):g} h; another run may hold it\n")
            log = logs / f"{started.strftime('%Y%m%d-%H%M%S-%f')}.log"
            # So `mail post` and `mail inbox` inside the run can say which run they belong to.
            env.update(FIELD_ROUTINE_NAME=routine.name, FIELD_ROUTINE_RUN_LOG=str(log))
            state = {"startedAt": started.isoformat(), "log": str(log), "catchUp": catch_up, "pid": os.getpid(),
                     "runner": agent, "model": choice["model"], "effort": choice["effort"],
                     "trigger": "schedule" if scheduled_slot is not None else ("catch-up" if catch_up else "manual")}
            if scheduled_slot is not None:
                state["scheduledAt"] = scheduled_slot.isoformat()
            if routine.kind == "agent" and session_id:
                state["session"] = {"agent": agent, "id": session_id}
            def record():
                temporary = logs / "last-run.tmp"
                temporary.write_text(json.dumps(state, indent=2) + "\n")
                temporary.replace(logs / "last-run.json")
            record()
            with KeepAwake(), log.open("w", encoding="utf-8") as out:
                out.write(f"# routine {routine.name} at {started.isoformat()} in {checkout}\n")
                if scheduled_slot is not None:
                    out.write(f"# scheduled for {scheduled_slot.isoformat()}\n")
                out.write(f"# runner: {agent}" + (f" [{choice['registration']}]" if choice.get("registration") else "")
                          + (f" · model {choice['model']}" if choice["model"] else "")
                          + (f" · effort {choice['effort']}" if choice["effort"] else "") + "\n")
                if routine.kind == "agent" and session_id:
                    out.write(f"# session: {agent} {session_id}\n")
                out.write(f"# argv: {shlex.join(argv or [])}\n")
                for line in cleared:
                    out.write(f"# {line}\n")
                out.flush()
                launched_at = None
                try:
                    required = float(routine.get("disk-gib", "0"))
                    if not math.isfinite(required) or required < 0:
                        raise ValueError("disk-gib must be finite and non-negative")
                    free = shutil.disk_usage(checkout).free / 1024**3
                    out.write(f"# disk preflight: {free:.2f} GiB free; {required:g} GiB required\n")
                    out.flush()
                    if blocked:
                        out.write(blocked)
                        code = 0
                    elif free < required:
                        out.write("# not run: insufficient whole-run disk budget; no cleanup attempted\n")
                        code = 2
                    elif argv is None:
                        out.write(f"# no agent installed for {agent!r}\n")
                        code = 2
                    else:
                        command = dict(cwd=checkout, env=env, input=stdin, text=True,
                                       stdout=out, stderr=subprocess.STDOUT)
                        # Bounded or not, through run_bounded: its SIGTERM handler is how `stop`
                        # ends the agent's whole process group, not just this runner.
                        timeout = routine.runtime_hours * 3600 if scheduled_slot is not None else None
                        launched_at = dt.datetime.now().timestamp()
                        if routine.kind == "agent" and agent == "codex":
                            code = run_codex_through_limits(argv, log, timeout=timeout, **command)
                        elif agent == "claude":
                            import routine_claude
                            def remember(sid, job):
                                state["session"] = {"agent": agent, "id": sid, "job": job}
                                record()
                            if timeout is not None:
                                timeout += usage_limit_allowance(routine) * 3600
                            code = routine_claude.supervise(argv, stdin, timeout, checkout, env, out,
                                                            CLAUDE_PROJECTS, remember)
                        else:
                            code = run_bounded(argv, timeout=timeout, **command)
                except KeyboardInterrupt:
                    out.write("\n# routine interrupted\n")
                    code = 130
                except subprocess.TimeoutExpired:
                    out.write(f"\n# exceeded runtime-hours ({routine.runtime_hours:g})\n")
                    code = 124
                except (OSError, ValueError, subprocess.CalledProcessError) as exc:
                    out.write(f"\n# launch failed: {exc}\n")
                    code = 2
                if launched_at is not None and code != 0:
                    # A run ended at its runtime-hours, interrupted or crashed never reaches the
                    # playbook step that deletes the journal lock it wrote.
                    for line in clear_own_journal_locks(journal_locks, launched_at):
                        out.write(f"# {line}\n")
                out.write(f"\n# exit {code}\n")
                state.update(exit=code, finishedAt=local_clock().isoformat())
                record()
            _prune(logs)
            print(f"{routine.name}: exit {code}, log {log}")
            return code
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        return 2


def _prune(logs: Path) -> None:
    cutoff = dt.datetime.now().timestamp() - LOG_DAYS * 86400
    for old in logs.glob("2*.log"):
        try:
            if old.stat().st_mtime < cutoff:
                old.unlink()
        except OSError:
            pass


# ---------------------------------------------------------------------------------------------
# Status


DATE = re.compile(r"(\d{4})-?(\d{2})-?(\d{2})")


def _date_of(name: str) -> str:
    match = DATE.search(name)
    return f"{match.group(1)}-{match.group(2)}-{match.group(3)}" if match else ""


# What claude and codex print when a run never got past signing in. A run that fails this way
# did no work at all, and the fix is on this machine, not in the routine.
SIGN_IN_FAILURE = re.compile(r"Failed to authenticate|login reached its time limit|Invalid API key|"
                             r"Please run /login|OAuth token has expired|authentication_error|"
                             r"Not logged in|401 Unauthorized", re.IGNORECASE)


# What `claude -p` prints when it gives up waiting for the background agents a run started.
STOPPED_BACKGROUND = re.compile(r"(?m)^Background tasks still running (\S+) after the last turn \((.*?)\); stopping them\.")


# The longest a run waits for a usage limit to reset: a 5-hour window, and a little for the clock. A
# weekly limit can be days off, so a run that hits one fails at once and says so.
USAGE_LIMIT_WAIT_HOURS = 5.25


def usage_limit_allowance(routine: Routine) -> float:
    """Hours a run may last beyond its runtime-hours, so that waiting for a limit costs it no work."""
    return USAGE_LIMIT_WAIT_HOURS if routine.kind == "agent" else 0.0


def wait_out_usage_limits(env: dict) -> dict:
    """*env* set so that Claude Code waits for a usage limit to reset instead of failing the request.
    That covers its subagents: without it each one dies at the limit and stays dead until somebody
    says "continue", and an interactive session stops at a menu that also holds up its queued
    notifications (2026-12-27: six agents, two sessions). The caller's own values win."""
    env.setdefault("CLAUDE_CODE_RETRY_WATCHDOG", "1")
    env.setdefault("CLAUDE_CODE_RETRY_WATCHDOG_MAX_USAGE_LIMIT_WAIT_MS", str(int(USAGE_LIMIT_WAIT_HOURS * 3_600_000)))
    # Look every five minutes for a limit lifted early.
    env.setdefault("CLAUDE_CODE_RETRY_WATCHDOG_USAGE_LIMIT_RECHECK_MS", "300000")
    return env


CODEX_LIMIT = re.compile(r"(?m)^ERROR: You.ve hit your usage limit\b.*?try again at "
                         r"(?:([A-Z][a-z]{2}) (\d{1,2})(?:st|nd|rd|th), (\d{4}) )?(\d{1,2}:\d{2} [AP]M)")
CODEX_CONTINUE = ("The usage limit that stopped you has reset. Carry on from where you stopped. First check what "
                  "changed while you waited: time has passed, and anything you had queued or left running may have finished.\n")


def codex_limit_reset(text: str, now: dt.datetime) -> dt.datetime | None:
    """When the usage limit that ended a Codex run resets, from the end of its output; None if no
    limit ended it. Codex gives local time, with a date only when that is not today."""
    found = list(CODEX_LIMIT.finditer("\n".join(text.splitlines()[-12:])))
    if not found:
        return None
    month, day, year, clock = found[-1].groups()
    if month:
        return dt.datetime.strptime(f"{month} {day} {year} {clock}", "%b %d %Y %I:%M %p").replace(tzinfo=now.tzinfo)
    at = dt.datetime.strptime(clock, "%I:%M %p")
    reset = now.replace(hour=at.hour, minute=at.minute, second=0, microsecond=0)
    # A few minutes ago is a limit that has just reset; longer ago is tomorrow's time.
    return reset if reset > now - dt.timedelta(minutes=30) else reset + dt.timedelta(days=1)


def run_codex_through_limits(argv: list[str], log: Path, *, timeout: float | None, **command) -> int:
    """Run Codex and, each time a usage limit ends it, wait for the reset and resume its session.
    *timeout* bounds the work, not the waiting; the waits together are bounded by
    USAGE_LIMIT_WAIT_HOURS."""
    out, worked, waited, offset = command["stdout"], 0.0, 0.0, log.stat().st_size
    first = argv
    while True:
        began = time.monotonic()
        code = run_bounded(argv, timeout=None if timeout is None else max(1.0, timeout - worked), **command)
        worked += time.monotonic() - began
        if code == 0:
            return code
        with log.open("rb") as handle:
            handle.seek(offset)
            printed = handle.read().decode("utf-8", errors="replace")
        reset = codex_limit_reset(printed, now := local_clock())
        session = run_session(log.open(encoding="utf-8", errors="replace").read(16_000))
        if reset is None or session is None or session["agent"] != "codex":
            return code
        # Two minutes past the reset, as it is given only to the minute.
        pause = max(0.0, (reset - now).total_seconds()) + 120
        if waited + pause > USAGE_LIMIT_WAIT_HOURS * 3600:
            out.write(f"\n# usage limit resets at {reset:%Y-%m-%d %H:%M}, too far off to wait for\n")
            return code
        out.write(f"\n# usage limit: waiting until {now + dt.timedelta(seconds=pause):%Y-%m-%d %H:%M}, then resuming {session['id']}\n")
        out.flush()
        # Through run_bounded, so that `stop` ends the wait as it ends a run.
        run_bounded([sys.executable, "-c", f"import time; time.sleep({pause})"], timeout=None, input=None)
        waited += pause
        out.write("# usage limit: resuming\n")
        out.flush()
        offset = log.stat().st_size
        argv = [*first[:-1], "resume", session["id"], "-"]
        command["input"] = CODEX_CONTINUE


def stopped_background(text: str) -> str | None:
    """How a run whose background agents Claude stopped before they finished reads, or None."""
    match = STOPPED_BACKGROUND.search(text)
    if not match:
        return None
    agents = re.findall(r'subagent "([^"]+)"', match.group(2))
    what = f"{len(agents)} background agent{'s' if len(agents) != 1 else ''} ({', '.join(agents)})" if agents else "its background work"
    return f"could not finish: Claude stopped {what} {match.group(1)} after its last turn"


def sign_in_failure(text: str) -> str | None:
    """The runner a failed run's log could not sign in to, or None. Only a run that exited non-zero
    counts, and only its last lines, so a routine that merely discusses sign-in is not flagged."""
    code = re.search(r"(?m)^# exit (-?\d+)\s*$", text)
    if not code or code.group(1) == "0" or not SIGN_IN_FAILURE.search(text[-4000:]):
        return None
    runner = re.search(r"(?m)^# runner: (\w+)", text)
    return runner.group(1) if runner else "the agent"


def _verdict(routine: Routine, text: str) -> str:
    text = PI_NEW_SESSION.sub("", text)
    failed = sign_in_failure(text)
    if failed:
        return f"could not sign in to {failed}: nothing ran (see This machine, at the top of the Routines page)"
    stopped = stopped_background(text)
    if stopped:
        return _clip(stopped)
    pattern = routine.get("verdict")
    if pattern:
        try:
            match = re.search(pattern, text)
        except re.error:
            match = None
        if match:
            groups = [g for g in match.groups() if g] or [match.group(0)]
            return _clip(groups[0].strip())
    lines = [line.strip() for line in text.splitlines() if line.strip() and not line.startswith("#")]
    return _clip(lines[-1] if lines else "")


def _clip(text: str, limit: int = 240) -> str:
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def _git(repo: Path, *args: str) -> str | None:
    try:
        done = subprocess.run(["git", "-C", str(repo), *args], capture_output=True, text=True, timeout=20)
    except (OSError, subprocess.SubprocessError):
        return None
    return done.stdout if done.returncode == 0 else None


def recent_runs(routine: Routine, repo: Path, limit: int = RECENT) -> list[dict[str, str]]:
    """Newest first: {date, verdict, source}. Reads the routine's own reports, plus the logs that
    `run` keeps, so a routine adopted through launchd or cron is visible whatever it writes."""
    spec = routine.get("reports")
    runs: list[dict[str, str]] = []
    if spec.startswith("git:"):
        _, branch, folder = spec.split(":", 2)
        listing = _git(repo, "ls-tree", "--name-only", f"refs/heads/{branch}", f"{folder.rstrip('/')}/")
        # Journal folders also contain dated audits, archives and evidence notes.
        # Only the routine's date-named reports (including same-day b/c runs) are attempts.
        names = sorted((n for n in (listing or "").splitlines()
                        if re.fullmatch(r"\d{4}-\d{2}-\d{2}(?:-?[a-z])?\.md", Path(n).name)), reverse=True)
        for name in names[:limit]:
            text = _git(repo, "show", f"refs/heads/{branch}:{name}") or ""
            runs.append({"date": _date_of(Path(name).name), "verdict": _verdict(routine, text), "source": f"{branch}:{name}"})
    elif spec.startswith("file:"):
        for path in sorted(glob.glob(os.path.expanduser(spec[5:])), reverse=True)[:limit]:
            try:
                text = Path(path).read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            runs.append({"date": _date_of(Path(path).name), "verdict": _verdict(routine, text), "source": path})
    elif spec.startswith("log:"):
        out = _git(repo, "log", "refs/heads/main", f"-n{limit}", "-E", f"--grep={spec[4:]}", "--format=%cs%x09%h %s") or ""
        for line in out.splitlines():
            day, _, subject = line.partition("\t")
            runs.append({"date": day, "verdict": subject, "source": "main"})
    logs = RUN_LOGS / routine.name
    if logs.is_dir():
        for path in sorted(logs.glob("2*.log"), reverse=True)[:limit]:
            text = path.read_text(encoding="utf-8", errors="replace")
            runs.append({"date": _date_of(path.name), "verdict": _verdict(routine, text), "source": str(path)})
    return sorted(runs, key=lambda r: (r["date"], r["source"].endswith(".log"), r["source"]), reverse=True)[:limit]


def active_schedulers(routine: Routine, repo: Path, entry: dict) -> list[str]:
    """`adopted`, less the ones Marc said are paused: Field can see a Claude scheduled task's
    prompt but not whether the app has paused it, so that comes from this machine's config."""
    paused = set(entry.get("pausedElsewhere", []))
    return [where for where in adopted(routine, repo) if where not in paused]


def adopted(routine: Routine, repo: Path) -> list[str]:
    """Where this machine already schedules the routine, as far as can be seen from here."""
    found = []
    if routine.name in scheduled_names(repo):
        found.append("Field scheduler")
    if (LAUNCH_AGENTS / f"{LABEL_PREFIX}{routine.name}.plist").is_file():
        found.append("launchd")
    marker = f"routines/{routine.name}/ROUTINE.md"
    if CLAUDE_TASKS.is_dir():
        for skill in CLAUDE_TASKS.glob("*/SKILL.md"):
            try:
                if marker in skill.read_text(encoding="utf-8", errors="replace"):
                    found.append(f"Claude scheduled task {skill.parent.name}")
            except OSError:
                pass
    try:
        crontab = subprocess.run(["crontab", "-l"], capture_output=True, text=True, timeout=5).stdout
    except (OSError, subprocess.SubprocessError):
        crontab = ""
    if f"routines.py run {routine.name}" in crontab:
        found.append("cron")
    return found


def status_command(routine: Routine, repo: Path) -> str:
    command = routine.get("status-command")
    if not command:
        return ""
    argv = shlex.split(command)
    if argv and argv[0] == "python3":
        argv[0] = python_for_schedulers()
    try:
        done = subprocess.run(argv, cwd=repo, capture_output=True, text=True, timeout=60)
    except (OSError, subprocess.SubprocessError) as error:
        return f"({error})"
    lines = [line for line in (done.stdout or done.stderr).splitlines() if line.strip()]
    return lines[-1].strip() if lines else ""


def status(repo: Path = HERE) -> dict:
    checkout = primary_checkout(repo)
    config = load_config(repo)
    suggested = {r.name: r.get("schedule") for r in discover(repo)}
    routines = [with_overrides(r, config) for r in discover(repo)]
    now = local_clock()
    entries = []
    for r in routines:
        recent = recent_runs(r, checkout)
        found = adopted(r, checkout)
        paused = [where for where in found if where in set(entry_for(config, r.name).get("pausedElsewhere", []))]
        schedulers = [where for where in found if where not in paused]
        entry = entry_for(config, r.name)
        upcoming = next_slot(r, now) if schedulers else None
        entries.append({
            "suggestedSchedule": suggested[r.name], "config": entry, "recommended": recommendation(r),
            "runner": runner_choice(r, entry), "running": _running(r.name), "mail": mail_counts(r.name),
            "runningSince": running_since(r.name), "durations": duration_stats(r.name),
            "nextAt": upcoming.isoformat() if upcoming else None,
            "health": schedule_health(r, recent, bool(schedulers), journal_locks=journal_lock_paths(r, checkout)),
            "name": r.name, "title": r.get("title"), "summary": r.get("summary"), "kind": r.kind,
            "schedule": r.get("schedule"), "when": describe_schedule(r.get("schedule")),
            "runtimeHours": r.runtime_hours, "diskGib": r.get("disk-gib"), "quiet": r.get("quiet"),
            "needs": r.get("needs"), "cost": r.get("cost"), "journal": r.get("journal"),
            "path": f"routines/{r.name}/ROUTINE.md", "recent": recent,
            "now": status_command(r, repo), "adopted": schedulers, "pausedElsewhere": paused, "errors": r.errors,
        })
    return {"repo": str(checkout), "routines": entries, "conflicts": conflicts(routines),
            "scheduler": scheduler_state(checkout), "machine": machine_state(checkout, routines, config),
            "timezone": str(now.tzinfo), "now": now.isoformat()}


# ---------------------------------------------------------------------------------------------
# Mailbox: what a routine leaves for Marc, and what he answers


def mailbox(name: str) -> Path:
    return RUN_LOGS / name / "mailbox"


def _write_message(message: dict) -> None:
    folder = mailbox(message["routine"])
    folder.mkdir(parents=True, exist_ok=True)
    temporary = folder / f"{message['id']}.tmp"
    temporary.write_text(json.dumps(message, indent=2) + "\n", encoding="utf-8")
    temporary.replace(folder / f"{message['id']}.json")


def messages(name: str) -> list[dict]:
    """Oldest first. A routine's message is `open` until Marc answers (`answered`) or files it
    (`archived`); Marc's is `unread` until a run's `mail inbox` hands it over (`delivered`)."""
    found = []
    folder = mailbox(name)
    if folder.is_dir():
        for path in sorted(folder.glob("*.json")):
            try:
                message = json.loads(path.read_text(encoding="utf-8"))
            except (OSError, ValueError):
                continue
            if isinstance(message, dict) and MESSAGE_ID.match(str(message.get("id", ""))):
                found.append(message)
    return found


def message(name: str, message_id: str) -> dict:
    if not MESSAGE_ID.match(message_id):
        raise SystemExit(f"not a message id: {message_id!r}")
    for found in messages(name):
        if found["id"] == message_id:
            return found
    raise SystemExit(f"{name}: no message {message_id}")


def mail_counts(name: str) -> dict:
    found = messages(name)
    return {"open": sum(m["from"] == "routine" and m.get("state") == "open" for m in found),
            "unread": sum(m["from"] in INBOUND and m.get("state") == "unread" for m in found),
            "total": len(found)}


def anchor_notes(original: dict, notes: list) -> list[dict]:
    """Margin notes on *original*, after the W3C Web Annotation model countermargin uses: each keeps
    its position in the message and the quote, with a little text either side, so a reader can find
    it again. Positions are checked against the message itself; anything that does not fit is refused."""
    text = original["body"]
    anchored = []
    if not isinstance(notes, list) or len(notes) > 200:
        raise SystemExit("notes are a list of at most 200")
    for note in notes:
        try:
            start, end, comment = int(note["start"]), int(note["end"]), str(note["comment"])
        except (KeyError, TypeError, ValueError):
            raise SystemExit("a note is {start, end, comment}") from None
        if not 0 <= start < end <= len(text):
            raise SystemExit(f"a note at {start}..{end} is outside the message it answers")
        if not comment.strip() or len(comment) > 20_000:
            raise SystemExit("a note needs a comment of at most 20,000 characters")
        anchored.append({"start": start, "end": end, "quote": text[start:end], "prefix": text[max(0, start - 32):start],
                         "suffix": text[end:end + 32], "line": text.count("\n", 0, start) + 1, "comment": comment.strip()})
    return sorted(anchored, key=lambda n: (n["start"], n["end"]))


def post(name: str, sender: str, subject: str, body: str, reply_to: str | None = None,
         notes: list | None = None) -> dict:
    if sender not in SENDERS:
        raise SystemExit("a message is from the routine, from marc, or from the lander")
    if len(body) > 200_000:
        raise SystemExit("a message is at most 200,000 characters; post a path instead")
    original = message(name, reply_to) if reply_to else None
    if notes and original is None:
        raise SystemExit("margin notes answer a message; name the one they answer")
    anchored = anchor_notes(original, notes) if notes else []
    if not body.strip() and not anchored:
        raise SystemExit("an empty message")
    now = local_clock()
    item = {"id": f"{now.strftime('%Y%m%d-%H%M%S-%f')}-{sender}", "routine": name, "from": sender,
            "at": now.isoformat(), "subject": (subject.strip() or (f"Re: {original['subject']}" if original else ""))[:200]
            or "(no subject)", "body": body.rstrip() + "\n" if body.strip() else "", "replyTo": reply_to,
            "state": "open" if sender == "routine" else "unread"}
    if anchored:
        item["notes"] = anchored
    # Not the lander's: it was started by whoever started it, so a run log in its environment is a guess.
    if os.environ.get("FIELD_ROUTINE_RUN_LOG") and sender != "lander":
        item["runLog"] = os.environ["FIELD_ROUTINE_RUN_LOG"]
    _write_message(item)
    if original and original["from"] == "routine" and sender == "marc":
        original.update(state="answered", answeredAt=item["at"], answer=item["id"])
        _write_message(original)
    return item


def set_state(name: str, message_id: str, state: str) -> dict:
    item = message(name, message_id)
    allowed = {"routine": ("open", "answered", "archived"), "marc": ("unread", "delivered", "archived"),
               "lander": ("unread", "delivered", "archived")}[item["from"]]
    if state not in allowed:
        raise SystemExit(f"a message from {item['from']} is {', '.join(allowed)}")
    item["state"] = state
    _write_message(item)
    return item


def inbox(name: str, peek: bool = False) -> str:
    """Marc's undelivered messages, and the lander's word that a branch bounced, as the text a run
    reads, oldest first, each with the message it answers. Marks them delivered unless *peek*."""
    pending = [m for m in messages(name) if m["from"] in INBOUND and m.get("state") == "unread"]
    if not pending:
        return f"No new messages from Marc or the lander for {name}."
    by_id = {m["id"]: m for m in messages(name)}
    parts = [f"{len(pending)} new message(s) for {name}:"]
    for item in pending:
        sender = "the lander" if item["from"] == "lander" else "Marc"
        parts.append(f"\n--- {item['id']} · from {sender} · {item['at']} · {item['subject']}")
        quoted = by_id.get(item.get("replyTo") or "")
        notes = item.get("notes") or []
        if quoted and notes:
            parts.append(f"In answer to your message {quoted['id']} ({quoted['subject']}), "
                         f"Marc wrote {len(notes)} note(s) beside parts of it, in its order:")
            for note in notes:
                quote = " ".join(note["quote"].split())
                parts.append(f"\nOn line {note['line']}, \"{quote if len(quote) <= 300 else quote[:299] + '…'}\":\n"
                             + "\n".join("  " + line for line in note["comment"].splitlines()))
            if item["body"].strip():
                parts.append("\nAnd overall:")
        elif quoted:
            excerpt = "\n".join("> " + line for line in quoted["body"].splitlines()[:40])
            parts.append(f"In answer to your message {quoted['id']} ({quoted['subject']}):\n{excerpt}\n")
        if item["body"].strip():
            parts.append(item["body"].rstrip())
        if not peek:
            item.update(state="delivered", deliveredAt=local_clock().isoformat())
            if os.environ.get("FIELD_ROUTINE_RUN_LOG"):
                item["deliveredTo"] = os.environ["FIELD_ROUTINE_RUN_LOG"]
            _write_message(item)
    return "\n".join(parts)


# ---------------------------------------------------------------------------------------------
# What the page reads and does: detail, a report's text, start and stop, proposed edits


def _read_tail(path: Path, limit: int = 256_000) -> str:
    with path.open("rb") as handle:
        handle.seek(0, os.SEEK_END)
        size = handle.tell()
        handle.seek(max(0, size - limit))
        text = handle.read().decode("utf-8", errors="replace")
    return text if size <= limit else f"[… the first {size - limit:,} bytes are not shown]\n" + text


LOG_TAIL = 256_000
LOG_WHOLE = 16_000_000


def report_text(routine: Routine, repo: Path, source: str, whole: bool = False) -> str:
    """The text behind one entry of `recent_runs`, refusing anything that is not one of this routine's
    own reports: a runner log, a file its `reports` glob matches, or a file in its journal folder."""
    spec = routine.get("reports")
    if spec.startswith("git:") and ":" in source and not source.startswith("/"):
        _, branch, folder = spec.split(":", 2)
        ref, _, name = source.partition(":")
        if ref == branch and name.startswith(folder.rstrip("/") + "/") and ".." not in name.split("/"):
            text = _git(primary_checkout(repo), "show", f"refs/heads/{branch}:{name}")
            if text is not None:
                return text
        raise SystemExit(f"{routine.name}: {source} is not one of its reports")
    path = Path(source).expanduser()
    try:
        path = path.resolve(strict=True)
    except OSError:
        raise SystemExit(f"{routine.name}: no report at {source}") from None
    logs = (RUN_LOGS / routine.name).resolve()
    allowed = path.parent == logs and path.suffix == ".log"
    if not allowed and spec.startswith("file:"):
        allowed = str(path) in {str(Path(p).resolve()) for p in glob.glob(os.path.expanduser(spec[5:]))}
    if not allowed:
        raise SystemExit(f"{routine.name}: {source} is not one of its reports")
    # The page asks for the tail first; "show the first N bytes" asks again for the whole log.
    limit = LOG_WHOLE if whole else LOG_TAIL
    if path.suffix == ".log":
        with path.open(encoding="utf-8", errors="replace") as handle:
            session = run_session(handle.read(4000))
        if session and session["agent"] == "pi":
            return _cut_head(with_pi_steps(path.read_text(encoding="utf-8", errors="replace"), session["id"]), limit)
    return _read_tail(path, limit)


def _cut_head(text: str, limit: int) -> str:
    """*text*'s last *limit* bytes, marked the way `_read_tail` marks a cut log."""
    data = text.encode("utf-8")
    if len(data) <= limit:
        return text
    return f"[… the first {len(data) - limit:,} bytes are not shown]\n" + data[-limit:].decode("utf-8", errors="replace")


# `pi -p` says this on stderr when the runner hands it a new session id: true, and nothing to report.
PI_NEW_SESSION = re.compile(r"(?m)^Warning: No project session found with id '[^']*'; creating a new session with that id\.\n?")
# The lines the Routines page's log reader (`parseLog` in routines.html) treats as Codex markers.
LOG_MARKERS = {"user", "thinking", "codex", "exec", "tokens used"}
PI_OUTPUT_LINES, PI_THINKING_CHARS = 200, 6000


def pi_session_files(session: str) -> list[Path]:
    """A Pi run's session file, then its subagents' (pi-subagents keeps a child's session in a folder
    named for its parent's id, beside the parent's file)."""
    main = sorted(PI_SESSIONS.glob(f"*/*_{session}.jsonl"))
    if not main:
        return []
    return [main[0], *sorted(main[0].parent.glob(f"{session}/**/*.jsonl"))]


def pi_steps(session: str) -> tuple[str, str]:
    """A Pi run's steps so far, and the last thing its own (top-level) agent wrote.

    `pi -p` prints only its final answer, so a Pi routine's runner log is empty until the run ends;
    its steps are in its session files. This writes them in the marker format the Routines page
    already folds for Codex: `user` before the prompt, `thinking` before thinking, `codex` before
    what the model wrote, and `exec` before a tool call, whose header ends ` in <cwd>` and is followed
    by ` succeeded in <n>ms:` or ` failed in <n>ms:` and the output once it has one. Subagents' steps
    are interleaved by time, each marked with the agent's short id."""
    events, last_text = [], ""
    for index, path in enumerate(pi_session_files(session)):
        tag = "" if index == 0 else f"[subagent {path.stem.rsplit('_', 1)[-1][:8]}] "
        cwd, results, entries = "/", {}, []
        try:
            lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        for line in lines:
            try:
                entry = json.loads(line)
            except ValueError:
                continue  # a line Pi is still writing
            if entry.get("type") == "session":
                cwd = entry.get("cwd") or cwd
            message = entry.get("message") or {}
            if message.get("role") == "toolResult":
                results[message.get("toolCallId")] = message
            elif message.get("role") in ("user", "assistant"):
                entries.append(entry)
        if any(ch.isspace() for ch in cwd):
            cwd = "/"  # the page ends a command's header at ` in /<no spaces>`
        prompted = False
        for entry in entries:
            message, when = entry["message"], entry.get("timestamp") or ""
            if message["role"] == "user":
                if index == 0 and not prompted:
                    events.append((when, "user\n" + _content_text(message.get("content"))))
                    prompted = True
                continue
            for part in message.get("content") or []:
                kind = part.get("type")
                if kind == "thinking" and (part.get("thinking") or "").strip():
                    events.append((when, "thinking\n" + tag + _escape_markers(_clip(part["thinking"].strip(), PI_THINKING_CHARS))))
                elif kind == "text" and (part.get("text") or "").strip():
                    events.append((when, "codex\n" + tag + _escape_markers(part["text"].strip())))
                    if index == 0:
                        last_text = part["text"].strip()
                elif kind == "toolCall":
                    block = f"exec\n{tag}{_escape_markers(_pi_call(part))} in {cwd}"
                    result = results.get(part.get("id"))
                    if result is not None:
                        verdict = "failed" if result.get("isError") else "succeeded"
                        output = _content_text(result.get("content")).splitlines()
                        if len(output) > PI_OUTPUT_LINES:
                            output = output[:PI_OUTPUT_LINES] + [f"[… {len(output) - PI_OUTPUT_LINES:,} more lines]"]
                        block += f"\n {verdict} in {int(result.get('durationMs') or 0)}ms:\n" + _escape_markers("\n".join(output))
                    events.append((when, block))
            if message.get("errorMessage"):
                events.append((when, "codex\n" + tag + "error: " + _escape_markers(str(message["errorMessage"]))))
    events.sort(key=lambda event: event[0])
    return "\n".join(text for _, text in events), last_text


def _pi_call(part: dict) -> str:
    """One line (or a bash script) naming what a Pi tool call did."""
    name, args = part.get("name") or "tool", part.get("arguments") or {}
    if name == "bash" and isinstance(args.get("command"), str):
        return args["command"]
    target = args.get("path") or args.get("file_path") or args.get("description") or args.get("pattern")
    return f"{name} {target}" if isinstance(target, str) else f"{name} {_clip(json.dumps(args, ensure_ascii=False), 300)}"


def _content_text(content) -> str:
    if isinstance(content, str):
        return content
    return "\n".join(part.get("text", "") for part in content or [] if isinstance(part, dict) and part.get("type") == "text")


def _escape_markers(text: str) -> str:
    """A line that is exactly one of the page's markers would start a new step: indent it by a space."""
    return "\n".join(" " + line if line in LOG_MARKERS else line for line in text.split("\n"))


def with_pi_steps(log: str, session: str) -> str:
    """A Pi run's runner log with its session's steps put after the header, before what `pi -p`
    printed; that print is its final answer, so it is left out when it repeats the last step."""
    log = PI_NEW_SESSION.sub("", log)
    lines = log.split("\n")
    header = 0
    while header < len(lines) and lines[header].startswith("# "):
        header += 1
    steps, last_text = pi_steps(session)
    if not steps:
        return log
    rest = lines[header:]
    exits = [line for line in rest if re.fullmatch(r"# exit -?\d+\s*", line)]
    printed = "\n".join(line for line in rest if line not in exits).strip()
    tail = [] if not printed or printed == last_text else ["codex", printed]
    return "\n".join(lines[:header] + [steps] + tail + exits) + "\n"


CLAUDE_PROJECTS = Path.home() / ".claude" / "projects"
CODEX_SESSIONS = Path.home() / ".codex" / "sessions"
PI_SESSIONS = Path.home() / ".pi" / "agent" / "sessions"
SESSION_ID = re.compile(r"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")


def session_on_disk(agent: str, session: str, started: str | None = None) -> bool:
    """Whether *agent* still has *session*, so `--resume` would find it. Claude keeps a session per
    project folder (`~/.claude/projects/<folder>/<id>.jsonl`); Codex by date
    (`~/.codex/sessions/YYYY/MM/DD/rollout-...-<id>.jsonl`), so the run's start date narrows the look."""
    if not SESSION_ID.fullmatch(session or ""):
        return False
    if agent == "claude":
        return any(CLAUDE_PROJECTS.glob(f"*/{session}.jsonl"))
    if agent == "codex":
        days = []
        if started:
            try:
                day = dt.datetime.fromisoformat(started).date()
                days = [day + dt.timedelta(days=d) for d in (0, -1, 1)]
            except ValueError:
                pass
        folders = [CODEX_SESSIONS / f"{d:%Y/%m/%d}" for d in days] or [CODEX_SESSIONS]
        return any(any(folder.glob(f"rollout-*{session}.jsonl")) for folder in folders)
    if agent == "pi":
        # pi keeps a session per folder too: `~/.pi/agent/sessions/<folder>/<started>_<id>.jsonl`.
        return any(PI_SESSIONS.glob(f"*/*_{session}.jsonl"))
    return False


def run_session(head: str) -> dict | None:
    """The agent session a runner log belongs to, from its first lines: the `# session:` header the
    runner writes for Claude, or Codex's own banner (`session id: ...`)."""
    started = re.search(r"(?m)^# routine \S+ at (\S+) in (.+)$", head)
    found = re.search(r"(?m)^# session: (claude|codex|pi) (\S+)\s*$", head)
    agent, session = (found.group(1), found.group(2)) if found else (None, None)
    if not found and re.search(r"(?m)^OpenAI Codex v", head):
        banner = re.search(r"(?m)^session id: (\S+)\s*$", head)
        agent, session = ("codex", banner.group(1)) if banner else (None, None)
    if not session:
        return None
    return {"agent": agent, "id": session, "cwd": started.group(2).strip() if started else None,
            "resumable": session_on_disk(agent, session, started.group(1) if started else None)}


def run_records(routine: Routine) -> list[dict]:
    """The runner's own logs, newest first, with what their header and last lines say."""
    records = []
    logs = RUN_LOGS / routine.name
    for path in sorted(logs.glob("2*.log"), reverse=True)[:HISTORY] if logs.is_dir() else []:
        try:
            text = _read_tail(path, 64_000)
            head = path.open(encoding="utf-8", errors="replace").read(4000)
        except OSError:
            continue
        started = re.search(r"(?m)^# routine \S+ at (\S+)", head)
        runner = re.search(r"(?m)^# runner: (.+)$", head)
        code = re.search(r"(?m)^# exit (-?\d+)\s*$", text)
        records.append({"source": str(path), "startedAt": started.group(1) if started else None,
                        "scheduled": "# scheduled for" in head, "runner": runner.group(1) if runner else "",
                        "exit": int(code.group(1)) if code else None, "verdict": _verdict(routine, text),
                        "session": run_session(head),
                        "bytes": path.stat().st_size, "modifiedAt": dt.datetime.fromtimestamp(path.stat().st_mtime).astimezone().isoformat()})
    return records


def _log_ends(path: Path) -> tuple[float | None, int | None, float]:
    """A runner log's start (from its header), exit code (from its last line) and mtime, which is
    when the runner wrote that exit line. Reads 400 bytes at each end, so it is cheap per log."""
    with path.open("rb") as handle:
        head = handle.read(400).decode("utf-8", errors="replace")
        size = handle.seek(0, os.SEEK_END)
        handle.seek(max(0, size - 400))
        tail = handle.read().decode("utf-8", errors="replace")
    mtime = path.stat().st_mtime
    started = re.search(r"(?m)^# routine \S+ at (\S+)", head)
    code = re.search(r"(?m)^# exit (-?\d+)\s*$", tail)
    try:
        began = dt.datetime.fromisoformat(started.group(1)).timestamp() if started else None
    except ValueError:
        began = None
    return began, int(code.group(1)) if code else None, mtime


def duration_stats(name: str) -> dict | None:
    """How long this routine's finished runs on this machine took, over the last HISTORY runner
    logs: median, mean, sample standard deviation, range and count. Only exit-0 runs count, since
    a run that failed at once or was stopped says nothing about how long the work takes. `late`
    is when a run going now is worth a look: one standard deviation past the median (with one
    run, its time)."""
    logs = RUN_LOGS / name
    seconds = []
    for path in sorted(logs.glob("2*.log"), reverse=True)[:HISTORY] if logs.is_dir() else []:
        try:
            began, code, ended = _log_ends(path)
        except OSError:
            continue
        if began is not None and code == 0:
            seconds.append(max(0.0, ended - began))
    if not seconds:
        return None
    seconds.sort()
    n = len(seconds)
    median = seconds[n // 2] if n % 2 else (seconds[n // 2 - 1] + seconds[n // 2]) / 2
    mean = sum(seconds) / n
    sd = math.sqrt(sum((x - mean) ** 2 for x in seconds) / (n - 1)) if n > 1 else 0.0
    return {"runs": n, "median": round(median), "mean": round(mean), "sd": round(sd),
            "late": round(median + sd if n > 1 else seconds[-1]),
            "min": round(seconds[0]), "max": round(seconds[-1])}


def running_since(name: str) -> str | None:
    """When the run going now started, from last-run.json; None when nothing is running."""
    if not _running(name):
        return None
    try:
        return json.loads((RUN_LOGS / name / "last-run.json").read_text()).get("startedAt")
    except (OSError, ValueError):
        return None


# ---------------------------------------------------------------------------------------------
# Picking up a run: its own session again, or a fresh one from a brief


def own_log(routine: Routine, source: str) -> Path:
    """*source* as one of *routine*'s runner logs, or a refusal: nothing else may be resumed."""
    try:
        path = Path(source).expanduser().resolve(strict=True)
    except OSError:
        raise SystemExit(f"{routine.name}: no run log at {source}") from None
    if path.parent != (RUN_LOGS / routine.name).resolve() or path.suffix != ".log":
        raise SystemExit(f"{routine.name}: {source} is not one of its run logs")
    return path


def agent_env() -> dict:
    """What a run's agent sees, for an interactive session started from the page: the tool PATHs
    and the scheduler job's variables (the Claude token), the job's value winning."""
    env = dict(os.environ)
    env["PATH"] = os.pathsep.join([env.get("PATH", "")] + [str(Path.home() / ".local" / "bin"), "/opt/homebrew/bin", "/usr/local/bin"])
    return with_job_environment(env, job_wins=True)


def resume_argv(routine: Routine, source: str) -> tuple[list[str], Path]:
    """The command that opens a run's own agent session again, and the folder it must run in (a
    Claude session belongs to the folder it was made in)."""
    sys.path.insert(0, str(TOOLS))
    import field_agent  # noqa: PLC0415
    path = own_log(routine, source)
    session = run_session(path.open(encoding="utf-8", errors="replace").read(4000))
    if session is None:
        raise SystemExit(f"{routine.name}: that run recorded no agent session (runs before 2026-12-03 did not); use Hand off")
    exe = field_agent.find_executable(session["agent"])
    if exe is None:
        raise SystemExit(f"{session['agent']} is not installed on this machine")
    cwd = Path(session["cwd"] or primary_checkout(HERE))
    if not cwd.is_dir():
        raise SystemExit(f"the run's folder {cwd} is gone, and its session belongs to it; use Hand off")
    if session["agent"] == "claude":
        live = False
        if _running(routine.name):
            last = json.loads((path.parent / "last-run.json").read_text())
            if Path(last["log"]).resolve() == path:
                live = True
                current = last.get("session", {})
                if not current.get("job") or current.get("id") != session["id"]:
                    raise SystemExit("This run started without live attachment. Continue once it finishes.")
        import routine_claude
        try:
            rows = routine_claude.jobs(exe, cwd, agent_env())
        except (OSError, ValueError, subprocess.SubprocessError) as exc:
            raise SystemExit(f"Cannot check for a live Claude session: {exc}") from None
        for row in rows:
            if row.get("sessionId") == session["id"] and row.get("pid"):
                if row.get("kind") == "background":
                    return [exe, "attach", row["id"]], cwd
                raise SystemExit("This conversation is already open in another Claude process.")
        if live:
            raise SystemExit("Claude is changing state. Refresh the run and try again.")
    if not session["resumable"]:
        raise SystemExit(f"{routine.name}: {session['agent']} no longer has session {session['id']}; use Hand off")
    argv = {"claude": [exe, "--resume", session["id"]], "pi": [exe, "--session", session["id"]]}.get(
        session["agent"], [exe, "resume", session["id"]])
    return argv, cwd


def record_pickup(routine: Routine, source: str, how: str) -> dict | None:
    """Note in last-run.json that someone picked up the routine's latest run, when that run failed
    or was interrupted, so the health audit stops raising it: `resume`, `handoff` and `picked-up`
    call this. A pickup acknowledges the failure; it does not claim the work then succeeded.
    Returns the note, or None when *source* is not the latest run, that run succeeded, or another
    run holds the lock (its record is a different run's)."""
    path = own_log(routine, source)
    try:
        with routine_lock(routine.name):
            record = RUN_LOGS / routine.name / "last-run.json"
            try:
                state = json.loads(record.read_text())
            except (OSError, ValueError):
                return None
            if not state.get("log") or Path(state["log"]).expanduser().resolve() != path or state.get("exit") == 0:
                return None
            note = {"by": how, "at": local_clock().isoformat()}
            state["pickedUp"] = note
            temporary = record.with_suffix(".tmp")
            temporary.write_text(json.dumps(state, indent=2) + "\n")
            temporary.replace(record)
            return note
    except RuntimeError:
        return None


BRANCH_MENTION = re.compile(r"\b(?:docs|nightly|claude|codex|routines|scout)/[A-Za-z0-9][A-Za-z0-9._/-]*[A-Za-z0-9]")


def run_outcome(text: str) -> str:
    """What a run said last: Codex's final message, or the last lines of a plain log."""
    lines = PI_NEW_SESSION.sub("", text).split("\n")
    if "tokens used" in lines:
        end = len(lines) - 1 - lines[::-1].index("tokens used")
        marks = [i for i, line in enumerate(lines[:end]) if line == "codex"]
        if marks:
            return "\n".join(lines[marks[-1] + 1:end]).strip()
    body = [line for line in lines if line.strip() and not line.startswith("# ")]
    return "\n".join(body[-40:])


def handoff_brief(routine: Routine, source: str, repo: Path) -> Path:
    """A brief of one run for a fresh agent session: what ran, how it ended, what it said last,
    the branches it names, and what is open in its mailbox. Written beside the run's logs."""
    path = own_log(routine, source)
    head = path.open(encoding="utf-8", errors="replace").read(4000)
    text = _read_tail(path, 400_000)
    began, code, ended = _log_ends(path)
    runner = re.search(r"(?m)^# runner: (.+)$", head)
    runner_name = runner.group(1) if runner else ("codex" if re.search(r"(?m)^OpenAI Codex v", head) else "unknown")
    session = run_session(head)
    took = f", took {round((ended - began) / 60)} min" if began and code is not None else ""
    # Only names that are branches here: a log is full of paths such as public/docs/x.md.
    local = set((_git(primary_checkout(repo), "for-each-ref", "--format=%(refname:short)", "refs/heads") or "").split())
    branches = []
    for found in BRANCH_MENTION.findall(text):
        if found in local and found not in branches:
            branches.append(found)
    open_mail = [m for m in messages(routine.name) if m.get("from") == "routine" and m.get("state") == "open"]
    started_at = dt.datetime.fromtimestamp(began).astimezone().isoformat(timespec="minutes") if began else "unknown"
    lines = [
        f"# Handoff: {routine.get('title') or routine.name}, the run of {started_at}",
        "",
        f"You are picking up a run of the Field·4 routine `{routine.name}` with Marc, who is here now.",
        f"The routine is `routines/{routine.name}/ROUTINE.md` (read main's copy:",
        f"`git -C {primary_checkout(repo)} show main:routines/{routine.name}/ROUTINE.md`).",
        "",
        "## The run",
        "",
        f"- Started {started_at}; runner {runner_name}; "
        + (f"exit {code}{took}." if code is not None else "no exit line, so it was stopped or is still going."),
        f"- Its full log is `{path}` ({path.stat().st_size:,} bytes). It is long: read its end first,"
        f" `tail -n 200 {path}`, then search it for what you need.",
    ]
    stopped = stopped_background(text)
    if stopped:
        lines.append(f"- {stopped.removeprefix('could not finish: ')}, so their work is unfinished:"
                     " look in their worktrees before starting anything again.")
    if session:
        lines.append(f"- Its own {session['agent']} session was `{session['id']}`"
                     + ("" if session["resumable"] else ", which no longer exists") + ".")
    if branches:
        lines += ["", "## Branches it names", ""] + [f"- `{b}`" for b in branches[:20]]
    if open_mail:
        lines += ["", "## Waiting for Marc in its mailbox", ""] + [f"- `{m['id']}`: {m.get('subject', '')}" for m in open_mail]
    lines += ["", "## What it said last", "", run_outcome(text) or "(nothing)", "",
              "## Now", "",
              "Start by telling Marc, in a few lines, what the run did and what it left open, then ask",
              "what he wants to change. Work on the branches it left, in a worktree "
              f"(`python3 {primary_checkout(repo)}/tools/worktree_seed.py`), and land through the queue as the routine does.", ""]
    handoffs = RUN_LOGS / routine.name / "handoffs"
    handoffs.mkdir(parents=True, exist_ok=True)
    brief = handoffs / f"{path.stem}.md"
    brief.write_text("\n".join(lines), encoding="utf-8")
    return brief


def handoff_argv(routine: Routine, source: str, repo: Path) -> tuple[list[str], Path]:
    """A fresh interactive session of the run's agent (or this machine's default), told to read
    the brief and carry on from it, in the primary checkout."""
    sys.path.insert(0, str(TOOLS))
    import field_agent  # noqa: PLC0415
    brief = handoff_brief(routine, source, repo)
    head = own_log(routine, source).open(encoding="utf-8", errors="replace").read(4000)
    runner = re.search(r"(?m)^# runner: (claude|codex|pi)\b", head)
    agent = runner.group(1) if runner else ("codex" if re.search(r"(?m)^OpenAI Codex v", head) else runner_choice(routine, {})["runner"])
    if agent not in ("claude", "codex", "pi"):
        agent = "claude"
    exe = field_agent.find_executable(agent)
    if exe is None:
        raise SystemExit(f"{agent} is not installed on this machine")
    prompt = (f"Read {brief}: a handoff from a run of the Field·4 routine {routine.name}. "
              "Then carry on from where that run stopped, with Marc.")
    return [exe, prompt], primary_checkout(repo)


def exec_in_terminal(argv: list[str], cwd: Path, note: str) -> int:
    """Become *argv* in *cwd*, keeping the terminal: the page's Field terminal runs this command."""
    print(note, flush=True)
    os.chdir(cwd)
    os.execvpe(argv[0], argv, wait_out_usage_limits(agent_env()))
    return 0  # not reached


def detail(name: str, repo: Path) -> dict:
    definition = find(name, repo)
    checkout = primary_checkout(repo)
    config = load_config(repo)
    entry = entry_for(config, name)
    routine = with_overrides(definition, config)
    paths = run_paths(repo)
    playbook = routine.folder / "PLAYBOOK.md"
    companions = {path.name: path.read_text(encoding="utf-8") for path in sorted(routine.folder.glob("*.md"))
                  if EDITABLE_FILE.fullmatch(path.name) and path.name not in ("ROUTINE.md", "PLAYBOOK.md")}
    try:
        last = json.loads((RUN_LOGS / name / "last-run.json").read_text())
    except (OSError, ValueError):
        last = None
    choice = runner_choice(routine, entry)
    sys.path.insert(0, str(TOOLS))
    import llms  # noqa: PLC0415
    registry = llms.load()
    inherited = llms.resolve("routines", data=registry)
    return {
        "name": name, "title": routine.get("title"), "kind": routine.kind, "meta": definition.meta,
        # The CLI registrations the page offers, this routine's own choice, and what it inherits without one.
        "llm": {"chosen": registry["uses"].get(f"routine.{name}", ""), "inherits": llms.describe(inherited),
                "registrations": {n: llms.describe(r) for n, r in sorted(registry["registrations"].items())
                                  if llms.kind_of(r) == "cli"}},
        "definition": (routine.folder / "ROUTINE.md").read_text(encoding="utf-8"),
        "playbook": playbook.read_text(encoding="utf-8") if playbook.is_file() else None,
        # The playbook's companions (a build agent's MISSION.md, say), shown and edited like it.
        "files": companions,
        "prompt": stub_prompt(routine, paths, entry.get("note", "")) if routine.kind == "agent" else None,
        "command": routine.get("command") or None,
        "config": entry, "recommended": recommendation(definition), "runner": choice,
        "argv": (agent_argv(choice, scheduled=True) if routine.kind == "agent" else shlex.split(routine.get("command"))),
        "schedule": routine.get("schedule"), "suggestedSchedule": definition.get("schedule"),
        "when": describe_schedule(routine.get("schedule")),
        "reports": recent_runs(routine, checkout, HISTORY), "runs": run_records(routine),
        "running": _running(name), "lastRun": last, "mailbox": messages(name), "paths": paths,
        "runningSince": running_since(name), "durations": duration_stats(name),
    }


def start(routine: Routine, repo: Path, runner: str | None = None, model: str | None = None,
          effort: str | None = None) -> dict:
    """`run` in a process of its own, so the page that asked can return at once."""
    if _running(routine.name):
        raise SystemExit(f"{routine.name} is already running")
    folder = RUN_LOGS / routine.name
    folder.mkdir(parents=True, exist_ok=True)
    argv = [python_for_schedulers(), str(TOOLS / "routines.py"), "--repo", str(repo), "run", routine.name]
    for flag, value in (("--runner", runner), ("--model", model), ("--effort", effort)):
        if value:
            argv += [flag, value]
    with (folder / "start.out").open("ab") as out:
        process = subprocess.Popen(argv, cwd=primary_checkout(repo), stdin=subprocess.DEVNULL, stdout=out,
                                   stderr=subprocess.STDOUT, start_new_session=True)
    return {"name": routine.name, "pid": process.pid, "argv": argv}


def stop(routine: Routine) -> dict:
    """SIGTERM to the runner holding the routine's lock; its handler ends the agent's process group
    and writes the log's closing lines."""
    if not _running(routine.name):
        raise SystemExit(f"{routine.name} is not running under Field's runner")
    try:
        state = json.loads((RUN_LOGS / routine.name / "last-run.json").read_text())
        pid = int(state["pid"])
    except (OSError, ValueError, KeyError, TypeError):
        raise SystemExit(f"{routine.name}: the running runner did not record its pid") from None
    os.kill(pid, signal.SIGTERM)
    return {"name": routine.name, "pid": pid, "signal": "SIGTERM"}


def check_routine(r: Routine, repo: Path) -> list[str]:
    """The faults in one parsed routine, checking the paths it names against *repo*."""
    faults = []
    where = f"routines/{r.name}/ROUTINE.md"
    faults += [f"{where}: {e}" for e in r.errors]
    if not NAME.match(r.name):
        faults.append(f"{where}: folder name is not a routine name")
    if r.get("name") != r.name:
        faults.append(f"{where}: name {r.get('name')!r} differs from its folder")
    faults += [f"{where}: missing `{k}`" for k in REQUIRED if not r.get(k)]
    faults += [f"{where}: unknown key `{k}`" for k in r.meta if k not in KNOWN]
    if r.kind not in KINDS:
        faults.append(f"{where}: kind must be one of {', '.join(KINDS)}")
    if r.kind == "command":
        argv = shlex.split(r.get("command"))
        if not argv:
            faults.append(f"{where}: a command routine needs `command`")
        else:
            scripts = [a for a in argv if a.startswith("routines/") or a.startswith("tools/")]
            faults += [f"{where}: command names {a}, which does not exist" for a in scripts if not (repo / a).exists()]
        faults += [f"{where}: `{k}` is for agent routines" for k in ("runner", "claude-model", "codex-model", "effort") if r.get(k)]
    if r.get("runner") and r.get("runner") not in RUNNERS:
        faults.append(f"{where}: runner must be one of {', '.join(RUNNERS)}")
    faults += [f"{where}: {k} {r.get(k)!r} is not a model name" for k in ("claude-model", "codex-model")
               if r.get(k) and not MODEL.match(r.get(k))]
    if r.get("effort") and r.get("effort") not in EFFORTS:
        faults.append(f"{where}: effort must be one of {', '.join(EFFORTS)}")
    if not cron_valid(r.get("schedule")):
        faults.append(f"{where}: schedule {r.get('schedule')!r} is not a five-field cron expression")
    if not math.isfinite(r.runtime_hours) or r.runtime_hours <= 0:
        faults.append(f"{where}: runtime-hours must be a positive number")
    try:
        disk = float(r.get("disk-gib", "0"))
        if not math.isfinite(disk) or disk < 0:
            raise ValueError()
    except ValueError:
        faults.append(f"{where}: disk-gib must be finite and non-negative")
    spec = r.get("reports")
    if spec and not (spec == "runs" or re.match(r"^(git:[^:]+:.+|file:.+|log:.+)$", spec)):
        faults.append(f"{where}: reports must be runs, git:<branch>:<folder>, file:<glob> or log:<regex>")
    if r.get("verdict"):
        try:
            re.compile(r.get("verdict"))
        except re.error as error:
            faults.append(f"{where}: verdict is not a regex ({error})")
    if r.get("branches"):
        try:
            re.compile(r.get("branches"))
        except re.error as error:
            faults.append(f"{where}: branches is not a regex ({error})")
    for linked in re.findall(r"\$REPO/(routines/[\w./-]+|tools/[\w./-]+)", r.body):
        if not (repo / linked).exists():
            faults.append(f"{where}: refers to $REPO/{linked}, which does not exist")
    return faults


# A file the page may show and land: ROUTINE.md, PLAYBOOK.md, or an upper-case companion beside them.
EDITABLE_FILE = re.compile(r"[A-Z][A-Z_]{0,40}\.md")


def propose_edit(name: str, repo: Path, filename: str, text: str, note: str = "", enqueue: bool = True) -> dict:
    """Commit *text* as `routines/<name>/<filename>` on a new branch off `main` and hand it to the
    landing queue. Plumbing only: no worktree, no checkout touched, so it is safe beside running
    sessions. A ROUTINE.md that fails `check` is refused before anything is written."""
    routine = find(name, repo)
    if filename not in ("ROUTINE.md", "PLAYBOOK.md") and not (
            EDITABLE_FILE.fullmatch(filename) and filename in os.listdir(routine.folder)):  # exact case, even on APFS
        raise SystemExit("only ROUTINE.md, PLAYBOOK.md and a routine's existing upper-case .md files are edited from here")
    if not text.strip():
        raise SystemExit("refusing to land an empty file")
    text = text.replace("\r\n", "\n")
    if not text.endswith("\n"):
        text += "\n"
    checkout = primary_checkout(repo)
    if filename == "ROUTINE.md":
        import tempfile  # noqa: PLC0415
        with tempfile.TemporaryDirectory() as scratch:
            probe = Path(scratch) / name / "ROUTINE.md"
            probe.parent.mkdir()
            probe.write_text(text, encoding="utf-8")
            faults = check_routine(parse_routine(probe), checkout)
        if faults:
            raise SystemExit("the edited routine does not pass check:\n" + "\n".join(faults))
    path = f"routines/{name}/{filename}"
    current = _git(checkout, "show", f"refs/heads/main:{path}")
    if current == text:
        return {"name": name, "file": path, "branch": None, "message": "no change from main"}

    def git(*args: str, stdin: str | None = None, env: dict | None = None) -> str:
        done = subprocess.run(["git", "-C", str(checkout), *args], input=stdin, capture_output=True, text=True,
                              env=env, timeout=60)
        if done.returncode != 0:
            raise SystemExit(f"git {args[0]} failed: {done.stderr.strip()}")
        return done.stdout.strip()

    import tempfile  # noqa: PLC0415
    base = git("rev-parse", "refs/heads/main")
    blob = git("hash-object", "-w", "--stdin", stdin=text)
    stamp = local_clock().strftime("%Y%m%d-%H%M%S")
    branch = f"routines/{name}-{stamp}"
    with tempfile.TemporaryDirectory() as scratch:
        # Only these three commands see the scratch index; the environment is built per call.
        env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        env["GIT_INDEX_FILE"] = str(Path(scratch) / "index")
        git("read-tree", base, env=env)
        git("update-index", "--add", "--cacheinfo", f"100644,{blob},{path}", env=env)
        tree = git("write-tree", env=env)
    subject = f"routines/{name}: {note.strip()[:72] if note.strip() else f'edit {filename} from the Routines page'}"
    commit = git("commit-tree", tree, "-p", base, "-m", subject + "\n\nEdited on Field's Routines page.")
    git("update-ref", f"refs/heads/{branch}", commit, "0" * 40)
    result = {"name": name, "file": path, "branch": branch, "commit": commit, "base": base}
    if enqueue:
        done = subprocess.run([python_for_schedulers(), str(checkout / "tools" / "land.py"), "enqueue", branch,
                               "--by", "Routines page", "--note", f"{filename} for {name}"],
                              cwd=checkout, capture_output=True, text=True, timeout=120)
        result["enqueue"] = {"exit": done.returncode, "output": (done.stdout + done.stderr).strip()}
    return result


# ---------------------------------------------------------------------------------------------
# Check


def check(repo: Path = HERE) -> list[str]:
    faults = []
    routines = discover(repo)
    if not routines:
        faults.append("no routines/*/ROUTINE.md found")
    for r in routines:
        faults += check_routine(r, repo)
    return faults


# ---------------------------------------------------------------------------------------------
# Command line


def _print_status(report: dict) -> None:
    for entry in report["routines"]:
        last = entry["recent"][0] if entry["recent"] else None
        print(f"{entry['name']:<18} {entry['when']:<28} {entry['kind']:<8} "
              + (f"last {last['date']}: {last['verdict']}" if last else "no runs found"))
        health = entry.get("health", {})
        if health:
            print(f"{'':<18} {health['state']}: {health['message']} "
                  f"(expected {health['expectedAt']}; timezone {health['timezone']})")
        if entry["now"]:
            print(f"{'':<18} now: {entry['now']}")
        if entry["adopted"]:
            print(f"{'':<18} scheduled here by: {', '.join(entry['adopted'])}")
    for line in report["conflicts"]:
        print(f"warning: {line}")


def notify_health(report: dict) -> bool:
    """Notify on newly actionable states, not on every periodic check or recovery."""
    path = RUN_LOGS / "audit-notifications.json"
    with routine_lock("_audit-notifications"):
        try:
            previous = json.loads(path.read_text(encoding="utf-8"))
            if not isinstance(previous, dict):
                previous = {}
        except (OSError, ValueError):
            previous = {}
        current = {}
        for entry in report["routines"]:
            state = entry["health"]["state"]
            name = entry["name"]
            if state in ("overdue", "interrupted", "failed"):
                current[name] = state
            elif state == "unknown" and name in previous:
                current[name] = previous[name]
        changed = {name: state for name, state in current.items() if previous.get(name) != state}
        if changed:
            message = "; ".join(f"{name}: {state}" for name, state in sorted(changed.items()))
            if sys.platform != "darwin":
                print(f"routine notification unavailable on {sys.platform}: {message}", file=sys.stderr)
                return False
            try:
                result = subprocess.run(
                    ["osascript", "-e", "on run argv", "-e",
                     'display notification (item 1 of argv) with title "Field routines"',
                     "-e", "end run", message], capture_output=True, text=True, timeout=15,
                )
            except (OSError, subprocess.SubprocessError) as exc:
                print(f"routine notification failed: {exc}", file=sys.stderr)
                return False
            if result.returncode:
                print(f"routine notification failed: {result.stderr.strip()}", file=sys.stderr)
                return False
            print(f"routine notification submitted to macOS: {message}", file=sys.stderr)
        path.parent.mkdir(parents=True, exist_ok=True)
        temporary = path.with_suffix(".tmp")
        temporary.write_text(json.dumps(current, indent=2) + "\n", encoding="utf-8")
        temporary.replace(path)
        return True


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--repo", type=Path, default=HERE, help=argparse.SUPPRESS)
    sub = parser.add_subparsers(dest="mode", required=True)
    sub.add_parser("list", help="One line per routine.")
    p_status = sub.add_parser("status", help="How each routine last went, where it is scheduled, and schedule clashes.")
    p_status.add_argument("--json", action="store_true")
    p_audit = sub.add_parser("audit", help="Report scheduled-run health; exit 1 on failures, 2 on unknown health.")
    p_audit.add_argument("--json", action="store_true")
    p_audit.add_argument("--notify", action="store_true", help="Notify on newly actionable states on macOS.")
    p_install = sub.add_parser("install", help="Render a routine for a scheduler.")
    p_install.add_argument("name")
    p_install.add_argument("--harness", choices=HARNESSES, default="prompt")
    p_install.add_argument("--apply", action="store_true", help="launchd only: write the LaunchAgent and load it.")
    p_install.add_argument("--json", action="store_true")
    p_run = sub.add_parser("run", help="Run a routine now, as a scheduler would.")
    p_run.add_argument("name")
    p_run.add_argument("--catch-up", action="store_true", help="Run the latest missing slot once; never replay older slots.")
    p_run.add_argument("--dry-run", action="store_true", help="Print what would run, and the prompt, and stop.")
    p_run.add_argument("--scheduled-slot", help=argparse.SUPPRESS)
    for p_with_runner in (p_run,):
        p_with_runner.add_argument("--runner", choices=RUNNERS)
        p_with_runner.add_argument("--model")
        p_with_runner.add_argument("--effort", choices=EFFORTS)
    p_tick = sub.add_parser("tick", help="Run due routines once per schedule slot (with no names: the enabled ones in config.json).")
    p_tick.add_argument("names", nargs="*")
    p_tick.add_argument("--dry-run", action="store_true")
    p_scheduler = sub.add_parser("install-scheduler", help="Install the Field dispatcher's single wake-up job.")
    p_scheduler.add_argument("names", nargs="*", help="A fixed list of routines; with none, it dispatches whatever config.json enables.")
    p_scheduler.add_argument("--agent", choices=RUNNERS)
    p_scheduler.add_argument("--env", action="append", default=[], metavar="NAME",
                             help="Hand NAME to every run (value read without echo, or from piped stdin); a reinstall keeps it.")
    p_scheduler.add_argument("--unset-env", action="append", default=[], metavar="NAME")
    p_scheduler.add_argument("--apply", action="store_true")
    p_scheduler.add_argument("--json", action="store_true")
    p_sign_in = sub.add_parser("check-sign-in", help="Ask a runner for one word, the way a scheduled run would: does its sign-in work unattended?")
    p_sign_in.add_argument("--runner", choices=["claude", "codex"], default="claude")
    p_sign_in.add_argument("--json", action="store_true")
    p_unscheduler = sub.add_parser("uninstall-scheduler", help="Stop Field's dispatcher and retire its job file.")
    p_unscheduler.add_argument("--json", action="store_true")
    p_configure = sub.add_parser("configure", help="Change this machine's choices for a routine (empty string = the routine's own).")
    p_configure.add_argument("name")
    p_configure.add_argument("--enabled", choices=("yes", "no"))
    p_configure.add_argument("--schedule")
    p_configure.add_argument("--runner")
    p_configure.add_argument("--model")
    p_configure.add_argument("--effort")
    p_configure.add_argument("--note-stdin", action="store_true", help="Replace the standing note with stdin.")
    p_configure.add_argument("--paused-elsewhere", metavar="SCHEDULER", help="Another scheduler of it (as status names it) is paused.")
    p_configure.add_argument("--resumed-elsewhere", metavar="SCHEDULER", help="That scheduler is back on.")
    p_configure.add_argument("--json", action="store_true")
    p_detail = sub.add_parser("detail", help="Everything the Routines page shows about one routine.")
    p_detail.add_argument("name")
    p_detail.add_argument("--json", action="store_true")
    p_show = sub.add_parser("show", help="The text of one report or runner log.")
    p_show.add_argument("name")
    p_show.add_argument("source")
    p_show.add_argument("--whole", action="store_true", help=f"Up to {LOG_WHOLE // 1_000_000} MB, not the last {LOG_TAIL // 1000} kB.")
    p_show.add_argument("--json", action="store_true")
    p_resume = sub.add_parser("resume", help="Open a run's own agent session again, here (the Routines page runs this in a Field terminal).")
    p_resume.add_argument("name")
    p_resume.add_argument("source", help="The run's log, as the Runs tab lists it.")
    p_resume.add_argument("--print", action="store_true", help="Print the command instead of running it.")
    p_handoff = sub.add_parser("handoff", help="Brief a fresh agent session on a run, and start it here.")
    p_handoff.add_argument("name")
    p_handoff.add_argument("source")
    p_handoff.add_argument("--print", action="store_true", help="Write the brief and print the command instead of running it.")
    p_picked = sub.add_parser("picked-up", help="Note that a failed run was taken over some other way (a headless `claude -p --resume`, say), so the audit stops raising it.")
    p_picked.add_argument("name")
    p_picked.add_argument("source", help="The run's log.")
    p_picked.add_argument("--by", default="by hand", help="Who or how, for the record.")
    p_picked.add_argument("--json", action="store_true")
    p_start = sub.add_parser("start", help="`run` in the background; returns at once.")
    p_start.add_argument("name")
    p_start.add_argument("--runner", choices=RUNNERS)
    p_start.add_argument("--model")
    p_start.add_argument("--effort", choices=EFFORTS)
    p_start.add_argument("--json", action="store_true")
    p_stop = sub.add_parser("stop", help="Stop a run started by Field's runner.")
    p_stop.add_argument("name")
    p_stop.add_argument("--json", action="store_true")
    p_mail = sub.add_parser("mail", help="A routine's mailbox (routines/MAILBOX.md).")
    mail = p_mail.add_subparsers(dest="mail", required=True)
    m_inbox = mail.add_parser("inbox", help="For a run: Marc's new messages and the lander's bounces, marked delivered.")
    m_inbox.add_argument("name", nargs="?", default=os.environ.get("FIELD_ROUTINE_NAME"))
    m_inbox.add_argument("--peek", action="store_true")
    m_post = mail.add_parser("post", help="Leave Marc a message (body on stdin).")
    m_post.add_argument("name", nargs="?", default=os.environ.get("FIELD_ROUTINE_NAME"))
    m_post.add_argument("--subject", default="")
    m_post.add_argument("--from", dest="sender", choices=SENDERS, default="routine")
    m_post.add_argument("--json", action="store_true")
    m_reply = mail.add_parser("reply", help="Answer a message (body on stdin); from Marc unless --from routine.")
    m_reply.add_argument("name")
    m_reply.add_argument("id")
    m_reply.add_argument("--subject", default="")
    m_reply.add_argument("--from", dest="sender", choices=("routine", "marc"), default="marc")
    m_reply.add_argument("--json-stdin", action="store_true",
                         help='stdin is {"body": ..., "notes": [{"start", "end", "comment"}]}: margin notes on the message')
    m_reply.add_argument("--json", action="store_true")
    m_list = mail.add_parser("list")
    m_list.add_argument("name")
    m_list.add_argument("--json", action="store_true")
    for state, verb in (("archived", "archive"), ("open", "reopen")):
        m_state = mail.add_parser(verb)
        m_state.add_argument("name")
        m_state.add_argument("id")
        m_state.add_argument("--json", action="store_true")
        m_state.set_defaults(state=state)
    p_edit = sub.add_parser("propose-edit", help="Land a new ROUTINE.md, PLAYBOOK.md or companion .md (stdin) through the queue.")
    p_edit.add_argument("name")
    p_edit.add_argument("--file", default="ROUTINE.md")
    p_edit.add_argument("--note", default="")
    p_edit.add_argument("--no-enqueue", action="store_true")
    p_edit.add_argument("--json", action="store_true")
    sub.add_parser("check", help="Validate every routines/*/ROUTINE.md.")
    args = parser.parse_args(argv)
    repo = args.repo.resolve()

    if args.mode == "list":
        for r in discover(repo):
            print(f"{r.name:<18} {describe_schedule(r.get('schedule')):<28} {r.kind:<8} {r.get('summary')}")
        return 0
    if args.mode in ("status", "audit"):
        report = status(repo)
        if args.json:
            print(json.dumps(report, indent=2))
        else:
            _print_status(report)
        if args.mode == "audit":
            if args.notify and not notify_health(report):
                return 2
            if any(r["health"]["state"] in ("overdue", "interrupted", "failed") for r in report["routines"]):
                return 1
            if any(r["health"]["state"] == "unknown" for r in report["routines"]):
                return 2
        return 0
    if args.mode == "install":
        routine = find(args.name, repo)
        rendered = render_install(routine, args.harness, repo)
        if args.apply:
            if args.harness != "launchd":
                raise SystemExit("--apply installs launchd agents only; for cron use `crontab -e`, for an agent paste the prompt")
            print(apply_launchd(rendered, routine))
            return 0
        print(json.dumps(rendered, indent=2) if args.json else rendered["text"])
        return 0
    def emit(value, text: str | None = None) -> int:
        print(json.dumps(value, indent=2) if getattr(args, "json", False) else (text if text is not None else value))
        return 0

    if args.mode == "run":
        slot = dt.datetime.fromisoformat(args.scheduled_slot) if args.scheduled_slot else None
        if slot is not None and slot.tzinfo is None:
            raise SystemExit("--scheduled-slot needs an offset")
        return run(find(args.name, repo), repo, args.dry_run, args.catch_up, scheduled_slot=slot,
                   runner=args.runner, model=args.model, effort=args.effort)
    if args.mode == "tick" and not args.names:
        # Config mode: whatever this machine enabled. A routine that has gone from the checkout or
        # whose schedule the dispatcher cannot read is reported and skipped, not fatal to the rest.
        known = {r.name for r in discover(repo)}
        names = []
        for name in sorted(enabled_names(load_config(repo))):
            if name not in known:
                print(f"{name}: enabled but there is no routines/{name}/ROUTINE.md", file=sys.stderr)
                continue
            try:
                factory_routines([name], repo)
            except SystemExit as exc:
                print(exc, file=sys.stderr)
                continue
            names.append(name)
        return tick(factory_routines(names, repo), repo, args.dry_run, detach=True) if names else (heartbeat() or 0) if not args.dry_run else 0
    if args.mode in ("tick", "install-scheduler"):
        routines = factory_routines(args.names, repo)
        if args.mode == "tick":
            return tick(routines, repo, args.dry_run, detach=True)
        env = {k: v for k, v in scheduler_environment().items() if k != "FIELD_AGENT"}
        for name in args.env + args.unset_env:
            if not ENV_NAME.fullmatch(name) or name == "FIELD_AGENT":
                parser.error(f"not an environment variable name for --env: {name!r}" if name != "FIELD_AGENT"
                             else "FIELD_AGENT comes from --agent")
        for name in args.unset_env:
            env.pop(name, None)
        if args.apply:
            for name in args.env:
                env[name] = read_env_value(name)
        job = scheduler_plist(repo, [r.name for r in routines], args.agent, env)
        body = plistlib.dumps(job)
        if args.apply:
            if sys.platform != "darwin":
                parser.error("install-scheduler --apply requires launchd; invoke tick from your system timer")
            RUN_LOGS.mkdir(parents=True, exist_ok=True)
            if not routines and not config_path().exists():
                # Keep what a fixed-list install was running before it switches to the configuration.
                with config_lock():
                    save_config(load_config(repo))
            with routine_lock(".scheduler"):
                load_launch_agent(scheduler_path(), SCHEDULER_LABEL, body)
            owned = ", ".join(r.name for r in routines) or "the routines enabled in " + str(config_path())
            return emit({"installed": str(scheduler_path()), "names": [r.name for r in routines] or None,
                         "env": sorted(env)},
                        f"installed {scheduler_path()}: {owned}" + (f" (environment: {', '.join(sorted(env))})" if env else ""))
        shown = dict(job)
        if job.get("EnvironmentVariables"):
            shown["EnvironmentVariables"] = {k: (v if k == "FIELD_AGENT" else "<kept>")
                                             for k, v in job["EnvironmentVariables"].items()}
        for name in args.env:
            shown.setdefault("EnvironmentVariables", {})[name] = "<read on --apply>"
        print(plistlib.dumps(shown).decode(), end="")
        return 0
    if args.mode == "check-sign-in":
        result = check_sign_in(args.runner)
        emit(result, ("signed in: " if result["ok"] else "not signed in: ") + result["message"])
        # With --json the verdict is in the answer, so the page reads it rather than an error.
        return 0 if result["ok"] or args.json else 1
    if args.mode == "uninstall-scheduler":
        message = uninstall_scheduler()
        return emit({"message": message}, message)
    if args.mode == "configure":
        note = sys.stdin.read() if args.note_stdin else None
        enabled = None if args.enabled is None else args.enabled == "yes"
        result = configure(args.name, repo, enabled=enabled, schedule=args.schedule, runner=args.runner,
                           model=args.model, effort=args.effort, note=note,
                           paused_elsewhere=args.paused_elsewhere, resumed_elsewhere=args.resumed_elsewhere)
        return emit(result, json.dumps(result["entry"]) + "".join(f"\nwarning: {w}" for w in result["warnings"]))
    if args.mode == "detail":
        result = detail(args.name, repo)
        return emit(result, json.dumps(result, indent=2))
    if args.mode == "show":
        text = report_text(find(args.name, repo), repo, args.source, args.whole)
        return emit({"source": args.source, "text": text}, text)
    if args.mode in ("resume", "handoff"):
        routine = find(args.name, repo)
        argv, cwd = resume_argv(routine, args.source) if args.mode == "resume" else handoff_argv(routine, args.source, repo)
        if args.print:
            print(json.dumps({"argv": argv, "cwd": str(cwd)}))
            return 0
        what = "its own session again" if args.mode == "resume" else "a fresh session, briefed on it"
        if argv[1:2] == ["attach"]:
            what = "the live session (Ctrl+Z detaches)"
        else:
            record_pickup(routine, args.source, f"{args.mode} in a terminal")
        return exec_in_terminal(argv, cwd, f"{routine.name}: opening {what}, in {cwd}\n")
    if args.mode == "picked-up":
        note = record_pickup(find(args.name, repo), args.source, args.by)
        return emit({"pickedUp": note}, f"{args.name}: picked up; the audit stops raising this run" if note else
                    f"{args.name}: nothing to note (not the latest run, it succeeded, or a run holds the lock)")
    if args.mode == "start":
        result = start(find(args.name, repo), repo, args.runner, args.model, args.effort)
        return emit(result, f"started {args.name} (pid {result['pid']})")
    if args.mode == "stop":
        result = stop(find(args.name, repo))
        return emit(result, f"sent SIGTERM to {args.name}'s runner (pid {result['pid']})")
    if args.mode == "mail":
        if not args.name:
            raise SystemExit("name the routine (or run inside one, where FIELD_ROUTINE_NAME is set)")
        find(args.name, repo)
        if args.mail == "inbox":
            print(inbox(args.name, args.peek))
            return 0
        if args.mail in ("post", "reply"):
            body, notes = sys.stdin.read(), None
            if getattr(args, "json_stdin", False):
                try:
                    request = json.loads(body)
                    body, notes = str(request.get("body", "")), request.get("notes") or []
                except (ValueError, AttributeError):
                    raise SystemExit("--json-stdin expects a JSON object") from None
            item = post(args.name, args.sender, args.subject, body,
                        args.id if args.mail == "reply" else None, notes)
            return emit(item, f"posted {item['id']} to {args.name}'s mailbox")
        if args.mail == "list":
            found = messages(args.name)
            return emit(found, "\n".join(f"{m['id']}  {m['state']:<9} {m['subject']}" for m in found) or "(empty)")
        item = set_state(args.name, args.id, args.state)
        return emit(item, f"{item['id']}: {item['state']}")
    if args.mode == "propose-edit":
        result = propose_edit(args.name, repo, args.file, sys.stdin.read(), args.note, not args.no_enqueue)
        return emit(result, json.dumps(result, indent=2))
    if args.mode == "check":
        faults = check(repo)
        for fault in faults:
            print(fault)
        print(f"{len(discover(repo))} routines, {len(faults)} faults")
        return 1 if faults else 0
    return 2


if __name__ == "__main__":
    sys.exit(main())
