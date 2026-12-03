#!/usr/bin/env python3
"""Run every `tools/test_*.py` unittest suite and report each one's pass count.

These suites pin parts of the automation substrate that nothing else covers — the shared
`run_field_tests.py` backdoor argument emitter, the docs-capture freshness classifier, and the
smoke runner's worktree-scoped JVM reaper — and until 2026-07-30 they were referenced by no
Gradle task, no FIELD_TEST and no CI entrypoint, so they ran only when a human happened to type
`python -m unittest`. `./gradlew checkPythonTools` (wired into `check`) runs this.

Discovery is by glob rather than a hand-maintained list, so a new `tools/test_*.py` is wired in
by existing. A module that cannot even be imported is reported as a failure rather than skipped:
an unimportable test is exactly as broken as a failing one, and quietly dropping it is how a
suite stops covering anything.

Each suite runs in its own process, several at once (`--jobs`, `FIELD_PYTHON_TEST_JOBS`; 1 runs
them one after another in this process, as before 2026-11-10). A guard run names its changed paths
in `AFIELD_GUARD_CHANGED_PATHS_FILE`; when none of them is Python tooling or a build file, only the
suites that read the changed corpus run (`python_tool_modules_for_paths` in
check_staged_generated_artifacts.py). `--all`, or no change list, runs every suite.

Run directly with:  uv run --project . --group backdoor python tools/run_python_tests.py
"""

from __future__ import annotations

import argparse
import faulthandler
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

TOOLS_ROOT = Path(__file__).resolve().parent
REPO_ROOT = TOOLS_ROOT.parent

# Fallback only. The real floor is `requires-python` in pyproject.toml, read at runtime by
# declared_python_floor() so this constant cannot drift away from the project's own declaration.
FALLBACK_PYTHON_FLOOR = (3, 12)

# JUnit XML, one file per suite, where the lander already reads Gradle's (`_collect_failures` in
# tools/land.py globs build/test-results/*/TEST-*.xml). Without it a red here reached the lander's
# fixer as "uv exited 1": the traceback was in the log, 54,000 lines above the 200-line tail it got.
# A parallel run hands its own to each suite's process in RESULTS_DIR_ENV, so a test of this runner
# that runs scratch reds cannot write them where the lander would read them as real ones.
RESULTS_DIR_ENV = "FIELD_PYTHON_TEST_RESULTS_DIR"
RESULTS_DIR = Path(os.environ.get(RESULTS_DIR_ENV) or REPO_ROOT / "build" / "test-results" / "pythonTools")

# Per-module wall-clock budget. On 2026-10-21 `tools.test_refactor_pass` sat at 0% CPU for 1 h 53 min
# inside six landing merges at once, and all the log said was its last line of output: nobody could
# tell which lock it was in, and every branch behind it waited. A module past its budget now dumps
# every thread's Python stack into the log, kills the processes it started, and fails by name.
# Measured 2026-10-21 on an otherwise idle machine (the summary prints each module's time): the
# slowest were test_docs_voice_detectors 190 s, test_land 118 s, test_reap_merged_worktrees 79 s; the
# whole run 10 min. Fifteen minutes is ~5x the slowest, room for a landing host running six merges.
MODULE_BUDGET_SECONDS = float(os.environ.get("FIELD_PYTHON_TEST_MODULE_BUDGET", "900"))
# After the stacks are dumped and the children killed, how long the module gets to unwind on its own
# (a test blocked on a child's pipe usually does) before the runner gives up on the process.
UNWIND_GRACE_SECONDS = 30.0
# Suites run in parallel, one process each. On 2026-11-10 they took 378 s one after another in the
# lander, which was most of every landing's guard; the slowest single suite is ~90 s.
MAX_DEFAULT_JOBS = 8
# Last run's per-suite wall-clock, so the slowest start first and the pool drains evenly.
DURATIONS_FILE = REPO_ROOT / "build" / "python-tools-durations.json"
# The guards' change list (check_staged_generated_artifacts.py, land_precheck.py), one path per line.
CHANGED_PATHS_ENV = "AFIELD_GUARD_CHANGED_PATHS_FILE"
# The line a `--module` child ends with: its summary row, as JSON, for the parent.
RESULT_MARKER = "run_python_tests-result: "


def declared_python_floor() -> tuple[int, ...]:
    """The `requires-python` floor from pyproject.toml, parsed without tomllib.

    tomllib arrived in 3.11, and the whole point of this check is to run on interpreters older
    than the floor, so the floor has to be readable without it.
    """
    try:
        text = (REPO_ROOT / "pyproject.toml").read_text()
    except OSError:
        return FALLBACK_PYTHON_FLOOR
    match = re.search(r'^requires-python\s*=\s*"[><=~^]*\s*([0-9]+(?:\.[0-9]+)*)"', text, re.M)
    if not match:
        return FALLBACK_PYTHON_FLOOR
    return tuple(int(part) for part in match.group(1).split("."))


def check_interpreter() -> str | None:
    """None if this interpreter can run the suites, else why it cannot.

    These suites are not interpreter-agnostic — they exercise `tools/` modules that use PEP 604
    (`str | None`) unguarded and construct `asyncio.Condition()` outside a running loop, which
    3.9 evaluates differently. Run under an interpreter below the floor, the suites do not report
    a defect in the code under test; they report six unrelated-looking import and setUp errors.
    That is worse than not running: on 2026-08-21 it read, to a nightly CI run, exactly like a
    regression on `main`, because the failing gate shells bare `python3` and PATH decides which
    interpreter that is (`/usr/bin/python3` is 3.9.6 on macOS; a login shell here resolves 3.11+).
    So say so, in one line, instead of erupting.
    """
    floor = declared_python_floor()
    if sys.version_info[: len(floor)] >= floor:
        return None
    running = ".".join(str(part) for part in sys.version_info[:3])
    wanted = ".".join(str(part) for part in floor)
    return (
        f"this suite needs Python >= {wanted} (pyproject.toml requires-python) but is running "
        f"{running} from {sys.executable}.\n"
        "Run it the way every other Python entry point in this repo is run:\n"
        "  uv run --project . --group backdoor python tools/run_python_tests.py"
    )


def suite_module_names() -> list[str]:
    return sorted(f"tools.{path.stem}" for path in TOOLS_ROOT.glob("test_*.py"))


def _test_identity(test: unittest.TestCase) -> tuple[str, str]:
    """(classname, name) for a failing test, a failing subTest, or a setUpClass/import holder."""
    case = getattr(test, "test_case", test)  # a _SubTest wraps the real case
    method = getattr(case, "_testMethodName", None)
    if method is None:  # unittest's _ErrorHolder: setUpClass / setUpModule raised
        return type(case).__module__, str(test)
    name = method
    if case is not test:
        name += " " + test._subDescription()  # noqa: SLF001 — the only public form is str(test)
    return f"{type(case).__module__}.{type(case).__qualname__}", name


def _exception_line(trace: str) -> str:
    return next((line.strip() for line in reversed(trace.splitlines()) if line.strip()), "")


def write_junit(module: str, ran: int, failures: list, errors: list, skipped: int) -> None:
    suite = ET.Element("testsuite", name=module, tests=str(ran), failures=str(len(failures)),
                       errors=str(len(errors)), skipped=str(skipped))
    for kind, entries in (("failure", failures), ("error", errors)):
        for test, trace in entries:
            classname, name = _test_identity(test)
            case = ET.SubElement(suite, "testcase", classname=classname, name=name)
            ET.SubElement(case, kind, message=_exception_line(trace)).text = trace
    ET.ElementTree(suite).write(RESULTS_DIR / f"TEST-{module}.xml", encoding="utf-8", xml_declaration=True)


def write_timeout_junit(module: str, budget: float, dump: str) -> None:
    """The bounce reason for a module that hung: its name, its budget, and every thread's stack."""
    suite = ET.Element("testsuite", name=module, tests="1", failures="0", errors="1", skipped="0")
    case = ET.SubElement(suite, "testcase", classname=module, name="module timed out")
    message = f"{module} ran past its {budget:.0f} s budget; all threads' stacks follow"
    ET.SubElement(case, "error", message=message).text = message + "\n\n" + dump
    ET.ElementTree(suite).write(RESULTS_DIR / f"TEST-{module}.xml", encoding="utf-8", xml_declaration=True)


def descendants(pid: int) -> list[int]:
    """Every live process below *pid*, children first-found; from `ps`, so no psutil."""
    ps = subprocess.Popen(["ps", "-Ao", "pid=,ppid="], stdout=subprocess.PIPE, text=True)
    listing, _ = ps.communicate()
    children: dict[int, list[int]] = {}
    for line in listing.splitlines():
        parts = line.split()
        # `ps` lists itself, as a child of the caller.
        if len(parts) == 2 and parts[0].isdigit() and parts[1].isdigit() and int(parts[0]) != ps.pid:
            children.setdefault(int(parts[1]), []).append(int(parts[0]))
    found, todo = [], list(children.get(pid, []))
    while todo:
        child = todo.pop()
        found.append(child)
        todo.extend(children.get(child, []))
    return found


def kill_descendants(pid: int) -> list[int]:
    """TERM everything below *pid*, then KILL what is left after five seconds. Returns who was signalled."""
    victims = descendants(pid)
    for sig in (signal.SIGTERM, signal.SIGKILL):
        for victim in victims:
            try:
                os.kill(victim, sig)
            except (ProcessLookupError, PermissionError):
                pass
        if sig == signal.SIGTERM and victims:
            deadline = time.time() + 5
            while time.time() < deadline and any(_alive(v) for v in victims):
                time.sleep(0.2)
    return victims


def _alive(pid: int) -> bool:
    try:
        os.kill(pid, 0)
    except (ProcessLookupError, PermissionError):
        return False
    return True


class ModuleWatchdog:
    """Fails one module that runs past *budget*: stacks to the log, children killed, JUnit by name.

    A thread, because the main thread is the one that is stuck. It cannot interrupt that thread, so
    it does the three things that do not need it to: dump (`faulthandler` reads every thread's frame
    from C, without the GIL-holder's help), kill the children (a test waiting on a hung child usually
    unwinds then), and record the failure. If the module has not come back after
    UNWIND_GRACE_SECONDS, *on_abandon* runs and the process exits, since nothing after it would run.
    """

    def __init__(self, module: str, budget: float, on_abandon, grace: float = UNWIND_GRACE_SECONDS,
                 out=None, exit=os._exit):
        self.module, self.budget, self.grace = module, budget, grace
        self.on_abandon, self.out, self.exit = on_abandon, out or sys.stdout, exit
        self.done = threading.Event()
        self.timed_out = False
        self.dump = ""
        self._thread = threading.Thread(target=self._watch, name=f"watchdog:{module}", daemon=True)

    def __enter__(self) -> ModuleWatchdog:
        self._thread.start()
        return self

    def __exit__(self, *exc) -> None:
        self.done.set()
        self._thread.join(timeout=5)

    def _watch(self) -> None:
        if self.done.wait(self.budget):
            return
        self.timed_out = True
        with tempfile.TemporaryFile("w+") as sink:
            faulthandler.dump_traceback(file=sink, all_threads=True)
            sink.seek(0)
            self.dump = sink.read()
        print(f"\n!!! {self.module} ran past its {self.budget:.0f} s budget; every thread's stack:\n"
              f"{self.dump}", file=self.out, flush=True)
        killed = kill_descendants(os.getpid())
        print(f"!!! {self.module}: signalled {len(killed)} child process(es) {killed}", file=self.out, flush=True)
        write_timeout_junit(self.module, self.budget, self.dump)
        if self.done.wait(self.grace):
            return
        print(f"!!! {self.module} did not unwind {self.grace:.0f} s after its children were killed; "
              "abandoning the remaining suites", file=self.out, flush=True)
        self.on_abandon()
        self.exit(1)


def clear_repository_env(environ=os.environ) -> list[str]:
    """Drop the variables that tell git which repository it is in. Returns the names it dropped.

    This runner is started from inside merges (`merge_regen.py`, the lander), and git exports
    `GIT_DIR` and friends to what a merge runs. Suites build throwaway repositories, and on
    2026-10-21 one did so under an inherited `GIT_DIR` and made the real repository bare; see
    tools/git_isolation.py. The suites that build repositories also scrub at import, so they are
    safe run on their own; this covers whatever else a suite starts.
    """
    sys.path.insert(0, str(TOOLS_ROOT))
    from git_isolation import scrub_process_env  # noqa: PLC0415

    return scrub_process_env(environ)


def _parse_args(argv: list[str] | None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Run the tools/test_*.py suites.")
    parser.add_argument("--jobs", type=int, default=None,
                        help="modules run at once, each in its own process (default: FIELD_PYTHON_TEST_JOBS, "
                             "else half the CPUs, at most 8); 1 runs them one after another in this process")
    parser.add_argument("--all", action="store_true",
                        help=f"ignore {CHANGED_PATHS_ENV} and run every suite")
    parser.add_argument("--module", help=argparse.SUPPRESS)  # one suite, for the parallel parent
    return parser.parse_args(argv)


def default_jobs() -> int:
    configured = os.environ.get("FIELD_PYTHON_TEST_JOBS", "").strip()
    if configured.isdigit() and int(configured) > 0:
        return int(configured)
    return max(1, min(MAX_DEFAULT_JOBS, (os.cpu_count() or 2) // 2))


def scoped_module_names(names: list[str], environ=os.environ) -> tuple[list[str], str]:
    """The suites a guard run's changed paths need, and a line saying why.

    The guards hand their change list over in CHANGED_PATHS_ENV (as they do for the box-code
    guards). Without it, or when a changed path is Python tooling or a build file, every suite runs.
    """
    listing = environ.get(CHANGED_PATHS_ENV)
    if not listing:
        return names, f"all {len(names)} suites"
    try:
        paths = [line.strip() for line in Path(listing).read_text().splitlines() if line.strip()]
    except OSError as exc:
        return names, f"all {len(names)} suites ({CHANGED_PATHS_ENV} unreadable: {exc})"
    sys.path.insert(0, str(TOOLS_ROOT))
    from check_staged_generated_artifacts import python_tool_modules_for_paths  # noqa: PLC0415

    scope = python_tool_modules_for_paths(paths, TOOLS_ROOT)
    if scope is None:
        return names, f"all {len(names)} suites (the change touches Python tooling or a build file)"
    selected = [name for name in names if name in set(scope)]
    return selected, (f"{len(selected)} of {len(names)} suites, the ones that read the changed corpus "
                      f"({len(paths)} changed path(s); --all runs every suite)")


Outcome = tuple[tuple[str, int, int, int, int], list[str], bool]


def run_module(name: str, on_abandon) -> Outcome:
    """One suite in this process: (summary row, not-passing lines, failed). Writes its JUnit XML."""
    try:
        suite = unittest.TestLoader().loadTestsFromName(name)
    except Exception as exc:  # noqa: BLE001 — any import-time explosion is a real failure
        print(f"\n=== {name}: could not be loaded: {exc!r}", flush=True)
        write_junit(name, 0, [], [(unittest.suite._ErrorHolder(name),  # noqa: SLF001
                                   f"could not be loaded: {exc!r}")], 0)
        return (name, 0, 0, 1, 0), [f"{name}: could not be loaded: {exc!r}"], True

    print(f"\n=== {name}", flush=True)
    # Everything on one stream: Gradle buffers stdout and stderr separately, so a summary
    # on stdout and unittest on stderr arrive interleaved and unreadable.
    with ModuleWatchdog(name, MODULE_BUDGET_SECONDS, on_abandon) as watchdog:
        result = unittest.TextTestRunner(stream=sys.stdout, verbosity=1).run(suite)
    ran, fails, errors, skipped = (result.testsRun, len(result.failures), len(result.errors),
                                   len(result.skipped))
    if watchdog.timed_out:
        # It came back once its children were killed; what it reported is not its verdict.
        return ((name, ran, fails, errors + 1, skipped),
                [f"ERROR {name}: ran past its {MODULE_BUDGET_SECONDS:.0f} s budget "
                 "(stacks above; its child processes were killed)"], True)
    write_junit(name, ran, result.failures, result.errors, skipped)
    not_passing = []
    for kind, entries in (("FAIL", result.failures), ("ERROR", result.errors)):
        for test, trace in entries:
            classname, method = _test_identity(test)
            not_passing.append(f"{kind} {classname}.{method}: {_exception_line(trace)[:300]}")
    return (name, ran, fails, errors, skipped), not_passing, bool(fails or errors or not result.wasSuccessful())


def _never_unwound(name: str) -> Outcome:
    return ((name, 0, 0, 1, 0), [f"ERROR {name}: ran past its {MODULE_BUDGET_SECONDS:.0f} s budget and never "
                                 "unwound (stacks above)"], True)


def child_main(name: str) -> int:
    """`--module`: run one suite and end with the RESULT_MARKER line the parent reads."""
    def report(outcome: Outcome) -> None:
        row, not_passing, failed = outcome
        print(f"\n{RESULT_MARKER}" + json.dumps({"row": row, "not_passing": not_passing, "failed": failed}),
              flush=True)

    outcome = run_module(name, lambda: report(_never_unwound(name)))
    report(outcome)
    return 1 if outcome[2] else 0


def _read_durations() -> dict[str, float]:
    try:
        return {k: float(v) for k, v in json.loads(DURATIONS_FILE.read_text()).items()}
    except (OSError, ValueError, AttributeError):
        return {}


def _write_durations(measured: dict[str, float]) -> None:
    try:
        DURATIONS_FILE.parent.mkdir(parents=True, exist_ok=True)
        DURATIONS_FILE.write_text(json.dumps({**_read_durations(), **measured}, indent=1, sort_keys=True) + "\n")
    except OSError:
        pass  # only the next run's ordering depends on it


def run_parallel(names: list[str], jobs: int) -> tuple[dict[str, Outcome], dict[str, float]]:
    """Each suite in its own process, *jobs* at a time, slowest (by the last run) first.

    A suite's output is held until it finishes and then printed whole, so the log reads as it did
    when the suites ran one after another, and each `=== tools.test_x` block is still contiguous.
    """
    previous = _read_durations()
    queue = sorted(names, key=lambda name: (-previous.get(name, float("inf")), name))
    hard_limit = MODULE_BUDGET_SECONDS + UNWIND_GRACE_SECONDS + 60
    running: dict[str, tuple[subprocess.Popen, object, float]] = {}
    outcomes: dict[str, Outcome] = {}
    durations: dict[str, float] = {}

    def finish(name: str, killed: bool = False) -> None:
        proc, sink, started = running.pop(name)
        durations[name] = time.monotonic() - started
        sink.seek(0)
        text = sink.read()
        sink.close()
        marker = text.rfind(RESULT_MARKER)
        shown = text[:marker].rstrip("\n") if marker >= 0 else text.rstrip("\n")
        print(shown, flush=True)
        if marker >= 0 and not killed:
            try:
                data = json.loads(text[marker + len(RESULT_MARKER):].splitlines()[0])
                outcomes[name] = (tuple(data["row"]), list(data["not_passing"]), bool(data["failed"]))
                return
            except (ValueError, KeyError, IndexError):
                pass
        why = (f"killed after {hard_limit:.0f} s without finishing" if killed
               else f"its process exited {proc.returncode} without reporting a result")
        message = f"ERROR {name}: {why} (output above)"
        if not (RESULTS_DIR / f"TEST-{name}.xml").exists():
            write_junit(name, 0, [], [(unittest.suite._ErrorHolder(name), message)], 0)  # noqa: SLF001
        outcomes[name] = ((name, 0, 0, 1, 0), [message], True)

    while queue or running:
        while queue and len(running) < jobs:
            name = queue.pop(0)
            sink = tempfile.TemporaryFile("w+")
            proc = subprocess.Popen([sys.executable, str(Path(__file__).resolve()), "--module", name],
                                    cwd=REPO_ROOT, stdout=sink, stderr=subprocess.STDOUT, text=True,
                                    env={**os.environ, RESULTS_DIR_ENV: str(RESULTS_DIR)})
            running[name] = (proc, sink, time.monotonic())
        time.sleep(0.1)
        for name, (proc, _, started) in list(running.items()):
            if proc.poll() is not None:
                finish(name)
            elif time.monotonic() - started > hard_limit:
                kill_descendants(proc.pid)
                proc.kill()
                proc.wait()
                finish(name, killed=True)
    return outcomes, durations


def main(argv: list[str] | None = None) -> int:
    args = _parse_args(argv)
    dropped = clear_repository_env()
    # The suites take machine load slots of their own (verification_lock, Gradle check builds) in a
    # private directory: the caller already holds the real one (the lander's guard, or a check build),
    # and a suite must never wait behind, or hold up, the machine's actual loads.
    if not os.environ.get("AFIELD_LOADS_DIR", "").startswith(tempfile.gettempdir()):
        os.environ["AFIELD_LOADS_DIR"] = tempfile.mkdtemp(prefix="field-test-loads-")
    os.environ.pop("AFIELD_MACHINE_SLOT_TOKEN", None)
    # No suite reads or writes this machine's LLM registry (~/.afield/llms.json), or inherits a
    # per-run choice of one.
    if not os.environ.get("AFIELD_CONFIG_DIR", "").startswith(tempfile.gettempdir()):
        os.environ["AFIELD_CONFIG_DIR"] = tempfile.mkdtemp(prefix="field-test-config-")
    for name in [n for n in os.environ if n.startswith("FIELD_LLM_") or n in ("FIELD_AGENT", "AFIELD_LLMS_FILE")]:
        os.environ.pop(name)
    if dropped and not args.module:
        print(f"run_python_tests: cleared {', '.join(dropped)} so no suite's scratch repository resolves "
              "to this one", flush=True)
    complaint = check_interpreter()
    if complaint is not None:
        print(complaint)
        return 1

    # The suites import each other as `tools.<module>` (a PEP 420 namespace package — there is no
    # tools/__init__.py), so the repo root has to lead sys.path however this script was invoked.
    sys.path.insert(0, str(REPO_ROOT))
    if args.module:
        return child_main(args.module)

    names = suite_module_names()
    if not names:
        print("no tools/test_*.py suites found — that is itself a failure")
        return 1
    if not args.all:
        names, why = scoped_module_names(names)
        print(f"run_python_tests: running {why}", flush=True)
        if not names:
            return 0

    shutil.rmtree(RESULTS_DIR, ignore_errors=True)
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)

    jobs = min(args.jobs or default_jobs(), len(names))
    durations: dict[str, float] = {}
    outcomes: dict[str, Outcome] = {}
    if jobs <= 1:
        rows: list[tuple[str, int, int, int, int]] = []
        not_passing: list[str] = []
        for name in names:
            def abandon(name: str = name) -> None:
                row, lines, _ = _never_unwound(name)
                summarize(rows + [row], not_passing + lines, durations, failed=True)

            started = time.monotonic()
            outcomes[name] = run_module(name, abandon)
            durations[name] = time.monotonic() - started
            rows.append(outcomes[name][0])
            not_passing.extend(outcomes[name][1])
    else:
        print(f"run_python_tests: {len(names)} suites, {jobs} at a time", flush=True)
        outcomes, durations = run_parallel(names, jobs)
    _write_durations(durations)

    ordered = [outcomes[name] for name in names]
    return summarize([row for row, _, _ in ordered], [line for _, lines, _ in ordered for line in lines],
                     durations, any(failed for _, _, failed in ordered))


def summarize(rows: list[tuple[str, int, int, int, int]], not_passing: list[str],
              durations: dict[str, float], failed: bool) -> int:
    width = max(len(name) for name, *_ in rows)
    print("\nPython tool test suites:", flush=True)
    for name, ran, fails, errors, skipped in rows:
        passed = ran - fails - errors - skipped
        print(f"  {name.ljust(width)}  {passed:>3} passed / {ran:>3} run"
              + (f", {fails} failed, {errors} errored" if fails or errors else "")
              + (f", {skipped} skipped" if skipped else "")
              + (f"  ({durations[name]:.1f} s)" if name in durations else ""), flush=True)
    total_ran = sum(ran for _, ran, _, _, _ in rows)
    total_bad = sum(fails + errors for _, _, fails, errors, _ in rows)
    total_skipped = sum(skipped for _, _, _, _, skipped in rows)
    total_passed = total_ran - total_bad - total_skipped
    print(f"  {'TOTAL'.ljust(width)}  {total_passed:>3} passed / {total_ran:>3} run"
          + (f", {total_bad} not passing" if total_bad else "")
          + (f", {total_skipped} skipped" if total_skipped else ""), flush=True)

    # Last, so it is what a log tail shows: Gradle keeps running other tasks after this one fails,
    # and the summary above can end up tens of thousands of lines from the end of the log.
    if not_passing:
        print("\nNot passing (tracebacks above, and in " + str(RESULTS_DIR.relative_to(REPO_ROOT)) + "):",
              flush=True)
        for line in not_passing:
            print(f"  {line}", flush=True)
    elif failed:
        print("\nA suite reported failure without a failing test; see its output above.", flush=True)

    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
