"""Shared process and workspace-safety helpers for verification entrypoints."""

from __future__ import annotations

import fnmatch
import json
import os
import re
import shlex
import shutil
import signal
import socket
import ssl
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from contextlib import contextmanager
from pathlib import Path
from typing import Callable, Iterator, Mapping, Sequence

def pinned_graalvm_args(repo: Path) -> list[str]:
    """`-Dorg.gradle.java.installations.paths=<jdk>` for the GraalVM `field.sh` provisions, or `[]`.

    The toolchain spec can only say "GraalVM, Java 25". This finds the same cached
    exact build as field.sh and the wrappers, and supplies it explicitly for tool launches.
    Without a launcher-provisioned JDK, Gradle selects an available GraalVM 25.
    """
    if os.environ.get("AFIELD_SKIP_TOOLCHAIN_PROVISION") == "1":
        return []
    home = provisioned_graalvm_home(repo)
    return [f"-Dorg.gradle.java.installations.paths={home}"] if home else []


_JAVA = "java.exe" if os.name == "nt" else "java"


def _release_field(home: Path, key: str) -> str | None:
    try:
        text = (home / "release").read_text(encoding="utf-8", errors="replace")
    except OSError:
        return None
    match = re.search(rf'^{key}="([^"]*)"', text, re.MULTILINE)
    return match.group(1) if match else None


def provisioned_graalvm_home(repo: Path) -> Path | None:
    """The exact GraalVM build `field.sh` provisions under `~/.field4/toolchains`, or None.

    Python twin of gradlew's `FIELD TOOLCHAIN SELECTION` block: the directory name must
    carry `graalvmVersion` from build.gradle.kts and its `release` file must say so too.
    """
    try:
        build = (repo / "build.gradle.kts").read_text(encoding="utf-8")
    except OSError:
        return None
    match = re.search(r'^val graalvmVersion = "([^"]+)"', build, re.MULTILINE)
    if not match:
        return None
    version = match.group(1)
    toolchains = Path.home() / ".field4" / "toolchains"
    for pattern in (f"graalvm-community-*{version}*/bin/{_JAVA}",
                    f"graalvm-community-*{version}*/Contents/Home/bin/{_JAVA}"):
        for candidate in sorted(toolchains.glob(pattern)):
            home = candidate.parent.parent
            if (candidate.is_file() and os.access(candidate, os.X_OK)
                    and _release_field(home, "GRAALVM_VERSION") == version):
                return home
    return None


def java_home_major(home: Path) -> int | None:
    """Feature release of the JDK at `home` (25 for `25.0.4`), read from its `release` file."""
    match = re.match(r"(?:1\.)?(\d+)", _release_field(home, "JAVA_VERSION") or "")
    return int(match.group(1)) if match else None


def _probe_java_major(java: str) -> int | None:
    """Feature release of an arbitrary `java` launcher (macOS's /usr/bin/java has no release file)."""
    try:
        result = subprocess.run([java, "-XshowSettings:properties", "-version"], capture_output=True,
                                text=True, timeout=30)
    except (OSError, subprocess.SubprocessError):
        return None
    match = re.search(r"^\s*java\.specification\.version = (?:1\.)?(\d+)", result.stderr, re.MULTILINE)
    return int(match.group(1)) if match else None


class MissingJdkError(RuntimeError):
    """No JDK new enough for a JVM tool; the message names the version and where it looked."""


def _candidate_java_homes(repo: Path) -> Iterator[Path]:
    home = provisioned_graalvm_home(repo)
    if home:
        yield home
    for root in (Path.home() / ".gradle" / "jdks", Path.home() / ".field4" / "gradle-jvm"):
        for pattern in (f"*/bin/{_JAVA}", f"*/*/bin/{_JAVA}",
                        f"*/Contents/Home/bin/{_JAVA}", f"*/*/Contents/Home/bin/{_JAVA}"):
            for java in sorted(root.glob(pattern)):
                yield java.parent.parent
    if os.environ.get("JAVA_HOME"):
        yield Path(os.environ["JAVA_HOME"])


def field_java(repo: Path, minimum: int, purpose: str = "this tool") -> str:
    """The `java` a JVM tool under tools/ should run on: Field's JDK first, never blindly PATH's.

    Order: the GraalVM `field.sh` provisions (what Field and Gradle's toolchain use),
    Gradle-provisioned toolchain JDKs (`~/.gradle/jdks`), the JDKs gradlew bootstraps itself
    on (`~/.field4/gradle-jvm`, which compile the standalone tool builds under tools/), then
    `JAVA_HOME` and `java` on PATH. A candidate must be at least Java `minimum`: a JDK 22 on PATH running
    a tool compiled for 25 dies with UnsupportedClassVersionError. Raises `MissingJdkError`
    naming `minimum` when nothing qualifies.
    """
    seen: list[str] = []
    for home in _candidate_java_homes(repo):
        java = home / "bin" / _JAVA
        if not (java.is_file() and os.access(java, os.X_OK)):
            continue
        major = java_home_major(home)
        seen.append(f"{home} (Java {major if major is not None else '?'})")
        if major is not None and major >= minimum:
            return str(java)
    ambient = shutil.which(_JAVA)
    if ambient:
        major = _probe_java_major(ambient)
        seen.append(f"{ambient} on PATH (Java {major if major is not None else '?'})")
        if major is not None and major >= minimum:
            return ambient
    raise MissingJdkError(
        f"{purpose} needs Java {minimum} or newer, and none was found "
        f"(looked at: {'; '.join(seen) if seen else 'nothing'}). Run ./field.sh once to provision "
        f"Field's GraalVM, or set JAVA_HOME to a JDK {minimum}+.")


#: Backdoor verbs that, since 2026-09-14, grade themselves on the box's own error output
#: (`grade_execution` in `tools/field_backdoor.py`). Before that they returned `ok: true`
#: for a box that failed to compile, and the diagnostic reached the caller only as an
#: unread event in the same result.
EXECUTION_VERBS_THAT_FAIL_ON_BOX_ERROR = ("run", "launch", "continue", "launch-batch")


def waive_execution_verdict(command_line: str) -> str:
    """Add `--no-fail-on-error` to a backdoor execution verb, leaving anything else alone.

    Two harnesses have a registered way of saying "this box is *supposed* to fail":
    `expect.allowExecutionErrors` in the smoke catalog, and `expect-error=true` on a docs
    fence whose figure is a picture of the diagnostic. Both need it, because
    `field_backdoor.py`'s batch loop returns at the first not-ok command -- so an
    un-waived `run` would abort the invocation before the screenshot it exists to take.

    It lives here, in the module both harnesses already import, so there is one spelling
    of the flag rather than three. Waiving the verdict never waives the evidence: the
    backdoor still fills `data.errors` and sets `executionErrorsIgnored`, and each
    harness still asserts its own direction (a docs fence carrying `expect-error` whose
    box ran *cleanly* fails too).
    """
    parts = shlex.split(command_line)
    if not parts or parts[0] not in EXECUTION_VERBS_THAT_FAIL_ON_BOX_ERROR:
        return command_line
    if "--no-fail-on-error" in parts:
        return command_line
    return shlex.join([*parts, "--no-fail-on-error"])


def automation_port_is_available(port: int) -> bool:
    """Whether Field can bind both its HTTPS port and default loopback HTTP mirror."""
    ports = [port]
    if port + 10_000 <= 65_535:
        ports.append(port + 10_000)
    sockets: list[socket.socket] = []
    try:
        for candidate in ports:
            listener = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            sockets.append(listener)
            listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 0)
            listener.bind(("127.0.0.1", candidate))
        return True
    except OSError:
        return False
    finally:
        for listener in sockets:
            listener.close()


def select_automation_port(preferred: int, *, explicit: bool, attempts: int = 200) -> int:
    """Keep an explicit port exact; otherwise choose the first free automation port.

    The identity guard remains authoritative after selection. This preflight merely prevents an
    implicit shared default from colliding with another agent before Field even starts.
    """
    if explicit:
        return preferred
    for port in range(preferred, min(preferred + attempts, 65_536)):
        if port == 9092:
            continue
        if automation_port_is_available(port):
            return port
    raise RuntimeError(
        f"No free Field automation port found in {preferred}..{preferred + attempts - 1}"
    )


def automation_workspace(repo_root: Path) -> Path:
    """Checkout-local workspace for automated Field servers.

    Automation must not inherit ``~/.afield/last-workspace.txt``: that file is an
    interactive, machine-global preference and can point into a deleted sibling
    worktree. Keeping scratch documents under this checkout's ignored ``build``
    directory also makes ownership explicit and cleanup unsurprising.
    """
    return repo_root.resolve() / "build" / "field-automation-workspace"


def automation_log_environment(repo_root: Path) -> dict[str, str]:
    """Checkout-local homes for the usage logs a Field JVM otherwise appends under ``~/.afield/logs``.

    Those directories are read as the user's own usage: the completion log by completion ranking
    and ground-truth work, tool I/O and its evidence by ``tools/ai_tool_usage.py`` and the tool-use
    improvement monitor. Until 2026-10-06 every automated server wrote into them as well. 1,188 of
    2,132 completion records came from scratch sessions such as the UI suite's
    ``CompletionOwnImportRegression``, and 192 of the 974 tool-I/O sessions since 2026-09-20 were
    docs-runner or scratch turns.

    The code-use database (``AFIELD_CODE_USE_PATH``, ``CodeUseTelemetryService``) moves too. Its
    AI4 tools and ``/api/code-use`` routes query it machine-wide and filter by document only after
    taking the newest rows, so agent runs crowded out the user's own: on 2026-10-06, 424,607 of its
    465,786 snippets came from managed servers, scratch sessions and the jvm-main tests they spawn
    (which inherit this environment), and 32 of its newest 500 failures came from a user document.
    An agent's history-mining queries (line callers, hot symbols, peer callers) therefore start from
    this checkout's own runs; ``--attach-existing`` still reaches the user's history.

    The request ledger (``AFIELD_AI_USAGE_LOG_PATH``) stays in ``~/.afield/logs``: an agent's AI
    call costs real money on the same key, ``tools/ai_usage.py`` accounts for that spend across the
    machine, and each record already names its checkout and port.

    AI4's cross-session memory (``AFIELD_AI4_MEMORY_DIR``, ``afield.ai.memory.UserMemory``) moves for
    the opposite reason: it is read *into* every AI4 turn. A scratch or docs-runner turn that wrote a
    note there would carry it into the user's next real session, and the user's notes would steer
    captures and evals that should not depend on who ran them.
    """
    root = repo_root.resolve() / "build" / "field-automation-logs"
    return {
        "AFIELD_COMPLETION_INTERACTION_LOG_PATH": str(root / "completion_interactions"),
        "AFIELD_AI4_TOOL_IO_LOG_PATH": str(root / "ai4_tool_io"),
        "AFIELD_AI4_TOOL_EVIDENCE_PATH": str(root / "ai4_tool_io" / "evidence"),
        "AFIELD_AI4_IMAGE_ORIGINALS_PATH": str(root / "ai4_image_originals"),
        "AFIELD_AI4_CAPTURE_DIR": str(root / "ai4_box_captures"),
        "AFIELD_CODE_USE_PATH": str(root / "code-use" / "field-code-use.sqlite"),
        "AFIELD_AI4_MEMORY_DIR": str(root / "ai4_memory"),
        # Dreaming is a model turn on the user's key: an automated server dreams only when told to.
        "AFIELD_AI4_DREAM": "manual",
    }


def automation_server_environment(
    port: int,
    *,
    base: Mapping[str, str] | None = None,
    extra: Mapping[str, str] | None = None,
) -> dict[str, str]:
    """Environment for an automated Field server without preference side effects."""
    repo_root = Path(__file__).resolve().parent.parent
    environment = dict(os.environ if base is None else base)
    environment.update({
        "PORT": str(port),
        "AFIELD_SKIP_WORKSPACE_PERSIST": "1",
        # Test clients register throwaway commands (the chord regression's `cmd+k`), and the server
        # appends every command it sees to the keybindings file; keep that off ~/.afield.
        "AFIELD_KEYBINDINGS_FILE": str(repo_root / "build" / "field-automation-keybindings.yaml"),
        # The documentation notes store is the revision agents' queue and defaults to the user's
        # ~/.afield/docs-annotations.json. A capture that writes a note through the panel, or reads
        # /docs-pass.html, must see this checkout's own notebook instead.
        "AFIELD_DOCS_ANNOTATIONS_STORE": str(repo_root / "build" / "field-automation-docs-annotations.json"),
        # Set over the inherited environment, not under it: an exported path in the agent's shell
        # is usually the one the user's own Field writes to.
        **automation_log_environment(repo_root),
    })
    if extra is not None:
        environment.update(extra)
    return environment


# Startup budget for a Field launched with `./gradlew runJvm` (the backdoor's managed server, the
# smoke runner's prewarm, the docs runner's shared server). A flat wait covers a warm build plus
# JVM boot but not the first build in a fresh worktree -- the whole Kotlin JVM + JS compile and
# webpack, ~250 s measured -- so every launcher used to fail while Gradle was still compiling.
# Now the build phase, everything before Gradle prints `> Task :runJvm`, is bounded only by the
# ceiling, and the JVM gets its own short budget from that line. See `ManagedStartupWatch`.
MANAGED_STARTUP_CEILING_ENV = "AFIELD_BACKDOOR_STARTUP_TIMEOUT"
MANAGED_JVM_START_TIMEOUT_ENV = "AFIELD_BACKDOOR_JVM_START_TIMEOUT"
DEFAULT_MANAGED_STARTUP_CEILING = 1800.0
DEFAULT_MANAGED_JVM_START_TIMEOUT = 120.0
GRADLE_TASK_LINE = re.compile(r"^> Task (:\S+)")
GRADLE_LOCK_WAIT_PREFIX = "WAIT gradle: verification lock held"
GRADLE_LOCK_RELEASED_PREFIX = "gradle: verification lock released"


# How much slower than an idle machine this one is likely to run right now: the one-minute load
# average per CPU, at least 1 and at most MAX_LOAD_FACTOR. A flat budget sized on a quiet machine
# fails on a busy one for reasons that say nothing about the code; on 2026-11-16 the lander's
# publication refresh bounced one branch three times running at load ~100 on 10 CPUs (60 s
# capture limits, a JVM that missed its 120 s start budget). Budgets that only guard against a
# hang scale by this; an explicit environment value is taken as given.
MAX_LOAD_FACTOR = 4.0


def load_factor() -> float:
    try:
        per_cpu = os.getloadavg()[0] / max(os.cpu_count() or 1, 1)
    except (AttributeError, OSError):
        return 1.0
    return min(max(per_cpu, 1.0), MAX_LOAD_FACTOR)


def load_scaled_seconds(name: str, default: float) -> float:
    """`env_seconds(name, default)`, except that the default (not an explicit value) is stretched
    by `load_factor()`."""
    raw = os.environ.get(name)
    if raw is not None and raw.strip():
        return env_seconds(name, default)
    return default * load_factor()


def env_seconds(name: str, default: float) -> float:
    """A positive number of seconds from the environment, or `default` when unset or blank."""
    raw = os.environ.get(name)
    if raw is None or not raw.strip():
        return default
    try:
        value = float(raw)
    except ValueError:
        raise ValueError(f"{name}={raw!r} is not a number of seconds") from None
    if value <= 0:
        raise ValueError(f"{name}={raw!r} must be a positive number of seconds")
    return value


class ManagedStartupWatch:
    """How long to keep waiting for a `./gradlew runJvm` to answer `/health`.

    The Gradle log tells the two phases apart. Until Gradle prints `> Task :runJvm` the
    process is still building, and the wait is bounded only by `ceiling`. Once that line
    appears the JVM is booting, and it gets `jvm_timeout` more (never past the ceiling). A
    process that exits ends the wait in either phase; that check belongs to the caller's loop,
    which also owns the health probe.

    `observe()` reads only the bytes appended since the last call, so polling a long log every
    half second stays cheap. `ceiling_knob` and `jvm_knob` name the settings a timeout message
    tells the reader to raise, since each launcher spells them its own way. `clock` defaults to
    `time.monotonic`, looked up when the watch is made, so tests can inject or patch it.
    """

    def __init__(
        self,
        log_path: Path | str,
        *,
        ceiling: float,
        jvm_timeout: float,
        ceiling_knob: str = f"{MANAGED_STARTUP_CEILING_ENV} or --startup-timeout",
        jvm_knob: str = MANAGED_JVM_START_TIMEOUT_ENV,
        clock: Callable[[], float] | None = None,
    ) -> None:
        self.log_path = Path(log_path)
        self.ceiling = ceiling
        self.jvm_timeout = jvm_timeout
        self.ceiling_knob = ceiling_knob
        self.jvm_knob = jvm_knob
        self.clock = clock or time.monotonic
        self.started_at = self.clock()
        self.jvm_started_at: float | None = None
        self.last_task: str | None = None
        # The latest `WAIT gradle: verification lock held ...` line, cleared when Gradle says
        # the lock was released. A build stuck behind another verification is not a slow build.
        self.lock_wait: str | None = None
        self._offset = 0
        self._partial = b""

    @property
    def phase(self) -> str:
        return "build" if self.jvm_started_at is None else "jvm"

    def elapsed(self) -> float:
        return self.clock() - self.started_at

    def observe(self) -> None:
        try:
            with self.log_path.open("rb") as handle:
                handle.seek(self._offset)
                chunk = handle.read()
        except OSError:
            return
        if not chunk:
            return
        self._offset += len(chunk)
        lines = (self._partial + chunk).split(b"\n")
        self._partial = lines.pop()
        for raw in lines:
            line = raw.decode("utf-8", errors="replace").rstrip("\r")
            match = GRADLE_TASK_LINE.match(line)
            if match:
                self.last_task = match.group(1)
                if self.jvm_started_at is None and self.last_task.endswith(":runJvm"):
                    self.jvm_started_at = self.clock()
            elif line.startswith(GRADLE_LOCK_WAIT_PREFIX):
                self.lock_wait = line
            elif line.startswith(GRADLE_LOCK_RELEASED_PREFIX):
                self.lock_wait = None

    def deadline(self) -> float:
        ceiling = self.started_at + self.ceiling
        if self.jvm_started_at is None:
            return ceiling
        return min(ceiling, self.jvm_started_at + self.jvm_timeout)

    def expired(self) -> bool:
        return self.clock() >= self.deadline()

    def describe(self) -> dict[str, object]:
        """The fields worth logging on each health poll."""
        return {
            "startupPhase": self.phase,
            "lastGradleTask": self.last_task,
            "elapsedSeconds": round(self.elapsed(), 3),
            "lockWait": self.lock_wait is not None,
        }

    def exit_context(self) -> str:
        """Where in startup a process that just exited was, for its error message."""
        if self.phase == "build":
            return f"during the Gradle build (last task {self.last_task or 'none yet'})"
        return "after Gradle started the JVM"

    def timeout_reason(self) -> str:
        elapsed = self.elapsed()
        if self.jvm_started_at is not None and self.jvm_started_at + self.jvm_timeout <= self.started_at + self.ceiling:
            since = self.clock() - self.jvm_started_at
            return (
                f"Gradle reached :runJvm {since:.0f}s ago and the JVM did not answer within its "
                f"{self.jvm_timeout:.0f}s start budget ({self.jvm_knob})"
            )
        phase = "the Gradle build was still running" if self.jvm_started_at is None else "the JVM was still starting"
        reason = (
            f"{phase} when the {self.ceiling:.0f}s startup ceiling ran out after {elapsed:.0f}s "
            f"(last Gradle task {self.last_task or 'none yet'}; raise it with {self.ceiling_knob})"
        )
        if self.lock_wait is not None:
            reason += f"; Gradle was waiting on this checkout's verification lock: {self.lock_wait}"
        return reason


def field_instance_info(
    port: int,
    ssl_context: ssl.SSLContext,
    *,
    timeout: float = 1.5,
) -> dict[str, object] | None:
    """Return the identity of the Field listening on ``port``, if it can prove one.

    A plain ``/health`` response only proves that *some* Field is alive. Reusing it can execute
    another worktree's bytecode and turn a smoke test into a false green, so supported verification
    entrypoints require the checkout-aware identity endpoint before attaching.
    """
    request = urllib.request.Request(f"https://localhost:{port}/api/instance-info")
    try:
        with urllib.request.urlopen(request, context=ssl_context, timeout=timeout) as response:
            payload = json.loads(response.read().decode("utf-8"))
    except (OSError, ValueError, urllib.error.URLError, urllib.error.HTTPError):
        return None
    return payload if isinstance(payload, dict) else None


STALENESS_IGNORED_NAMES = frozenset({".DS_Store", "Thumbs.db", "desktop.ini"})
STALENESS_IGNORED_PATTERNS = ("*.swp", "*.swo", "*~", ".#*", "*.orig", "*.rej")
STALENESS_IGNORED_DIRECTORIES = frozenset({".git"})


def ignored_for_staleness(relative_path: Path) -> bool:
    """Whether a checkout-relative path is bookkeeping noise rather than compiler input.

    The freshness check exists to catch source that the running JVM never compiled, so a file
    that cannot change bytecode must not be able to invalidate a server. Finder and Spotlight
    recreate ``src/.DS_Store`` at unpredictable times, and an editor's swap file moves on every
    keystroke; counting either as a source edit costs a caller a full restart for nothing.
    """
    if STALENESS_IGNORED_DIRECTORIES.intersection(relative_path.parts):
        return True
    name = relative_path.name
    if name in STALENESS_IGNORED_NAMES:
        return True
    return any(fnmatch.fnmatch(name, pattern) for pattern in STALENESS_IGNORED_PATTERNS)


def field_instance_problem(
    info: dict[str, object] | None,
    repo_root: Path,
    *,
    allow_stale_source: bool = False,
) -> str | None:
    """Explain why ``info`` is unsafe to reuse from ``repo_root``; ``None`` means safe.

    Identity prevents cross-worktree reuse. The server start timestamp also catches the subtler
    same-checkout case: source edited after Field booted while the old JVM keeps answering health.
    """
    if info is None:
        return "the server does not expose checkout identity (it may be an older or foreign Field)"
    actual_root = info.get("repoRoot")
    try:
        expected_root = str(repo_root.resolve())
        resolved_actual = str(Path(str(actual_root)).resolve())
    except (OSError, TypeError, ValueError):
        return f"the server reported an invalid checkout root: {actual_root!r}"
    if resolved_actual != expected_root:
        return f"the server belongs to {resolved_actual}, not {expected_root}"

    if allow_stale_source:
        return None

    started_raw = info.get("startedAtEpochMs")
    if not isinstance(started_raw, (int, float)):
        return "the server did not report a valid start time"
    started_ns = int(started_raw * 1_000_000)
    watched = [repo_root / "src"]
    watched.extend(repo_root / name for name in ("build.gradle.kts", "settings.gradle.kts", "gradle.properties"))
    newest: Path | None = None
    newest_mtime = started_ns
    for path in watched:
        candidates = path.rglob("*") if path.is_dir() else (path,)
        for candidate in candidates:
            try:
                relative = candidate.relative_to(repo_root)
            except ValueError:
                relative = Path(candidate.name)
            if ignored_for_staleness(relative):
                continue
            try:
                if not candidate.is_file():
                    continue
                mtime = candidate.stat().st_mtime_ns
            except OSError:
                continue
            if mtime > newest_mtime:
                newest = relative
                newest_mtime = mtime
    if newest is not None:
        return f"{newest} changed after the server started"
    return None


def elapsed_text(seconds: float) -> str:
    if seconds < 60.0:
        return f"{seconds:.0f}s"
    minutes = int(seconds // 60)
    return f"{minutes}m{int(seconds % 60):02d}s"


def terminate_process_tree(process: subprocess.Popen[str], *, grace: float = 5.0) -> None:
    """Terminate a process and the new process group created for it."""
    if process.poll() is not None:
        return
    try:
        if os.name == "nt":
            process.terminate()
        else:
            os.killpg(process.pid, signal.SIGTERM)
    except ProcessLookupError:
        return
    try:
        process.wait(timeout=grace)
        return
    except subprocess.TimeoutExpired:
        pass
    try:
        if os.name == "nt":
            process.kill()
        else:
            os.killpg(process.pid, signal.SIGKILL)
    except ProcessLookupError:
        return
    process.wait(timeout=grace)


def run_with_watchdog(
    command: Sequence[str],
    *,
    cwd: Path,
    timeout: float,
    heartbeat_interval: float = 15.0,
    heartbeat: Callable[[str], None] | None = None,
    label: str = "process",
    completion_probe: Callable[[str], bool] | None = None,
    exit_grace: float = 10.0,
    input_text: str | None = None,
    on_start: Callable[[int], None] | None = None,
    check_environment: Callable[[], None] | None = None,
) -> tuple[subprocess.CompletedProcess[str], int, bool]:
    """Run a child with heartbeats and a hard outer timeout.

    Every child gets its own process group so a timed-out Gradle/backdoor wrapper
    cannot leave descendants holding ports or stdout pipes open.

    `on_start` is called once with the child's PID as soon as it exists. The docs
    runner uses it to know *which* backdoor invocation a failure belongs to: the
    backdoor client names its session log `…-pid<PID>-….jsonl`, so the PID is an exact
    key where "newest log that happens to contain an error" is only a guess.
    """
    with tempfile.TemporaryDirectory(prefix="field-watchdog-") as output_directory, (
        Path(output_directory) / "stdout"
    ).open("w+", encoding="utf-8") as stdout_file, tempfile.TemporaryFile(
        mode="w+", encoding="utf-8"
    ) as stderr_file:
        popen_kwargs: dict[str, object] = {
            "cwd": cwd,
            "text": True,
            "stdout": stdout_file,
            "stderr": stderr_file,
            "stdin": subprocess.PIPE if input_text is not None else subprocess.DEVNULL,
        }
        if os.name == "nt":
            popen_kwargs["creationflags"] = subprocess.CREATE_NEW_PROCESS_GROUP  # type: ignore[attr-defined]
        else:
            popen_kwargs["start_new_session"] = True
        if check_environment is not None:
            check_environment()
        started = time.monotonic()
        process = subprocess.Popen(list(command), **popen_kwargs)
        if on_start is not None:
            on_start(process.pid)
        if input_text is not None:
            assert process.stdin is not None
            process.stdin.write(input_text)
            process.stdin.close()
        next_heartbeat = started + max(1.0, heartbeat_interval)
        completion_seen_at: float | None = None
        last_stdout_size = -1
        partial_stdout = ""
        timed_out = False
        try:
            while process.poll() is None:
                if check_environment is not None:
                    check_environment()
                now = time.monotonic()
                elapsed = now - started
                if completion_probe is not None and completion_seen_at is None:
                    stdout_size = os.fstat(stdout_file.fileno()).st_size
                    if stdout_size != last_stdout_size:
                        # The child inherits stdout's file offset. Seeking that descriptor
                        # can make a concurrent write overwrite the beginning of its JSON.
                        # A separately opened reader has its own offset on every platform.
                        with (Path(output_directory) / "stdout").open(
                            encoding="utf-8", errors="replace"
                        ) as snapshot:
                            partial_stdout = snapshot.read()
                        last_stdout_size = stdout_size
                        if completion_probe(partial_stdout):
                            completion_seen_at = now
                hit_outer_limit = elapsed >= timeout
                hit_exit_grace = completion_seen_at is not None and now - completion_seen_at >= exit_grace
                if hit_outer_limit or hit_exit_grace:
                    timed_out = True
                    terminate_process_tree(process)
                    break
                if heartbeat is not None and now >= next_heartbeat:
                    suffix = ""
                    if completion_seen_at is not None:
                        suffix = f"; commands complete, waiting up to {exit_grace:.0f}s for process exit"
                    heartbeat(
                        f"  {label}: still running after {elapsed_text(elapsed)} "
                        f"(outer limit {elapsed_text(timeout)}{suffix})"
                    )
                    next_heartbeat = now + max(1.0, heartbeat_interval)
                time.sleep(0.25)
            if check_environment is not None:
                check_environment()
        except BaseException:
            terminate_process_tree(process)
            raise
        process.wait()
        stdout_file.flush()
        stderr_file.flush()
        stdout_file.seek(0)
        stderr_file.seek(0)
        stdout = stdout_file.read()
        stderr = stderr_file.read()
    duration_ms = round((time.monotonic() - started) * 1000.0)
    completed = subprocess.CompletedProcess(list(command), process.returncode, stdout, stderr)
    return completed, duration_ms, timed_out


#: Set, while a `verification_lock` is held, to the holder's pid. Every child inherits it, and
#: `settings.gradle.kts` lets a Gradle build carrying the lock owner's pid through while making any
#: other raw `./gradlew` in the checkout wait. The name is repeated there; keep the two in step
#: (`tools/test_verification_lock_gradle.py` checks).
VERIFICATION_LOCK_OWNER_ENV = "AFIELD_VERIFICATION_LOCK_OWNER"


def gradle_build_lock_holder(repo_root: Path) -> dict | None:
    """The raw Gradle build holding `.field-backdoor/gradle-build.lock`, or None when it is free.

    settings.gradle.kts takes this POSIX record lock for the length of every root build and writes
    its holder (pid, command, tasks, start) into the file. A wrapper's own Gradle children wait on
    it; this lets the wrapper say who they are waiting for. Probing takes and drops the lock, which
    is harmless: only another process's lock can make the probe fail.
    """
    path = repo_root / ".field-backdoor" / "gradle-build.lock"
    if os.name == "nt" or not path.is_file():
        return None
    import fcntl

    with path.open("r") as handle:
        try:
            fcntl.lockf(handle.fileno(), fcntl.LOCK_SH | fcntl.LOCK_NB)
        except OSError:
            text = handle.read().strip()
            try:
                holder = json.loads(text) if text else {}
            except ValueError:
                holder = {"text": text}
            return holder or {"text": "another Gradle build"}
        fcntl.lockf(handle.fileno(), fcntl.LOCK_UN)
    return None


@contextmanager
def verification_lock(
    repo_root: Path,
    *,
    label: str,
    progress: Callable[[str], None] = print,
    heartbeat_interval: float = 15.0,
) -> Iterator[None]:
    """Serialize supported verification commands within one checkout.

    Smoke, UI, and docs capture commands all compile into and execute from the
    same Gradle outputs. Concurrent invocations can corrupt Kotlin incremental
    backups and class directories, so waiting is safer than pretending they are
    independent. The lock file records the current owner for useful telemetry.
    """
    lock_path = repo_root / ".field-backdoor" / "verification.lock"
    lock_path.parent.mkdir(parents=True, exist_ok=True)
    # A verification command can launch a child that runs another supported command
    # in the same checkout (the docs local-site bootstrap does this). The parent
    # keeps the lock until that child exits, so acquiring it again would deadlock.
    inherited_owner = os.environ.get(VERIFICATION_LOCK_OWNER_ENV)
    if inherited_owner == str(os.getppid()):
        try:
            recorded_owner = json.loads(lock_path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            recorded_owner = {}
        if recorded_owner.get("pid") == os.getppid():
            yield
            return
    handle = lock_path.open("a+", encoding="utf-8")
    handle.seek(0)
    started = time.monotonic()
    next_heartbeat = started

    if os.name == "nt":
        import msvcrt

        lock_flag = msvcrt.LK_NBLCK
        unlock = lambda: msvcrt.locking(handle.fileno(), msvcrt.LK_UNLCK, 1)
        try_lock = lambda: msvcrt.locking(handle.fileno(), lock_flag, 1)
    else:
        import fcntl

        unlock = lambda: fcntl.flock(handle.fileno(), fcntl.LOCK_UN)
        try_lock = lambda: fcntl.flock(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)

    while True:
        try:
            try_lock()
            break
        except (BlockingIOError, OSError):
            now = time.monotonic()
            if now >= next_heartbeat:
                handle.seek(0)
                owner = handle.read().strip() or "another verification command"
                progress(
                    f"WAIT {label}: shared checkout is busy ({owner}); "
                    f"waiting {elapsed_text(now - started)}"
                )
                next_heartbeat = now + max(1.0, heartbeat_interval)
            time.sleep(0.25)

    owner = {
        "pid": os.getpid(),
        "label": label,
        "started": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "command": " ".join(sys.argv),
    }
    handle.seek(0)
    handle.truncate()
    handle.write(json.dumps(owner, separators=(",", ":")))
    handle.flush()
    gradle_holder = gradle_build_lock_holder(repo_root)
    if gradle_holder is not None:
        progress(
            f"NOTE {label}: a raw Gradle build holds .field-backdoor/gradle-build.lock "
            f"(pid {gradle_holder.get('pid', '?')}: {gradle_holder.get('command') or gradle_holder.get('text', '?')}); "
            "this verification's builds will wait for it"
        )
    previous_marker = os.environ.get(VERIFICATION_LOCK_OWNER_ENV)
    os.environ[VERIFICATION_LOCK_OWNER_ENV] = str(os.getpid())
    # Then a machine-wide slot (tools/machine_loads.py), taken after this checkout's lock so a run
    # waiting for its own checkout holds nobody else up. Builds it starts run inside the slot.
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import machine_loads  # noqa: PLC0415
    try:
        with machine_loads.slot(label, repo_root, progress=progress):
            yield
    finally:
        if previous_marker is None:
            os.environ.pop(VERIFICATION_LOCK_OWNER_ENV, None)
        else:
            os.environ[VERIFICATION_LOCK_OWNER_ENV] = previous_marker
        handle.seek(0)
        handle.truncate()
        handle.flush()
        unlock()
        handle.close()


#: The oldest Node the JS harnesses under tools/ run on. Node 16 is the first LTS with every
#: feature they use: global `EventTarget` and `require('node:assert/strict')`
#: (test_relative_pointer), `node:`-prefixed ESM imports and `--input-type=module`
#: (test_field_publication), optional chaining and `globalThis` (the smoke JS tests).
#: An nvm default of v10.8 on PATH failed seven suites with SyntaxErrors before this floor.
#: It is also the JVM side's floor, `afield.media.image.util.NodeTool.DEFAULT_MIN_MAJOR` (raised
#: from 14 to match): one floor for every Node the repo resolves. `test_verification_runtime`
#: parses the Kotlin constant and fails if the two disagree.
NODE_MINIMUM_MAJOR = 16

_NODE = "node.exe" if os.name == "nt" else "node"
#: Homebrew's Apple-silicon and Intel prefixes; last resort after PATH, Gradle and nvm.
HOMEBREW_NODES = (f"/opt/homebrew/bin/{_NODE}", f"/usr/local/bin/{_NODE}")


def node_major(node: str) -> tuple[int | None, str]:
    """`(major, raw --version output or error)` for a Node binary; `None` when it does not start."""
    try:
        probe = subprocess.run([node, "--version"], capture_output=True, text=True, timeout=30)
    except (OSError, subprocess.SubprocessError) as e:
        return None, str(e)
    raw = (probe.stdout or probe.stderr or "").strip()
    match = re.match(r"v(\d+)\.", raw)
    if probe.returncode != 0 or not match:
        return None, (raw.splitlines() or ["no output"])[0]
    return int(match.group(1)), raw


def _version_key(path: Path) -> tuple[int, ...]:
    return tuple(int(n) for n in re.findall(r"\d+", path.parent.parent.name)[:3])


def node_candidates(repo: Path) -> list[str]:
    """Every Node a tool might use, in preference order, without probing them.

    Mirrors `afield.media.image.util.NodeTool` on the JVM side, then looks further: every
    `node` on PATH in order (not just the first), Gradle's Node downloads (the repo's
    `.gradle/nodejs` and `$GRADLE_USER_HOME/nodejs`), nvm installs, Homebrew's two prefixes;
    each group newest first.
    """
    found = [str(Path(d) / _NODE) for d in (os.environ.get("PATH") or "").split(os.pathsep) if d]
    rel = _NODE if os.name == "nt" else f"bin/{_NODE}"
    gradle_homes = [repo / ".gradle", Path(os.environ.get("GRADLE_USER_HOME") or Path.home() / ".gradle")]
    for home in gradle_homes:
        found += [str(p) for p in sorted((home / "nodejs").glob(f"*/{rel}"), key=_version_key, reverse=True)]
    nvm = Path(os.environ.get("NVM_DIR") or Path.home() / ".nvm") / "versions" / "node"
    found += [str(p) for p in sorted(nvm.glob(f"*/bin/{_NODE}"), key=_version_key, reverse=True)]
    found += HOMEBREW_NODES
    return [c for c in dict.fromkeys(found) if os.path.isfile(c) and os.access(c, os.X_OK)]


def field_node(repo: Path, minimum: int = NODE_MINIMUM_MAJOR) -> tuple[str | None, str]:
    """The Node a tool or test under tools/ should run, or `None` and why not.

    The one Node lookup for tools/. `AFIELD_NODE` / `NODE` is honoured verbatim, as
    `NodeTool` does: asking for a binary by path gets that binary. Otherwise the first
    `node_candidates` entry that starts and reports at least `minimum`. The reason names
    `minimum` and every rejected candidate with its version, so a test that skips on it
    says "needs Node 16+; rejected: .../v10.8.0/bin/node (v10.8.0)" instead of failing on
    a SyntaxError inside a temp file.
    """
    for name in ("AFIELD_NODE", "NODE"):
        explicit = os.environ.get(name)
        if explicit and os.path.isfile(explicit) and os.access(explicit, os.X_OK):
            return explicit, ""
    rejected = []
    for node in node_candidates(repo):
        major, raw = node_major(node)
        if major is not None and major >= minimum:
            return node, ""
        rejected.append(f"{node} ({raw})")
    return None, (f"needs Node {minimum}+; rejected: {'; '.join(rejected)}" if rejected
                  else f"needs Node {minimum}+; none installed (set AFIELD_NODE)")
