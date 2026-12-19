import contextlib
import io
import os
import shutil
import subprocess
import tempfile
import time
import unittest
import unittest.mock
from pathlib import Path

import tools.reap_merged_worktrees as reaper
from tools.reap_merged_worktrees import (
    DEFAULT_MIN_IDLE_HOURS,
    REFUSAL_LABELS,
    DiskRow,
    RetentionFamily,
    branch_idle_hours,
    classify_worktree,
    disk_rows,
    family_for,
    finish_interrupted_removal,
    parse_lsof_cwds,
    parse_worktrees,
    pids_inside,
    print_disk_report,
    print_policy,
    retention_families,
)
from tools.git_isolation import scrub_process_env  # noqa: E402

# This module builds scratch git repositories; an inherited GIT_DIR would redirect them.
scrub_process_env()

TOOL = Path(__file__).resolve().parent / "reap_merged_worktrees.py"
REPO_ROOT = TOOL.parent.parent

BASE = Path("/trees")
AGENT = Path("/repo/.claude/worktrees")
FAMILIES = retention_families(BASE, AGENT)
NIGHTLY_ONLY = frozenset({"nightly"})
GIB = 1048576  # KiB


def captured(fn, *args, **kwargs) -> str:
    buffer = io.StringIO()
    with contextlib.redirect_stdout(buffer):
        fn(*args, **kwargs)
    return buffer.getvalue()


class PolicyTests(unittest.TestCase):
    """The scope rules, which are the part a human has to be able to predict."""

    def test_a_named_family_needs_both_the_root_and_the_prefix(self) -> None:
        # The bug this replaced was one-axis: the prefix decided everything and the root was checked
        # somewhere else, or not at all. A near miss now falls through to the catch-all, which keeps
        # its branch, rather than to a family that would delete it.
        self.assertEqual(family_for(BASE / "w", "nightly/2026-08-01/example", FAMILIES).name, "nightly")
        self.assertEqual(family_for(AGENT / "w", "nightly/2026-08-01/example", FAMILIES).name, "any-merged")
        self.assertEqual(family_for(BASE / "w", "claude/session-1234", FAMILIES).name, "any-merged")
        self.assertEqual(family_for(AGENT / "w", "claude/session-1234", FAMILIES).name, "agent-session")

    def test_the_nightly_family_still_covers_exactly_what_it_used_to(self) -> None:
        for branch in ("nightly/2026-08-01/example", "review/example-on-main", "integration/nightly-four"):
            self.assertEqual(family_for(BASE / "w", branch, FAMILIES).name, "nightly", branch)
        for branch in ("main", "feature/user-work", "docs/voice-pass-2"):
            self.assertNotEqual(family_for(BASE / "w", branch, FAMILIES).name, "nightly", branch)

    def test_nothing_outside_the_roots_is_claimed(self) -> None:
        self.assertIsNone(family_for(Path("/elsewhere/w"), "nightly/2026-08-01/example", FAMILIES))
        self.assertIsNone(family_for(Path("/elsewhere/w"), None, FAMILIES))

    def test_codex_checkouts_sit_one_level_down(self) -> None:
        codex = Path("/codex-root/worktrees")  # not /home: macOS resolves that to /System/Volumes/Data
        families = retention_families(BASE, AGENT, codex)
        self.assertEqual(family_for(codex / "pr96-slug" / "field4", "codex/pr96", families).name, "any-merged")
        self.assertIsNone(family_for(codex / "field4", "codex/pr96", families))

    def test_the_desktop_app_root_is_a_second_agent_root(self) -> None:
        app = Path("/app-root/.claude-worktrees")
        families = retention_families(BASE, AGENT, None, app)
        self.assertEqual(family_for(app / "w", "claude/frosted-drawer", families).name, "agent-session")
        self.assertEqual(family_for(app / "w", "docs-pass/20261101-1420", families).name, "docs-blast")
        self.assertEqual(family_for(app / "w", "docs/github-link", families).name, "any-merged")
        # Nightly branches still belong to their own root only.
        self.assertEqual(family_for(app / "w", "nightly/2026-08-01/example", families).name, "any-merged")
        # Without the argument nothing there is claimed, which is what every existing caller gets.
        self.assertIsNone(family_for(app / "w", "claude/frosted-drawer", FAMILIES))

    def test_only_nightly_and_docs_branches_are_deleted(self) -> None:
        """The app re-checks out a resumed session's branch, so those refs must survive removal."""
        deleting = {f.name for f in FAMILIES if f.delete_branch}
        self.assertEqual(deleting, {"nightly", "docs-blast"})

    def test_protected_branches_outrank_every_family(self) -> None:
        for branch in ("nightly/journal", "nightly/ci-journal", "land/lander"):
            self.assertIsNone(family_for(BASE / branch, branch, FAMILIES), branch)
        # ...including a family written specifically to claim one.
        greedy = (RetentionFamily("greedy", (BASE,), ("nightly/",), True, "test"),)
        self.assertIsNone(family_for(BASE / "journal", "nightly/journal", greedy))

    def test_a_detached_head_belongs_only_to_the_catch_all(self) -> None:
        self.assertEqual(family_for(BASE / "w", None, FAMILIES).name, "any-merged")

    def test_the_blast_family_is_named_and_reaches_both_roots(self) -> None:
        blast = next(f for f in FAMILIES if f.name == "docs-blast")
        self.assertEqual(set(blast.roots), {BASE, AGENT})
        for branch in ("docs/language-2026-09-05", "docs/voice-2026-09-22e", "docs-pass/20261002-1531",
                       "docs/kdoc-2026-09-11-c"):
            self.assertEqual(family_for(BASE / "w", branch, FAMILIES).name, "docs-blast", branch)
            self.assertEqual(family_for(AGENT / "w", branch, FAMILIES).name, "docs-blast", branch)
        # A neighbouring docs branch that is not harness output is not deleted with the checkout.
        self.assertEqual(family_for(BASE / "w", "docs/nav-dissolve-staging", FAMILIES).name, "any-merged")

    def test_every_family_is_on_by_default(self) -> None:
        self.assertEqual(
            {f.name for f in FAMILIES if f.default_on},
            {"nightly", "docs-blast", "agent-session", "any-merged"},
        )

    def test_every_family_explains_itself(self) -> None:
        for family in FAMILIES:
            self.assertTrue(family.why.strip(), family.name)
            self.assertTrue(family.roots, family.name)
            self.assertTrue(family.branch_prefixes or family.any_branch, family.name)

    def test_regenerable_matching_reaches_into_caches_with_their_own_gitignore(self) -> None:
        for entry in ("build/", "public/.cache/1002625795874814453", ".pytest_cache/v/",
                      ".nightly-tmp/build.log", "native/field-slug/build/", "tools/linalg-generator/build/",
                      "src/__pycache__/", "java_pid123.hprof", "public/docs-runner-failures/editor.png.log",
                      ".nightly-tmp-docs.log", ".afield-local/last-workspace.txt", ".afield-local/docs8.log"):
            self.assertTrue(reaper.is_regenerable(entry), entry)
        for entry in ("src/personal/", "src/personal/Foo.kt", "dev_docs/agents/demos/x/transcript.edn",
                      "NIGHTLY_WORKLOG.md", ".ci-check85/check.log", "MORNING.md",
                      # .afield-local as a whole is not regenerable: kept renders live there.
                      ".afield-local/", ".afield-local/eagle-sheet1.png"):
            self.assertFalse(reaper.is_regenerable(entry), entry)


class RepoFixture:
    """A throwaway repo with both worktree roots, so the policy can be tested against real git.

    Nothing here is ever removed by the tool under test: these tests exercise classification and
    reporting only, never ``--apply``.
    """

    def __init__(self, root: Path) -> None:
        self.repo = root / "repo"
        self.base = root / "repo-worktrees"
        self.agent = self.repo / ".claude/worktrees"
        self.repo.mkdir(parents=True)
        self.base.mkdir(parents=True)
        self.git("init", "-q", "-b", "main", ".")
        self.git("config", "user.email", "nightly@example.invalid")
        self.git("config", "user.name", "Nightly")
        (self.repo / "a.txt").write_text("one\n")
        self.git("add", "a.txt")
        self.commit("one", "2026-01-01T00:00:00+00:00")
        self.agent.mkdir(parents=True)
        self.families = retention_families(self.base.resolve(), self.agent.resolve())
        self.main_head = self.git("rev-parse", "main").stdout.strip()

    def git(self, *args: str, cwd: Path | None = None, when: str | None = None):
        env = dict(os.environ)
        if when:
            env["GIT_COMMITTER_DATE"] = when
            env["GIT_AUTHOR_DATE"] = when
        return subprocess.run(
            ["git", "-C", str(cwd or self.repo), *args],
            capture_output=True, text=True, check=True, env=env,
        )

    def commit(self, message: str, when: str, cwd: Path | None = None) -> None:
        self.git("commit", "-q", "-m", message, cwd=cwd, when=when)

    def add_worktree(self, root: Path, name: str, branch: str, when: str) -> Path:
        path = root / name
        self.git("worktree", "add", "-q", str(path), "-b", branch, when=when)
        return path

    def trees(self):
        return parse_worktrees(self.git("worktree", "list", "--porcelain").stdout)

    def tree_at(self, path: Path):
        return next(t for t in self.trees() if t.path.resolve() == path.resolve())

    def classify(self, path: Path, *, now: float, enabled=NIGHTLY_ONLY, **kwargs):
        return classify_worktree(
            self.tree_at(path), repo=self.repo, main_head=self.git("rev-parse", "main").stdout.strip(),
            families=self.families, cwds={}, min_idle_hours=DEFAULT_MIN_IDLE_HOURS,
            now_epoch=now, **kwargs,
        )


class GitBackedTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.fx = RepoFixture(Path(self._tmp.name).resolve())
        # Well after every fixture timestamp, so "idle" is deterministic rather than wall-clock.
        self.now = 1800000000.0

    # ---- the idle guard -------------------------------------------------------------------

    def test_idle_guard_refuses_a_branch_that_was_just_touched(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "fresh", "nightly/2026-01-02/fresh", "2026-01-02T00:00:00+00:00")
        # Ask as if it were one hour after that branch was created.
        just_after = 1767312000.0 + 3600
        verdict = self.fx.classify(path, now=just_after)
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "in-flight")
        self.assertIn("in flight", verdict.text)

    def test_idle_guard_allows_the_same_branch_once_it_goes_quiet(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "stale", "nightly/2026-01-02/stale", "2026-01-02T00:00:00+00:00")
        verdict = self.fx.classify(path, now=self.now)
        self.assertTrue(verdict.removable, verdict.text)
        self.assertEqual(verdict.reason, "removable")
        self.assertEqual(verdict.family.name, "nightly")

    def test_a_branch_created_but_never_committed_to_still_reads_as_alive(self) -> None:
        """The case that was nearly deleted: HEAD is main, so nothing about the *commit* is recent."""
        path = self.fx.add_worktree(self.fx.base, "empty", "nightly/2026-09-09/empty", "2026-09-09T08:29:29+00:00")
        head = self.fx.tree_at(path).head
        self.assertEqual(head, self.fx.main_head, "fixture should model a worktree with no commits")
        idle = branch_idle_hours(self.fx.repo, "nightly/2026-09-09/empty", 1788935369.0 + 600)
        self.assertLess(idle, 1.0, "branch creation must count as a sign of life")
        # The commit date alone would have called it ancient and let it through.
        self.assertGreater(branch_idle_hours(self.fx.repo, "main", 1788935369.0), 5000)

    def test_idle_takes_the_most_recent_of_reflog_and_commit_date(self) -> None:
        """A branch created long ago but committed to recently must read as recent."""
        path = self.fx.add_worktree(self.fx.base, "mixed", "nightly/2026-01-02/mixed", "2026-01-02T00:00:00+00:00")
        (path / "b.txt").write_text("two\n")
        self.fx.git("add", "b.txt", cwd=path)
        self.fx.commit("two", "2026-06-01T00:00:00+00:00", cwd=path)
        january, june = 1767312000.0, 1780272000.0
        # Committing also writes a reflog entry, so make the reflog *older* than the commit by hand
        # -- that is the case where taking the newest of the two signals actually matters.
        log = self.fx.repo / ".git/logs/refs/heads/nightly/2026-01-02/mixed"
        log.write_text(log.read_text().replace(f" {int(june)} ", f" {int(january)} "))
        self.assertEqual(branch_idle_hours(self.fx.repo, "nightly/2026-01-02/mixed", january), 0.0)
        idle = branch_idle_hours(self.fx.repo, "nightly/2026-01-02/mixed", june + 3600)
        self.assertAlmostEqual(idle, 1.0, places=3, msg="the June commit, not the January reflog")

    def test_a_future_dated_signal_clamps_to_zero_rather_than_going_negative(self) -> None:
        """A negative idle would sail past any --min-idle-hours floor."""
        self.fx.add_worktree(self.fx.base, "skewed", "nightly/2026-01-02/skewed", "2026-01-02T00:00:00+00:00")
        self.assertEqual(branch_idle_hours(self.fx.repo, "nightly/2026-01-02/skewed", 0.0), 0.0)

    def test_a_branch_with_neither_signal_has_no_idle_time(self) -> None:
        self.fx.add_worktree(self.fx.base, "nolog", "nightly/2026-01-02/nolog", "2026-01-02T00:00:00+00:00")
        self.assertIsNone(branch_idle_hours(self.fx.repo, "nightly/2026-01-02/absent", self.now))

    def test_an_undatable_branch_is_refused_rather_than_assumed_stale(self) -> None:
        """Losing the age signal must fail closed. Failing open would delete the youngest trees,
        because a brand-new branch is exactly the one whose history is thinnest."""
        path = self.fx.add_worktree(self.fx.base, "nolog", "nightly/2026-01-02/nolog", "2026-01-02T00:00:00+00:00")
        with unittest.mock.patch.object(reaper, "branch_idle_hours", return_value=None):
            verdict = self.fx.classify(path, now=self.now)
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "undatable")

    def test_completed_mode_waives_the_idle_guard_and_the_merge_requirement(self) -> None:
        """Otherwise --completed rejects every call it exists to serve: you have just been working."""
        path = self.fx.add_worktree(self.fx.base, "done", "nightly/2026-01-02/done", "2026-01-02T00:00:00+00:00")
        (path / "c.txt").write_text("three\n")
        self.fx.git("add", "c.txt", cwd=path)
        self.fx.commit("three", "2026-01-02T00:10:00+00:00", cwd=path)
        just_after = 1767312600.0 + 60
        self.assertFalse(self.fx.classify(path, now=just_after).removable)
        waived = self.fx.classify(path, now=just_after, completed=True)
        self.assertTrue(waived.removable, waived.text)
        self.assertIn("branch preserved", waived.text)

    def test_completed_mode_still_refuses_dirt_and_still_needs_a_family(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "messy", "nightly/2026-01-02/messy", "2026-01-02T00:00:00+00:00")
        (path / "untracked.txt").write_text("work\n")
        self.assertEqual(self.fx.classify(path, now=self.now, completed=True).reason, "dirty")
        elsewhere = self.fx.repo.parent / "elsewhere"
        elsewhere.mkdir()
        outside = self.fx.add_worktree(elsewhere, "mine", "feature/mine", "2026-01-02T00:00:00+00:00")
        self.assertEqual(self.fx.classify(outside, now=self.now, completed=True).reason, "no-family")

    # ---- the other refusals ---------------------------------------------------------------

    def test_dirt_is_refused_inside_an_enabled_family(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "dirty", "nightly/2026-01-02/dirty", "2026-01-02T00:00:00+00:00")
        (path / "a.txt").write_text("edited\n")
        verdict = self.fx.classify(path, now=self.now)
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "dirty")

    def test_an_unmerged_branch_is_refused_in_the_default_mode(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "ahead", "nightly/2026-01-02/ahead", "2026-01-02T00:00:00+00:00")
        (path / "d.txt").write_text("four\n")
        self.fx.git("add", "d.txt", cwd=path)
        self.fx.commit("four", "2026-01-02T00:10:00+00:00", cwd=path)
        verdict = self.fx.classify(path, now=self.now)
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "unmerged")

    def test_a_live_cwd_beats_everything_else(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "busy", "nightly/2026-01-02/busy", "2026-01-02T00:00:00+00:00")
        verdict = classify_worktree(
            self.fx.tree_at(path), repo=self.fx.repo, main_head=self.fx.main_head,
            families=self.fx.families, cwds={path.resolve() / "build": {4242}},
            min_idle_hours=DEFAULT_MIN_IDLE_HOURS, now_epoch=self.now,
        )
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "live")
        self.assertIn("4242", verdict.text)

    def test_a_registered_worktree_whose_directory_is_gone_is_prunable_not_a_crash(self) -> None:
        """2026-10-08: four such entries, and the first `git status` inside one stopped the run."""
        path = self.fx.add_worktree(self.fx.base, "deleted", "nightly/2026-01-02/deleted", "2026-01-02T00:00:00+00:00")
        tree = self.fx.tree_at(path)
        shutil.rmtree(path)
        verdict = classify_worktree(
            tree, repo=self.fx.repo, main_head=self.fx.main_head, families=self.fx.families,
            cwds={}, min_idle_hours=DEFAULT_MIN_IDLE_HOURS, now_epoch=self.now,
        )
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "prunable")
        self.assertIn(verdict.reason, REFUSAL_LABELS)

    def test_a_keep_marker_refuses_a_tree_that_is_otherwise_removable(self) -> None:
        """2026-10-12: a merged, clean, idle tree Marc needed was removed the day its server stopped."""
        path = self.fx.add_worktree(self.fx.base, "needed", "nightly/2026-01-02/needed", "2026-01-02T00:00:00+00:00")
        self.assertTrue(self.fx.classify(path, now=self.now).removable, "control: removable without it")
        (path / reaper.KEEP_MARKER).write_text("")
        verdict = self.fx.classify(path, now=self.now)
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "kept")
        self.assertIn(verdict.reason, REFUSAL_LABELS)
        # --completed waives the idle guard and the merge requirement, but not the marker.
        self.assertEqual(self.fx.classify(path, now=self.now, completed=True).reason, "kept")

    # ---- report / candidate parity, which is the regression that matters ------------------

    def test_agent_root_tree_with_a_nightly_name_is_not_counted_as_reclaimable(self) -> None:
        """The old report added this row to the "enough to close the requirement" subtotal, while
        ``--apply`` refused it on the root check and freed nothing."""
        path = self.fx.add_worktree(self.fx.agent, "impostor", "nightly/2026-01-02/impostor", "2026-01-02T00:00:00+00:00")
        rows = disk_rows(
            [self.fx.agent], self.fx.trees(), self.fx.repo, self.fx.main_head, {},
            self.fx.families, NIGHTLY_ONLY, DEFAULT_MIN_IDLE_HOURS, self.now,
        )
        row = next(r for r in rows if r.path == path.resolve())
        self.assertFalse(row.reclaimable)
        # Only the catch-all claims it, and the catch-all is not enabled in this run.
        self.assertEqual(row.offered_by, "any-merged")

    def test_enabling_a_family_moves_a_row_from_withheld_to_reclaimable(self) -> None:
        path = self.fx.add_worktree(self.fx.agent, "session", "claude/session-abc123", "2026-01-02T00:00:00+00:00")

        def row_for(enabled):
            rows = disk_rows(
                [self.fx.agent], self.fx.trees(), self.fx.repo, self.fx.main_head, {},
                self.fx.families, enabled, DEFAULT_MIN_IDLE_HOURS, self.now,
            )
            return next(r for r in rows if r.path == path.resolve())

        withheld = row_for(NIGHTLY_ONLY)
        self.assertFalse(withheld.reclaimable)
        self.assertEqual(withheld.offered_by, "agent-session")
        self.assertIn("not enabled", withheld.verdict)

        opened = row_for(frozenset({"nightly", "agent-session"}))
        self.assertTrue(opened.reclaimable)
        self.assertIsNone(opened.offered_by)

    def test_an_unremovable_row_is_never_offered_by_a_disabled_family(self) -> None:
        """Enabling a family must not be advertised as freeing space that is dirty or unmerged."""
        path = self.fx.add_worktree(self.fx.agent, "dirty-session", "claude/session-dirty", "2026-01-02T00:00:00+00:00")
        (path / "scratch.txt").write_text("work in progress\n")
        rows = disk_rows(
            [self.fx.agent], self.fx.trees(), self.fx.repo, self.fx.main_head, {},
            self.fx.families, NIGHTLY_ONLY, DEFAULT_MIN_IDLE_HOURS, self.now,
        )
        row = next(r for r in rows if r.path == path.resolve())
        self.assertFalse(row.reclaimable)
        self.assertIsNone(row.offered_by)
        self.assertEqual(row.reason, "dirty")

    def test_an_unregistered_directory_is_reported_and_never_reclaimable(self) -> None:
        stray = self.fx.base / "leftover"
        stray.mkdir()
        (stray / "big.bin").write_text("x" * 1024)
        rows = disk_rows(
            [self.fx.base], self.fx.trees(), self.fx.repo, self.fx.main_head, {},
            self.fx.families, NIGHTLY_ONLY, DEFAULT_MIN_IDLE_HOURS, self.now,
        )
        row = next(r for r in rows if r.path == stray.resolve())
        self.assertFalse(row.reclaimable)
        self.assertEqual(row.reason, "unregistered")

    def test_the_report_subtotal_equals_what_apply_would_select(self) -> None:
        """Report and candidate selection must not be able to drift apart again."""
        self.fx.add_worktree(self.fx.base, "ok1", "nightly/2026-01-02/ok1", "2026-01-02T00:00:00+00:00")
        self.fx.add_worktree(self.fx.base, "ok2", "review/ok2", "2026-01-02T00:00:00+00:00")
        self.fx.add_worktree(self.fx.base, "mine", "feature/mine", "2026-01-02T00:00:00+00:00")
        self.fx.add_worktree(self.fx.agent, "session", "claude/session-abc", "2026-01-02T00:00:00+00:00")
        trees = self.fx.trees()
        rows = disk_rows(
            [self.fx.base, self.fx.agent], trees, self.fx.repo, self.fx.main_head, {},
            self.fx.families, NIGHTLY_ONLY, DEFAULT_MIN_IDLE_HOURS, self.now,
        )
        reported = {r.path for r in rows if r.reclaimable}
        selected = {
            t.path.resolve()
            for t in trees
            if (v := classify_worktree(
                t, repo=self.fx.repo, main_head=self.fx.main_head, families=self.fx.families,
                cwds={}, min_idle_hours=DEFAULT_MIN_IDLE_HOURS, now_epoch=self.now,
            )).removable and v.family is not None and v.family.name in NIGHTLY_ONLY
        }
        self.assertEqual(reported, selected)
        self.assertEqual({p.name for p in reported}, {"ok1", "ok2"})


class WorkGuardTests(unittest.TestCase):
    """The guards added on 2026-10-03: ignored work, scratch, detached HEADs, submodules, archiving."""

    IGNORES = "build/\npublic/.cache/\nsrc/personal/\nNIGHTLY_WORKLOG.md\n.afield-local/\n.claude/\n"

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.fx = RepoFixture(Path(self._tmp.name).resolve())
        (self.fx.repo / ".gitignore").write_text(self.IGNORES)
        self.fx.git("add", ".gitignore")
        self.fx.commit("ignores", "2026-01-01T00:01:00+00:00")
        self.now = 1800000000.0

    def tree(self, name: str, branch: str = "nightly/2026-01-02/x") -> Path:
        return self.fx.add_worktree(self.fx.base, name, branch, "2026-01-02T00:00:00+00:00")

    def test_src_personal_refuses_a_clean_merged_tree(self) -> None:
        """git status says nothing about it; this guard is the only thing between it and deletion."""
        path = self.tree("personal")
        (path / "src/personal/inflatables").mkdir(parents=True)
        (path / "src/personal/inflatables/Views.kt").write_text("// a week of work\n")
        self.assertEqual(self.fx.git("status", "--porcelain", cwd=path).stdout, "")
        verdict = self.fx.classify(path, now=self.now)
        self.assertFalse(verdict.removable)
        self.assertEqual(verdict.reason, "ignored-work")
        self.assertIn("src/personal", verdict.text)

    def test_build_output_and_caches_do_not_refuse(self) -> None:
        path = self.tree("built")
        (path / "build/classes").mkdir(parents=True)
        (path / "build/classes/A.class").write_text("x")
        (path / "public/.cache").mkdir(parents=True)
        (path / "public/.cache/.gitignore").write_text("*\n")
        (path / "public/.cache/1002625795874814453").write_text("x")
        verdict = self.fx.classify(path, now=self.now)
        self.assertTrue(verdict.removable, verdict.text)

    def test_an_ignored_folder_is_judged_file_by_file(self) -> None:
        """2026-10-21: 13 merged trees refused for `.afield-local/`, which held only a 4 KB pointer.
        git reports the folder as one entry, so the guard has to look inside it."""
        path = self.tree("local-state")
        (path / ".afield-local").mkdir()
        (path / ".afield-local/last-workspace.txt").write_text("/Users/marc/house-machine/workspace\n")
        (path / ".afield-local/docs8.log").write_text("build log\n")
        self.assertIn(".afield-local/", reaper.ignored_paths(path), "fixture: git reports the folder whole")
        self.assertTrue(self.fx.classify(path, now=self.now).removable)
        # One kept render inside it, and the tree is refused, naming that file.
        (path / ".afield-local/eagle-sheet1.png").write_bytes(b"\x89PNG")
        verdict = self.fx.classify(path, now=self.now)
        self.assertEqual(verdict.reason, "ignored-work")
        self.assertIn(".afield-local/eagle-sheet1.png", verdict.text)

    def test_a_preview_launch_config_is_archived_not_refused(self) -> None:
        path = self.tree("previewed")
        (path / ".claude").mkdir()
        (path / ".claude/launch.json").write_text('{"configurations": []}\n')
        self.assertTrue(self.fx.classify(path, now=self.now).removable)
        copies = reaper.archive_precious(path, Path(self._tmp.name) / "archive")
        self.assertEqual([c.name for c in copies], ["previewed-launch.json"])

    def test_a_worklog_does_not_refuse_and_is_archived_first(self) -> None:
        path = self.tree("logged")
        (path / "NIGHTLY_WORKLOG.md").write_text("analysis\n")
        self.assertTrue(self.fx.classify(path, now=self.now).removable)
        archive = Path(self._tmp.name) / "archive"
        copies = reaper.archive_precious(path, archive)
        self.assertEqual([c.read_text() for c in copies], ["analysis\n"])
        self.assertEqual(copies[0].parent, archive / "worklogs")
        # A second archive of the same name must not overwrite the first.
        again = reaper.archive_precious(path, archive)
        self.assertNotEqual(again[0], copies[0])
        self.assertTrue(copies[0].exists())

    def test_nightly_scratch_is_not_dirt_but_other_untracked_files_are(self) -> None:
        path = self.tree("scratch")
        (path / ".nightly-tmp").mkdir()
        (path / ".nightly-tmp/build.log").write_text("x")
        self.assertTrue(self.fx.classify(path, now=self.now).removable)
        (path / "MORNING.md").write_text("notes\n")
        self.assertEqual(self.fx.classify(path, now=self.now).reason, "dirty")

    def test_a_merged_detached_head_is_dated_by_its_own_reflog(self) -> None:
        path = self.fx.base / "bisect"
        self.fx.git("worktree", "add", "-q", "--detach", str(path), "main", when="2026-01-02T00:00:00+00:00")
        tree = self.fx.tree_at(path)
        self.assertIsNone(tree.branch)
        main_head = self.fx.git("rev-parse", "main").stdout.strip()
        verdict = classify_worktree(
            tree, repo=self.fx.repo, main_head=main_head, families=self.fx.families,
            cwds={}, min_idle_hours=DEFAULT_MIN_IDLE_HOURS, now_epoch=self.now,
        )
        self.assertTrue(verdict.removable, verdict.text)
        self.assertEqual(verdict.family.name, "any-merged")
        self.assertLess(reaper.head_idle_hours(path, 1767312000.0 + 3600), 2.0)

    def test_submodule_status_lines(self) -> None:
        """Parsed from canned output: building a real submodule fixture needs file:// transport."""
        path = Path(self._tmp.name) / "fake"
        path.mkdir()
        (path / ".gitmodules").write_text("[submodule]\n")

        def fake_git(outputs):
            def run(repo, *args, check=True):
                key = args[0] if args[0] != "submodule" else "submodule"
                code, out = outputs.get((key, str(repo)), outputs.get(key, (0, "")))
                return subprocess.CompletedProcess(args, code, out, "")
            return run

        repo = Path("/repo")
        sha = "8ffcb6b545fe04d3138192eec703fcaadb2d64c5"
        cases = {
            "uninitialized": ({"submodule": (0, f"-{sha} services/audio\n")}, None),
            "moved": ({"submodule": (0, f"+{sha} services/audio (heads/main)\n")}, "off its recorded commit"),
            "in the primary": ({"submodule": (0, f" {sha} services/audio (heads/main)\n"),
                                "cat-file": (0, "")}, None),
            "only here": ({"submodule": (0, f" {sha} services/audio (heads/main)\n"),
                           "cat-file": (1, ""), "branch": (0, "")}, "exists only in this checkout"),
            "on a remote": ({"submodule": (0, f" {sha} services/audio (heads/main)\n"),
                             "cat-file": (1, ""), "branch": (0, "  origin/main\n")}, None),
        }
        for name, (outputs, expected) in cases.items():
            with unittest.mock.patch.object(reaper, "run_git", fake_git(outputs)), \
                 unittest.mock.patch.object(Path, "exists", lambda self: True):
                problem = reaper.submodule_problem(path, repo)
            if expected is None:
                self.assertIsNone(problem, name)
            else:
                self.assertIn(expected, problem or "", name)


class CleanBuildsTests(unittest.TestCase):
    """``--clean-builds`` deletes only build output, from quiet trees, merged or not."""

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.fx = RepoFixture(Path(self._tmp.name).resolve())
        (self.fx.repo / ".gitignore").write_text("build/\n.gradle/\nsrc/personal/\n")
        self.fx.git("add", ".gitignore")
        self.fx.commit("ignores", "2026-01-01T00:01:00+00:00")

    def built_tree(self) -> Path:
        path = self.fx.add_worktree(self.fx.base, "built", "feature/unmerged", "2026-01-02T00:00:00+00:00")
        (path / "wip.kt").write_text("unmerged work\n")
        self.fx.git("add", "wip.kt", cwd=path)
        self.fx.commit("wip", "2026-01-02T00:05:00+00:00", cwd=path)
        for rel in ("build/js/a/b.js", "build/classes/A.class", ".gradle/9.5/x.bin"):
            (path / rel).parent.mkdir(parents=True, exist_ok=True)
            (path / rel).write_text("x" * 4096)
        (path / "src/personal").mkdir(parents=True)
        (path / "src/personal/Mine.kt").write_text("// keep\n")
        (path / "notes.txt").write_text("untracked notes\n")
        (path / "a.txt").write_text("edited, uncommitted\n")
        return path

    def test_apply_removes_build_output_and_nothing_else(self) -> None:
        path = self.built_tree()
        before = self.fx.git("status", "--porcelain", cwd=path).stdout
        measured = reaper.clean_builds(path, apply=False)
        self.assertGreater(measured.kib, 0)
        self.assertTrue((path / "build").exists(), "a dry run must not delete")
        result = reaper.clean_builds(path, apply=True)
        self.assertFalse((path / "build").exists())
        self.assertFalse((path / ".gradle").exists())
        self.assertEqual((path / "src/personal/Mine.kt").read_text(), "// keep\n")
        self.assertEqual((path / "notes.txt").read_text(), "untracked notes\n")
        self.assertEqual((path / "a.txt").read_text(), "edited, uncommitted\n")
        self.assertTrue((path / "wip.kt").exists())
        self.assertFalse(result.status_changed)
        self.assertEqual(self.fx.git("status", "--porcelain", cwd=path).stdout, before)

    def test_a_keep_marker_keeps_build_output_too(self) -> None:
        path = self.built_tree()
        families = retention_families(self.fx.base.resolve(), self.fx.agent.resolve())
        enabled = frozenset(f.name for f in families)
        # Two days on, so neither the branch nor the files just written read as in use.
        later = time.time() + 48 * 3600

        def clean() -> None:
            with contextlib.redirect_stdout(io.StringIO()):
                reaper.run_clean_builds(
                    self.fx.trees(), repo=self.fx.repo, families=families, enabled=enabled, cwds={},
                    min_idle_hours=DEFAULT_MIN_IDLE_HOURS, now_epoch=later, apply=True,
                )

        (path / reaper.KEEP_MARKER).write_text("")
        clean()
        self.assertTrue((path / "build/js/a/b.js").exists(), "a kept tree's build output must survive")
        # Control: the same run without the marker does clean it, so the marker is what kept it.
        (path / reaper.KEEP_MARKER).unlink()
        clean()
        self.assertFalse((path / "build").exists())

    def test_a_recently_written_file_marks_the_tree_active(self) -> None:
        path = self.built_tree()
        now = time.time()
        for f in path.rglob("*"):
            if f.is_file():
                os.utime(f, (now - 48 * 3600, now - 48 * 3600))
        self.assertIsNone(reaper.recently_active(path, 12, now))
        os.utime(path / "build/js/a/b.js", (now - 60, now - 60))
        self.assertIsNotNone(reaper.recently_active(path, 12, now))

    def test_a_fresh_ds_store_does_not_mark_the_tree_active(self) -> None:
        """Finder rewrites .DS_Store when a folder is merely viewed; that is not a working session."""
        path = self.built_tree()
        now = time.time()
        for f in path.rglob("*"):
            if f.is_file():
                os.utime(f, (now - 48 * 3600, now - 48 * 3600))
        (path / "build/.DS_Store").write_text("")
        self.assertIsNone(reaper.recently_active(path, 12, now))
        # Control: an ordinary file at the same moment does mark it, so the name is what excused it.
        (path / "build/js/a/b.js").touch()
        self.assertIsNotNone(reaper.recently_active(path, 12, now))

    def test_a_find_that_cannot_answer_reads_as_active(self) -> None:
        """It failed open once: BSD find rejected "@<epoch>", printed nothing, and every tree read
        as quiet. An error must keep the tree."""
        path = self.built_tree()
        broken = subprocess.CompletedProcess([], 1, "", "find: Can't parse date/time: @1\n")
        with unittest.mock.patch.object(reaper.subprocess, "run", return_value=broken):
            self.assertIsNotNone(reaper.recently_active(path, 12, time.time()))


class RefusalLineTests(unittest.TestCase):
    """Which refusals a run reports, decided in one function so the CLI cannot drift from it."""

    PATH = Path("/trees/x")

    def verdict(self, reason: str, *, removable: bool = False) -> reaper.Verdict:
        return reaper.Verdict(REFUSAL_LABELS.get(reason, reason), reason, removable, FAMILIES[0])

    def test_every_announced_refusal_names_the_path_and_the_reason(self) -> None:
        for reason in reaper.ANNOUNCED_REFUSALS:
            with self.subTest(reason=reason):
                line = reaper.refusal_line(self.PATH, self.verdict(reason))
                self.assertEqual(line, f"keeping {self.PATH}: {REFUSAL_LABELS[reason]}")

    def test_the_four_that_used_to_be_silent_are_announced(self) -> None:
        self.assertLessEqual({"dirty", "ignored-work", "submodule", "undatable"}, reaper.ANNOUNCED_REFUSALS)

    def test_unmerged_and_removable_verdicts_stay_quiet(self) -> None:
        self.assertIsNone(reaper.refusal_line(self.PATH, self.verdict("unmerged")))
        self.assertIsNone(reaper.refusal_line(self.PATH, self.verdict("removable", removable=True)))

    def test_every_announced_reason_has_a_label(self) -> None:
        self.assertLessEqual(reaper.ANNOUNCED_REFUSALS, set(REFUSAL_LABELS))


class CommandLineTests(unittest.TestCase):
    """End to end, against a throwaway repo. Dry run only -- --apply is never invoked."""

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.fx = RepoFixture(Path(self._tmp.name).resolve())

    def run_tool(self, *args: str):
        return subprocess.run(
            ["python3", str(TOOL), "--repo", str(self.fx.repo), *args],
            capture_output=True, text=True, cwd=REPO_ROOT,
        )

    def test_a_dry_run_names_every_refusal_it_passes_over(self) -> None:
        """2026-10-22: two clean, merged agent checkouts were refused for ignored work and simply
        dropped out of the dry run, so the only way to find out why was to call the classifier by
        hand. Every refusal but "unmerged" now says what kept it."""
        (self.fx.repo / ".gitignore").write_text(".afield-local/\n")
        self.fx.git("add", ".gitignore")
        self.fx.commit("ignores", "2026-01-01T00:01:00+00:00")
        held = self.fx.add_worktree(self.fx.base, "held", "nightly/2026-01-02/held", "2026-01-02T00:00:00+00:00")
        (held / ".afield-local").mkdir()
        (held / ".afield-local/plan.md").write_text("a port design\n")
        dirty = self.fx.add_worktree(self.fx.base, "dirty", "nightly/2026-01-02/dirty", "2026-01-02T00:00:00+00:00")
        (dirty / "stray.txt").write_text("uncommitted\n")
        result = self.run_tool("--base", str(self.fx.base))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(f"keeping {held.resolve()}: holds ignored work (.afield-local/plan.md)", result.stdout)
        self.assertIn(f"keeping {dirty.resolve()}: dirty", result.stdout)
        self.assertIn("0 clean merged worktree(s)", result.stdout)

    def test_explain_policy_prints_the_table_without_scanning(self) -> None:
        result = self.run_tool("--explain-policy")
        self.assertEqual(result.returncode, 0, result.stderr)
        for expected in ("nightly", "docs-blast", "agent-session", "--family", "nightly/journal"):
            self.assertIn(expected, result.stdout)
        self.assertNotIn("DRY RUN", result.stdout, "--explain-policy must not scan")

    def test_an_unknown_family_is_refused_by_name(self) -> None:
        result = self.run_tool("--family", "everything")
        self.assertEqual(result.returncode, 2)
        self.assertIn("unknown --family everything", result.stderr)
        self.assertIn("agent-session", result.stderr, "the error should list the real names")

    def test_a_dry_run_removes_nothing_and_says_so(self) -> None:
        self.fx.add_worktree(self.fx.base, "ok1", "nightly/2026-01-02/ok1", "2026-01-02T00:00:00+00:00")
        self.fx.add_worktree(self.fx.agent, "session", "claude/session-abc", "2026-01-02T00:00:00+00:00")
        before = sorted(p.name for p in self.fx.base.iterdir()) + sorted(p.name for p in self.fx.agent.iterdir())
        result = self.run_tool("--base", str(self.fx.base), "--family", "agent-session")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("DRY RUN", result.stdout)
        self.assertIn("policy: nightly=on", result.stdout)
        self.assertIn("agent-session=on", result.stdout)
        after = sorted(p.name for p in self.fx.base.iterdir()) + sorted(p.name for p in self.fx.agent.iterdir())
        self.assertEqual(before, after, "a dry run must not touch the disk")

    def test_completed_outside_every_enabled_family_is_an_explicit_error(self) -> None:
        path = self.fx.add_worktree(self.fx.agent, "session", "claude/session-abc", "2026-01-02T00:00:00+00:00")
        result = self.run_tool("--base", str(self.fx.base), "--completed", str(path), "--only-family", "nightly")
        self.assertEqual(result.returncode, 2)
        self.assertIn("outside every enabled retention family", result.stderr)
        self.assertIn("--family agent-session", result.stderr, "say which flag would help")
        # ...and naming the family makes it work, still as a dry run.
        allowed = self.run_tool(
            "--base", str(self.fx.base), "--completed", str(path), "--only-family", "nightly",
            "--family", "agent-session",
        )
        self.assertEqual(allowed.returncode, 0, allowed.stderr)
        self.assertIn("branches preserved", allowed.stdout)
        self.assertTrue(path.is_dir(), "dry run must leave the checkout alone")

    def test_a_dry_run_reports_a_vanished_worktree_and_leaves_it_registered(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "vanished", "nightly/2026-01-02/vanished", "2026-01-02T00:00:00+00:00")
        self.fx.add_worktree(self.fx.base, "ok1", "nightly/2026-01-02/ok1", "2026-01-02T00:00:00+00:00")
        shutil.rmtree(path)
        result = self.run_tool("--base", str(self.fx.base))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("directory is gone; --apply prunes them: vanished", result.stdout)
        self.assertIn("DRY RUN", result.stdout)
        # Pruning is --apply's job; a dry run must not change git's worktree list either.
        listed = self.fx.git("worktree", "list", "--porcelain").stdout
        self.assertIn(str(path.resolve()), listed)

    def test_completed_refuses_a_kept_tree_by_name(self) -> None:
        path = self.fx.add_worktree(self.fx.base, "needed", "nightly/2026-01-02/needed", "2026-01-02T00:00:00+00:00")
        (path / ".reaper-keep").write_text("")
        result = self.run_tool("--base", str(self.fx.base), "--completed", str(path), "--apply")
        self.assertEqual(result.returncode, 2)
        self.assertIn("kept by its .reaper-keep file", result.stderr)
        self.assertTrue(path.is_dir())

    def test_completed_on_a_protected_branch_does_not_suggest_a_flag(self) -> None:
        """There is no flag, and hinting at one invites somebody to go looking for it."""
        path = self.fx.add_worktree(self.fx.base, "journal", "nightly/journal", "2026-01-02T00:00:00+00:00")
        result = self.run_tool("--base", str(self.fx.base), "--completed", str(path))
        self.assertEqual(result.returncode, 2)
        self.assertIn("protected branch", result.stderr)
        self.assertIn("no flag will", result.stderr)
        self.assertNotIn("--family nightly", result.stderr)


class ReportTests(unittest.TestCase):
    def test_disk_report_counts_only_safe_rows_and_fails_a_deficit(self) -> None:
        rows = [
            DiskRow(Path("/large-but-dirty"), 9 * GIB, "dirty", False, "dirty"),
            DiskRow(Path("/small-and-merged"), 2 * GIB, "clean and merged", True, "removable"),
        ]
        out = captured(
            lambda: self.assertFalse(print_disk_report(
                rows, free_kib=5 * GIB, total_kib=100 * GIB, required_kib=8 * GIB,
            ))
        )
        self.assertIn("deficit 3.00 GiB", out)
        self.assertIn("reclaimable now: 2.00 GiB across 1 worktree(s)", out)
        self.assertIn("does not close the requirement", out)

    def test_disk_report_passes_when_reservation_is_already_clear(self) -> None:
        self.assertTrue(
            print_disk_report([], free_kib=12 * GIB, total_kib=100 * GIB, required_kib=8 * GIB)
        )

    def test_report_names_a_withheld_family_and_whether_it_would_close_the_gate(self) -> None:
        rows = [
            DiskRow(Path("/a"), 6 * GIB, "clean and merged, but family agent-session is not enabled",
                    False, "withheld", "agent-session"),
            DiskRow(Path("/b"), 1 * GIB, "clean and merged", True, "removable"),
        ]
        out = captured(print_disk_report, rows, free_kib=2 * GIB, total_kib=100 * GIB, required_kib=8 * GIB)
        self.assertIn("reclaimable now: 1.00 GiB", out)
        self.assertIn("does not close the requirement", out)
        self.assertIn("--family agent-session", out)
        self.assertIn("6.00 GiB", out)
        self.assertIn("would close the requirement", out)

    def test_report_says_when_even_the_widest_family_is_not_enough(self) -> None:
        rows = [DiskRow(Path("/a"), 1 * GIB, "withheld", False, "withheld", "docs-blast")]
        out = captured(print_disk_report, rows, free_kib=1 * GIB, total_kib=100 * GIB, required_kib=50 * GIB)
        self.assertIn("still short", out)
        self.assertNotIn("would close the requirement", out)

    def test_report_tallies_refusals_by_reason_and_excludes_offers(self) -> None:
        rows = [
            DiskRow(Path("/a"), 3 * GIB, "dirty", False, "dirty"),
            DiskRow(Path("/b"), 2 * GIB, "dirty", False, "dirty"),
            DiskRow(Path("/c"), 4 * GIB, "in flight", False, "in-flight"),
            DiskRow(Path("/d"), 9 * GIB, "withheld", False, "withheld", "agent-session"),
        ]
        out = captured(print_disk_report, rows, free_kib=99 * GIB, total_kib=100 * GIB, required_kib=8 * GIB)
        self.assertIn("2 dirty (5.00 GiB)", out)
        self.assertIn("1 in flight (4.00 GiB)", out)
        self.assertNotIn("withheld (", out, "an offer is not a refusal")

    def test_every_reason_the_classifier_emits_has_a_printable_label(self) -> None:
        emitted = {"no-family", "live", "dirty", "in-flight", "undatable", "unmerged", "unregistered"}
        self.assertEqual(emitted - set(REFUSAL_LABELS), set())

    def test_policy_printout_names_every_family_and_the_protected_branches(self) -> None:
        out = captured(print_policy, FAMILIES, NIGHTLY_ONLY)
        for family in FAMILIES:
            self.assertIn(family.name, out)
            self.assertIn(family.why[:40], out)
        self.assertIn("[enabled]", out)
        self.assertIn("--family docs-blast", out)
        self.assertIn("nightly/journal", out)


class PolicyPropertyTests(unittest.TestCase):
    """Invariants that must hold over a whole synthetic population, in every family configuration.

    The per-case tests above each pin one decision. These pin the relationships *between* decisions,
    which is where a policy about deleting things tends to go wrong: a flag that is supposed to widen
    scope quietly lifting a protection, or a report that stops agreeing with the candidate list for
    some configuration nobody tried by hand.
    """

    NOW = 1800000000.0
    OLD = "1767312000 +0000"  # 2026-01-02, ~9080 h before NOW
    FRESH = "1799996400 +0000"  # NOW minus one hour

    @classmethod
    def setUpClass(cls) -> None:
        cls._tmp = tempfile.TemporaryDirectory()
        fx = RepoFixture(Path(cls._tmp.name).resolve())
        cls.fx = fx
        cls.protected: set[Path] = set()
        # Root x branch-family x state. Not every combination is meaningful, but every family and
        # every refusal reason appears under both roots.
        plan = [
            (fx.base, "n-stale", "nightly/2026-01-02/stale", cls.OLD, "clean"),
            (fx.base, "n-dirty", "nightly/2026-01-02/dirty", cls.OLD, "dirty"),
            (fx.base, "n-ahead", "nightly/2026-01-02/ahead", cls.OLD, "commit"),
            (fx.base, "n-fresh", "nightly/2026-01-02/fresh", cls.FRESH, "clean"),
            (fx.base, "r-stale", "review/stale", cls.OLD, "clean"),
            (fx.base, "journal", "nightly/journal", cls.OLD, "clean"),
            (fx.base, "cijournal", "nightly/ci-journal", cls.OLD, "clean"),
            (fx.base, "human", "feature/human-work", cls.OLD, "clean"),
            (fx.base, "b-stale", "docs/language-2026-01-02", cls.OLD, "clean"),
            (fx.agent, "a-stale", "claude/session-stale", cls.OLD, "clean"),
            (fx.agent, "a-dirty", "claude/session-dirty", cls.OLD, "dirty"),
            (fx.agent, "a-ahead", "claude/session-ahead", cls.OLD, "commit"),
            (fx.agent, "a-fresh", "claude/session-fresh", cls.FRESH, "clean"),
            (fx.agent, "ab-stale", "docs/language-2026-01-03", cls.OLD, "clean"),
            (fx.agent, "a-nightly", "nightly/2026-01-02/misfiled", cls.OLD, "clean"),
        ]
        for root, name, branch, when, state in plan:
            path = fx.add_worktree(root, name, branch, when)
            if branch in ("nightly/journal", "nightly/ci-journal"):
                cls.protected.add(path.resolve())
            if state == "dirty":
                (path / "wip.txt").write_text("work\n")
            elif state == "commit":
                (path / "extra.txt").write_text("extra\n")
                fx.git("add", "extra.txt", cwd=path)
                fx.commit("extra", when, cwd=path)
        cls.trees = fx.trees()

    @classmethod
    def tearDownClass(cls) -> None:
        cls._tmp.cleanup()

    # Every property below sweeps all eight family configurations, and the classification of one
    # worktree does not depend on which families are *enabled* -- only on the policy and the idle
    # floor. Without these caches the sweep re-forks git a few thousand times for no new information.
    _rows_cache: dict = {}
    _removable_cache: dict = {}

    def rows(self, enabled, min_idle=DEFAULT_MIN_IDLE_HOURS):
        key = (frozenset(enabled), min_idle)
        if key not in self._rows_cache:
            self._rows_cache[key] = disk_rows(
                [self.fx.base, self.fx.agent], self.trees, self.fx.repo, self.fx.main_head, {},
                self.fx.families, frozenset(enabled), min_idle, self.NOW,
            )
        return self._rows_cache[key]

    def removable(self, min_idle: float) -> dict[Path, str]:
        """Removable worktrees and the family that claims each, independent of what is enabled."""
        if min_idle not in self._removable_cache:
            found = {}
            for tree in self.trees:
                verdict = classify_worktree(
                    tree, repo=self.fx.repo, main_head=self.fx.main_head, families=self.fx.families,
                    cwds={}, min_idle_hours=min_idle, now_epoch=self.NOW,
                )
                if verdict.removable and verdict.family is not None:
                    found[tree.path.resolve()] = verdict.family.name
            self._removable_cache[min_idle] = found
        return self._removable_cache[min_idle]

    def selected(self, enabled, min_idle=DEFAULT_MIN_IDLE_HOURS) -> set[Path]:
        return {
            path for path, family in self.removable(min_idle).items() if family in enabled
        }

    def configurations(self):
        names = [family.name for family in self.fx.families]
        for bits in range(1 << len(names)):
            yield frozenset(n for i, n in enumerate(names) if bits >> i & 1)

    def test_the_fixture_actually_exercises_the_policy(self) -> None:
        """A property suite over a population that reaches nothing would pass vacuously."""
        self.assertEqual(len(self.trees), 16, "15 worktrees plus the primary checkout")
        widest = self.selected({"nightly", "docs-blast", "agent-session"})
        self.assertEqual(
            {p.name for p in widest}, {"n-stale", "r-stale", "b-stale", "a-stale", "ab-stale"}
        )
        self.assertEqual(self.selected({"nightly"}), self.selected(["nightly"]))

    def test_no_configuration_ever_reaches_a_protected_branch(self) -> None:
        for enabled in self.configurations():
            self.assertEqual(
                self.selected(enabled) & self.protected, set(), f"enabled={sorted(enabled)}"
            )

    def test_enabling_a_family_only_ever_adds(self) -> None:
        """--family is documented as additive; a widening flag that narrows would be a trap."""
        for enabled in self.configurations():
            base = self.selected(enabled)
            for family in self.fx.families:
                wider = self.selected(enabled | {family.name})
                self.assertTrue(
                    base <= wider,
                    f"enabling {family.name} removed {sorted(base - wider)} from {sorted(enabled)}",
                )

    def test_every_selection_is_clean_merged_idle_and_claimed(self) -> None:
        for enabled in self.configurations():
            for path in self.selected(enabled):
                tree = next(t for t in self.trees if t.path.resolve() == path)
                self.assertEqual(
                    self.fx.git("status", "--porcelain", cwd=path).stdout.strip(), "", f"{path} dirty"
                )
                self.assertEqual(
                    subprocess.run(
                        ["git", "-C", str(self.fx.repo), "merge-base", "--is-ancestor",
                         tree.head, self.fx.main_head], capture_output=True,
                    ).returncode, 0, f"{path} unmerged",
                )
                idle = branch_idle_hours(self.fx.repo, tree.branch, self.NOW)
                self.assertGreaterEqual(idle, DEFAULT_MIN_IDLE_HOURS, f"{path} not idle")
                family = family_for(path, tree.branch, self.fx.families)
                self.assertIn(family.name, enabled, f"{path} claimed by nothing enabled")

    def test_report_and_selection_agree_in_every_configuration(self) -> None:
        for enabled in self.configurations():
            reported = {row.path for row in self.rows(enabled) if row.reclaimable}
            self.assertEqual(reported, self.selected(enabled), f"enabled={sorted(enabled)}")

    def test_an_offer_is_exactly_what_enabling_that_family_would_add(self) -> None:
        for enabled in self.configurations():
            offers: dict[str, set[Path]] = {}
            for row in self.rows(enabled):
                if row.offered_by is not None:
                    offers.setdefault(row.offered_by, set()).add(row.path)
            for family in self.fx.families:
                if family.name in enabled:
                    self.assertNotIn(family.name, offers, "an enabled family is not an offer")
                    continue
                added = self.selected(enabled | {family.name}) - self.selected(enabled)
                self.assertEqual(
                    offers.get(family.name, set()), added,
                    f"offer for {family.name} misstates what enabling it adds, from {sorted(enabled)}",
                )

    def test_raising_the_idle_floor_only_ever_removes(self) -> None:
        enabled = {"nightly", "docs-blast", "agent-session"}
        previous = self.selected(enabled, min_idle=0.0)
        self.assertTrue(previous, "a zero floor should select the fresh worktrees too")
        for floor in (1.0, 12.0, 1000.0, 20000.0):
            current = self.selected(enabled, min_idle=floor)
            self.assertTrue(current <= previous, f"floor {floor} added {sorted(current - previous)}")
            previous = current
        self.assertEqual(previous, set(), "a floor above every branch's age must select nothing")

    def test_a_zero_floor_still_refuses_dirt_unmerged_work_and_protection(self) -> None:
        selected = self.selected({"nightly", "docs-blast", "agent-session"}, min_idle=0.0)
        names = {p.name for p in selected}
        self.assertIn("n-fresh", names, "only the idle guard should have been holding this back")
        for refused in ("n-dirty", "a-dirty", "n-ahead", "a-ahead", "journal", "cijournal", "human"):
            self.assertNotIn(refused, names, refused)


class UnchangedBehaviourTests(unittest.TestCase):
    def test_porcelain_parser_keeps_branch_identity(self) -> None:
        trees = parse_worktrees(
            "worktree /repo\nHEAD abc123\nbranch refs/heads/main\n\n"
            "worktree /trees/nightly\nHEAD def456\nbranch refs/heads/nightly/2026-08-01/example\n"
        )
        self.assertEqual(trees[1].path, Path("/trees/nightly"))
        self.assertEqual(trees[1].branch, "nightly/2026-08-01/example")

    def test_completed_mode_is_documented_as_branch_preserving(self) -> None:
        source = TOOL.read_text()
        self.assertIn("--completed", source)
        self.assertIn("branches preserved", source)
        self.assertIn("if not completed:", source)

    def test_the_module_docstring_documents_the_policy_it_enforces(self) -> None:
        """This is a policy about deleting the human's data; --help has to state it."""
        doc = reaper.__doc__ or ""
        for family in retention_families(Path("/base"), Path("/agent")):
            self.assertIn(family.name, doc, f"{family.name} is enforced but undocumented")
        self.assertIn("--explain-policy", doc)
        self.assertIn("IDLE", doc.upper())

    def test_live_cwd_parser_and_nested_path_detection(self) -> None:
        cwds = parse_lsof_cwds("p12\nn/trees/one\np34\nn/trees/two/build\n")
        self.assertEqual(pids_inside(Path("/trees/one"), cwds), {12})
        self.assertEqual(pids_inside(Path("/trees/two"), cwds), {34})
        self.assertEqual(pids_inside(Path("/trees/elsewhere"), cwds), set())


class FinishInterruptedRemovalTests(unittest.TestCase):
    """[finish_interrupted_removal]: winning the Finder race git loses, and refusing everything else.

    Measured 2026-09-28: Finder recreated ``.DS_Store`` while ``git worktree remove`` emptied the
    tree, so git stopped part-way after unregistering six of seven checkouts. The fake remover here
    plays Finder: it deletes the tree, then writes a ``.DS_Store`` back for its first few calls.
    """

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        tmp = Path(self._tmp.name).resolve()
        self.repo = tmp / "repo"
        self.root = tmp / "repo-worktrees"
        self.repo.mkdir()
        self.root.mkdir()
        self.tree = self.root / "2026-09-28-1-left-half-behind"
        (self.tree / "build" / "classes").mkdir(parents=True)
        (self.tree / ".git").write_text("gitdir: /repo/.git/worktrees/2026-09-28-1-left-half-behind\n")
        (self.tree / "build" / "classes" / "A.class").write_bytes(b"x" * 64)
        (self.tree / "build" / ".DS_Store").write_bytes(b"finder")

    def finder_that_writes_back(self, times: int):
        calls = []

        def remove(path, ignore_errors=False):
            calls.append(path)
            shutil.rmtree(path, ignore_errors=ignore_errors)
            if len(calls) <= times:
                (path / "build").mkdir(parents=True, exist_ok=True)
                (path / "build" / ".DS_Store").write_bytes(b"finder again")
        return remove, calls

    def finish(self, **kwargs):
        options = dict(roots=[self.root], repo=self.repo, cwds={}, sleep=lambda _: None)
        options.update(kwargs)
        return finish_interrupted_removal(self.tree, **options)

    def test_it_keeps_going_while_finder_writes_back_and_then_the_tree_is_gone(self) -> None:
        remove, calls = self.finder_that_writes_back(2)
        done, how = self.finish(remove=remove)
        self.assertTrue(done, how)
        self.assertFalse(self.tree.exists())
        self.assertEqual(3, len(calls))
        self.assertIn("3 attempt(s)", how)

    def test_it_gives_up_and_leaves_the_orphan_to_be_reported_when_finder_never_stops(self) -> None:
        remove, calls = self.finder_that_writes_back(100)
        done, how = self.finish(remove=remove, attempts=3)
        self.assertFalse(done)
        self.assertTrue(self.tree.exists(), "what is left is for the ORPHAN report, not silently kept going")
        self.assertEqual(3, len(calls))
        self.assertIn("still not empty after 3 attempts", how)

    def test_a_tree_whose_git_is_a_directory_is_a_repository_and_is_never_touched(self) -> None:
        (self.tree / ".git").unlink()
        (self.tree / ".git").mkdir()
        remove, calls = self.finder_that_writes_back(0)
        done, how = self.finish(remove=remove)
        self.assertFalse(done)
        self.assertEqual([], calls)
        self.assertTrue((self.tree / "build" / "classes" / "A.class").exists())
        self.assertIn("repository of its own", how)

    def test_a_tree_whose_gitfile_git_already_deleted_is_still_finished(self) -> None:
        (self.tree / ".git").unlink()
        done, how = self.finish()
        self.assertTrue(done, how)

    def test_a_path_not_directly_under_a_root_is_refused(self) -> None:
        remove, calls = self.finder_that_writes_back(0)
        done, how = self.finish(roots=[self.repo], remove=remove)
        self.assertFalse(done)
        self.assertEqual([], calls)
        self.assertIn("not directly under a worktree root", how)

    def test_the_repository_itself_is_refused_even_if_it_sits_under_a_root(self) -> None:
        remove, calls = self.finder_that_writes_back(0)
        done, how = finish_interrupted_removal(
            self.tree, roots=[self.root], repo=self.tree, cwds={}, remove=remove, sleep=lambda _: None,
        )
        self.assertFalse(done)
        self.assertEqual([], calls)

    def test_a_live_cwd_inside_the_tree_is_refused(self) -> None:
        remove, calls = self.finder_that_writes_back(0)
        done, how = self.finish(cwds={self.tree / "build": {4242}}, remove=remove)
        self.assertFalse(done)
        self.assertEqual([], calls)
        self.assertIn("4242", how)


class FindOrphansTests(unittest.TestCase):
    """``~/.claude-worktrees`` is shared by every repository the app opens."""

    def setUp(self) -> None:
        self.scratch = Path(tempfile.mkdtemp(prefix="reaper-orphans-")).resolve()
        self.addCleanup(shutil.rmtree, self.scratch, True)
        self.root = self.scratch / "claude-worktrees"
        self.ours = self.scratch / "field4" / ".git"
        (self.ours / "worktrees").mkdir(parents=True)

    def worktree_shaped(self, name: str, gitdir: Path) -> Path:
        path = self.root / name
        path.mkdir(parents=True)
        (path / ".git").write_text(f"gitdir: {gitdir}\n")
        return path

    def test_only_a_gitfile_pointing_into_this_repository_is_an_orphan(self) -> None:
        ours = self.worktree_shaped("ours", self.ours / "worktrees" / "ours")
        self.worktree_shaped("theirs", self.scratch / "other-repo" / ".git" / "worktrees" / "theirs")
        (self.root / "plain-folder").mkdir()
        self.assertEqual([ours], reaper.find_orphans([self.root], set(), self.ours))

    def test_without_a_repository_every_gitfile_counts_as_before(self) -> None:
        self.worktree_shaped("ours", self.ours / "worktrees" / "ours")
        self.worktree_shaped("theirs", self.scratch / "other-repo" / ".git" / "worktrees" / "theirs")
        self.assertEqual(2, len(reaper.find_orphans([self.root], set())))

    def test_a_registered_worktree_is_not_an_orphan(self) -> None:
        ours = self.worktree_shaped("ours", self.ours / "worktrees" / "ours")
        self.assertEqual([], reaper.find_orphans([self.root], {ours}, self.ours))



class SiblingAreaTests(unittest.TestCase):
    """Checkouts beside the repository: ``~/field4-<slug>`` and ``~/field4-<group>/<slug>``.

    Measured 2026-12-19: 44 of them held 56 GiB of private bytes, all made by interactive sessions
    with ``worktree_seed.py add ... ../field4-<slug>``, and no root reached them.
    """

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.home = Path(self._tmp.name).resolve()
        self.fx = RepoFixture(self.home)
        self.area = reaper.sibling_area(self.fx.repo, self.fx.base)
        self.fx.families = retention_families(
            self.fx.base.resolve(), self.fx.agent.resolve(), siblings=self.area,
        )
        self.now = 1800000000.0

    def test_the_area_is_named_by_prefix_and_leaves_other_roots_alone(self) -> None:
        home = self.home
        self.assertTrue(self.area.contains(home / "repo-nest-list"))
        self.assertTrue(self.area.contains(home / "repo-wt" / "creature-marathon"))
        self.assertFalse(self.area.contains(self.fx.repo))
        self.assertFalse(self.area.contains(home / "repository-x"))  # no dash: not a sibling
        self.assertFalse(self.area.contains(home / "elsewhere" / "repo-x"))
        self.assertFalse(self.area.contains(home / "repo-wt" / "a" / "b"))  # two levels down
        # <repo>-worktrees keeps its own families: a nightly tree there is still "nightly".
        self.assertFalse(self.area.contains(self.fx.base / "w"))
        self.assertEqual(family_for(self.fx.base / "w", "nightly/2026-08-01/x", self.fx.families).name, "nightly")
        self.assertEqual(family_for(self.fx.base / "w", "claude/x", self.fx.families).name, "any-merged")

    def test_a_sibling_gets_the_agent_root_families(self) -> None:
        families = self.fx.families
        beside = self.home / "repo-nest-list"
        self.assertEqual(family_for(beside, "claude/nest-list-view", families).name, "agent-session")
        self.assertEqual(family_for(beside, "docs/voice-1", families).name, "docs-blast")
        self.assertEqual(family_for(beside, "feat/close-all-output-areas", families).name, "any-merged")
        self.assertEqual(family_for(self.home / "repo-wt" / "x", None, families).name, "any-merged")
        self.assertIsNone(family_for(beside, "land/lander", families))
        # Without the argument nothing there is claimed, which is what every existing caller gets.
        self.assertIsNone(family_for(beside, "claude/nest-list-view", FAMILIES))

    def test_a_merged_idle_sibling_is_removable_and_its_dirty_twin_is_not(self) -> None:
        clean = self.fx.add_worktree(self.home, "repo-merged", "claude/merged", "2026-01-02T00:00:00+00:00")
        dirty = self.fx.add_worktree(self.home / "repo-wt", "dirty", "claude/dirty", "2026-01-02T00:00:00+00:00")
        (dirty / "a.txt").write_text("edited\n")
        verdict = self.fx.classify(clean, now=self.now)
        self.assertTrue(verdict.removable, verdict.text)
        self.assertEqual(verdict.family.name, "agent-session")
        self.assertEqual(self.fx.classify(dirty, now=self.now).reason, "dirty")

    def test_the_reports_list_sibling_checkouts_but_not_plain_folders_or_clones(self) -> None:
        one = self.fx.add_worktree(self.home, "repo-one", "claude/one", "2026-01-02T00:00:00+00:00")
        two = self.fx.add_worktree(self.home / "repo-wt", "two", "claude/two", "2026-01-02T00:00:00+00:00")
        nightly = self.fx.add_worktree(self.fx.base, "n", "nightly/2026-01-02/n", "2026-01-02T00:00:00+00:00")
        (self.home / "repo-archive" / "worklogs").mkdir(parents=True)
        (self.home / "repo-clone" / ".git").mkdir(parents=True)
        found = self.area.checkouts()
        self.assertEqual(sorted(found), sorted([one, two]))
        self.assertNotIn(nightly, found)
        rows = disk_rows(
            [], self.fx.trees(), self.fx.repo, self.fx.main_head, {}, self.fx.families,
            frozenset({"agent-session"}), DEFAULT_MIN_IDLE_HOURS, self.now, extra=found,
        )
        self.assertEqual({row.path for row in rows}, {one.resolve(), two.resolve()})
        self.assertTrue(all(row.reclaimable for row in rows))

    def test_an_unregistered_sibling_checkout_is_reported_as_an_orphan(self) -> None:
        gone = self.home / "repo-gone"
        gone.mkdir()
        (gone / ".git").write_text(f"gitdir: {self.fx.repo / '.git' / 'worktrees' / 'gone'}\n")
        self.assertEqual(
            [gone], reaper.find_orphans([], set(), self.fx.repo / ".git", self.area.checkouts()),
        )

    def test_a_half_removed_sibling_is_finished_but_the_repository_never_is(self) -> None:
        tree = self.home / "repo-half"
        (tree / "build").mkdir(parents=True)
        (tree / ".git").write_text("gitdir: /repo/.git/worktrees/half\n")
        done, how = finish_interrupted_removal(
            tree, roots=[], repo=self.fx.repo, cwds={}, siblings=self.area, sleep=lambda _: None,
        )
        self.assertTrue(done, how)
        self.assertFalse(tree.exists())
        done, how = finish_interrupted_removal(
            self.fx.repo, roots=[], repo=self.fx.repo, cwds={}, siblings=self.area, sleep=lambda _: None,
        )
        self.assertFalse(done)
        self.assertTrue(self.fx.repo.exists())

    def test_reaper_reaches_is_the_root_half_of_the_policy(self) -> None:
        repo = self.fx.repo
        for path in (self.home / "repo-worktrees" / "t", repo / ".claude/worktrees" / "t",
                     self.home / "repo-t", self.home / "repo-wt" / "t"):
            self.assertTrue(reaper.reaper_reaches(repo, path), path)
        for path in (repo, repo / "t", self.home / "t", self.home / "elsewhere" / "t",
                     self.home / "repo-wt" / "a" / "b"):
            self.assertFalse(reaper.reaper_reaches(repo, path), path)


if __name__ == "__main__":
    unittest.main()
