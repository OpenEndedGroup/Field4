"""tools/land.py against a throwaway clone, with merge_regen.py stubbed so no Gradle runs."""

from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import time
import unittest
from unittest import mock
from pathlib import Path
from tools.git_isolation import scrub_process_env  # noqa: E402

# This module builds scratch git repositories; an inherited GIT_DIR would redirect them.
scrub_process_env()

LAND = Path(__file__).resolve().parent / "land.py"

# Stands in for tools/merge_regen.py: a plain --no-ff merge with the lander's message, or a failure
# when the merged tree contains a file named BREAKS, the way a red guard would refuse it.
GALLERY_XML = ('<testsuite name="tools.test_gallery" tests="1" failures="1" errors="0" skipped="0">'
               '<testcase classname="tools.test_gallery.AgainstTheRealTree" name="test_committed_gallery_is_clean">'
               '<failure message="4 entries without a figure">4 entries without a figure</failure></testcase></testsuite>')

STUB = f'''
GALLERY_XML = {GALLERY_XML!r}
import sys, pathlib
# The lander now merges each branch itself and calls this once per batch, as --regen-since BASE -m MSG.
# The guard "fails" when the merged tree contains a file named BREAKS, or two files named PAIR_A and
# PAIR_B (a combination that breaks only together); it writes REGEN_CALLS so tests can count guards.
assert sys.argv[1] == "--regen-since", sys.argv
calls = pathlib.Path(__file__).resolve().parents[2] / "REGEN_CALLS"
calls.write_text(calls.read_text() + "x" if calls.exists() else "x")
if pathlib.Path("HANGS").exists():
    import time; time.sleep(600)
if pathlib.Path("SLOW").exists():
    import time; time.sleep(1.5)
if pathlib.Path("WAIT_FOR_CAFFEINATE").exists():
    import time
    awake = pathlib.Path(__file__).resolve().parents[2] / "CAFFEINATE"
    deadline = time.monotonic() + 20
    while not awake.exists() and time.monotonic() < deadline:
        time.sleep(0.05)
    assert awake.exists(), "the awake helper never started"
if pathlib.Path("MACHINE").exists():
    print("merge_regen: every publication failure is machine state; exiting for a retry", file=sys.stderr)
    sys.exit(75)
if pathlib.Path("COUNT").exists() and pathlib.Path("COUNT").read_text().strip() == "wrong":
    print("merge_regen: CountTest > count matches FAILED", file=sys.stderr)
    sys.exit(1)
if pathlib.Path("GALLERY_RED").exists():
    results = pathlib.Path("build/test-results/pythonTools")
    results.mkdir(parents=True, exist_ok=True)
    (results / "TEST-tools.test_gallery.xml").write_text(GALLERY_XML)
    print("> Task :checkPythonTools FAILED")
    print("Execution failed for task ':checkPythonTools'")
    print("merge_regen: a guard failed on the batch", file=sys.stderr)
    sys.exit(1)
if pathlib.Path("BREAKS").exists() or (pathlib.Path("PAIR_A").exists() and pathlib.Path("PAIR_B").exists()):
    print("merge_regen: a guard failed on the batch", file=sys.stderr)
    sys.exit(1)
'''

DOC_STUB = '''
import pathlib, sys
root = pathlib.Path.cwd().parent
record = root / "DOC_RUNS"
line = f"{pathlib.Path('seed.txt').read_text().strip()}:{pathlib.Path('alpha.txt').exists()}:{pathlib.Path('beta.txt').exists()}\\n"
record.write_text((record.read_text() if record.exists() else "") + line)
if pathlib.Path("DOCS_BREAKS").exists():
    print("docs build failed deliberately", file=sys.stderr)
    sys.exit(1)
pathlib.Path("public/field4/keyframe_editor").mkdir(parents=True, exist_ok=True)
pathlib.Path("public/field4/keyframe_editor/index.html").write_text("built docs")
'''


# Stands in for `claude -p` as the fixer, run in the lander's worktree with the prompt on stdin. The
# mode file next to it says what it does: fix COUNT, decline, cheat through the accepted-reds
# register, or blame a branch that is not in the round.
FIXER_STUB = '''
import json, pathlib, sys
prompt = sys.stdin.read()
here = pathlib.Path(__file__).parent
(here / "FIXER_CALLS").write_text((here / "FIXER_CALLS").read_text() + "x" if (here / "FIXER_CALLS").exists() else "x")
mode, culprit = (here / "FIXER_MODE").read_text().split()
assert "CountTest" in prompt or mode == "decline", prompt[-2000:]
if mode == "fix":
    pathlib.Path("COUNT").write_text("right\\n")
elif mode == "cheat":
    pathlib.Path("dev_docs/testing").mkdir(parents=True, exist_ok=True)
    pathlib.Path("dev_docs/testing/expected_test_failures.json").write_text("[]\\n")
    pathlib.Path("COUNT").write_text("right\\n")
verdict = "decline" if mode == "decline" else "fix"
print("looked at it")
print("FIXER-VERDICT: " + json.dumps({"verdict": verdict, "culprit": culprit, "reason": f"{mode} the count"}))
'''


class LandQueueTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        root = Path(self._tmp.name)
        self.primary = root / "repo"
        self.lander = root / "lander"
        self.env = {
            # Not the lander's own GRADLE_USER_HOME, which it exports to the guard running this suite:
            # inherited, the test lander's watchdog ran `gradlew --stop` in a fixture with no gradlew,
            # and the wedge test stayed pending on every landing that ran checkPythonTools.
            # Nor a routine run's: nightly CI runs this suite, and a fixture bounce must not be told to it.
            **{k: v for k, v in os.environ.items() if k != "GRADLE_USER_HOME" and not k.startswith("FIELD_ROUTINE_")},
            "GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@t",
            "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@t",
            "FIELD_LAND_BY": "test-agent",
            # Never seed a private Gradle home from the real ~/.gradle in a test.
            "FIELD_LAND_GRADLE_HOME": "shared",
            # Never ask the real claude; the fixer tests switch on a stub.
            "FIELD_LAND_FIXER": "off",
            # Never post to the real ~/.afield/routines; the mailbox tests point this at the fixture.
            "FIELD_LAND_ROUTINE_MAIL": "off",
        }
        self.primary.mkdir()
        self.git(self.primary, "init", "-q", "-b", "main")
        self.git(self.primary, "config", "core.hooksPath", "/dev/null")
        self.git(self.primary, "config", "merge.field-generated.driver", "true")
        (self.primary / "tools").mkdir()
        (self.primary / "tools/merge_regen.py").write_text(STUB)
        (self.primary / "tools/build_zensical_docs.py").write_text(DOC_STUB)
        (self.primary / "seed.txt").write_text("seed\n")
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-q", "-m", "seed")

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def git(self, cwd: Path, *args: str) -> str:
        return subprocess.run(["git", *args], cwd=cwd, check=True, capture_output=True, text=True, env=self.env).stdout.strip()

    def land(self, cwd: Path, *args: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run([sys.executable, str(LAND), *args], cwd=cwd, capture_output=True, text=True, env=self.env)

    def branch_with(self, name: str, filename: str) -> Path:
        wt = Path(self._tmp.name) / name
        self.git(self.primary, "worktree", "add", "-q", "-b", name, str(wt), "main")
        (wt / filename).write_text(f"{name}\n")
        self.git(wt, "add", "-A")
        self.git(wt, "commit", "-q", "-m", f"work on {name}")
        return wt

    def run_lander(self) -> subprocess.CompletedProcess[str]:
        return self.land(self.primary, "run", "--once", "--worktree", str(self.lander))

    def test_two_branches_land_in_order_with_attributed_commits(self) -> None:
        for name in ("alpha", "beta"):
            self.assertEqual(self.land(self.branch_with(name, f"{name}.txt"), "enqueue").returncode, 0)
        result = self.run_lander()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        subjects = self.git(self.primary, "log", "--format=%s", "main").splitlines()
        self.assertEqual(subjects[:2], ["Land beta (test-agent)", "Land alpha (test-agent)"])
        self.assertTrue((self.primary / "beta.txt").exists(), "primary's checkout was not fast-forwarded")

    def test_doc_item_separates_landing_batches_and_builds_the_main_checkout(self) -> None:
        self.assertEqual(self.land(self.branch_with("alpha", "alpha.txt"), "enqueue").returncode, 0)
        request = self.land(self.primary, "doc")
        self.assertEqual(request.returncode, 0, request.stdout + request.stderr)
        doc_id = request.stdout.split("queued docs build ", 1)[1].split(" ", 1)[0]
        self.assertEqual(self.land(self.branch_with("beta", "beta.txt"), "enqueue").returncode, 0)
        result = self.run_lander()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual((Path(self._tmp.name) / "DOC_RUNS").read_text(), "seed:True:False\n")
        self.assertEqual((self.primary / "public/field4/keyframe_editor/index.html").read_text(), "built docs")
        self.assertEqual(self.guard_calls(), 2, "the docs item must split the branch batches")
        self.assertIn("built", self.land(self.primary, "status", doc_id).stdout)
        self.assertEqual(self.land(self.primary, "wait", doc_id).returncode, 0)

    def test_back_to_back_doc_requests_join_one_build(self) -> None:
        first = self.land(self.primary, "doc")
        doc_id = first.stdout.split("queued docs build ", 1)[1].split(" ", 1)[0]
        second = self.land(self.primary, "doc")
        self.assertEqual(second.returncode, 0, second.stdout + second.stderr)
        self.assertIn(f"docs build {doc_id} ", second.stdout)
        self.assertIn(f"wait {doc_id}", second.stdout)
        self.assertEqual(len(list((self.queue() / "pending").glob("*.json"))), 1)
        # A branch after it ends the run: a later request is a new build.
        self.land(self.branch_with("alpha", "alpha.txt"), "enqueue")
        third = self.land(self.primary, "doc")
        self.assertIn("queued docs build ", third.stdout)
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertEqual((Path(self._tmp.name) / "DOC_RUNS").read_text(), "seed:False:False\nseed:True:False\n")

    def test_consecutive_doc_items_in_the_queue_run_one_build(self) -> None:
        # Docs items next to each other, as a branch between them bouncing leaves them (or as they were
        # queued before `doc` joined a waiting build).
        self.land(self.primary, "doc")
        pending = self.queue() / "pending"
        ids = ["20000101-000000-doc", "20000101-000001-doc"]
        for n, doc_id in enumerate(ids):
            (pending / f"{doc_id}.json").write_text(json.dumps(
                {"id": doc_id, "kind": "doc", "checkout": str(self.primary.resolve()), "by": "t", "seq": n}))
        for path in pending.glob("*.json"):
            if path.stem not in ids:
                path.unlink()
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertEqual((Path(self._tmp.name) / "DOC_RUNS").read_text(), "seed:False:False\n")
        for doc_id in ids:
            self.assertEqual(self.land(self.primary, "wait", doc_id).returncode, 0, doc_id)
        joined = json.loads((self.queue() / "landed" / f"{ids[1]}.json").read_text())
        self.assertEqual(joined["coalesced_into"], ids[0])

    def test_doc_item_queued_during_a_build_of_the_same_commit_is_answered_by_it(self) -> None:
        head = self.git(self.primary, "rev-parse", "HEAD")
        checkout = str(self.primary.resolve())
        self.land(self.primary, "doc")  # creates the queue; replaced below
        for path in (self.queue() / "pending").glob("*.json"):
            path.unlink()
        # The build that was running: 10:00 to 10:20, on HEAD.
        (self.queue() / "landed" / "20261108-100000-doc.json").write_text(json.dumps(
            {"id": "20261108-100000-doc", "kind": "doc", "checkout": checkout, "by": "t", "seq": 1,
             "started": "2026-11-08T10:00:00+00:00", "finished": "2026-11-08T10:20:00+00:00", "built_from": head}))

        def queue_doc(doc_id: str, enqueued: str) -> None:
            (self.queue() / "pending" / f"{doc_id}.json").write_text(json.dumps(
                {"id": doc_id, "kind": "doc", "checkout": checkout, "by": "t", "seq": 2, "enqueued": enqueued}))

        queue_doc("20261108-100500-doc", "2026-11-08T10:05:00+00:00")  # asked for mid-build
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertFalse((Path(self._tmp.name) / "DOC_RUNS").exists(), "rebuilt what the running build built")
        covered = json.loads((self.queue() / "landed" / "20261108-100500-doc.json").read_text())
        self.assertEqual(covered["coalesced_into"], "20261108-100000-doc")
        self.assertIn("built by 20261108-100000-doc", self.land(self.primary, "status", "20261108-100500-doc").stdout)

        queue_doc("20261108-103000-doc", "2026-11-08T10:30:00+00:00")  # asked for after it finished
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertTrue((Path(self._tmp.name) / "DOC_RUNS").exists(), "a request after a build must be honoured")

    def test_failed_doc_item_reports_failure_and_does_not_bounce_later_branch(self) -> None:
        (self.primary / "DOCS_BREAKS").write_text("yes\n")
        request = self.land(self.primary, "doc")
        doc_id = request.stdout.split("queued docs build ", 1)[1].split(" ", 1)[0]
        self.land(self.branch_with("beta", "beta.txt"), "enqueue")
        result = self.run_lander()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.land(self.primary, "wait", doc_id).returncode, 1)
        self.assertIn("docs build failed deliberately", self.land(self.primary, "status", doc_id).stdout)
        self.assertIn("Land beta", self.git(self.primary, "log", "-1", "--format=%s", "main"))

    def test_doc_item_refuses_uncommitted_build_inputs_and_leaves_them_alone(self) -> None:
        # The source mirror reads the working tree while the committed reference pages cite HEAD, so a
        # build over uncommitted src/ edits fails the link check on links that are fine on main.
        (self.primary / "src").mkdir()
        (self.primary / "src/Tracked.kt").write_text("val a = 1\n")
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-qm", "add source")
        (self.primary / "src/Tracked.kt").write_text("val a = 1\nval b = 2\n")
        (self.primary / "src/Untracked.kt").write_text("val c = 3\n")
        request = self.land(self.primary, "doc")
        self.assertEqual(request.returncode, 0, request.stdout + request.stderr)
        self.assertIn("src/Tracked.kt", request.stderr, "enqueue should warn about the dirty tree")
        doc_id = request.stdout.split("queued docs build ", 1)[1].split(" ", 1)[0]
        result = self.run_lander()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertFalse((Path(self._tmp.name) / "DOC_RUNS").exists(), "the docs build ran over a dirty tree")
        self.assertEqual(self.land(self.primary, "wait", doc_id).returncode, 1)
        status = self.land(self.primary, "status", doc_id).stdout
        self.assertIn("src/Tracked.kt", status)
        self.assertIn("src/Untracked.kt", status)
        self.assertEqual((self.primary / "src/Tracked.kt").read_text(), "val a = 1\nval b = 2\n")
        self.assertTrue((self.primary / "src/Untracked.kt").exists())

        # Committed, the same tree builds.
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-qm", "commit the edits")
        retry = self.land(self.primary, "doc")
        self.assertNotIn("warning", retry.stderr)
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertTrue((Path(self._tmp.name) / "DOC_RUNS").exists())

    def test_doc_item_waits_for_an_earlier_blocked_landing(self) -> None:
        wt = self.branch_with("alpha", "alpha.txt")
        (wt / "seed.txt").write_text("alpha changed seed\n")
        self.git(wt, "commit", "-qam", "edit seed")
        (self.primary / "seed.txt").write_text("uncommitted\n")
        self.land(wt, "enqueue")
        self.land(self.primary, "doc")
        self.land(self.branch_with("beta", "beta.txt"), "enqueue")
        self.run_lander()
        self.assertFalse((Path(self._tmp.name) / "DOC_RUNS").exists())
        self.assertEqual(self.states()["beta"], "pending")

    def test_a_failing_landing_bounces_and_leaves_main_alone(self) -> None:
        before = self.git(self.primary, "rev-parse", "main")
        self.land(self.branch_with("broken", "BREAKS"), "enqueue")
        self.run_lander()
        self.assertEqual(self.git(self.primary, "rev-parse", "main"), before)
        status = self.land(self.primary, "status")
        self.assertIn("bounced", status.stdout)
        self.assertIn("a guard failed", status.stdout)

    # ------------------------------------------------------------------ telling the routine

    def routine_on_main(self, name: str, branches: str) -> None:
        folder = self.primary / "routines" / name
        folder.mkdir(parents=True)
        (folder / "ROUTINE.md").write_text(f"---\nname: {name}\nbranches: {branches}\n---\n\n# {name}\n")
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-qm", f"routine {name}")

    def mail(self, routine: str) -> list[dict]:
        folder = Path(self._tmp.name) / "mail" / routine / "mailbox"
        return [json.loads(p.read_text()) for p in sorted(folder.glob("*.json"))]

    def test_a_bounce_reaches_the_mailbox_of_the_routine_that_made_the_branch(self) -> None:
        # 2026-12-05: a self-improve branch, enqueued by Marc after review, bounced; nobody told
        # self-improve, whose next run would have fixed it.
        self.routine_on_main("nightly", r"^nightly-\d")
        self.env["FIELD_LAND_ROUTINE_MAIL"] = str(Path(self._tmp.name) / "mail")
        self.land(self.branch_with("nightly-1-broken", "BREAKS"), "enqueue")
        self.land(self.branch_with("claude-fine", "fine.txt"), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"nightly-1-broken": "bounced", "claude-fine": "landed"})
        [message] = self.mail("nightly")
        self.assertEqual((message["from"], message["state"]), ("lander", "unread"))
        self.assertEqual(message["subject"], "Bounced: nightly-1-broken")
        self.assertIn("a guard failed", message["body"])
        self.assertIn("work on nightly-1-broken", message["body"])
        status = self.land(self.primary, "status").stdout
        self.assertIn(f"told nightly's mailbox ({message['id']})", status)

    def test_the_run_that_enqueued_a_branch_is_told_before_any_pattern(self) -> None:
        self.routine_on_main("nightly", r"^nightly-\d")
        self.routine_on_main("ci", r"^ci-")
        self.env["FIELD_LAND_ROUTINE_MAIL"] = str(Path(self._tmp.name) / "mail")
        self.env["FIELD_ROUTINE_NAME"] = "ci"
        self.land(self.branch_with("nightly-2-broken", "BREAKS"), "enqueue")
        self.run_lander()
        # A branch no routine claims, from a run whose routine main does not have, tells nobody.
        self.env["FIELD_ROUTINE_NAME"] = "not-on-main"
        self.land(self.branch_with("stray-broken", "BREAKS"), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"nightly-2-broken": "bounced", "stray-broken": "bounced"})
        self.assertEqual([m["subject"] for m in self.mail("ci")], ["Bounced: nightly-2-broken"])
        self.assertEqual(self.mail("nightly"), [])
        self.assertFalse((Path(self._tmp.name) / "mail" / "not-on-main").exists())

    # ------------------------------------------------------------------ red on main already

    def main_red_runner(self) -> None:
        """A tools/run_python_tests.py on main that fails the gallery case iff the tree has GALLERY_RED."""
        (self.primary / "tools/run_python_tests.py").write_text(
            "import os, pathlib, sys\n"
            "assert sys.argv[1:] == ['--module', 'tools.test_gallery'], sys.argv\n"
            "red = pathlib.Path('GALLERY_RED').exists()\n"
            f"xml = {GALLERY_XML!r} if red else '<testsuite name=\"tools.test_gallery\" tests=\"1\"/>'\n"
            "out = pathlib.Path(os.environ['FIELD_PYTHON_TEST_RESULTS_DIR'])\n"
            "(out / 'TEST-tools.test_gallery.xml').write_text(xml)\n"
            "sys.exit(1 if red else 0)\n")
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-qm", "suite runner")
        self.env["FIELD_LAND_MAIN_RED_PYTHON"] = sys.executable

    def test_a_round_red_only_where_main_already_is_lands_and_says_so(self) -> None:
        # 2026-11-30: a figureless gallery entry reached main past a scoped guard, and the next
        # branches to run the whole suite bounced for it, one after another.
        self.main_red_runner()
        (self.primary / "GALLERY_RED").write_text("main went red\n")
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-qm", "red main")
        self.land(self.branch_with("innocent", "innocent.txt"), "enqueue")
        result = self.run_lander()
        self.assertEqual(self.states(), {"innocent": "landed"}, result.stdout + result.stderr)
        self.assertTrue((self.primary / "innocent.txt").exists())
        status = self.land(self.primary, "status").stdout
        self.assertIn("landed over a red main", status)
        self.assertIn("test_committed_gallery_is_clean", status)
        events = [json.loads(line) for line in (self.queue() / "events.jsonl").read_text().splitlines()]
        self.assertIn("main-red", [e["kind"] for e in events])

    def test_a_red_the_branch_brings_still_bounces(self) -> None:
        self.main_red_runner()
        before = self.git(self.primary, "rev-parse", "main")
        self.land(self.branch_with("culprit", "GALLERY_RED"), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"culprit": "bounced"})
        self.assertEqual(self.git(self.primary, "rev-parse", "main"), before)
        log = next((self.queue() / "logs").glob("*.log")).read_text()
        self.assertIn("passes on main", log)

    def test_the_plan_refuses_what_it_cannot_reproduce_alone(self) -> None:
        sys.path.insert(0, str(LAND.parent))
        import land  # noqa: PLC0415
        case = ("pythonTools", "tools.test_gallery.AgainstTheRealTree", "test_committed_gallery_is_clean", "m", "")
        failed = "Execution failed for task ':checkPythonTools'\nExecution failed for task ':checkDocAssetBudget'\n"
        plan = land.main_red_plan([case], failed)
        self.assertEqual(plan.cases, {"tools.test_gallery": {case[1:3]}})
        self.assertEqual(plan.tasks, ["checkDocAssetBudget"])
        for refused in (("citationGates", "afield.FooTest", "bar", "m", ""),           # a JVM test
                        ("pythonTools", "tools.test_gallery", "setUpModule", "m", ""),  # an import holder
                        ("pythonTools", "tools.test_gallery.X", "module timed out", "m", "")):
            with self.subTest(refused=refused):
                self.assertIsNone(land.main_red_plan([case, refused], failed))
        self.assertIsNone(land.main_red_plan([], "Execution failed for task ':checkPythonTools'\n"))
        self.assertIsNone(land.main_red_plan([], "merge_regen: a guard failed on the batch\n"))

    def test_a_branch_touching_a_dirty_primary_file_waits_instead_of_bouncing(self) -> None:
        wt = self.branch_with("mu", "mu.txt")
        (wt / "seed.txt").write_text("mu changes seed\n")
        self.git(wt, "commit", "-qam", "mu edits seed")
        (self.primary / "seed.txt").write_text("someone's uncommitted edit\n")
        self.land(wt, "enqueue")
        self.land(self.branch_with("nu", "nu.txt"), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"mu": "pending", "nu": "landed"})
        self.assertEqual(self.guard_calls(), 1, "a blocked branch must not cost a guard run")
        self.assertIn("BLOCKED", self.land(self.primary, "status", "--plain").stdout)
        self.assertIn("seed.txt", self.land(self.primary, "status", "--plain").stdout)
        self.assertEqual((self.primary / "seed.txt").read_text(), "someone's uncommitted edit\n")
        self.git(self.primary, "checkout", "--", "seed.txt")  # they finish (here: discard) their edit
        self.run_lander()
        self.assertEqual(self.states()["mu"], "landed")

    def test_dirty_files_in_the_primary_survive_the_fast_forward(self) -> None:
        (self.primary / "seed.txt").write_text("someone else's uncommitted edit\n")
        self.land(self.branch_with("gamma", "gamma.txt"), "enqueue")
        self.run_lander()
        self.assertIn("Land gamma", self.git(self.primary, "log", "-1", "--format=%s", "main"))
        self.assertEqual((self.primary / "seed.txt").read_text(), "someone else's uncommitted edit\n")

    def test_enqueue_refuses_uncommitted_work(self) -> None:
        wt = self.branch_with("delta", "delta.txt")
        (wt / "delta.txt").write_text("not committed\n")
        result = self.land(wt, "enqueue")
        self.assertEqual(result.returncode, 2)
        self.assertIn("uncommitted", result.stderr)

    def test_a_branch_already_on_main_is_not_queued(self) -> None:
        wt = self.branch_with("eps", "eps.txt")
        self.git(self.primary, "merge", "-q", "--ff-only", "eps")
        result = self.land(wt, "enqueue")
        self.assertEqual(result.returncode, 0)
        self.assertIn("already on main", result.stdout)

    def test_a_second_lander_refuses_and_status_sees_the_first(self) -> None:
        self.assertIn("NOT RUNNING", self.land(self.primary, "status").stdout)
        first = subprocess.Popen(
            [sys.executable, str(LAND), "run", "--worktree", str(self.lander)],
            cwd=self.primary, env=self.env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
        )
        try:
            # "lander up in ..." is printed once the lock is held (after git's own worktree output).
            line = ""
            while "lander up" not in line:
                line = first.stdout.readline()
                self.assertNotEqual(line, "", "the first lander exited before it was up")
            second = self.land(self.primary, "run", "--once", "--worktree", str(self.lander) + "-2")
            self.assertEqual(second.returncode, 2)
            self.assertIn("already running", second.stderr)
            self.assertNotIn("NOT RUNNING", self.land(self.primary, "status").stdout)
        finally:
            first.kill()
            first.wait()
        # SIGKILL leaves no cleanup behind, and status must not be fooled by that.
        self.assertIn("NOT RUNNING", self.land(self.primary, "status").stdout)

    def test_the_hook_refuses_a_direct_merge_into_main_but_not_the_lander(self) -> None:
        hooks = Path(self._tmp.name) / "hooks"
        hooks.mkdir()
        hook = hooks / "reference-transaction"
        hook.write_text((LAND.parent / "hooks/reference-transaction").read_text())
        hook.chmod(0o755)
        self.git(self.primary, "config", "core.hooksPath", str(hooks))
        wt = self.branch_with("zeta", "zeta.txt")
        before = self.git(self.primary, "rev-parse", "main")
        direct = subprocess.run(["git", "merge", "--ff-only", "zeta"], cwd=self.primary, capture_output=True, text=True, env=self.env)
        self.assertNotEqual(direct.returncode, 0)
        self.assertIn("land.py enqueue", direct.stderr)
        self.assertEqual(self.git(self.primary, "rev-parse", "main"), before)
        self.git(self.primary, "pack-refs", "--all")  # git's own housekeeping must still work
        self.land(wt, "enqueue")
        self.run_lander()
        self.assertIn("Land zeta", self.git(self.primary, "log", "-1", "--format=%s", "main"))

    def test_a_removed_lander_worktree_is_recreated_on_its_protected_branch(self) -> None:
        self.land(self.branch_with("eta", "eta.txt"), "enqueue")
        self.run_lander()
        self.git(self.primary, "worktree", "remove", "--force", str(self.lander))
        self.land(self.branch_with("theta", "theta.txt"), "enqueue")
        result = self.run_lander()
        self.assertIn("Land theta", self.git(self.primary, "log", "-1", "--format=%s", "main"), result.stdout + result.stderr)
        self.assertEqual(self.git(self.lander, "branch", "--show-current"), "land/lander")

    def test_mine_reports_a_bounce_to_the_branch_that_caused_it(self) -> None:
        wt = self.branch_with("iota", "BREAKS")
        self.land(wt, "enqueue")
        self.run_lander()
        mine = self.land(wt, "mine")
        self.assertEqual(mine.returncode, 1, mine.stdout)
        self.assertIn("a guard failed", mine.stdout)
        self.assertEqual(self.land(self.branch_with("kappa", "k.txt"), "mine").returncode, 0)

    def test_reenqueue_replaces_a_waiting_item_but_never_one_being_landed(self) -> None:
        wt = self.branch_with("lam", "lam.txt")
        self.land(wt, "enqueue")
        (wt / "lam.txt").write_text("second\n")
        self.git(wt, "commit", "-qam", "second")
        self.assertIn("replacing", self.land(wt, "enqueue").stdout)
        queue = Path(self.git(self.primary, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "field-land-queue/pending"
        self.assertEqual(len(list(queue.glob("*.json"))), 1)
        only = next(queue.glob("*.json"))
        only.write_text(only.read_text().replace('"enqueued"', '"started": "2026-10-03T00:00:00+00:00", "enqueued"'))
        (wt / "lam.txt").write_text("third\n")
        self.git(wt, "commit", "-qam", "third")
        self.assertNotIn("replacing", self.land(wt, "enqueue").stdout)
        self.assertEqual(len(list(queue.glob("*.json"))), 2)

    def test_wait_says_where_the_item_stands_once_and_times_out_with_exit_3(self) -> None:
        # An agent that could not see progress polled `status` and tailed the wait's log thirteen
        # times in one routine run (2026-12-05); the wait's own lines are now that progress.
        self.land(self.branch_with("alpha", "alpha.txt"), "enqueue")
        beta = self.land(self.branch_with("beta", "beta.txt"), "enqueue")
        beta_id = beta.stdout.split("queued ", 1)[1].split(" ", 1)[0]
        self.assertIn("--timeout", beta.stdout, "enqueue's hint names the bounded wait")
        down = self.land(self.primary, "wait", beta_id, "--timeout", "0.5")
        self.assertEqual(down.returncode, 3, down.stdout + down.stderr)
        self.assertIn("lander NOT RUNNING", down.stdout)
        queue = Path(self.git(self.primary, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "field-land-queue"
        import fcntl  # noqa: PLC0415
        with (queue / "lander.lock").open("a") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)  # a lander, as far as `wait` can tell
            queued = self.land(self.primary, "wait", beta_id, "--timeout", "1.5")
        self.assertEqual(queued.returncode, 3, queued.stdout + queued.stderr)
        progress = [line for line in queued.stdout.splitlines() if line.startswith("land wait ")]
        self.assertEqual(len(progress), 1, "an unchanged state is said once, not once per poll")
        self.assertIn("queued, 1 ahead of it", progress[0])
        self.assertIn("still queued", queued.stdout)
        self.assertEqual(self.run_lander().returncode, 0)
        landed = self.land(self.primary, "wait", beta_id, "--timeout", "5")
        self.assertEqual(landed.returncode, 0, landed.stdout + landed.stderr)
        self.assertIn("-> main", landed.stdout)

    def test_retract_takes_a_waiting_branch_out_and_it_does_not_land(self) -> None:
        alpha = self.branch_with("alpha", "alpha.txt")
        enqueued = self.land(alpha, "enqueue")
        alpha_id = enqueued.stdout.split("queued ", 1)[1].split(" ", 1)[0]
        self.land(self.branch_with("beta", "beta.txt"), "enqueue")
        retract = self.land(alpha, "retract")  # default: the current branch
        self.assertEqual(retract.returncode, 0, retract.stdout + retract.stderr)
        self.assertIn(f"retracted {alpha_id}", retract.stdout)
        self.assertEqual(self.land(alpha, "retract").returncode, 2, "a second retract has nothing to take out")
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertEqual(self.states(), {"alpha": "bounced", "beta": "landed"})
        self.assertFalse((self.primary / "alpha.txt").exists())
        self.assertEqual(self.land(self.primary, "wait", alpha_id).returncode, 1)
        status = self.land(self.primary, "status", alpha_id).stdout
        self.assertIn("resolved", status)
        self.assertIn("retracted by test-agent", status)
        self.assertIn("was retracted", self.land(alpha, "mine").stdout)
        # Enqueued again, it lands.
        self.land(alpha, "enqueue")
        self.assertEqual(self.run_lander().returncode, 0)
        self.assertTrue((self.primary / "alpha.txt").exists())

    def test_retract_by_id_takes_out_a_doc_item_but_not_a_started_one(self) -> None:
        doc_id = self.land(self.primary, "doc").stdout.split("queued docs build ", 1)[1].split(" ", 1)[0]
        wt = self.branch_with("alpha", "alpha.txt")
        alpha_id = self.land(wt, "enqueue").stdout.split("queued ", 1)[1].split(" ", 1)[0]
        path = self.queue() / "pending" / f"{alpha_id}.json"
        path.write_text(path.read_text().replace('"enqueued"', '"started": "2026-10-03T00:00:00+00:00", "enqueued"'))
        self.assertEqual(self.land(wt, "retract", alpha_id).returncode, 1)
        self.assertTrue(path.exists(), "a started item must stay queued")
        self.assertEqual(self.land(self.primary, "retract", doc_id).returncode, 0)
        self.assertTrue((self.queue() / "bounced" / f"{doc_id}.json").exists())

    # ------------------------------------------------------------------ batching

    def guard_calls(self) -> int:
        calls = Path(self._tmp.name) / "REGEN_CALLS"
        return len(calls.read_text()) if calls.exists() else 0

    def states(self) -> dict[str, str]:
        queue = Path(self.git(self.primary, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "field-land-queue"
        return {item["branch"]: state
                for state in ("pending", "landed", "bounced") for f in (queue / state).glob("*.json")
                if (item := json.loads(f.read_text())).get("branch")}

    def use_fixer(self, mode: str, culprit: str) -> Path:
        root = Path(self._tmp.name)
        (root / "fixer.py").write_text(FIXER_STUB)
        (root / "FIXER_MODE").write_text(f"{mode} {culprit}\n")
        self.env.update(FIELD_LAND_FIXER="on", FIELD_LAND_FIXER_CMD=f"{sys.executable} {root / 'fixer.py'}")
        return root

    def queue(self) -> Path:
        return Path(self.git(self.primary, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "field-land-queue"

    def miscounted(self, name: str) -> None:
        wt = self.branch_with(name, f"{name}.txt")
        (wt / "COUNT").write_text("wrong\n")
        self.git(wt, "add", "-A")
        self.git(wt, "commit", "-q", "-m", f"{name} forgot to update the count")
        self.land(wt, "enqueue")

    def test_the_fixer_fixes_a_slip_in_a_batch_and_everything_lands_without_bisecting(self) -> None:
        root = self.use_fixer("fix", "bad")
        self.land(self.branch_with("ok1", "ok1.txt"), "enqueue")
        self.miscounted("bad")
        self.land(self.branch_with("ok2", "ok2.txt"), "enqueue")
        result = self.run_lander()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.states(), {"ok1": "landed", "bad": "landed", "ok2": "landed"})
        self.assertEqual(self.guard_calls(), 2, "one red round, one green round, no bisect")
        self.assertEqual((self.primary / "COUNT").read_text(), "right\n")
        # The fixup sits on its own branch on top of the culprit's tip; the culprit's branch is untouched.
        fixup = self.git(self.primary, "rev-parse", "fixup/bad")
        self.assertEqual(self.git(self.primary, "rev-parse", "fixup/bad^"), self.git(self.primary, "rev-parse", "bad"))
        self.assertIn("Lander-Fixup:", self.git(self.primary, "log", "-1", "--format=%B", fixup))
        self.assertEqual(self.git(self.primary, "log", "-1", "--format=%an", fixup), "Field lander fixer")
        mine = self.land(Path(self._tmp.name) / "bad", "mine")
        self.assertIn("git merge fixup/bad", mine.stdout)
        self.assertIn("forgot to update the count", mine.stdout, "the subject is the branch's, not the fixup's")
        ledger = [json.loads(l) for l in (self.queue() / "fixer.jsonl").read_text().splitlines()]
        self.assertEqual([e["outcome"] for e in ledger], ["fixed"])
        self.assertEqual((root / "FIXER_CALLS").read_text(), "x")

    def test_a_declined_fix_bounces_with_the_diagnosis_and_is_asked_only_once(self) -> None:
        root = self.use_fixer("decline", "bad")
        self.land(self.branch_with("ok1", "ok1.txt"), "enqueue")
        self.miscounted("bad")
        self.run_lander()
        self.assertEqual(self.states(), {"ok1": "landed", "bad": "bounced"})
        self.assertIn("fixer: decline the count", self.land(Path(self._tmp.name) / "bad", "mine").stdout)
        self.assertEqual((root / "FIXER_CALLS").read_text(), "x", "the bisect rounds must not ask again")

    def test_a_fix_that_edits_the_accepted_reds_register_is_rejected(self) -> None:
        self.use_fixer("cheat", "bad")
        self.miscounted("bad")
        self.run_lander()
        self.assertEqual(self.states(), {"bad": "bounced"})
        ledger = (self.queue() / "fixer.jsonl").read_text()
        self.assertIn("rejected", ledger)
        self.assertIn("expected_test_failures.json", ledger)
        self.assertNotIn("fixup/bad", self.git(self.primary, "branch", "--list", "fixup/*"))

    def test_a_fix_blaming_a_branch_not_in_the_round_is_rejected(self) -> None:
        self.use_fixer("fix", "nobody")
        self.miscounted("bad")
        self.run_lander()
        self.assertEqual(self.states(), {"bad": "bounced"})
        self.assertIn("not in the round", (self.queue() / "fixer.jsonl").read_text())

    def test_a_batch_shares_one_guard_and_keeps_one_commit_per_branch(self) -> None:
        names = ["b1", "b2", "b3", "b4", "b5"]
        for name in names:
            self.land(self.branch_with(name, f"{name}.txt"), "enqueue")
        self.run_lander()
        self.assertEqual(self.guard_calls(), 1, "five branches should share one regeneration and guard")
        self.assertEqual(set(self.states().values()), {"landed"})
        subjects = self.git(self.primary, "log", "--format=%s", "--first-parent", "main").splitlines()
        self.assertEqual(subjects[:5], [f"Land {n} (test-agent)" for n in reversed(names)])

    def test_a_red_batch_is_bisected_to_the_culprit_and_the_rest_land(self) -> None:
        for name, filename in (("ok1", "ok1.txt"), ("ok2", "ok2.txt"), ("bad", "BREAKS"), ("ok3", "ok3.txt")):
            self.land(self.branch_with(name, filename), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"ok1": "landed", "ok2": "landed", "bad": "bounced", "ok3": "landed"})
        self.assertLessEqual(self.guard_calls(), 5)
        mine = self.land(Path(self._tmp.name) / "bad", "mine")
        self.assertIn("bisecting a red batch of 4", mine.stdout)

    def test_a_pair_that_only_breaks_together_lands_the_first_and_bounces_the_second(self) -> None:
        self.land(self.branch_with("pa", "PAIR_A"), "enqueue")
        self.land(self.branch_with("pb", "PAIR_B"), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"pa": "landed", "pb": "bounced"})

    def test_a_conflict_inside_the_batch_is_deferred_not_blamed(self) -> None:
        for name in ("c1", "c2"):
            wt = self.branch_with(name, f"{name}.txt")
            (wt / "shared.txt").write_text(f"{name}\n")
            self.git(wt, "add", "-A")
            self.git(wt, "commit", "-qm", f"{name} edits shared")
            self.land(wt, "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"c1": "landed", "c2": "bounced"})
        mine = self.land(Path(self._tmp.name) / "c2", "mine").stdout
        self.assertIn("conflict with main", mine)

    def test_batch_size_one_lands_one_at_a_time(self) -> None:
        for name in ("s1", "s2", "s3"):
            self.land(self.branch_with(name, f"{name}.txt"), "enqueue")
        self.land(self.primary, "run", "--once", "--batch", "1", "--worktree", str(self.lander))
        self.assertEqual(self.guard_calls(), 3)

    # ------------------------------------------------------------------ pushing

    def with_origin(self) -> Path:
        origin = Path(self._tmp.name) / "origin.git"
        self.git(Path(self._tmp.name), "init", "-q", "--bare", "-b", "main", str(origin))
        self.git(self.primary, "remote", "add", "origin", str(origin))
        self.git(self.primary, "push", "-q", "origin", "main")
        return origin

    def test_push_happens_after_a_landing_and_only_then(self) -> None:
        origin = self.with_origin()
        self.land(self.branch_with("p1", "p1.txt"), "enqueue", "--push")
        self.run_lander()
        self.assertEqual(self.git(origin, "rev-parse", "main"), self.git(self.primary, "rev-parse", "main"))
        self.assertIn("pushed main", self.land(Path(self._tmp.name) / "p1", "mine").stdout)
        status = self.land(self.primary, "status", "--plain").stdout
        self.assertIn("recent pushes", status)
        self.assertIn("-> origin, 2 commit(s)", status)  # the branch commit and its Land merge
        before = self.git(origin, "rev-parse", "main")
        self.land(self.branch_with("p2", "BREAKS"), "enqueue", "--push")
        self.run_lander()
        self.assertEqual(self.git(origin, "rev-parse", "main"), before, "a bounced item must not push")

    def test_sync_brings_origin_in_through_the_queue_then_pushes(self) -> None:
        origin = self.with_origin()
        elsewhere = Path(self._tmp.name) / "elsewhere"
        self.git(Path(self._tmp.name), "clone", "-q", str(origin), str(elsewhere))
        (elsewhere / "theirs.txt").write_text("from another machine\n")
        self.git(elsewhere, "add", "-A")
        self.git(elsewhere, "commit", "-qm", "work pushed from elsewhere")
        self.git(elsewhere, "push", "-q", "origin", "main")
        self.land(self.branch_with("local", "local.txt"), "enqueue")
        self.run_lander()  # local main is now 1 ahead, 1 behind origin
        result = self.land(self.primary, "sync", "--push")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.run_lander()
        self.assertTrue((self.primary / "theirs.txt").exists())
        self.assertIn("-> origin", self.land(self.primary, "status", "--plain").stdout)
        self.assertEqual(self.git(origin, "rev-parse", "main"), self.git(self.primary, "rev-parse", "main"))

    def test_a_wedged_build_is_stopped_retried_once_then_bounced(self) -> None:
        self.env["FIELD_LAND_WATCHDOG_MIN"] = "0.05"  # 3 s of silence
        self.land(self.branch_with("wedge", "HANGS"), "enqueue")
        started = time.time()
        self.run_lander()
        self.assertLess(time.time() - started, 120, "the watchdog did not stop the silent build")
        self.assertEqual(self.states(), {"wedge": "bounced"})
        mine = self.land(Path(self._tmp.name) / "wedge", "mine").stdout
        self.assertIn("watchdog", mine)
        self.assertEqual(self.guard_calls(), 2, "one retry, then the bounce")

    def test_machine_state_retries_the_batch_without_bisecting_then_bounces(self) -> None:
        # 2026-11-14: a refresh that timed out in documents no branch touched bisected a batch of 4
        # and bounced each branch on its own; merge_regen now exits 75 for that, and the batch goes
        # again whole, twice at most.
        root = self.use_fixer("decline", "slow")
        self.land(self.branch_with("slow", "MACHINE"), "enqueue")
        self.land(self.branch_with("bystander", "bystander.txt"), "enqueue")
        self.run_lander()
        self.assertEqual(self.guard_calls(), 2, "two whole-batch rounds and no bisecting")
        self.assertEqual(self.states(), {"slow": "bounced", "bystander": "bounced"})
        self.assertIn("machine state", self.land(Path(self._tmp.name) / "slow", "mine").stdout)
        self.assertFalse((root / "FIXER_CALLS").exists(), "machine state is not the fixer's")

    def test_a_build_holds_the_machine_awake_until_it_exits(self) -> None:
        # A stand-in for caffeinate that records how it was asked, and whether the build was still
        # running then; the real one keeps a laptop from sleeping through a landing.
        fake = Path(self._tmp.name) / "fake-caffeinate"
        record = Path(self._tmp.name) / "CAFFEINATE"
        fake.write_text(f"""#!/bin/sh
pid="$3"
if kill -0 "$pid" 2>/dev/null; then alive=alive; else alive=gone; fi
echo "$1 $2 $alive" > {record}
while kill -0 "$pid" 2>/dev/null; do sleep 0.1; done
""")
        fake.chmod(0o755)
        self.env["FIELD_LAND_CAFFEINATE"] = str(fake)
        # Let the real child report that the build is alive before ending it. A fixed sleep
        # races process startup on a loaded machine and can kill the helper before it runs.
        self.land(self.branch_with("awake", "WAIT_FOR_CAFFEINATE"), "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"awake": "landed"})
        self.assertEqual(record.read_text().split(), ["-i", "-w", "alive"])

    def test_mine_and_status_survive_a_branchless_doc_item(self) -> None:
        # `land.py doc` items have no branch or sha; mine crashed with KeyError: 'branch' on one.
        wt = self.branch_with("xi", "BREAKS")
        self.land(wt, "enqueue")
        self.run_lander()
        queue = Path(self.git(self.primary, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "field-land-queue"
        (queue / "landed" / "20991231-000000-doc.json").write_text(json.dumps(
            {"id": "20991231-000000-doc", "kind": "doc", "checkout": str(self.primary), "by": "t",
             "enqueued": "2099-12-31T00:00:00+00:00", "finished": "2099-12-31T00:00:01+00:00", "seq": 1}))
        mine = self.land(wt, "mine")
        self.assertNotIn("Traceback", mine.stderr, mine.stderr)
        self.assertEqual(mine.returncode, 1)
        status = self.land(self.primary, "status", "--plain")
        self.assertNotIn("Traceback", status.stderr, status.stderr)

    def _hanging_lander(self) -> subprocess.Popen:
        self.land(self.branch_with("omicron", "HANGS"), "enqueue")
        lander = subprocess.Popen([sys.executable, str(LAND), "run", "--worktree", str(self.lander)],
                                  cwd=self.primary, env=self.env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        record = Path(self.git(self.primary, "rev-parse", "--path-format=absolute", "--git-common-dir")) / "field-land-queue/build.json"
        for _ in range(200):
            if record.exists():
                break
            time.sleep(0.1)
        self.assertTrue(record.exists(), "the build never started")
        return lander, json.loads(record.read_text())["pgid"]

    @staticmethod
    def _alive(pgid: int) -> bool:
        try:
            os.killpg(pgid, 0)
            return True
        except OSError:
            return False

    def test_sigterm_to_the_lander_stops_its_build(self) -> None:
        lander, pgid = self._hanging_lander()
        lander.terminate()                       # what launchctl kickstart -k sends
        lander.wait(timeout=30)
        for _ in range(100):
            if not self._alive(pgid):
                break
            time.sleep(0.1)
        self.assertFalse(self._alive(pgid), "the build outlived its lander")

    def test_a_new_lander_stops_a_build_orphaned_by_kill_9(self) -> None:
        lander, pgid = self._hanging_lander()
        lander.kill()                            # no chance to clean up
        lander.wait(timeout=30)
        self.assertTrue(self._alive(pgid), "precondition: kill -9 leaves the build running")
        self.env["FIELD_LAND_WATCHDOG_MIN"] = "0.05"  # the re-landed HANGS branch must not take 30 min
        self.run_lander()                        # the next lander starts...
        self.assertFalse(self._alive(pgid), "...and must stop the orphan before landing anything")

    def test_bouncy_lists_only_bounces_nobody_followed_up(self) -> None:
        self.land(self.branch_with("rho", "BREAKS"), "enqueue")        # bounces and is left alone
        fixed = self.branch_with("sigma", "BREAKS")
        self.land(fixed, "enqueue")                                     # bounces...
        self.run_lander()
        (fixed / "BREAKS").unlink()
        self.git(fixed, "commit", "-qam", "fix sigma")
        self.land(fixed, "enqueue")                                     # ...then is fixed and lands
        self.run_lander()
        context = self.land(self.primary, "bouncy", "--context").stdout
        self.assertIn("branch: rho", context)
        self.assertNotIn("branch: sigma", context)
        self.assertIn("a guard failed", context)

    def test_a_bounce_whose_changes_landed_another_way_leaves_status_and_bouncy(self) -> None:
        # The bounced branch's commit reaches main as a copy with a new SHA (cherry-picked onto a
        # branch that landed). Its changes are on main, so the bounce is history.
        tau = self.branch_with("tau", "BREAKS")
        self.land(tau, "enqueue")
        self.run_lander()
        self.assertEqual(self.states(), {"tau": "bounced"})
        self.assertIn("tau", self.land(self.primary, "status").stdout, "a live bounce must show")
        (self.primary / "other.txt").write_text("main moves first\n")
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-qm", "main moves")
        self.git(self.primary, "cherry-pick", self.git(tau, "rev-parse", "HEAD"))
        self.assertNotEqual(self.git(self.primary, "rev-parse", "main"), self.git(tau, "rev-parse", "HEAD"))
        status = self.land(self.primary, "status").stdout
        self.assertIn("resolved", status)
        self.assertNotIn("a guard failed", status)
        self.assertNotIn("branch: tau", self.land(self.primary, "bouncy", "--context").stdout)

    def test_a_bounce_whose_branch_was_deleted_is_resolved(self) -> None:
        upsilon = self.branch_with("upsilon", "BREAKS")
        self.land(upsilon, "enqueue")
        self.run_lander()
        self.assertIn("a guard failed", self.land(self.primary, "status").stdout)
        self.git(self.primary, "worktree", "remove", "--force", str(upsilon))
        self.git(self.primary, "branch", "-D", "upsilon")
        status = self.land(self.primary, "status").stdout
        self.assertIn("its branch was deleted", status)
        self.assertNotIn("a guard failed", status)
        self.assertNotIn("branch: upsilon", self.land(self.primary, "bouncy", "--context").stdout)


class StatusFramesStayCheap(unittest.TestCase):
    """`status --watch` redraws every 2 s; a frame must not reread every finished landing log."""

    def test_a_finished_log_is_read_once_and_a_growing_one_again(self):
        from unittest import mock
        from tools import land
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp, "batch.log")
            log.write_text("=== start\nmerge_regen: merging x\n")
            item = {"id": "x", "branch": "b", "log": str(log)}
            with mock.patch.object(land, "_RAN_GRADLE", {}), \
                    mock.patch.object(land, "_log_lines", wraps=land._log_lines) as read:
                self.assertFalse(land._ran_gradle(item))
                self.assertFalse(land._ran_gradle(item))
                self.assertEqual(read.call_count, 1, "an unchanged log was read twice")
                with log.open("a") as out:
                    out.write("> Task :checkPythonTools\n")
                self.assertTrue(land._ran_gradle(item), "a log that grew must be read again")
                self.assertEqual(read.call_count, 2)


class LogAttemptsStartAtTheLanderHeader(unittest.TestCase):
    """Only the lander's dated header starts an attempt, not a suite header in the guard output."""

    def test_python_suite_headers_do_not_hide_the_gradle_build(self):
        from unittest import mock
        from tools import land
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp, "batch.log")
            log.write_text(
                "=== 2026-11-10T23:00:00+01:00 batch-1: 1 branch(es) onto main aaa\n"
                "first attempt\n"
                "=== 2026-11-11T01:56:43+01:00 batch-1: 1 branch(es) onto main bbb\n"
                "> Task :checkPythonTools\n"
                "=== tools.test_run_python_tests\n"
                "ok\n")
            item = {"id": "x", "branch": "b", "log": str(log)}
            lines = land._log_lines(item)
            self.assertNotIn("first attempt", lines, "the earlier attempt leaked in")
            self.assertIn("> Task :checkPythonTools", lines)
            with mock.patch.object(land, "_RAN_GRADLE", {}):
                self.assertTrue(land._ran_gradle(item))


# Stands in for tools/docs_publications.py in the catch-up tests: `catch-up` recaptures one deferred
# page per call; the mode file beside the lander's worktree makes it crash or fail `check`.
PUBLICATIONS_STUB = '''
import json, pathlib, sys
mode_file = pathlib.Path.cwd().parent / "CATCHUP_MODE"
mode = mode_file.read_text().strip() if mode_file.exists() else "ok"
if sys.argv[1] == "check":
    sys.exit(1 if mode == "badcheck" else 0)
assert sys.argv[1:] == ["catch-up", "--limit", "12"], sys.argv
catalog = pathlib.Path("public/docs/assets/web_publications/catalog.json")
index = json.loads(catalog.read_text())
first = sorted(index["deferred"])[0]
del index["deferred"][first]
if not index["deferred"]:
    del index["deferred"]
catalog.write_text(json.dumps(index))
left = len(index.get("deferred", {}))
pathlib.Path("build").mkdir(exist_ok=True)
pathlib.Path("build/docs-publications-catch-up.json").write_text(
    json.dumps({"recaptured": [first], "failed": [], "remaining": left, "retryable": left}))
sys.exit(1 if mode == "crash" else 0)
'''


class PublicationCatchUp(unittest.TestCase):
    """While the queue is empty the lander recaptures deferred publications one chunk at a time,
    each chunk its own commit on main."""

    setUp = LandQueueTest.setUp
    tearDown = LandQueueTest.tearDown
    git = LandQueueTest.git
    land = LandQueueTest.land

    def seed(self, deferred: int) -> None:
        (self.primary / "tools/docs_publications.py").write_text(PUBLICATIONS_STUB)
        catalog = self.primary / "public/docs/assets/web_publications/catalog.json"
        catalog.parent.mkdir(parents=True)
        catalog.write_text(json.dumps({"documents": {}, "deferred": {f"page{n}": {"captureDigest": "v2"} for n in range(deferred)}}))
        self.git(self.primary, "add", "-A")
        self.git(self.primary, "commit", "-q", "-m", "deferred publications")

    def catch_up(self) -> str:
        from unittest import mock
        from tools import land
        with mock.patch.dict(os.environ, self.env, clear=True):
            wt = land._lander_worktree(self.primary, str(self.lander))
            return land._catch_up_publications(self.primary, wt, land._queue_dir(self.primary))

    def test_chunks_land_on_main_until_nothing_is_deferred(self) -> None:
        self.seed(2)
        self.assertIn("deferred 2 publication(s)", self.land(self.primary, "status", "--plain").stdout)
        self.assertEqual(self.catch_up(), "more")
        self.assertEqual(self.git(self.primary, "log", "-1", "--format=%s", "main"),
                         "Publication catch-up: recaptured 1 page(s), 1 still deferred")
        self.assertEqual(self.catch_up(), "done")
        catalog = json.loads(self.git(self.primary, "show", "main:public/docs/assets/web_publications/catalog.json"))
        self.assertNotIn("deferred", catalog)
        head = self.git(self.primary, "rev-parse", "main")
        self.assertEqual(self.catch_up(), "done")
        self.assertEqual(self.git(self.primary, "rev-parse", "main"), head, "nothing deferred, nothing to commit")
        self.assertNotIn("deferred", self.land(self.primary, "status", "--plain").stdout)

    def test_a_crash_or_a_failed_check_leaves_main_alone(self) -> None:
        self.seed(2)
        head = self.git(self.primary, "rev-parse", "main")
        for mode in ("crash", "badcheck"):
            (Path(self._tmp.name) / "CATCHUP_MODE").write_text(mode)
            self.assertEqual(self.catch_up(), "failed")
            self.assertEqual(self.git(self.primary, "rev-parse", "main"), head)
        self.assertIn("last catch-up:", self.land(self.primary, "status", "--plain").stdout)


if __name__ == "__main__":
    unittest.main()


class RoutinesThatWaitForReviewCannotEnqueue(unittest.TestCase):
    """A run of a routine whose ROUTINE.md on main says `lands: no` is refused; others are not."""

    def test_only_a_gated_routines_run_is_refused(self) -> None:
        sys.path.insert(0, str(Path(__file__).resolve().parent))
        import land as land_module  # noqa: PLC0415
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            env = {**os.environ, "GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@t",
                   "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@t"}
            run = lambda *a: subprocess.run(["git", *a], cwd=repo, env=env, check=True, capture_output=True)  # noqa: E731
            run("init", "-q", "-b", "main")
            for name, lands in (("gated", "no"), ("lander", "yes")):
                (repo / "routines" / name).mkdir(parents=True)
                (repo / "routines" / name / "ROUTINE.md").write_text(f"---\nname: {name}\nlands: {lands}\n---\n\n# {name}\n")
            run("add", "-A")
            run("commit", "-q", "-m", "routines")
            cases = {"gated": True, "lander": False, "unknown": False, "": False}
            for name, refused in cases.items():
                with mock.patch.dict(os.environ, {"FIELD_ROUTINE_NAME": name}):
                    reason = land_module._routine_refusal(repo)
                self.assertEqual(refused, reason is not None, (name, reason))
            with mock.patch.dict(os.environ, {"FIELD_ROUTINE_NAME": "gated"}):
                self.assertIn("lands: no", land_module._routine_refusal(repo))
