"""tools/routines.py: the routine format, schedules, what a scheduler is given, and status.

The first test is the guard: every routines/*/ROUTINE.md in this checkout must pass `check`, so a
routine that names a script that is not there, or a schedule that is not cron, fails here rather
than at 3 am. The rest run against temporary folders and a temporary git repository; nothing here
writes into the checkout or reads the real ~/.afield, ~/.claude or LaunchAgents.
"""

from __future__ import annotations

import datetime as dt
import io
import json
import os
import plistlib
import shlex
import signal
import subprocess
import sys
import tempfile
import textwrap
import time
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import routines  # noqa: E402
from testing_waits import wait_until  # noqa: E402

REPO = Path(__file__).resolve().parent.parent


def write_routine(root: Path, name: str, **meta: str) -> Path:
    fields = {"name": name, "title": f"Title {name}", "summary": "s", "kind": "agent", "schedule": "0 1 * * *",
              "runtime-hours": "1", "needs": "n", "cost": "c", "reports": "runs"}
    fields.update(meta)
    folder = root / "routines" / name
    folder.mkdir(parents=True, exist_ok=True)
    head = "\n".join(f"{k}: {v}" for k, v in fields.items())
    (folder / "ROUTINE.md").write_text(f"---\n{head}\n---\n\n# {name}\n\nDo the thing.\n", encoding="utf-8")
    return folder


class Isolated(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp(prefix="routines-test-"))
        home = self.tmp / "home"
        for name, value in (("RUN_LOGS", home / ".afield" / "routines"), ("LAUNCH_AGENTS", home / "LaunchAgents"),
                            ("CLAUDE_TASKS", home / ".claude" / "scheduled-tasks")):
            patcher = mock.patch.object(routines, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        env = mock.patch.dict("os.environ", {"FIELD_WORKTREE_BASE": str(self.tmp / "wt"), "FIELD_WORKSPACE": str(self.tmp / "ws")})
        env.start()
        self.addCleanup(env.stop)
        import llms
        isolation = llms.isolated(home / ".afield")
        isolation.__enter__()
        self.addCleanup(isolation.__exit__, None, None, None)


class FieldScheduler(Isolated):
    def test_two_ticks_launch_one_real_process_and_record_failure_once(self):
        output = self.tmp / "attempts"
        script = self.tmp / "worker.py"
        script.write_text(f"from pathlib import Path\nwith Path({str(output)!r}).open('a') as f:\n"
                          "    f.write('ran\\n')\nraise SystemExit(3)\n")
        argv = shlex.join([sys.executable, str(script)])
        write_routine(self.tmp, "alpha", kind="command", command=argv)
        routine = routines.find("alpha", self.tmp)
        now = dt.datetime(2026, 12, 2, 1, 10, tzinfo=dt.timezone.utc)
        with mock.patch.object(routines, "local_clock", return_value=now), mock.patch.object(routines, "KeepAwake"):
            self.assertEqual(routines.tick([routine], self.tmp, False), 3)
            self.assertEqual(routines.tick([routine], self.tmp, False), 0)
        self.assertEqual(output.read_text(), "ran\n")
        state = json.loads((routines.RUN_LOGS / "alpha" / "last-run.json").read_text())
        self.assertEqual(state["scheduledAt"], "2026-12-02T01:00:00+00:00")
        self.assertEqual(state["exit"], 3)

    def test_detached_ticks_start_overlapping_routines_side_by_side_once_each(self):
        env = mock.patch.dict(os.environ, {"HOME": str(self.tmp / "home")})
        env.start()
        self.addCleanup(env.stop)
        stamps = self.tmp / "stamps"
        stamps.mkdir()
        for name in ("alpha", "beta"):
            script = self.tmp / f"{name}.py"
            other = "beta" if name == "alpha" else "alpha"
            # A rendezvous, not a stopwatch: each exits 0 only if it sees the other start while it
            # still runs, which a scheduler that waited for the first could never give it.
            script.write_text(f"import sys, time\nfrom pathlib import Path\nPath({str(stamps / name)!r}).touch()\n"
                              "deadline = time.monotonic() + 60\n"
                              f"while not Path({str(stamps / other)!r}).exists():\n"
                              "    if time.monotonic() > deadline: sys.exit(7)\n"
                              "    time.sleep(0.05)\n")
            # Due this very minute, so the slot is open whichever minute the test runs in.
            now = routines.local_clock()
            write_routine(self.tmp, name, kind="command", command=shlex.join([sys.executable, str(script)]),
                          schedule=f"{now.minute} {now.hour} * * *")
        routines_ = [routines.find(n, self.tmp) for n in ("alpha", "beta")]
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(routines.tick(routines_, self.tmp, False, detach=True), 0)
            self.assertTrue(wait_until(lambda: all(routines._claimed(r.name, routines.latest_slot(r, routines.local_clock()))
                                                   for r in routines_)), "a dispatched routine never claimed its slot")
            self.assertEqual(routines.tick(routines_, self.tmp, False, detach=True), 0)
        self.assertEqual(out.getvalue().count("dispatched"), 2, out.getvalue())
        def finished(name):
            path = routines.RUN_LOGS / name / "last-run.json"
            return path.exists() and not routines._running(name)
        self.assertTrue(wait_until(lambda: all(finished(n) for n in ("alpha", "beta")), timeout=120), "the routines never finished")
        for name in ("alpha", "beta"):
            state = json.loads((routines.RUN_LOGS / name / "last-run.json").read_text())
            self.assertEqual((state["exit"], state["trigger"]), (0, "schedule"), f"{name} never saw the other running beside it")

    def test_claude_routine_runs_in_auto_mode_with_every_tool(self):
        # the playbooks wait on builds with Monitor and launch agents with Agent; a fixed tool list
        # under acceptEdits denied the first (2026-12-04)
        with mock.patch("llms.find_executable", side_effect=lambda name: f"/bin/{name}"):
            argv = routines.agent_argv({"runner": "claude", "model": "", "effort": ""}, scheduled=True)
        self.assertEqual(argv[argv.index("--permission-mode") + 1], "auto")
        self.assertNotIn("--allowedTools", argv)
        import llms  # noqa: PLC0415
        with mock.patch("llms.find_executable", side_effect=lambda name: f"/bin/{name}"):
            fixer = llms.headless_argv({"cli": "claude"}, edits=True)
        self.assertEqual(fixer[fixer.index("--permission-mode") + 1], "acceptEdits", "the lander's fixer keeps its narrower contract")

    def test_late_wakeup_leaves_the_missed_slot_visible_to_audit(self):
        write_routine(self.tmp, "alpha", kind="command", command="false")
        routine = routines.find("alpha", self.tmp)
        now = dt.datetime(2026, 12, 2, 2, 1, tzinfo=dt.timezone.utc)
        with mock.patch.object(routines, "local_clock", return_value=now), mock.patch.object(routines, "run") as run:
            self.assertEqual(routines.tick([routine], self.tmp, False), 0)
            run.assert_not_called()
        self.assertEqual(routines.schedule_health(routine, [], True, now=now)["state"], "overdue")

    def test_installed_scheduler_adopts_only_its_selected_routines_and_checkout(self):
        write_routine(self.tmp, "alpha")
        write_routine(self.tmp, "beta")
        job = routines.scheduler_plist(self.tmp, ["alpha"], "codex")
        self.assertEqual(job["StartInterval"], 60)
        self.assertEqual(job["EnvironmentVariables"], {"FIELD_AGENT": "codex"})
        # Its runs inherit this; at "Background" their builds crawl while holding the machine slot.
        self.assertEqual(job["ProcessType"], "Standard")
        path = routines.scheduler_path()
        path.parent.mkdir(parents=True)
        path.write_bytes(plistlib.dumps(job))
        self.assertEqual(routines.scheduled_names(self.tmp), {"alpha"})
        self.assertEqual(routines.scheduled_names(self.tmp / "unrelated"), set())

    def test_bounded_run_terminates_on_timeout(self):
        with self.assertRaises(subprocess.TimeoutExpired):
            routines.run_bounded([sys.executable, "-c", "import time; time.sleep(30)"],
                                 timeout=0.05, input=None)

    def test_a_capped_run_takes_down_commands_in_their_own_process_group(self):
        # An agent's shell tool starts each command in a group of its own, as this child does.
        pid_file = self.tmp / "child.pid"
        script = ("import subprocess, sys, time\n"
                  "child = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(60)'], start_new_session=True)\n"
                  f"open({str(pid_file)!r}, 'w').write(str(child.pid))\n"
                  "time.sleep(60)\n")
        # The cap must fire after the script has started its child; on a loaded host the script's
        # own start can outlast a short cap, so lengthen it until the child exists.
        for cap in (2, 10, 60):
            with self.assertRaises(subprocess.TimeoutExpired):
                routines.run_bounded([sys.executable, "-c", script], timeout=cap, input=None)
            if pid_file.exists() and pid_file.read_text():
                break
        else:
            self.fail("the capped script never started its child")
        child = int(pid_file.read_text())
        def gone():
            try:
                os.kill(child, 0)
            except ProcessLookupError:
                return True
            return False
        if not wait_until(gone, timeout=30):
            os.kill(child, signal.SIGKILL)
            self.fail("the command in its own process group outlived the capped run")


class TheCheckoutsRoutines(unittest.TestCase):
    def test_every_routine_in_this_checkout_passes_check(self) -> None:
        self.assertEqual(routines.check(REPO), [])

    def test_the_five_routines_exist(self) -> None:
        names = {r.name for r in routines.discover(REPO)}
        self.assertLessEqual({"self-improve", "nightly-ci", "feel-bench", "weekly-changelog", "reap-worktrees"}, names)

    def test_suggested_schedules_do_not_starve_the_quiet_routine(self) -> None:
        self.assertEqual(routines.conflicts(routines.discover(REPO)), [])


class Format(Isolated):
    def test_frontmatter_values_are_literal(self) -> None:
        folder = write_routine(self.tmp, "alpha", verdict=r"(?m)^NIGHTLY: (.+)$ # not a comment")
        routine = routines.parse_routine(folder / "ROUTINE.md")
        self.assertEqual(routine.get("verdict"), r"(?m)^NIGHTLY: (.+)$ # not a comment")
        self.assertTrue(routine.body.startswith("# alpha"))
        self.assertEqual(routine.errors, [])

    def test_missing_frontmatter_is_an_error(self) -> None:
        folder = self.tmp / "routines" / "beta"
        folder.mkdir(parents=True)
        (folder / "ROUTINE.md").write_text("# beta\n", encoding="utf-8")
        self.assertIn("no frontmatter", routines.parse_routine(folder / "ROUTINE.md").errors[0])

    def test_check_names_each_fault(self) -> None:
        write_routine(self.tmp, "gamma", kind="command", command="zsh routines/gamma/missing.sh", schedule="every night",
                      colour="blue")
        faults = "\n".join(routines.check(self.tmp))
        self.assertIn("missing.sh, which does not exist", faults)
        self.assertIn("not a five-field cron expression", faults)
        self.assertIn("unknown key `colour`", faults)

    def test_branches_names_the_routine_a_branch_belongs_to(self) -> None:
        write_routine(self.tmp, "alpha", branches=r"^nightly/\d{4}-\d{2}-\d{2}/")
        write_routine(self.tmp, "beta", branches=r"^nightly/ci/\d")
        found = routines.discover(self.tmp)
        self.assertEqual(routines.branch_owner("nightly/2026-12-05/1-rbf-sdf-corners", found), "alpha")
        self.assertEqual(routines.branch_owner("nightly/ci/2026-12-05-warnings", found), "beta")
        self.assertIsNone(routines.branch_owner("nightly/journal", found))
        self.assertEqual(routines.check(self.tmp), [])
        write_routine(self.tmp, "gamma", branches="^nightly/(")
        self.assertIn("branches is not a regex", "\n".join(routines.check(self.tmp)))

    def test_check_follows_repo_paths_in_the_body(self) -> None:
        folder = write_routine(self.tmp, "delta")
        path = folder / "ROUTINE.md"
        path.write_text(path.read_text() + "\nRead `$REPO/routines/delta/PLAYBOOK.md`.\n", encoding="utf-8")
        self.assertIn("PLAYBOOK.md, which does not exist", "\n".join(routines.check(self.tmp)))
        (folder / "PLAYBOOK.md").write_text("x", encoding="utf-8")
        self.assertEqual(routines.check(self.tmp), [])


class Schedules(unittest.TestCase):
    def test_descriptions(self) -> None:
        self.assertEqual(routines.describe_schedule("2 5 * * *"), "every day at 05:02")
        self.assertEqual(routines.describe_schedule("30 21 * * 0"), "Sundays at 21:30")
        self.assertEqual(routines.describe_schedule("20 */4 * * *"), "every 4 hours, at :20")
        self.assertEqual(routines.describe_schedule("0 9 1 * *"), "cron 0 9 1 * *")

    def test_validity(self) -> None:
        for good in ("0 1 * * *", "*/15 * * * *", "0 9-17 * * 1-5", "5,35 * * * *"):
            self.assertTrue(routines.cron_valid(good), good)
        for bad in ("0 25 * * *", "nightly", "0 1 * *", "x 1 * * *"):
            self.assertFalse(routines.cron_valid(bad), bad)

    def test_a_quiet_routine_inside_a_heavy_one_is_reported(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_routine(root, "heavy", schedule="45 0 * * *", **{"runtime-hours": "4"})
            write_routine(root, "bench", schedule="0 4 * * *", quiet="yes", **{"runtime-hours": "1"})
            found = routines.conflicts(routines.discover(root))
            self.assertEqual(len(found), 1)
            self.assertIn("bench needs a quiet machine", found[0])
            write_routine(root, "bench", schedule="0 23 * * *", quiet="yes", **{"runtime-hours": "1.5"})
            self.assertEqual(routines.conflicts(routines.discover(root)), [])

    def test_overlap_across_midnight(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write_routine(root, "late", schedule="0 23 * * *", **{"runtime-hours": "3"})
            write_routine(root, "bench", schedule="30 0 * * *", quiet="yes", **{"runtime-hours": "1"})
            self.assertEqual(len(routines.conflicts(routines.discover(root))), 1)


class Install(Isolated):
    def test_prompt_names_the_routine_file_and_the_paths(self) -> None:
        write_routine(self.tmp, "alpha", schedule="2 5 * * *")
        rendered = routines.render_install(routines.find("alpha", self.tmp), "prompt", self.tmp)
        self.assertIn('"field4-alpha"', rendered["text"])
        self.assertIn("every day at 05:02", rendered["text"])
        self.assertIn(f"{self.tmp}/routines/alpha/ROUTINE.md", rendered["prompt"])
        self.assertIn(f"$WORKTREE_BASE = {self.tmp / 'wt'}", rendered["prompt"])
        self.assertIn(f"$WORKSPACE = {self.tmp / 'ws'}", rendered["prompt"])

    def test_launchd_every_four_hours(self) -> None:
        write_routine(self.tmp, "reaper", kind="command", command="zsh tools/x.sh", schedule="20 */4 * * *")
        rendered = routines.render_install(routines.find("reaper", self.tmp), "launchd", self.tmp)
        plist = plistlib.loads(rendered["text"].split("-->\n", 1)[1].encode())
        self.assertEqual(plist["Label"], "com.field4.routine.reaper")
        self.assertEqual(plist["ProgramArguments"][-2:], ["run", "reaper"])
        self.assertEqual([(e["Hour"], e["Minute"]) for e in plist["StartCalendarInterval"]],
                         [(h, 20) for h in (0, 4, 8, 12, 16, 20)])
        self.assertTrue(plist["LowPriorityIO"])
        self.assertEqual(plist["ProcessType"], "Background")  # a command takes no machine slot

    def test_launchd_weekly(self) -> None:
        write_routine(self.tmp, "weekly", schedule="30 21 * * 0")
        rendered = routines.render_install(routines.find("weekly", self.tmp), "launchd", self.tmp)
        plist = plistlib.loads(rendered["text"].split("-->\n", 1)[1].encode())
        self.assertEqual(plist["StartCalendarInterval"], {"Minute": 30, "Hour": 21, "Weekday": 0})
        self.assertEqual(plist["ProcessType"], "Standard")  # an agent's builds do

    def test_cron_line(self) -> None:
        write_routine(self.tmp, "alpha", schedule="2 5 * * *")
        line = routines.render_install(routines.find("alpha", self.tmp), "cron", self.tmp)["line"]
        self.assertTrue(line.startswith("2 5 * * * cd "))
        self.assertIn("routines.py run alpha >>", line)

    def test_names_are_refused_before_any_path_is_built(self) -> None:
        with self.assertRaises(SystemExit):
            routines.find("../etc", self.tmp)


class Run(Isolated):
    def test_dry_run_of_a_command_routine(self) -> None:
        write_routine(self.tmp, "cmd", kind="command", command="zsh routines/cmd/go.sh --flag")
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(routines.run(routines.find("cmd", self.tmp), self.tmp, dry_run=True), 0)
        self.assertIn("argv: zsh routines/cmd/go.sh --flag", out.getvalue())

    def test_a_run_keeps_its_log_and_status_reads_it(self) -> None:
        folder = write_routine(self.tmp, "echo", kind="command", command="sh routines/echo/go.sh",
                               verdict=r"(?m)^DONE: (.+)$")
        (folder / "go.sh").write_text('echo "FIELD_REPO=$FIELD_REPO"\necho "DONE: all good"\n', encoding="utf-8")
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(routines.run(routines.find("echo", self.tmp), self.tmp), 0)
        logs = list((routines.RUN_LOGS / "echo").glob("*.log"))
        self.assertEqual(len(logs), 1)
        self.assertIn(f"FIELD_REPO={self.tmp}", logs[0].read_text())
        recent = routines.recent_runs(routines.find("echo", self.tmp), self.tmp)
        self.assertEqual(recent[0]["verdict"], "all good")


class Status(Isolated):
    def git(self, *args: str) -> None:
        subprocess.run(["git", "-C", str(self.tmp), *args], check=True, capture_output=True)

    def test_reports_on_a_journal_branch(self) -> None:
        self.git("init", "-q", "-b", "main")
        self.git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "--allow-empty", "-m", "root")
        self.git("checkout", "-q", "--orphan", "nightly/journal")
        reports = self.tmp / "reports"
        reports.mkdir()
        (reports / "2026-11-05.md").write_text("# Night\n\nHeadline: **2 merge / 1 continue / 0 delete**.\n")
        (reports / "2026-11-06.md").write_text("_skipped — low disk (3.1 GiB free)_\n")
        (reports / "2026-11-07-b.md").write_text("_skipped — off-slot run_\n")
        (reports / "2026-11-07-backlog-audit.md").write_text("A dated audit is not a nightly run.\n")
        self.git("add", "reports")
        self.git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "reports")
        self.git("checkout", "-q", "main")
        write_routine(self.tmp, "nightly", reports="git:nightly/journal:reports",
                      verdict=r"(?m)(\d+ merge / \d+ continue(?: / \d+ delete)?)|^_?(skipped[^\n]*)")
        recent = routines.recent_runs(routines.find("nightly", self.tmp), self.tmp)
        self.assertEqual([r["date"] for r in recent], ["2026-11-07", "2026-11-06", "2026-11-05"])
        self.assertTrue(recent[0]["verdict"].startswith("skipped — off-slot"))
        self.assertTrue(recent[1]["verdict"].startswith("skipped — low disk"))
        self.assertEqual(recent[2]["verdict"], "2 merge / 1 continue / 0 delete")

    def test_wrapper_logs_are_visible_even_when_old_journal_reports_exist(self):
        write_routine(self.tmp, "alpha", reports=f"file:{self.tmp}/reports/*.txt")
        reports = self.tmp / 'reports'
        reports.mkdir()
        (reports / '2026-11-05.txt').write_text('old report')
        logs = routines.RUN_LOGS / 'alpha'
        logs.mkdir(parents=True)
        (logs / '20261106-052001.log').write_text('# routine alpha at 2026-11-06T05:20:01 in /tmp\n# exit 0\n')
        recent = routines.recent_runs(routines.find('alpha', self.tmp), self.tmp)
        self.assertEqual([r['date'] for r in recent], ['2026-11-06', '2026-11-05'])

    def test_report_files_by_glob(self) -> None:
        folder = self.tmp / "reports"
        folder.mkdir()
        (folder / "nightly-20261105.txt").write_text("x\nNIGHTLY: no regressions\n")
        (folder / "nightly-20261106.txt").write_text("x\nNIGHTLY: skipped: load\n")
        write_routine(self.tmp, "bench", reports=f"file:{folder}/nightly-*.txt", verdict=r"(?m)^NIGHTLY: (.+)$")
        recent = routines.recent_runs(routines.find("bench", self.tmp), self.tmp)
        self.assertEqual([(r["date"], r["verdict"]) for r in recent],
                         [("2026-11-06", "skipped: load"), ("2026-11-05", "no regressions")])

    def test_adoption_is_seen_in_claude_tasks_and_launchd(self) -> None:
        write_routine(self.tmp, "alpha")
        task = routines.CLAUDE_TASKS / "field4-alpha"
        task.mkdir(parents=True)
        (task / "SKILL.md").write_text("Read /x/routines/alpha/ROUTINE.md in full and follow it.\n")
        routines.LAUNCH_AGENTS.mkdir(parents=True)
        (routines.LAUNCH_AGENTS / "com.field4.routine.alpha.plist").write_text("<plist/>")
        with mock.patch.object(routines.subprocess, "run", wraps=routines.subprocess.run) as spy:
            found = routines.adopted(routines.find("alpha", self.tmp), self.tmp)
        self.assertIn("launchd", found)
        self.assertIn("Claude scheduled task field4-alpha", found)
        self.assertTrue(any(call.args[0][:2] == ["crontab", "-l"] for call in spy.call_args_list))

    def test_status_json_shape(self) -> None:
        write_routine(self.tmp, "alpha", schedule="0 1 * * *")
        report = routines.status(self.tmp)
        entry = report["routines"][0]
        for key in ("name", "title", "when", "recent", "adopted", "now", "errors", "path"):
            self.assertIn(key, entry)
        self.assertEqual(entry["when"], "every day at 01:00")




class ScheduleHealth(Isolated):
    def setUp(self):
        super().setUp()
        import datetime as dt
        from zoneinfo import ZoneInfo
        self.dt = dt
        self.zone = ZoneInfo('Europe/Paris')
        self.now = dt.datetime(2026, 11, 6, 12, tzinfo=self.zone)
        write_routine(self.tmp, 'alpha', kind='command', command=f'{sys.executable} -c "print(42)"', schedule='0 5 * * *')
        self.routine = routines.find('alpha', self.tmp)

    def health(self, recent=None, scheduled=True, **kwargs):
        return routines.schedule_health(self.routine, recent or [], scheduled, now=self.now, **kwargs)

    def test_overdue_has_offset_deadline_and_explicit_schedule_source(self):
        result = self.health()
        self.assertEqual(result['state'], 'overdue')
        self.assertEqual(result['expectedAt'], '2026-11-06T05:00:00+01:00')
        self.assertEqual(result['deadlineAt'], '2026-11-06T06:00:00+01:00')
        self.assertIn('unverified', result['scheduleSource'])
        self.assertEqual(self.health(scheduled=False)['state'], 'unscheduled')

    def test_runtime_window_and_skipped_external_report_are_not_missing(self):
        self.now = self.now.replace(hour=5, minute=30)
        self.assertEqual(self.health()['state'], 'awaiting')
        self.assertEqual(self.health([{'date': '2026-11-06', 'verdict': 'skipped', 'source': 'journal:report.md'}])['state'], 'recorded')
        self.assertEqual(self.health([{'date': '2026-11-05', 'source': 'old.md'}])['state'], 'awaiting')
        self.assertEqual(self.health([{'date': '2026-11-07', 'source': 'future.md'}])['state'], 'awaiting')

    def test_weekly_and_dst_gap_and_fold_use_actual_instants(self):
        self.routine.meta['schedule'] = '30 2 * * *'
        spring = self.dt.datetime(2026, 3, 29, 4, tzinfo=self.zone)
        self.assertEqual(routines.latest_slot(self.routine, spring).date().isoformat(), '2026-03-28')
        autumn = self.dt.datetime(2026, 10, 25, 3, tzinfo=self.zone)
        self.assertEqual(routines.latest_slot(self.routine, autumn).fold, 1)
        self.routine.meta['schedule'] = '0 5 * * 0'
        self.assertEqual(routines.latest_slot(self.routine, self.now).date().isoformat(), '2026-11-01')

    def test_monthly_schedule_is_unknown_not_guessed_and_zero_step_invalid(self):
        self.routine.meta['schedule'] = '0 5 1 * *'
        self.assertEqual(self.health()['state'], 'unknown')
        self.assertFalse(routines.cron_valid('0 */0 * * *'))
        self.assertFalse(routines.cron_valid('0 */ * * *'))
        self.assertFalse(routines.cron_valid('0 9-2 * * *'))

    def test_invalid_runtime_reports_unknown_instead_of_crashing_status(self):
        self.routine.meta['runtime-hours'] = 'nan'
        self.assertEqual(self.health()['state'], 'unknown')
        self.assertIn('finite and positive', self.health()['message'])

    def test_hourly_external_date_cannot_clear_a_specific_slot(self):
        self.routine.meta['schedule'] = '20 */4 * * *'
        result = self.health([{'date': '2026-11-06', 'source': 'dated.md'}])
        self.assertEqual(result['state'], 'unknown')

    def test_no_change_commit_based_routine_is_unknown_not_overdue(self):
        self.routine.meta['reports'] = 'log:^docs: update'
        self.assertEqual(self.health()['state'], 'unknown')
        self.assertEqual(self.health([{'date': '2026-11-06', 'source': 'main'}])['state'], 'recorded')

    def test_older_completed_log_proves_the_actual_slot(self):
        self.routine.meta['schedule'] = '20 */4 * * *'
        log = self.tmp / '20261106-082005.log'
        log.write_text('# routine alpha at 2026-11-06T08:20:05 in /tmp\nOK\n# exit 0\n')
        recent = [{'date': '2026-11-06', 'source': str(log)}]
        self.assertEqual(self.health(recent)['state'], 'recorded')
        log.write_text('# routine alpha at 2026-11-06T08:20:05 in /tmp\n# exit 3\n')
        self.assertEqual(self.health(recent)['state'], 'failed')
        log.write_text('# routine alpha at 2026-11-06T08:20:05 in /tmp\n')
        self.assertEqual(self.health(recent)['state'], 'unknown')
        log.write_text('# routine alpha at 2026-11-06T04:20:05 in /tmp\n# exit 0\n')
        self.assertEqual(self.health(recent)['state'], 'overdue')

    def test_active_lock_interruption_and_failure_are_distinct(self):
        import json
        folder = routines.RUN_LOGS / 'alpha'
        with routines.routine_lock('alpha'):
            self.assertEqual(self.health()['state'], 'running')
            with self.assertRaisesRegex(RuntimeError, 'active'):
                with routines.routine_lock('alpha'):
                    self.fail('duplicate run admitted')
        state = {'startedAt': '2026-11-06T05:00:00+01:00', 'log': 'owned.log'}
        (folder / 'last-run.json').write_text(json.dumps(state))
        self.assertEqual(self.health()['state'], 'interrupted')
        state['exit'] = 2
        (folder / 'last-run.json').write_text(json.dumps(state))
        self.assertEqual(self.health()['state'], 'failed')

    def test_a_picked_up_failure_stops_raising_the_alarm_but_a_success_needs_no_note(self):
        # 2026-12-03: nightly-ci hit its 4 h cap at 04:33, was resumed and landed by 09:00, and
        # the 12:31 audit still sent "nightly-ci: failed", because nothing wrote the pickup down.
        import json
        folder = routines.RUN_LOGS / 'alpha'
        folder.mkdir(parents=True, exist_ok=True)
        log, older = folder / '20261106-050000-000000.log', folder / '20261105-050000-000000.log'
        log.write_text('# routine alpha at 2026-11-06T05:00:00+01:00 in /tmp\n# exit 124\n')
        older.write_text('# routine alpha at 2026-11-05T05:00:00+01:00 in /tmp\n# exit 1\n')
        state = {'startedAt': '2026-11-06T05:00:00+01:00', 'log': str(log), 'exit': 124}
        (folder / 'last-run.json').write_text(json.dumps(state))
        self.assertIsNone(routines.record_pickup(self.routine, str(older), 'resume'))
        with routines.routine_lock('alpha'):
            self.assertIsNone(routines.record_pickup(self.routine, str(log), 'resume'))
        self.assertEqual(self.health()['state'], 'failed')
        with mock.patch.object(routines, 'local_clock', return_value=self.now):
            note = routines.record_pickup(self.routine, str(log), 'resume in a terminal')
        self.assertEqual(note, {'by': 'resume in a terminal', 'at': self.now.isoformat()})
        result = self.health()
        self.assertEqual(result['state'], 'picked-up')
        self.assertIn('Runner exited 124; picked up', result['message'])
        self.assertEqual(json.loads((folder / 'last-run.json').read_text())['exit'], 124)
        state['exit'] = 0
        (folder / 'last-run.json').write_text(json.dumps(state))
        self.assertIsNone(routines.record_pickup(self.routine, str(log), 'resume'))
        self.assertEqual(self.health()['state'], 'recorded')
        with self.assertRaises(SystemExit):
            routines.record_pickup(self.routine, '/etc/passwd', 'resume')

    def test_catch_up_executes_once_and_records_completion(self):
        import json
        import shlex
        self.routine.meta['command'] = shlex.join([sys.executable, '-c',
                                                   'import os; print(os.environ.get("FIELD_ROUTINE_CATCH_UP"))'])
        with mock.patch.object(routines, 'local_clock', return_value=self.now), redirect_stdout(io.StringIO()):
            self.assertEqual(routines.run(self.routine, self.tmp, catch_up=True), 0)
            self.assertEqual(routines.run(self.routine, self.tmp, catch_up=True), 0)
        folder = routines.RUN_LOGS / 'alpha'
        self.assertEqual(len(list(folder.glob('2*.log'))), 1)
        self.assertIn('\n1\n', next(folder.glob('2*.log')).read_text())
        state = json.loads((folder / 'last-run.json').read_text())
        self.assertEqual(state['exit'], 0)
        self.assertTrue(state['catchUp'])
        self.assertEqual(self.health()['state'], 'recorded')

    def test_whole_run_disk_budget_blocks_before_command_start(self):
        self.routine.meta['disk-gib'] = '36'
        from types import SimpleNamespace
        with mock.patch.object(routines, 'local_clock', return_value=self.now), mock.patch.object(routines.shutil, 'disk_usage', return_value=SimpleNamespace(free=20 * 1024**3)), mock.patch.object(routines, 'run_paths', return_value={'REPO': str(self.tmp), 'WORKTREE_BASE': str(self.tmp/'wt'), 'WORKSPACE': str(self.tmp/'ws')}), mock.patch.object(routines.subprocess, 'run') as execute, mock.patch.object(routines, 'run_bounded') as spawn, redirect_stdout(io.StringIO()):
            self.assertEqual(routines.run(self.routine, self.tmp), 2)
            execute.assert_not_called()
            spawn.assert_not_called()
        self.assertEqual(self.health()['state'], 'failed')

    def test_missing_executable_is_a_failed_attempt_not_a_missing_night(self):
        self.routine.meta['command'] = '/does/not/exist'
        with mock.patch.object(routines, 'local_clock', return_value=self.now), redirect_stdout(io.StringIO()):
            self.assertEqual(routines.run(self.routine, self.tmp), 2)
        self.assertEqual(self.health()['state'], 'failed')

    def test_external_journal_lock_prevents_catch_up(self):
        self.routine.meta['journal'] = 'nightly/ci-journal'
        journal = self.tmp / 'wt' / 'ci-journal'
        journal.mkdir(parents=True)
        (journal / '.ci-lock').write_text('other agent may be active')
        with mock.patch.object(routines, 'local_clock', return_value=self.now), redirect_stdout(io.StringIO()):
            self.assertEqual(routines.run(self.routine, self.tmp, catch_up=True), 2)
        self.assertFalse((routines.RUN_LOGS / 'alpha' / 'last-run.json').exists())

    def journal_lock(self, hours_old: float) -> Path:
        self.routine.meta['journal'] = 'nightly/ci-journal'
        journal = self.tmp / 'wt' / 'ci-journal'
        journal.mkdir(parents=True, exist_ok=True)
        lock = journal / '.ci-lock'
        lock.write_text('2026-11-06T05:00:00')
        then = time.time() - hours_old * 3600
        os.utime(lock, (then, then))
        return lock

    def scheduled_run(self, spawn_effect=None):
        slot = self.now.replace(hour=5, minute=0)
        with mock.patch.object(routines, 'local_clock', return_value=self.now), \
                mock.patch.object(routines, 'run_bounded', side_effect=spawn_effect, return_value=0) as spawn, \
                redirect_stdout(io.StringIO()):
            code = routines.run(self.routine, self.tmp, scheduled_slot=slot)
        logs = sorted((routines.RUN_LOGS / 'alpha').glob('2*.log'))
        return code, spawn, logs[-1].read_text() if logs else ''

    def test_live_journal_lock_skips_the_slot_once_and_says_so(self):
        # 2026-12-05: a silent skip left the slot unclaimed, so the scheduler dispatched it again on
        # every wake (about 200 times) and nothing said why the night never ran.
        lock = self.journal_lock(hours_old=1)
        code, spawn, log = self.scheduled_run()
        self.assertEqual(code, 0)
        spawn.assert_not_called()
        self.assertIn('# not run: journal lock', log)
        self.assertTrue(lock.exists())
        self.assertTrue(routines._claimed('alpha', self.now.replace(hour=5, minute=0)))
        self.assertEqual(self.health(journal_locks=[lock])['state'], 'unknown')

    def test_stale_journal_lock_is_cleared_and_the_night_runs(self):
        # A run the runner ended at its runtime-hours never deleted its `.ci-lock`; the next night
        # must not inherit it.
        lock = self.journal_lock(hours_old=24)
        self.assertNotEqual(self.health(journal_locks=[lock])['state'], 'unknown')
        code, spawn, log = self.scheduled_run()
        self.assertEqual(code, 0)
        spawn.assert_called_once()
        self.assertFalse(lock.exists())
        self.assertIn('# cleared stale journal lock', log)

    def test_lock_younger_than_the_playbook_takeover_age_is_kept(self):
        self.routine.meta['runtime-hours'] = '1'
        lock = self.journal_lock(hours_old=3)
        _, spawn, _ = self.scheduled_run()
        spawn.assert_not_called()
        self.assertTrue(lock.exists())

    def test_run_ended_at_its_runtime_hours_deletes_the_lock_it_wrote(self):
        self.routine.meta['journal'] = 'nightly/ci-journal'
        journal = self.tmp / 'wt' / 'ci-journal'
        journal.mkdir(parents=True)
        lock = journal / '.ci-lock'

        def write_lock_then_time_out(argv, **kwargs):
            lock.write_text('started')
            raise subprocess.TimeoutExpired(argv, 1)

        code, _, log = self.scheduled_run(write_lock_then_time_out)
        self.assertEqual(code, 124)
        self.assertFalse(lock.exists())
        self.assertIn('left by this run', log)

    def test_audit_returns_nonzero_for_missing_adopted_routine(self):
        with mock.patch.object(routines, 'adopted', return_value=['test scheduler']), mock.patch.object(routines, 'local_clock', return_value=self.now), redirect_stdout(io.StringIO()):
            self.assertEqual(routines.main(['--repo', str(self.tmp), 'audit', '--json']), 1)

    def test_notification_only_on_new_or_changed_problem_and_quiet_recovery(self):
        from types import SimpleNamespace
        report = {'routines': [{'name': 'alpha', 'health': {'state': 'overdue'}}]}
        stderr = io.StringIO()
        with redirect_stderr(stderr), mock.patch.object(routines.sys, 'platform', 'darwin'), mock.patch.object(
                routines.subprocess, 'run', return_value=SimpleNamespace(returncode=0, stderr='')) as send:
            self.assertTrue(routines.notify_health(report))
            self.assertTrue(routines.notify_health(report))
            self.assertEqual(send.call_count, 1)
            report['routines'][0]['health']['state'] = 'unknown'
            self.assertTrue(routines.notify_health(report))
            report['routines'][0]['health']['state'] = 'overdue'
            self.assertTrue(routines.notify_health(report))
            self.assertEqual(send.call_count, 1)
            report['routines'][0]['health']['state'] = 'failed'
            self.assertTrue(routines.notify_health(report))
            self.assertEqual(send.call_count, 2)
            report['routines'][0]['health']['state'] = 'recorded'
            self.assertTrue(routines.notify_health(report))
            self.assertEqual(send.call_count, 2)
            report['routines'][0]['health']['state'] = 'overdue'
            self.assertTrue(routines.notify_health(report))
            self.assertEqual(send.call_count, 3)
        self.assertEqual(stderr.getvalue().splitlines(), [
            'routine notification submitted to macOS: alpha: overdue',
            'routine notification submitted to macOS: alpha: failed',
            'routine notification submitted to macOS: alpha: overdue',
        ])

    def test_failed_notification_is_retried(self):
        from types import SimpleNamespace
        report = {'routines': [{'name': 'alpha', 'health': {'state': 'overdue'}}]}
        with mock.patch.object(routines.sys, 'platform', 'darwin'), mock.patch.object(
                routines.subprocess, 'run', side_effect=[OSError('unavailable'),
                                                         SimpleNamespace(returncode=0, stderr='')]) as send:
            self.assertFalse(routines.notify_health(report))
            self.assertTrue(routines.notify_health(report))
            self.assertEqual(send.call_count, 2)


class Factory(Isolated):
    """This machine's configuration, runner choice, the mailbox, the page's reads, and edits that land."""

    def setUp(self) -> None:
        super().setUp()

    def test_configure_round_trips_and_empty_clears(self):
        import llms
        write_routine(self.tmp, "alpha")
        result = routines.configure("alpha", self.tmp, enabled=True, schedule="30 2 * * 3", runner="codex",
                                    model="gpt-x", effort="high", note="be brief")
        # The runner, model and effort are a registration in llms.json now, not this entry.
        self.assertEqual(result["entry"], {"enabled": True, "schedule": "30 2 * * 3", "note": "be brief"})
        data = llms.load()
        self.assertEqual(data["uses"]["routine.alpha"], "codex-gpt-x-high")
        self.assertEqual(data["registrations"]["codex-gpt-x-high"], {"cli": "codex", "model": "gpt-x", "effort": "high"})
        self.assertEqual(routines.runner_choice(routines.find("alpha", self.tmp), {})["registration"], "codex-gpt-x-high")
        self.assertTrue(any("not installed" in w for w in result["warnings"]))
        routines.configure("alpha", self.tmp, schedule="", model="")
        entry = routines.load_config(self.tmp)["routines"]["alpha"]
        self.assertNotIn("schedule", entry)
        self.assertEqual(llms.load()["uses"]["routine.alpha"], "codex-high", "the same CLI and effort, no model")
        routines.configure("alpha", self.tmp, runner="pi")
        self.assertEqual(llms.load()["uses"]["routine.alpha"], "pi", "a bare CLI is its plainest registration")
        routines.configure("alpha", self.tmp, runner="", model="", effort="")
        self.assertNotIn("routine.alpha", llms.load()["uses"], "all three empty: inherit `routines` again")
        self.assertEqual(routines.enabled_names(routines.load_config(self.tmp)), {"alpha"})

    def test_configure_refuses_what_the_dispatcher_cannot_run(self):
        write_routine(self.tmp, "alpha")
        write_routine(self.tmp, "cmd", kind="command", command="true")
        for kwargs in ({"schedule": "0 0 1 * *"}, {"schedule": "nonsense"}, {"runner": "gpt"},
                       {"model": "a b"}, {"effort": "huge"}):
            with self.assertRaises(SystemExit, msg=kwargs):
                routines.configure("alpha", self.tmp, **kwargs)
        with self.assertRaises(SystemExit):
            routines.configure("cmd", self.tmp, runner="claude")
        self.assertFalse(routines.config_path().exists())

    def test_override_schedule_is_what_tick_and_status_use(self):
        write_routine(self.tmp, "alpha", schedule="0 1 * * *")
        routines.configure("alpha", self.tmp, schedule="0 3 * * *")
        routine = routines.factory_routines(["alpha"], self.tmp)[0]
        self.assertEqual(routine.get("schedule"), "0 3 * * *")
        entry = routines.status(self.tmp)["routines"][0]
        self.assertEqual((entry["schedule"], entry["suggestedSchedule"]), ("0 3 * * *", "0 1 * * *"))

    def test_runner_choice_order_and_recommendation(self):
        import llms
        write_routine(self.tmp, "alpha", runner="codex", **{"codex-model": "gpt-rec", "claude-model": "opus", "effort": "medium"})
        routine = routines.find("alpha", self.tmp)
        choice = routines.runner_choice(routine, {})
        self.assertEqual({k: choice[k] for k in ("runner", "registration", "model", "effort")},
                         {"runner": "codex", "registration": "codex", "model": "gpt-rec", "effort": "medium"})
        self.assertEqual(choice["source"], "suggested by routine.alpha")
        with mock.patch.dict(os.environ, {"FIELD_AGENT": "claude"}):
            self.assertEqual(routines.runner_choice(routine, {})["model"], "opus", "FIELD_AGENT outranks the suggestion")
        llms.add("codex-mine", {"cli": "codex", "model": "gpt-mine"})
        llms.set_use("routine.alpha", "codex-mine")
        mine = routines.runner_choice(routine, {})
        self.assertEqual((mine["runner"], mine["model"], mine["source"]), ("codex", "gpt-mine", "llms.json: routine.alpha"))
        with mock.patch.dict(os.environ, {"FIELD_AGENT": "claude"}):
            self.assertEqual(routines.runner_choice(routine, {})["registration"], "codex-mine",
                             "the routine's own choice outranks FIELD_AGENT")
        llms.set_use("routine.alpha", "")
        llms.set_use("routines", "pi")
        self.assertEqual(routines.runner_choice(routine, {})["runner"], "pi", "`routines` outranks the suggestion")
        # A model chosen for codex is not handed to claude.
        explicit = routines.runner_choice(routine, {}, runner="claude")
        self.assertEqual((explicit["runner"], explicit["model"]), ("claude", "opus"))
        llms.set_use("routines", "")
        write_routine(self.tmp, "plain")
        self.assertEqual(routines.runner_choice(routines.find("plain", self.tmp), {})["source"], "default (inherited from agent)")

    def test_agent_argv_flags(self):
        with mock.patch("llms.find_executable", side_effect=lambda name: f"/bin/{name}"):
            codex = routines.agent_argv({"runner": "codex", "model": "m", "effort": "max"}, scheduled=True)
            claude = routines.agent_argv({"runner": "claude", "model": "opus", "effort": "high"}, scheduled=False)
            named = routines.agent_argv({"runner": "claude", "model": "", "effort": ""}, scheduled=True, session_id="s-1")
        # No --ephemeral: Codex keeps the session, so the page can open it again.
        self.assertEqual(codex[-5:], ["--model", "m", "-c", "model_reasoning_effort=xhigh", "-"])
        self.assertNotIn("--ephemeral", codex)
        self.assertEqual(claude[-4:], ["--model", "opus", "--effort", "high"])
        self.assertIn("--bg", named)
        self.assertNotIn("--session-id", named)

    def test_check_knows_the_recommendation_keys(self):
        write_routine(self.tmp, "good", runner="claude", **{"claude-model": "opus", "effort": "high"})
        write_routine(self.tmp, "bad", runner="gpt", effort="huge")
        write_routine(self.tmp, "cmd", kind="command", command="true", runner="claude")
        faults = "\n".join(routines.check(self.tmp))
        self.assertNotIn("routines/good/", faults)
        self.assertIn("routines/bad/ROUTINE.md: runner must be", faults)
        self.assertIn("routines/bad/ROUTINE.md: effort must be", faults)
        self.assertIn("routines/cmd/ROUTINE.md: `runner` is for agent routines", faults)

    def test_first_config_keeps_a_fixed_list_install(self):
        write_routine(self.tmp, "alpha")
        path = routines.scheduler_path()
        path.parent.mkdir(parents=True)
        path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, ["alpha"], "codex")))
        self.assertEqual(routines.load_config(self.tmp)["routines"], {"alpha": {"enabled": True, "runner": "codex"}})
        path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, [], None)))
        self.assertEqual(routines.installed_scheduler(self.tmp)["names"], None)
        self.assertEqual(routines.scheduled_names(self.tmp), set())
        routines.configure("alpha", self.tmp, enabled=True)
        self.assertEqual(routines.scheduled_names(self.tmp), {"alpha"})

    def test_install_scheduler_env_is_kept_across_reinstalls_and_never_printed(self):
        write_routine(self.tmp, "alpha")
        launchctl = mock.patch.object(routines.subprocess, "run",
                                      return_value=subprocess.CompletedProcess([], 0, "", ""))
        quiet = mock.patch.object(sys, "stdout", io.StringIO())
        with launchctl, quiet, mock.patch.object(sys, "platform", "darwin"):
            with mock.patch.object(sys, "stdin", io.StringIO("secret-token\n")):
                self.assertEqual(routines.main(["--repo", str(self.tmp), "install-scheduler", "--apply",
                                                "--env", "CLAUDE_CODE_OAUTH_TOKEN"]), 0)
            path = routines.scheduler_path()
            self.assertEqual(path.stat().st_mode & 0o777, 0o600)
            self.assertEqual(routines.scheduler_environment(), {"CLAUDE_CODE_OAUTH_TOKEN": "secret-token"})
            # The page's Reinstall passes no --env; the token survives it, and FIELD_AGENT follows --agent.
            self.assertEqual(routines.main(["--repo", str(self.tmp), "install-scheduler", "--apply",
                                            "--agent", "codex"]), 0)
            self.assertEqual(routines.scheduler_environment(),
                             {"CLAUDE_CODE_OAUTH_TOKEN": "secret-token", "FIELD_AGENT": "codex"})
            self.assertEqual(routines.main(["--repo", str(self.tmp), "install-scheduler", "--apply"]), 0)
            self.assertEqual(routines.scheduler_environment(), {"CLAUDE_CODE_OAUTH_TOKEN": "secret-token"})
            self.assertEqual(routines.scheduler_state(self.tmp.resolve())["env"],
                             ["CLAUDE_CODE_OAUTH_TOKEN"])
            shown = io.StringIO()
            with mock.patch.object(sys, "stdout", shown):
                routines.main(["--repo", str(self.tmp), "install-scheduler"])
            self.assertNotIn("secret-token", shown.getvalue())
            self.assertIn("CLAUDE_CODE_OAUTH_TOKEN", shown.getvalue())
            with self.assertRaises(SystemExit):
                routines.main(["--repo", str(self.tmp), "install-scheduler", "--env", "BAD NAME"])
            self.assertEqual(routines.main(["--repo", str(self.tmp), "install-scheduler", "--apply",
                                            "--unset-env", "CLAUDE_CODE_OAUTH_TOKEN"]), 0)
            self.assertEqual(routines.scheduler_environment(), {})

    def test_a_manual_run_gets_the_scheduler_jobs_environment(self):
        seen = self.tmp / "seen"
        script = self.tmp / "show.py"
        script.write_text(f"import os\nopen({str(seen)!r}, 'w').write(os.environ.get('ROUTINE_SECRET', '-'))\n")
        write_routine(self.tmp, "alpha", kind="command", command=shlex.join([sys.executable, str(script)]))
        path = routines.scheduler_path()
        path.parent.mkdir(parents=True)
        path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, [], "codex", {"ROUTINE_SECRET": "from-job"})))
        routine = routines.find("alpha", self.tmp)
        with mock.patch.object(routines, "KeepAwake"), redirect_stdout(io.StringIO()):
            self.assertEqual(routines.run(routine, self.tmp), 0)
            self.assertEqual(seen.read_text(), "from-job")
            with mock.patch.dict("os.environ", {"ROUTINE_SECRET": "mine"}):
                self.assertEqual(routines.run(routine, self.tmp), 0)
        self.assertEqual(seen.read_text(), "mine")

    def test_claude_job_is_joinable_until_done_then_resumable(self):
        write_routine(self.tmp, "alpha", runner="claude")
        routine = routines.find("alpha", self.tmp)
        sid = "12345678-1111-4222-8333-944455556666"
        row = dict(sessionId=sid, id=sid[:8], kind="background", pid=123)
        project = self.tmp / "projects" / "test"
        project.mkdir(parents=True)
        (project / f"{sid}.jsonl").write_text(json.dumps({"type": "assistant", "message": {
            "content": [{"type": "text", "text": "result here"}]}}) + "\n")
        states = iter(["working", "blocked", "done", "done"])
        def query(*args):
            state = next(states)
            if state == "blocked":
                source = str(next((routines.RUN_LOGS / "alpha").glob("*.log")))
                with mock.patch("routine_claude.jobs", return_value=[row]):
                    self.assertEqual(routines.resume_argv(routine, source)[0], ["/bin/claude", "attach", sid[:8]])
            return [dict(row, state=state)]
        with mock.patch("llms.find_executable", return_value="/bin/claude"), \
                mock.patch.object(routines, "CLAUDE_PROJECTS", project.parent), \
                mock.patch.object(routines, "KeepAwake"), mock.patch("routine_claude.time.sleep"), \
                mock.patch("routine_claude.jobs", side_effect=query), redirect_stdout(io.StringIO()), \
                mock.patch("subprocess.run", return_value=mock.Mock(returncode=0, stdout="claude attach 12345678", stderr="")) as call:
            self.assertEqual(routines.run(routine, self.tmp), 0)
            self.assertEqual(call.call_args.args[0], ["/bin/claude", "stop", sid[:8]])
            log = next((routines.RUN_LOGS / "alpha").glob("*.log"))
            self.assertEqual(log.read_text().count("result here"), 1)
            with mock.patch("routine_claude.jobs", return_value=[]):
                self.assertEqual(routines.resume_argv(routine, str(log))[0], ["/bin/claude", "--resume", sid])

    def test_claude_timeout_stops_worker_even_before_first_poll(self):
        import routine_claude
        with mock.patch("subprocess.run", return_value=mock.Mock(returncode=0, stdout="claude attach 12345678", stderr="")) as call:
            with self.assertRaises(subprocess.TimeoutExpired):
                routine_claude.supervise(["claude", "--bg"], "prompt", 0, self.tmp,
                                         {"FIELD_ROUTINE_NAME": "alpha"}, io.StringIO(), self.tmp, mock.Mock())
            self.assertEqual(call.call_args.args[0], ["claude", "stop", "12345678"])

    def test_old_claude_logs_report_stopped_agents(self):
        write_routine(self.tmp, "alpha", runner="claude")
        routine = routines.find("alpha", self.tmp)
        # The line `claude -p` printed on 3 December, when it gave up on self-improve's agents.
        log = ("# routine alpha at 2026-12-03T03:45:42+01:00 in /r\n# runner: claude\n"
               'Background tasks still running 10m after the last turn (subagent "Nightly branch 1 box-of-smoke", '
               'shell "cd /w/1 &&", subagent "Nightly branch 2 lens apertures"); stopping them. '
               "Set CLAUDE_CODE_PRINT_BG_WAIT_CEILING_MS=0 to wait indefinitely.\n\n"
               "All three agents are running, and I'll judge their branches once their notifications arrive.\n\n# exit 0\n")
        verdict = routines._verdict(routine, log)
        self.assertEqual(verdict, "could not finish: Claude stopped 2 background agents (Nightly branch 1 box-of-smoke, "
                                  "Nightly branch 2 lens apertures) 10m after its last turn")
        self.assertIsNone(routines.stopped_background(log.replace("stopping them", "waiting")))

    def test_claude_runs_wait_for_a_usage_limit_and_keep_their_hours_for_work(self):
        env = routines.wait_out_usage_limits({"CLAUDE_CODE_RETRY_WATCHDOG_MAX_USAGE_LIMIT_WAIT_MS": "5"})
        self.assertEqual(env["CLAUDE_CODE_RETRY_WATCHDOG"], "1")
        self.assertEqual(env["CLAUDE_CODE_RETRY_WATCHDOG_MAX_USAGE_LIMIT_WAIT_MS"], "5")
        write_routine(self.tmp, "alpha", runner="claude")
        routine = routines.find("alpha", self.tmp)
        without = {k: v for k, v in os.environ.items() if not k.startswith("CLAUDE_CODE_")}
        slot = routines.local_clock()
        with mock.patch("llms.find_executable", return_value="/x/claude"), \
                mock.patch.dict("os.environ", without, clear=True), \
                mock.patch("routine_claude.supervise", return_value=0) as spawn, \
                mock.patch.object(routines, "KeepAwake"), redirect_stdout(io.StringIO()):
            self.assertEqual(routines.run(routine, self.tmp, scheduled_slot=slot), 0)
        self.assertEqual(spawn.call_args.args[4]["CLAUDE_CODE_RETRY_WATCHDOG"], "1")
        self.assertEqual(spawn.call_args.args[2], (1 + routines.USAGE_LIMIT_WAIT_HOURS) * 3600)

    def test_codex_limit_reset_reads_both_forms_and_only_a_limit_at_the_end(self):
        now = dt.datetime(2026, 12, 26, 15, 9, tzinfo=dt.timezone.utc)
        said = ("ERROR: You\u2019ve hit your usage limit. Upgrade to Pro (https://chatgpt.com/explore/pro), visit "
                "https://chatgpt.com/settings/usage to purchase more credits or try again at {}.\ntokens used\n94,313\n")
        self.assertEqual(routines.codex_limit_reset(said.format("5:55 PM"), now), now.replace(hour=17, minute=55))
        self.assertEqual(routines.codex_limit_reset(said.format("3:05 PM"), now), now.replace(minute=5))
        self.assertEqual(routines.codex_limit_reset(said.format("3:42 AM"), now), now.replace(day=27, hour=3, minute=42))
        self.assertEqual(routines.codex_limit_reset(said.format("Dec 30th, 2026 10:14 AM"), now),
                         now.replace(day=30, hour=10, minute=14))
        self.assertIsNone(routines.codex_limit_reset(said.format("5:55 PM") + "more\n" * 20, now))
        self.assertIsNone(routines.codex_limit_reset("ERROR: workspace routing discovery failed\n", now))

    def codex_run(self, resets: str):
        """A scheduled run of a fake Codex that hits a limit once, then finishes when resumed."""
        calls = self.tmp / "calls"
        fake = self.tmp / "codex"
        fake.write_text(f"""#!{sys.executable}
import sys
open({str(calls)!r}, "a").write(" ".join(sys.argv[1:]) + "|" + sys.stdin.read().splitlines()[0] + "\\n")
if "resume" in sys.argv:
    print("all done")
else:
    print("OpenAI Codex v0.177.4\\n--------\\nsession id: 01a2-b3\\n--------")
    print("ERROR: You\u2019ve hit your usage limit. Visit https://x or try again at {resets}.\\ntokens used\\n9")
    sys.exit(1)
""", encoding="utf-8")
        fake.chmod(0o755)
        write_routine(self.tmp, "alpha", runner="codex")
        real, waits = routines.run_bounded, []

        def bounded(argv, **kwargs):
            if argv[0] == sys.executable:
                waits.append(argv[-1])
                return 0
            return real(argv, **kwargs)

        with mock.patch("llms.find_executable", return_value=str(fake)), \
                mock.patch.object(routines, "run_bounded", side_effect=bounded), \
                mock.patch.object(routines, "KeepAwake"), redirect_stdout(io.StringIO()):
            code = routines.run(routines.find("alpha", self.tmp), self.tmp, scheduled_slot=routines.local_clock())
        log = sorted((routines.RUN_LOGS / "alpha").glob("2*.log"))[-1].read_text()
        return code, calls.read_text().splitlines(), waits, log

    def test_a_codex_run_waits_for_its_limit_and_resumes_its_own_session(self):
        soon = routines.local_clock() + dt.timedelta(minutes=2)
        code, calls, waits, log = self.codex_run(soon.strftime("%I:%M %p").lstrip("0"))
        self.assertEqual(code, 0, log)
        self.assertEqual((len(calls), len(waits)), (2, 1))
        self.assertIn(" resume 01a2-b3 -|The usage limit that stopped you has reset.", calls[1])
        self.assertIn("# usage limit: waiting until", log)
        self.assertIn("all done", log)

    def test_a_codex_run_does_not_wait_days_for_a_weekly_limit(self):
        later = routines.local_clock() + dt.timedelta(days=3)
        code, calls, waits, log = self.codex_run(later.strftime("%b ") + f"{later.day}th, {later.year} 10:14 AM")
        self.assertEqual((code, len(calls), waits), (1, 1, []))
        self.assertIn("too far off to wait for", log)

    def test_a_run_that_could_not_sign_in_says_so_and_the_machine_section_flags_it(self):
        failed = ("# routine alpha at 2026-12-02T19:15:49+01:00 in /r\n# runner: claude\n"
                  "Failed to authenticate: this login reached its time limit and cannot be renewed.\n\n# exit 1\n")
        self.assertEqual(routines.sign_in_failure(failed), "claude")
        self.assertIsNone(routines.sign_in_failure(failed.replace("# exit 1", "# exit 0")))
        self.assertIsNone(routines.sign_in_failure("# runner: claude\nthe build failed\n# exit 1\n"))
        write_routine(self.tmp, "alpha", runner="claude")
        write_routine(self.tmp, "beta", runner="codex")
        routines.configure("alpha", self.tmp, enabled=True)
        routines.configure("beta", self.tmp, enabled=True)
        path = routines.scheduler_path()
        path.parent.mkdir(parents=True)
        path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, [], None)))
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True, exist_ok=True)
        log = logs / "20261202-191549-000000.log"
        log.write_text(failed)
        (logs / "last-run.json").write_text(json.dumps({"log": str(log), "exit": 1, "startedAt": "2026-12-02T19:15:49+01:00"}))
        routine = routines.find("alpha", self.tmp)
        self.assertTrue(routines._verdict(routine, failed).startswith("could not sign in to claude"))
        found = {"claude": "/bin/claude", "codex": None}
        with mock.patch("llms.find_executable", side_effect=found.get):
            machine = routines.machine_state(self.tmp, routines.discover(self.tmp), routines.load_config(self.tmp))
            by = {r["runner"]: r for r in machine["runners"]}
            self.assertEqual(by["claude"]["usedBy"], ["alpha"])
            self.assertFalse(by["claude"]["tokenStored"])
            self.assertEqual([f["name"] for f in by["claude"]["failedSignIn"]], ["alpha"])
            self.assertFalse(by["codex"]["installed"])
            # A token stored after the failure answers it: the warning goes until a run fails again.
            os.utime(log, (1, 1))
            path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, [], None, {"CLAUDE_CODE_OAUTH_TOKEN": "t"})))
            machine = routines.machine_state(self.tmp, routines.discover(self.tmp), routines.load_config(self.tmp))
            claude = next(r for r in machine["runners"] if r["runner"] == "claude")
            self.assertTrue(claude["tokenStored"])
            self.assertEqual(claude["failedSignIn"], [])

    def test_check_sign_in_asks_the_agent_with_the_jobs_token(self):
        agent = self.tmp / "agent.py"
        agent.write_text("import os, sys\nsys.stdin.read()\n"
                         "if os.environ.get('CLAUDE_CODE_OAUTH_TOKEN') == 'good':\n    print('OK')\n"
                         "else:\n    for _ in range(2):\n        print('\\x1b[31mERROR:\\x1b[0m Failed to authenticate. API Error: 401 OAuth access token is invalid.')\n    sys.exit(1)\n")
        path = routines.scheduler_path()
        path.parent.mkdir(parents=True)
        with mock.patch("field_agent.headless_argv", return_value=[sys.executable, str(agent)]), \
                mock.patch.dict("os.environ", {"CLAUDE_CODE_OAUTH_TOKEN": "good"}):
            path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, [], None, {"CLAUDE_CODE_OAUTH_TOKEN": "half"})))
            refused = routines.check_sign_in("claude")
            self.assertFalse(refused["ok"])
            self.assertEqual(refused["message"], "ERROR: Failed to authenticate. API Error: 401 OAuth access token is invalid.")
            self.assertFalse(routines.last_sign_in_check("claude")["ok"])
            path.write_bytes(plistlib.dumps(routines.scheduler_plist(self.tmp, [], None, {"CLAUDE_CODE_OAUTH_TOKEN": "good"})))
            os.utime(path, (2, 2))
            # Storing another token makes the refusal stale: the page stops showing it.
            self.assertIsNone(routines.last_sign_in_check("claude"))
            self.assertTrue(routines.check_sign_in("claude")["ok"])
            self.assertTrue(routines.last_sign_in_check("claude")["ok"])
        with mock.patch("field_agent.headless_argv", return_value=None):
            self.assertEqual(routines.check_sign_in("codex")["message"], "codex is not installed on this machine")

    def test_duration_stats_count_finished_runs_from_header_to_exit_line(self):
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True)
        start = dt.datetime(2026, 12, 1, 21, 0, tzinfo=dt.timezone.utc)
        for i, (minutes, code) in enumerate([(4, 0), (6, 0), (5, 0), (0.1, 1)]):
            began = start + dt.timedelta(days=i)
            log = logs / f"2026120{i + 1}-210000-000000.log"
            log.write_text(f"# routine alpha at {began.isoformat()} in /r\n" + "x\n" * 500 + f"# exit {code}\n")
            ended = (began + dt.timedelta(minutes=minutes)).timestamp()
            os.utime(log, (ended, ended))
        # The failed run is not a measure of the work; nor is one still going (no exit line).
        (logs / "20261206-210000-000000.log").write_text(f"# routine alpha at {start.isoformat()} in /r\n")
        # 240, 300 and 360 s: mean 300, sample standard deviation 60, so late from 360 s.
        self.assertEqual(routines.duration_stats("alpha"),
                         {"runs": 3, "median": 300, "mean": 300, "sd": 60, "late": 360, "min": 240, "max": 360})
        self.assertIsNone(routines.duration_stats("nothing"))
        self.assertIsNone(routines.running_since("alpha"))

    def test_show_reads_a_long_logs_tail_and_whole_on_request(self):
        write_routine(self.tmp, "alpha")
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True)
        log = logs / "20261202-210000-000000.log"
        log.write_text("# routine alpha at 2026-12-02T21:00:00+01:00 in /r\n" + "x" * (routines.LOG_TAIL + 1000) + "\n# exit 0\n")
        routine = routines.find("alpha", self.tmp)
        tail = routines.report_text(routine, self.tmp, str(log))
        self.assertTrue(tail.startswith("[… the first "))
        self.assertNotIn("# routine alpha", tail)
        self.assertTrue(routines.report_text(routine, self.tmp, str(log), whole=True).startswith("# routine alpha"))

    def test_a_claude_task_marked_paused_stops_counting_as_a_second_scheduler(self):
        write_routine(self.tmp, "alpha")
        task = routines.CLAUDE_TASKS / "field4-alpha"
        task.mkdir(parents=True)
        (task / "SKILL.md").write_text("follow routines/alpha/ROUTINE.md on main\n")
        label = "Claude scheduled task field4-alpha"
        routine = routines.find("alpha", self.tmp)
        self.assertEqual(routines.adopted(routine, self.tmp), [label])
        warned = routines.configure("alpha", self.tmp, enabled=True)
        self.assertTrue(any("also scheduled by Claude scheduled task field4-alpha" in w for w in warned["warnings"]))

        quiet = routines.configure("alpha", self.tmp, paused_elsewhere=label)
        self.assertEqual(quiet["entry"]["pausedElsewhere"], [label])
        self.assertFalse(any("also scheduled by" in w for w in quiet["warnings"]))
        entry = next(e for e in routines.status(self.tmp)["routines"] if e["name"] == "alpha")
        self.assertNotIn(label, entry["adopted"])
        self.assertEqual(entry["pausedElsewhere"], [label])

        back = routines.configure("alpha", self.tmp, resumed_elsewhere=label)
        self.assertNotIn("pausedElsewhere", back["entry"])
        self.assertTrue(any("also scheduled by" in w for w in back["warnings"]))
        for bad in ("Field scheduler", "Claude scheduled task field4-other", "a\nb"):
            with self.assertRaises(SystemExit):
                routines.configure("alpha", self.tmp, paused_elsewhere=bad)

    def test_a_runs_session_is_read_from_its_log_and_resumed_only_while_it_exists(self):
        projects, sessions = self.tmp / "claude-projects", self.tmp / "codex-sessions"
        for name, value in (("CLAUDE_PROJECTS", projects), ("CODEX_SESSIONS", sessions)):
            patcher = mock.patch.object(routines, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        sid = "0b7d1c2e-1111-4222-8333-944455556666"
        claude_head = f"# routine alpha at 2026-12-03T00:32:00+01:00 in {self.tmp}\n# runner: claude\n# session: claude {sid}\n"
        self.assertEqual(routines.run_session(claude_head),
                         {"agent": "claude", "id": sid, "cwd": str(self.tmp), "resumable": False})
        (projects / "-x").mkdir(parents=True)
        (projects / "-x" / f"{sid}.jsonl").write_text("{}")
        self.assertTrue(routines.run_session(claude_head)["resumable"])
        codex_head = ("# routine beta at 2026-12-02T15:05:53+01:00 in /r\nOpenAI Codex v0.169.0\n--------\n"
                      f"session id: {sid}\n--------\nuser\n")
        self.assertEqual(routines.run_session(codex_head)["agent"], "codex")
        self.assertFalse(routines.run_session(codex_head)["resumable"])
        (sessions / "2026/12/02").mkdir(parents=True)
        (sessions / "2026/12/02" / f"rollout-2026-12-02T15-06-00-{sid}.jsonl").write_text("{}")
        self.assertTrue(routines.run_session(codex_head)["resumable"])
        self.assertIsNone(routines.run_session("# routine gamma at 2026-12-03T00:00:00+01:00 in /r\nplain output\n"))

        write_routine(self.tmp, "alpha", runner="claude")
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True)
        log = logs / "20261203-003200-000000.log"
        log.write_text(claude_head + "work\n# exit 0\n")
        routine = routines.find("alpha", self.tmp)
        with mock.patch("llms.find_executable", side_effect=lambda name: f"/bin/{name}"):
            with mock.patch("routine_claude.jobs", return_value=[]):
                argv, cwd = routines.resume_argv(routine, str(log))
            self.assertEqual(argv, ["/bin/claude", "--resume", sid])
            with mock.patch("routine_claude.jobs", return_value=[dict(sessionId=sid, pid=1, kind="interactive")]):
                with self.assertRaisesRegex(SystemExit, "already open"):
                    routines.resume_argv(routine, str(log))
            (logs / "last-run.json").write_text(json.dumps({"log": str(log), "session": {"id": sid}}))
            with mock.patch.object(routines, "_running", return_value=True):
                with self.assertRaisesRegex(SystemExit, "without live attachment"):
                    routines.resume_argv(routine, str(log))
            self.assertEqual(cwd, self.tmp)
            for bad in ("/etc/passwd", str(self.tmp / "elsewhere.log")):
                with self.assertRaises(SystemExit):
                    routines.resume_argv(routine, bad)
            (projects / "-x" / f"{sid}.jsonl").unlink()
            with mock.patch("routine_claude.jobs", return_value=[]), self.assertRaisesRegex(SystemExit, "use Hand off"):
                routines.resume_argv(routine, str(log))

    def test_a_handoff_brief_says_what_the_run_did_and_starts_its_agent_on_it(self):
        write_routine(self.tmp, "alpha", runner="codex")
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True)
        log = logs / "20261202-150553-000000.log"
        log.write_text("# routine alpha at 2026-12-02T15:05:53+01:00 in /r\nOpenAI Codex v0.169.0\n"
                       "exec\n/bin/zsh -lc 'ls' in /r\n succeeded in 3ms:\nfile\n"
                       "codex\nQueued docs/teaching-code-x for landing.\ntokens used\n1,000\n"
                       "Queued docs/teaching-code-x for landing.\n\n# exit 0\n")
        routine = routines.find("alpha", self.tmp)
        asked = routines.post("alpha", "routine", "Land this one?", "docs/teaching-code-x is ready")
        with mock.patch("llms.find_executable", side_effect=lambda name: f"/bin/{name}"):
            argv, cwd = routines.handoff_argv(routine, str(log), self.tmp)
        brief = logs / "handoffs" / "20261202-150553-000000.md"
        text = brief.read_text()
        self.assertEqual(argv[0], "/bin/codex")
        self.assertIn(str(brief), argv[1])
        self.assertIn("runner codex; exit 0", text)
        self.assertIn("Queued docs/teaching-code-x for landing.", text.split("## What it said last")[1])
        self.assertIn(asked["id"], text)

    def test_mailbox_thread_and_inbox_delivers_once(self):
        write_routine(self.tmp, "alpha")
        asked = routines.post("alpha", "routine", "Digest", "Card 1?\nCard 2?")
        self.assertEqual(routines.mail_counts("alpha"), {"open": 1, "unread": 0, "total": 1})
        answer = routines.post("alpha", "marc", "", "yes to 2", reply_to=asked["id"])
        self.assertEqual(answer["subject"], "Re: Digest")
        self.assertEqual(routines.message("alpha", asked["id"])["state"], "answered")
        self.assertEqual(routines.mail_counts("alpha"), {"open": 0, "unread": 1, "total": 2})
        peeked = routines.inbox("alpha", peek=True)
        self.assertIn("> Card 1?", peeked)
        self.assertIn("yes to 2", routines.inbox("alpha"))
        self.assertIn("No new messages", routines.inbox("alpha"))
        with self.assertRaises(SystemExit):
            routines.message("alpha", "../../etc")
        with self.assertRaises(SystemExit):
            routines.set_state("alpha", answer["id"], "answered")

    def test_the_landers_bounce_waits_for_the_next_run_beside_marcs_messages(self):
        write_routine(self.tmp, "alpha")
        bounced = routines.post("alpha", "lander", "Bounced: nightly/x", "Why:\n\n    a guard failed\n")
        self.assertTrue(bounced["id"].endswith("-lander"))
        self.assertEqual(routines.mail_counts("alpha"), {"open": 0, "unread": 1, "total": 1})
        text = routines.inbox("alpha")
        self.assertIn("from the lander", text)
        self.assertIn("a guard failed", text)
        self.assertEqual(routines.message("alpha", bounced["id"])["state"], "delivered")
        self.assertEqual(routines.set_state("alpha", bounced["id"], "archived")["state"], "archived")
        with self.assertRaises(SystemExit):
            routines.set_state("alpha", bounced["id"], "answered")

    def test_margin_notes_anchor_to_the_message_and_reach_the_inbox_in_order(self):
        write_routine(self.tmp, "alpha")
        body = "# Digest\n\n## 1. Ray marching\nverdict:\n\n## 2. Tiny Datalog\nverdict:\n"
        asked = routines.post("alpha", "routine", "Digest", body)
        second, first = body.index("Tiny Datalog"), body.index("Ray marching")
        answer = routines.post("alpha", "marc", "", "", reply_to=asked["id"], notes=[
            {"start": second, "end": second + len("Tiny Datalog"), "comment": "later"},
            {"start": first, "end": first + len("Ray marching"), "comment": "yes: the figures are the point"},
        ])
        self.assertEqual([n["quote"] for n in answer["notes"]], ["Ray marching", "Tiny Datalog"])
        self.assertEqual([n["line"] for n in answer["notes"]], [3, 6])
        self.assertEqual(answer["notes"][0]["prefix"], "# Digest\n\n## 1. ")
        self.assertEqual(routines.message("alpha", asked["id"])["state"], "answered")
        text = routines.inbox("alpha")
        self.assertLess(text.index('On line 3, "Ray marching":\n  yes'), text.index('On line 6, "Tiny Datalog":\n  later'))
        self.assertNotIn("And overall", text)
        for bad in ([{"start": 5, "end": 500, "comment": "x"}], [{"start": 3, "end": 2, "comment": "x"}],
                    [{"start": 0, "end": 2, "comment": " "}], [{"start": "a", "end": 2, "comment": "x"}]):
            with self.assertRaises(SystemExit, msg=bad):
                routines.post("alpha", "marc", "", "", reply_to=asked["id"], notes=bad)
        with self.assertRaises(SystemExit):
            routines.post("alpha", "marc", "", "", notes=[{"start": 0, "end": 1, "comment": "x"}])

    def test_report_text_refuses_files_that_are_not_the_routines_reports(self):
        write_routine(self.tmp, "alpha")
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True)
        (logs / "20261202-010000-000000.log").write_text("# routine alpha at 2026-12-02T01:00:00+00:00 in /x\n# exit 0\n")
        secret = self.tmp / "secret.log"
        secret.write_text("no")
        routine = routines.find("alpha", self.tmp)
        self.assertIn("# exit 0", routines.report_text(routine, self.tmp, str(logs / "20261202-010000-000000.log")))
        for source in (str(secret), str(logs / ".." / ".." / "x.log"), "nightly/journal:reports/x.md", "/etc/passwd"):
            with self.assertRaises(SystemExit, msg=source):
                routines.report_text(routine, self.tmp, source)
        records = routines.run_records(routine)
        self.assertEqual((records[0]["exit"], records[0]["startedAt"]), (0, "2026-12-02T01:00:00+00:00"))

    def test_a_pi_runs_log_shows_its_session_steps_while_it_runs(self):
        # `pi -p` prints only its final answer, so the page reads a Pi run's steps from its session
        # files (its own and its subagents'), written in the marker format it folds for Codex.
        sessions = self.tmp / "pi-sessions"
        patcher = mock.patch.object(routines, "PI_SESSIONS", sessions)
        patcher.start()
        self.addCleanup(patcher.stop)
        sid, child = "e273ba97-2c49-4ff7-9d6c-f4523af12b7a", "01a28a1a-3c6e-75cf-9081-c1aab6a34ef9"
        folder = sessions / "--x--"
        (folder / sid).mkdir(parents=True)

        def entry(when, message):
            return json.dumps({"type": "message", "timestamp": f"2026-12-18T17:{when}Z", "message": message})

        call = lambda cid, command: {"type": "toolCall", "id": cid, "name": "bash", "arguments": {"command": command}}
        (folder / f"2026-12-18T17-33-19-568Z_{sid}.jsonl").write_text("\n".join([
            json.dumps({"type": "session", "id": sid, "cwd": "/repo"}),
            entry("33:20", {"role": "user", "content": [{"type": "text", "text": "Run the routine."}]}),
            entry("33:30", {"role": "assistant", "content": [{"type": "thinking", "thinking": "Read the mail first."},
                                                             call("c1", "routines.py mail inbox"), call("c2", "make")]}),
            entry("33:31", {"role": "toolResult", "toolCallId": "c1", "isError": False, "durationMs": 87,
                            "content": [{"type": "text", "text": "no mail\nexec"}]}),
            entry("35:00", {"role": "assistant", "content": [{"type": "text", "text": "All done."}]}),
            '{"type": "message", "timest',  # a line Pi is still writing
        ]) + "\n")
        (folder / sid / f"2026-12-18T17-34-00-000Z_{child}.jsonl").write_text("\n".join([
            json.dumps({"type": "session", "id": child, "cwd": "/repo/wt"}),
            entry("34:10", {"role": "assistant", "content": [call("s1", "false")]}),
            entry("34:11", {"role": "toolResult", "toolCallId": "s1", "isError": True, "durationMs": 3,
                            "content": [{"type": "text", "text": "exit 1"}]}),
        ]) + "\n")
        write_routine(self.tmp, "alpha")
        logs = routines.RUN_LOGS / "alpha"
        logs.mkdir(parents=True)
        log = logs / "20261219-013319-000000.log"
        head = (f"# routine alpha at 2026-12-19T01:33:19+08:00 in /repo\n# runner: pi [pi-kimi-k3]\n# session: pi {sid}\n"
                f"Warning: No project session found with id '{sid}'; creating a new session with that id.\n")
        log.write_text(head)
        routine = routines.find("alpha", self.tmp)

        text = routines.report_text(routine, self.tmp, str(log))
        self.assertEqual(text, "\n".join([
            "# routine alpha at 2026-12-19T01:33:19+08:00 in /repo", "# runner: pi [pi-kimi-k3]", f"# session: pi {sid}",
            "user", "Run the routine.",
            "thinking", "Read the mail first.",
            "exec", "routines.py mail inbox in /repo", " succeeded in 87ms:", "no mail", " exec",
            "exec", "make in /repo",  # no result yet: the page shows it still running
            "exec", "[subagent 01a28a1a] false in /repo/wt", " failed in 3ms:", "exit 1",
            "codex", "All done.", ""]))
        self.assertEqual(routines._verdict(routine, log.read_text()), "")

        # Finished: what `pi -p` printed repeats the last step, so only the exit line follows the steps.
        log.write_text(head + "All done.\n# exit 0\n")
        self.assertTrue(routines.report_text(routine, self.tmp, str(log)).endswith("codex\nAll done.\n# exit 0\n"))
        self.assertEqual(routines._verdict(routine, log.read_text()), "All done.")

    def test_start_runs_in_the_background_and_stop_ends_it(self):
        folder = write_routine(self.tmp, "slow", kind="command", command=f"{sys.executable} routines/slow/go.py")
        (folder / "go.py").write_text("import time\nprint('started', flush=True)\ntime.sleep(60)\n")
        env = mock.patch.dict(os.environ, {"HOME": str(self.tmp / "home")})
        env.start()
        self.addCleanup(env.stop)
        routine = routines.find("slow", self.tmp)
        # The child process computes RUN_LOGS from HOME, the same folder the patch points this one at.
        routines.start(routine, self.tmp)
        def child_started():
            return any("started" in log.read_text() for log in (routines.RUN_LOGS / "slow").glob("2*.log"))
        self.assertTrue(wait_until(lambda: routines._running("slow") and child_started()), "the background run never started")
        with self.assertRaises(SystemExit):
            routines.start(routine, self.tmp)
        routines.stop(routine)
        self.assertTrue(wait_until(lambda: not routines._running("slow")), "stop did not end the run")
        state = json.loads((routines.RUN_LOGS / "slow" / "last-run.json").read_text())
        self.assertEqual((state["exit"], state["trigger"]), (130, "manual"))

    def test_propose_edit_commits_a_branch_without_touching_the_checkout(self):
        def git(*args):
            return subprocess.run(["git", "-C", str(self.tmp), *args], check=True, capture_output=True, text=True).stdout.strip()
        git("init", "-q", "-b", "main")
        write_routine(self.tmp, "alpha")
        git("add", ".")
        git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "root")
        before = (self.tmp / "routines/alpha/ROUTINE.md").read_text()
        with self.assertRaises(SystemExit):
            routines.propose_edit("alpha", self.tmp, "ROUTINE.md", "no frontmatter\n", enqueue=False)
        with self.assertRaises(SystemExit):
            routines.propose_edit("alpha", self.tmp, "../x", "text", enqueue=False)
        self.assertIsNone(routines.propose_edit("alpha", self.tmp, "ROUTINE.md", before, enqueue=False)["branch"])
        edited = before.replace("Do the thing.", "Do the better thing.")
        with mock.patch.dict(os.environ, {"GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@t",
                                          "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@t"}):
            result = routines.propose_edit("alpha", self.tmp, "ROUTINE.md", edited, note="sharper", enqueue=False)
        self.assertTrue(result["branch"].startswith("routines/alpha-"))
        self.assertEqual(git("show", f"{result['branch']}:routines/alpha/ROUTINE.md") + "\n", edited)
        self.assertEqual(git("log", "-1", "--format=%s", result["branch"]), "routines/alpha: sharper")
        self.assertEqual((self.tmp / "routines/alpha/ROUTINE.md").read_text(), before)
        self.assertEqual(git("status", "--porcelain"), "")
        self.assertEqual(git("rev-parse", "--abbrev-ref", "HEAD"), "main")

    def test_a_playbooks_companion_files_are_shown_and_landed_like_it(self):
        def git(*args):
            return subprocess.run(["git", "-C", str(self.tmp), *args], check=True, capture_output=True, text=True).stdout.strip()
        git("init", "-q", "-b", "main")
        folder = write_routine(self.tmp, "alpha")
        (folder / "MISSION.md").write_text("Build it.\n", encoding="utf-8")
        (folder / "notes.md").write_text("scratch\n", encoding="utf-8")
        git("add", ".")
        git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "root")
        self.assertEqual(routines.detail("alpha", self.tmp)["files"], {"MISSION.md": "Build it.\n"})
        for refused in ("NOTES.md", "notes.md", "ROUTINE.md/../x.md"):
            with self.assertRaises(SystemExit):
                routines.propose_edit("alpha", self.tmp, refused, "x", enqueue=False)
        with mock.patch.dict(os.environ, {"GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@t",
                                          "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@t"}):
            result = routines.propose_edit("alpha", self.tmp, "MISSION.md", "Build it well.\n", note="m", enqueue=False)
        self.assertEqual(git("show", f"{result['branch']}:routines/alpha/MISSION.md"), "Build it well.")

    def test_prompt_carries_the_mailbox_and_the_standing_note(self):
        write_routine(self.tmp, "alpha")
        prompt = routines.stub_prompt(routines.find("alpha", self.tmp), routines.run_paths(self.tmp), "Prefer code.")
        self.assertIn("tools/routines.py mail inbox alpha", prompt)
        self.assertTrue(prompt.endswith("Prefer code."))
        detail = routines.detail("alpha", self.tmp)
        for key in ("definition", "prompt", "runner", "reports", "runs", "mailbox", "config", "recommended"):
            self.assertIn(key, detail)


if __name__ == "__main__":
    unittest.main()
