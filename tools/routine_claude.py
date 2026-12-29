"""Supervise Claude Code's detached worker until the routine finishes."""
from __future__ import annotations

import json
import re
import signal
import subprocess
import time
import uuid


def jobs(exe, cwd, env):
    result = subprocess.run([exe, "agents", "--json", "--all"], cwd=cwd, env=env,
                            capture_output=True, text=True, timeout=15, check=True)
    return json.loads(result.stdout)


def copy_messages(path, offset, out):
    """Only copy complete assistant messages. Tool results and internal requests stay private."""
    with path.open("rb") as stream:
        stream.seek(offset)
        for line in stream:
            if not line.endswith(b"\n"):
                break
            offset += len(line)
            try:
                event = json.loads(line)
            except ValueError:
                continue
            if event.get("type") != "assistant" or event.get("isSidechain"):
                continue
            for part in event.get("message", {}).get("content", []):
                if isinstance(part, dict) and part.get("type") == "text":
                    out.write(part["text"] + "\n\n")
        out.flush()
    return offset


def supervise(argv, prompt, timeout, cwd, env, out, projects, remember):
    exe = argv[0]
    # Pass the run's identity through the background service even if it was started
    # by another shell. Never put the scheduler's credentials on the command line.
    keys = ("FIELD_ROUTINE_NAME", "FIELD_ROUTINE_RUN_LOG", "FIELD_ROUTINE_CATCH_UP",
            "FIELD_REPO", "FIELD_WORKSPACE", "FIELD_WORKTREE_BASE", "CLAUDE_CODE_RETRY_WATCHDOG",
            "CLAUDE_CODE_RETRY_WATCHDOG_MAX_USAGE_LIMIT_WAIT_MS",
            "CLAUDE_CODE_RETRY_WATCHDOG_USAGE_LIMIT_RECHECK_MS")
    settings = {key: env[key] for key in keys if key in env}
    name = f"Field {env['FIELD_ROUTINE_NAME']} {uuid.uuid4().hex[:10]}"
    launch = [*argv, "--name", name, "--settings", json.dumps({"env": settings}), prompt]
    started = time.monotonic()
    job = sid = transcript = None
    offset = misses = 0
    previous = None
    stopped = False
    interrupted = False

    def interrupt(*_):
        nonlocal interrupted
        interrupted = True

    # Let dispatch finish before handling Stop so we have the id needed for cleanup.
    handlers = {s: signal.signal(s, interrupt) for s in (signal.SIGTERM, signal.SIGINT)}
    try:
        result = subprocess.run(launch, cwd=cwd, env=env, stdin=subprocess.DEVNULL,
                                capture_output=True, text=True, timeout=60)
        output = result.stdout + result.stderr
        match = re.search(r"claude attach ([0-9a-f]{8})\b", output)
        if match:
            job = match[1]
        if result.returncode:
            out.write(output)
            return result.returncode
        while True:
            if interrupted:
                raise KeyboardInterrupt
            if timeout is not None and time.monotonic() - started >= timeout:
                raise subprocess.TimeoutExpired(argv, timeout)
            try:
                rows = jobs(exe, cwd, env)
            except (subprocess.SubprocessError, ValueError):
                rows = []
            row = next((r for r in rows if r.get("kind") == "background" and
                        (r.get("id") == job if job else r.get("name") == name)), None)
            if not row or not row.get("sessionId"):
                misses += 1
                if misses >= 6:
                    raise ValueError(f"Claude lost track of {job or name}")
            else:
                misses = 0
                job = row["id"]
                if sid is None:
                    sid = str(uuid.UUID(row["sessionId"]))
                    out.write(f"# session: claude {sid}\n# Claude job: {job}\n")
                    out.flush()
                    remember(sid, job)
                if row["sessionId"] != sid:
                    raise ValueError("Claude job changed session")
                if transcript is None:
                    transcript = next(projects.glob(f"*/{sid}.jsonl"), None)
                if transcript:
                    offset = copy_messages(transcript, offset, out)
                state = row.get("state")
                if state != previous:
                    out.write(f"# Claude {state} {row.get('waitingFor', '')}\n")
                    out.flush()
                if state in ("failed", "stopped"):
                    stopped = not row.get("pid")
                    return 1
                # Idle also occurs before startup and while waiting for permission.
                if state == previous == "done" and row.get("status") not in ("busy", "waiting"):
                    stopped = not row.get("pid")
                    return 0
                previous = None if state == "done" and row.get("status") in ("busy", "waiting") else state
            remaining = timeout - (time.monotonic() - started) if timeout is not None else 4
            time.sleep(max(0, min(4, remaining)))
    finally:
        try:
            if not job:
                job = next((r["id"] for r in jobs(exe, cwd, env)
                            if r.get("kind") == "background" and r.get("name") == name), None)
            if job and not stopped:
                stop = subprocess.run([exe, "stop", job], cwd=cwd, env=env, text=True,
                                      capture_output=True, timeout=20)
                if stop.returncode:
                    raise ValueError(f"could not stop Claude job {job}: {stop.stderr}")
        finally:
            for sig, handler in handlers.items():
                signal.signal(sig, handler)
