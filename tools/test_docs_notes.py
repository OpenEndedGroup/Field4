"""Tests for tools/docs_notes.py: anchoring notes to Markdown, tracking them through commits with
`git blame`, the queue's states, run journals, per-page partitioning, and the harness end to end
with a scripted stand-in for the agent.

Every git test builds its own throwaway repository, so none of them reads or writes the human's
annotation store or this checkout's history.
"""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import textwrap
import time
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import mock

from tools import docs_notes as dn
from tools.git_isolation import scrub_process_env  # noqa: E402

# This module builds scratch git repositories; an inherited GIT_DIR would redirect them.
scrub_process_env()

REPO_ROOT = Path(__file__).resolve().parent.parent
PAGE = "https://openendedgroup.com/field4/guide/"

GUIDE = textwrap.dedent("""\
    # A guide

    Intro paragraph that says **hello** to the [reader](other.md).

    ## Setup

    Install the thing, then continue to the next step.

    ```kotlin
    val x = 1 // continue
    ```

    ## Usage

    Run `field.sh` and continue reading about *everything* else.
    """)


class TempRepo:
    def __init__(self) -> None:
        # One level down, so that worktrees the code under test puts beside the checkout (a pass's,
        # a handoff session's `handoffs-<batch>-<minute>`) land in this test's own directory rather
        # than the shared system temp dir, where two runs in the same minute collided (the lander's
        # and an agent's, 2026-11-24).
        self._dir = TemporaryDirectory()
        self.root = Path(self._dir.name) / "repo"
        self.root.mkdir()
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.email", "t@example.com")
        self.git("config", "user.name", "Test")
        self.git("config", "commit.gpgsign", "false")

    def git(self, *args: str) -> str:
        return subprocess.run(["git", *args], cwd=self.root, check=True, capture_output=True, text=True).stdout

    def write(self, rel: str, text: str) -> None:
        path = self.root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    def commit(self, message: str = "c") -> str:
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message)
        return self.git("rev-parse", "HEAD").strip()

    def close(self) -> None:
        self._dir.cleanup()


def note(exact: str, **anchor: str) -> dict:
    return dn.normalize_note({"id": "n-" + re.sub(r"\W+", "-", exact)[:20], "pageUrl": PAGE, "note": "fix this",
                              "anchor": {"exact": exact, **anchor}, "createdAtEpochMs": 1})


class ProjectionTest(unittest.TestCase):
    def test_rendered_text_is_found_through_markup(self) -> None:
        match = dn.locate_quote(dn.project_markdown(GUIDE), "says hello to the reader")
        self.assertIsNotNone(match)
        self.assertEqual((match.start_line, match.end_line), (3, 3))
        self.assertEqual(match.method, "exact")

    def test_inline_code_and_emphasis_are_transparent(self) -> None:
        match = dn.locate_quote(dn.project_markdown(GUIDE), "Run field.sh and continue reading about everything else.")
        self.assertEqual(match.start_line, 15)

    def test_context_picks_between_repeated_words(self) -> None:
        projection = dn.project_markdown(GUIDE)
        first = dn.locate_quote(projection, "continue", prefix="Install the thing, then ", suffix=" to the next step")
        last = dn.locate_quote(projection, "continue", prefix="Run field.sh and ", suffix=" reading about")
        code = dn.locate_quote(projection, "continue", prefix="val x = 1 // ", suffix="")
        self.assertEqual(first.start_line, 7)
        self.assertEqual(last.start_line, 15)
        self.assertEqual(code.start_line, 10)

    def test_heading_breaks_a_tie_when_there_is_no_context(self) -> None:
        match = dn.locate_quote(dn.project_markdown(GUIDE), "continue", heading="Usage")
        self.assertEqual(match.start_line, 15)

    def test_a_reworded_sentence_is_found_fuzzily(self) -> None:
        match = dn.locate_quote(dn.project_markdown(GUIDE), "Install the thing and then continue on to the next step.")
        self.assertIsNotNone(match)
        self.assertEqual(match.method, "fuzzy")
        self.assertEqual(match.start_line, 7)

    def test_unrelated_text_is_not_found(self) -> None:
        self.assertIsNone(dn.locate_quote(dn.project_markdown(GUIDE), "quantum chromodynamics of teapots"))

    def test_kdoc_comment_markers_are_stripped(self) -> None:
        kotlin = "/**\n * Draws a line between\n * two points, `a` and `b`.\n */\nfun line() {}\n"
        match = dn.locate_quote(dn.project_markdown(kotlin, kotlin=True), "Draws a line between two points, a and b.")
        self.assertEqual((match.start_line, match.end_line), (2, 3))


class PageResolutionTest(unittest.TestCase):
    def test_url_shapes(self) -> None:
        self.assertEqual(dn.page_relative_candidates("https://openendedgroup.com/field4/index.html")[0], "index.md")
        self.assertEqual(dn.page_relative_candidates("https://openendedgroup.com/field4/")[0], "index.md")
        self.assertEqual(dn.page_relative_candidates("https://openendedgroup.com/field4/a/b/")[0], "a/b.md")
        self.assertEqual(dn.page_relative_candidates("https://openendedgroup.com/field4/a/b/index.html")[0], "a/b.md")
        self.assertEqual(dn.page_relative_candidates("https://example.com/x"), [])

    def test_page_url_for_round_trips(self) -> None:
        git = dn.Git(REPO_ROOT)
        self.assertEqual(dn.page_url_for("public/docs/index.md", git), "https://openendedgroup.com/field4/index.html")
        self.assertEqual(dn.page_url_for("guide.md", git), PAGE)

    def test_generated_pages_are_recognised(self) -> None:
        repo = TempRepo()
        try:
            repo.write("public/docs/reference/x.md", "<!-- DO NOT EDIT — generated by afield.tools.docs.Gen from KDoc in src. -->\n"
                                                     "<!-- Regenerate: ./gradlew gen -->\n# X\n")
            repo.write("src/jvmMain/kotlin/afield/Foo.kt", "package afield\n")
            git = dn.Git(repo.root)
            page = dn.resolve_page_source("https://openendedgroup.com/field4/reference/x/", git)
            self.assertEqual(page.kind, "generated")
            self.assertEqual(page.generated["regenerate"], "./gradlew gen")
            source_page = dn.resolve_page_source("https://openendedgroup.com/field4/reference/source/jvmMain/afield/Foo/", git)
            self.assertEqual(source_page.path, "src/jvmMain/kotlin/afield/Foo.kt")
        finally:
            repo.close()


class ForwardTrackingTest(unittest.TestCase):
    def setUp(self) -> None:
        self.repo = TempRepo()
        self.repo.write("public/docs/guide.md", GUIDE)
        self.first = self.repo.commit("first")
        self.git = dn.Git(self.repo.root)

    def tearDown(self) -> None:
        self.repo.close()

    def fresh(self) -> dn.Git:
        return dn.Git(self.repo.root)  # caches are per-instance; a new commit needs a new one

    def test_lines_follow_edits_elsewhere_in_the_file(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        self.assertEqual(item["source"]["status"], "anchored")
        self.assertEqual(item["source"]["startLine"], 7)
        self.assertTrue(item["source"]["origins"])

        # Three lines inserted above, a paragraph below rewritten: the anchored line is untouched.
        edited = GUIDE.replace("## Setup\n", "## Setup\n\nA new first paragraph.\nAnd another line.\n")
        edited = edited.replace("Run `field.sh`", "Launch `field.sh`")
        self.repo.write("public/docs/guide.md", edited)
        self.repo.commit("edit around")
        item["source"] = dn.sync_note(item, self.fresh())
        self.assertEqual(item["source"]["status"], "moved")
        self.assertEqual(item["source"]["startLine"], 10)
        self.assertIn("continue to the next step", item["source"]["excerpt"])

    def test_the_same_sentence_elsewhere_does_not_capture_the_note(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        # An identical sentence appears earlier. Text search would pick it; blame identity does not.
        edited = GUIDE.replace("# A guide\n", "# A guide\n\nInstall the thing, then continue to the next step.\n")
        self.repo.write("public/docs/guide.md", edited)
        self.repo.commit("duplicate")
        item["source"] = dn.sync_note(item, self.fresh())
        self.assertEqual(item["source"]["startLine"], 9)

    def test_uncommitted_edits_are_tracked_in_the_working_tree(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        self.repo.write("public/docs/guide.md", "Preamble.\n\n" + GUIDE)
        item["source"] = dn.sync_note(item, self.fresh())
        self.assertEqual(item["source"]["startLine"], 9)

    def test_an_edited_line_is_reanchored_by_its_quote(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        self.repo.write("public/docs/guide.md", GUIDE.replace("then continue to the next step.",
                                                              "then continue to the following step."))
        self.repo.commit("reword")
        item["source"] = dn.sync_note(item, self.fresh())
        # The only anchored line changed, so blame loses it; the quote still reads, nearly.
        self.assertEqual(item["source"]["status"], "reanchored")
        self.assertEqual(item["source"]["startLine"], 7)
        self.assertIn("continue to the next step", item["source"]["previousExcerpt"])

    def test_a_rewritten_line_orphans_the_note_and_remembers_where_it_was(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        self.repo.write("public/docs/guide.md", GUIDE.replace("Install the thing, then continue to the next step.",
                                                              "Nothing about installation remains here."))
        self.repo.commit("rewrite")
        item["source"] = dn.sync_note(item, self.fresh())
        self.assertEqual(item["source"]["status"], "orphaned")
        self.assertEqual(item["source"]["lastKnown"]["startLine"], 7)

    def test_a_note_is_matched_against_the_commit_it_was_read_at(self) -> None:
        # The human read the page at `first`; the sentence has since been reworded and moved.
        item = note("Install the thing, then continue to the next step.", sourceCommit=self.first)
        moved = GUIDE.replace("Install the thing, then continue to the next step.\n", "")
        moved = moved.replace("## Usage\n", "## Usage\n\nInstall the thing, then continue to the next step.\n")
        self.repo.write("public/docs/guide.md", "Preamble line.\n" + moved)
        self.repo.commit("move")
        source = dn.sync_note(item, self.fresh())
        # The moved copy is a new line (a new origin); the original is gone. Matching at
        # `first` finds line 7 there, and blame at HEAD reports it did not survive — unless git
        # detected the move (-M), in which case it is found at its new position.
        self.assertIn(source["status"], ("orphaned", "anchored", "edited"))
        self.assertEqual(source["firstAnchoredAt"], self.first)
        if source["status"] != "orphaned":
            self.assertIn("continue to the next step", source["excerpt"])

    def test_a_selection_in_the_site_header_is_not_pinned_on_the_body(self) -> None:
        # Found by the first real agent run: a note on the header's "Field" landed on the first
        # "Field" in the page, because the old panel measured context in document.body.innerText.
        legacy = note("guide", prefix="Skip to content\nOpenEndedGroup | A ", suffix="\nIntro")
        source = dn.sync_note(legacy, self.git)
        self.assertEqual(source["status"], "unanchored")
        self.assertIn("header", source["reason"])
        flagged = note("Intro paragraph that says", region="chrome")
        self.assertEqual(dn.sync_note(flagged, self.git)["status"], "unanchored")

    def test_a_short_quote_whose_context_disagrees_is_refused(self) -> None:
        item = note("continue", prefix="something the source never says ", suffix=" nor this either")
        source = dn.sync_note(item, self.git)
        self.assertEqual(source["status"], "unanchored")
        self.assertIn("short quote", source["reason"])

    def test_a_renamed_page_is_followed(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        self.repo.git("mv", "public/docs/guide.md", "public/docs/handbook.md")
        self.repo.commit("rename")
        item["source"] = dn.sync_note(item, self.fresh())
        self.assertEqual(item["source"]["path"], "public/docs/handbook.md")
        self.assertEqual(item["source"]["startLine"], 7)

    def test_history_records_where_the_note_has_been(self) -> None:
        item = note("Install the thing, then continue to the next step.")
        item["source"] = dn.sync_note(item, self.git)
        self.repo.write("public/docs/guide.md", "x\n" + GUIDE)
        self.repo.commit("shift")
        item["source"] = dn.sync_note(item, self.fresh())
        self.assertEqual(item["source"]["history"][-1]["startLine"], 7)


class QueueStateTest(unittest.TestCase):
    def test_states(self) -> None:
        item = dn.normalize_note({"id": "a", "pageUrl": PAGE, "note": "x"})
        self.assertEqual(dn.note_state(item), "open")
        dn.add_entry(item, "question", "which?", "agent:claude")
        self.assertEqual(dn.note_state(item), "question")
        self.assertFalse(dn.in_queue(item))
        dn.add_entry(item, "reply", "this one", "human")
        self.assertEqual(dn.note_state(item), "open")
        dn.apply_op([item], {"op": "resolve", "id": "a", "text": "done", "memory": "keep in mind"})
        self.assertEqual(dn.note_state(item), "resolved")
        self.assertEqual([e["kind"] for e in item["thread"]][-2:], ["resolution", "memory"])
        dn.apply_op([item], {"op": "reopen", "id": "a", "text": ""})
        self.assertTrue(dn.in_queue(item))
        self.assertEqual(dn.note_state(dn.normalize_note({"kind": "memory", "pageUrl": PAGE, "note": "m"})), "memory")

    def test_tag_filter(self) -> None:
        item = dn.normalize_note({"id": "a", "pageUrl": PAGE, "note": "x", "tags": ["voice"]})
        self.assertTrue(dn.in_queue(item, ["@voice"]))
        self.assertFalse(dn.in_queue(item, ["accuracy"]))


class StoreAndJournalTest(unittest.TestCase):
    def setUp(self) -> None:
        self._dir = TemporaryDirectory()
        self.path = Path(self._dir.name) / "store.json"
        self.path.write_text(json.dumps({"version": 1, "annotations": [
            {"id": "aaaa1111", "pageUrl": PAGE, "note": "one", "futureField": 7},
            {"id": "bbbb2222", "pageUrl": PAGE, "note": "two"}]}))
        self.store = dn.Store(self.path)

    def tearDown(self) -> None:
        self._dir.cleanup()

    def test_unknown_fields_survive_a_write(self) -> None:
        self.store.mutate(lambda notes: dn.apply_op(notes, {"op": "comment", "id": "aaaa", "text": "hi"}))
        saved = json.loads(self.path.read_text())["annotations"][0]
        self.assertEqual(saved["futureField"], 7)
        self.assertEqual(saved["thread"][0]["text"], "hi")

    def test_journal_mode_writes_the_journal_not_the_store(self) -> None:
        journal = Path(self._dir.name) / "j.jsonl"
        env = {dn.JOURNAL_ENV: str(journal), dn.PARTITION_ENV: "aaaa1111", dn.AUTHOR_ENV: "agent:test"}
        with mock.patch.dict(os.environ, env):
            dn.record(self.store, {"op": "resolve", "id": "aaaa", "text": "fixed"})
            with self.assertRaises(SystemExit):
                dn.record(self.store, {"op": "resolve", "id": "bbbb2222", "text": "not mine"})
        ops = dn.read_journal(journal)
        self.assertEqual(len(ops), 1)
        self.assertEqual(ops[0]["id"], "aaaa1111")  # the prefix was expanded
        self.assertEqual(ops[0]["author"], "agent:test")
        self.assertNotIn("resolvedAtEpochMs", json.loads(self.path.read_text())["annotations"][0])

    def test_store_path_resolution(self) -> None:
        home, cwd = Path("/h"), Path("/w")
        self.assertEqual(dn.resolve_store_path(environ={}, home=home, cwd=cwd), Path("/h/.afield/docs-annotations.json"))
        self.assertEqual(dn.resolve_store_path(environ={dn.STORE_ENV: "x/s.json"}, home=home, cwd=cwd), Path("/w/x/s.json"))
        self.assertEqual(dn.resolve_store_path("/abs.json", environ={dn.STORE_ENV: "x"}, home=home, cwd=cwd), Path("/abs.json"))


class PartitionTest(unittest.TestCase):
    def test_pages_that_share_a_file_are_one_partition(self) -> None:
        def n(i: str, page: str, path: str) -> dict:
            return {"id": i, "pageUrl": page, "source": {"page": page, "path": path, "startLine": 1}}
        notes = [n("1", "reference/a.md", "src/A.kt"), n("2", "reference/b.md", "src/A.kt"),
                 n("3", "guide.md", "public/docs/guide.md"), n("4", "guide.md", "public/docs/guide.md"),
                 n("5", "other.md", "public/docs/other.md")]
        partitions = dn.partition_notes(notes)
        self.assertEqual(sorted(len(p.notes) for p in partitions), [1, 2, 2])
        merged = next(p for p in partitions if "src/A.kt" in p.files)
        self.assertEqual(merged.pages, ["reference/a.md", "reference/b.md"])
        self.assertEqual(len({p.slug for p in partitions}), 3)


FAKE_AGENT = textwrap.dedent("""\
    import re, subprocess, sys
    prompt = open(sys.argv[1], encoding="utf-8").read()
    cli = re.search(r"^  (.+?) resolve <note-id>", prompt, re.M).group(1)
    owned = re.findall(r"^  - (\\S+)$", prompt, re.M)
    blocks = re.findall(r"^### note (\\S+)(.*?)(?=^### note |^## Memories)", prompt, re.M | re.S)
    path = owned[0]
    text = open(path, encoding="utf-8").read().replace("continue to the next step", "go on to the next step")
    open(path, "w", encoding="utf-8").write(text)
    draft_dir = re.search(r"Write tool under (\\S+)/ ", prompt).group(1)
    for note_id, body in blocks:
        if "A second page" in body:
            import os
            os.makedirs(draft_dir, exist_ok=True)
            draft = os.path.join(draft_dir, "merge.md")
            open(draft, "w", encoding="utf-8").write("## Proposal\\n\\nFold other.md into guide.md.\\n")
            subprocess.run(cli + f" handoff 'Merge other into guide' --scope crosscutting --blocking "
                           f"--note {note_id} --page guide.md --body-file {draft}", shell=True, check=True)
            continue
        if "hello" in body:
            subprocess.run(cli + f" question {note_id} 'which one did you mean?'", shell=True, check=True)
        else:
            subprocess.run(cli + f" resolve {note_id} 'reworded the step' --memory 'nothing pins this wording'",
                           shell=True, check=True)
    """)


class HarnessTest(unittest.TestCase):
    def test_revise_runs_per_page_applies_journals_and_commits(self) -> None:
        repo = TempRepo()
        try:
            repo.write("public/docs/guide.md", GUIDE)
            repo.write("public/docs/other.md", "# Other\n\nA second page with a sentence.\n")
            repo.write(".gitignore", ".field-backdoor/\n")
            repo.commit("docs")
            store_path = repo.root / "store.json"
            other = "https://openendedgroup.com/field4/other/"
            store_path.write_text(json.dumps({"version": 1, "annotations": [
                {"id": "11111111-a", "pageUrl": PAGE, "note": "reword", "anchor": {"exact": "then continue to the next step"}},
                {"id": "22222222-b", "pageUrl": PAGE, "note": "hmm", "anchor": {"exact": "says hello"}},
                {"id": "33333333-c", "pageUrl": other, "note": "fine?", "anchor": {"exact": "A second page"}}]}))
            agent = repo.root / "agent.py"
            agent.write_text(FAKE_AGENT)
            repo.git("add", "agent.py")
            repo.git("commit", "-q", "-m", "agent")
            code = dn.main(["--store", str(store_path), "--repo", str(repo.root), "revise", "--jobs", "2", "--commit",
                            "--agent-command", f"{sys.executable} {agent} {{prompt_file}}"])
            self.assertEqual(code, 0)
            notes = {n["id"]: n for n in json.loads(store_path.read_text())["annotations"]}
            first = notes["11111111-a"]
            self.assertIsNotNone(first.get("resolvedAtEpochMs"))
            resolution = next(e for e in first["thread"] if e["kind"] == "resolution")
            self.assertEqual(resolution["author"], "agent:custom")
            self.assertTrue(resolution.get("commit"))
            self.assertIn("public/docs/guide.md", resolution["changedFiles"])
            self.assertTrue(any(e["kind"] == "memory" for e in first["thread"]))
            self.assertEqual(dn.note_state(notes["22222222-b"]), "question")
            # The re-sync after committing moved the resolved note onto the new text.
            self.assertIn("go on to the next step", first["source"]["excerpt"])
            log = repo.git("log", "--format=%B", "-n", "5")
            self.assertIn("Docs-Note: 11111111-a", log)
            self.assertIn("docs: revise", log)
            # The other page was its own partition, and its agent filed a blocking handoff instead.
            handoff = next(n for n in notes.values() if n.get("kind") == "handoff")
            self.assertEqual(handoff["handoff"]["scope"], "crosscutting")
            self.assertTrue(handoff["handoff"]["blocking"])
            self.assertEqual(handoff["handoff"]["pages"], ["guide.md"])
            document = (repo.root / handoff["handoff"]["path"]).read_text()
            self.assertIn("Fold other.md into guide.md.", document)
            self.assertIn("A second page", document)  # the note and its quote travel with it
            self.assertEqual(dn.note_state(notes["33333333-c"]), "blocked", "a handed-off note waits on its handoff")
            self.assertIn(f"Docs-Handoff: {handoff['id']}", log)
            self.assertIn(handoff["handoff"]["path"], repo.git("show", "--name-only", "--format=", "HEAD"))
        finally:
            repo.close()


class HandoffTest(unittest.TestCase):
    def setUp(self) -> None:
        self.repo = TempRepo()
        self.repo.write("public/docs/guide.md", GUIDE)
        self.repo.commit("docs")
        self.store_path = self.repo.root / "store.json"
        self.store_path.write_text(json.dumps({"version": 1, "annotations": [
            {"id": "aaaa0001", "pageUrl": PAGE, "note": "this page should merge into another",
             "anchor": {"exact": "says hello to the reader"}},
            {"id": "bbbb0002", "pageUrl": PAGE, "note": "typo", "anchor": {"exact": "Install the thing"}}]}))
        self.body = self.repo.root / "body.md"
        self.body.write_text("# An agent's own title\n\nWhy: the two pages say the same thing.\n")

    def tearDown(self) -> None:
        self.repo.close()

    def cli(self, *args: str) -> int:
        return dn.main(["--store", str(self.store_path), "--repo", str(self.repo.root), *args])

    def notes(self) -> dict:
        return {n["id"]: n for n in json.loads(self.store_path.read_text())["annotations"]}

    def test_a_blocking_handoff_holds_the_page_until_it_is_closed(self) -> None:
        self.cli("sync")
        self.assertEqual(self.cli("handoff", "Merge guide into the tour", "--scope", "crosscutting", "--blocking",
                                  "--note", "aaaa", "--body-file", str(self.body)), 0)
        notes = self.notes()
        handoff = next(n for n in notes.values() if n["kind"] == "handoff")
        self.assertTrue((self.repo.root / handoff["handoff"]["path"]).is_file())
        self.assertTrue(handoff["handoff"]["path"].startswith("dev_docs/handoffs/"))
        document = (self.repo.root / handoff["handoff"]["path"]).read_text()
        self.assertEqual(document.count("\n# "), 0, "one title, the header's")
        self.assertTrue(document.startswith("# Merge guide into the tour\n"))
        self.assertIn("Why: the two pages say the same thing.", document)
        self.assertEqual(dn.note_state(notes["bbbb0002"]), "blocked", "the page's other notes wait too")
        self.assertEqual(dn.blocked_by(notes["bbbb0002"]), handoff["id"])
        self.assertFalse(dn.in_queue(notes["bbbb0002"]))

        # A note written after the handoff was filed also waits.
        data = json.loads(self.store_path.read_text())
        data["annotations"].append({"id": "cccc0003", "pageUrl": PAGE, "note": "later", "anchor": {"exact": "Run"}})
        self.store_path.write_text(json.dumps(data))
        with mock.patch("builtins.print") as printed:
            self.cli("revise", "--dry-run")
        output = "\n".join(" ".join(map(str, c.args)) for c in printed.call_args_list)
        self.assertIn("wait on blocking handoffs", output)
        self.assertIn("Nothing in the queue", output)

        self.assertEqual(self.cli("handoff-close", handoff["id"][:8], "merged in 1234abc"), 0)
        notes = self.notes()
        self.assertEqual(notes[handoff["id"]]["handoff"]["state"], "done")
        self.assertEqual(dn.note_state(notes["bbbb0002"]), "open")

    def test_a_non_blocking_handoff_leaves_the_page_in_the_queue(self) -> None:
        self.cli("handoff", "Add a helper for this", "--note", "aaaa0001", "--body-file", str(self.body))
        notes = self.notes()
        self.assertEqual(dn.note_state(notes["bbbb0002"]), "open", "the rest of the page carries on")
        self.assertEqual(dn.note_state(notes["aaaa0001"]), "blocked", "the handed-off note waits on its handoff")
        self.assertEqual([e["kind"] for e in notes["aaaa0001"]["thread"]][-2:], ["handoff", "blocked"])

    def test_a_note_can_wait_on_a_handoff_filed_from_another_note(self) -> None:
        # A note that asks for what an existing handoff delivers used to stay open, so every drain
        # gave it to an agent that could only leave a memory (function_conversation.md, 2026-10-31).
        self.cli("handoff", "Add a helper for this", "--note", "aaaa0001", "--body-file", str(self.body))
        handoff = next(n for n in self.notes().values() if n["kind"] == "handoff")
        self.assertEqual(self.cli("wait", "bbbb0002", handoff["id"][:8], "rewrite once the helper exists"), 0)
        notes = self.notes()
        self.assertEqual(dn.blocked_by(notes["bbbb0002"]), handoff["id"])
        self.assertIn("bbbb0002", notes[handoff["id"]]["handoff"]["fromNotes"])
        self.cli("handoff-close", handoff["id"][:8], "added")
        self.assertEqual(dn.note_state(self.notes()["bbbb0002"]), "open", "it comes back when the handoff closes")

    def test_a_deleted_handoff_releases_what_it_held(self) -> None:
        self.cli("handoff", "Big thing", "--blocking", "--note", "aaaa0001", "--body-file", str(self.body))
        data = json.loads(self.store_path.read_text())
        data["annotations"] = [n for n in data["annotations"] if n.get("kind") != "handoff"]
        self.store_path.write_text(json.dumps(data))
        store = dn.Store(self.store_path)
        self.assertEqual(store.mutate(dn.release_stale_blocks), 2)
        self.assertTrue(all(dn.note_state(n) == "open" for n in self.notes().values()))

    def test_inside_a_run_a_handoff_may_only_name_the_partitions_notes(self) -> None:
        journal = self.repo.root / "j.jsonl"
        env = {dn.JOURNAL_ENV: str(journal), dn.PARTITION_ENV: "aaaa0001", dn.PAGE_URL_ENV: PAGE}
        with mock.patch.dict(os.environ, env):
            with self.assertRaises(SystemExit):
                self.cli("handoff", "Not mine", "--note", "bbbb0002", "--body-file", str(self.body))
            self.cli("handoff", "Mine", "--note", "aaaa", "--body-file", str(self.body))
        ops = dn.read_journal(journal)
        self.assertEqual([op["notes"] for op in ops], [["aaaa0001"]])
        self.assertNotIn("handoff", {n.get("kind") for n in self.notes().values()}, "journaled, not applied")


SLEEPY_AGENT = textwrap.dedent("""\
    import sys, time
    time.sleep(float(sys.argv[2]))
    """)


class PassTest(unittest.TestCase):
    """The lifecycle /docs-pass.html drives, end to end in throwaway repositories."""

    def setUp(self) -> None:
        self.repo = TempRepo()
        self.repo.write("public/docs/guide.md", GUIDE)
        self.repo.write("public/docs/other.md", "# Other\n\nA second page with a sentence.\n")
        self.repo.write(".gitignore", ".field-backdoor/\nstore.json*\n__pycache__/\n")
        self.repo.write("agent.py", FAKE_AGENT)
        self.repo.write("sleepy.py", SLEEPY_AGENT)
        # The real queue's enqueue, so the pass talks to the same files the lander reads.
        for tool in ("land.py", "field_agent.py", "llms.py"):  # land.py imports field_agent, which reads llms
            self.repo.write(f"tools/{tool}", (Path(__file__).resolve().parent / tool).read_text())
        catalog = "src/commonMain/resources/llms_catalog.json"
        self.repo.write(catalog, (Path(__file__).resolve().parent.parent / catalog).read_text())
        self.repo.commit("docs")
        self.store_path = self.repo.root / "store.json"
        other = "https://openendedgroup.com/field4/other/"
        self.store_path.write_text(json.dumps({"version": 1, "annotations": [
            {"id": "11111111-a", "pageUrl": PAGE, "note": "reword", "anchor": {"exact": "then continue to the next step"}},
            {"id": "33333333-c", "pageUrl": other, "note": "fine?", "anchor": {"exact": "A second page"}}]}))
        self.worktree = self.repo.root.parent / "pass-wt"
        # `pass land` checks before it enqueues; never with the real precheck in a throwaway repo.
        guard = mock.patch.dict(os.environ, {dn.GUARD_ENV: f"{sys.executable} -c pass"})
        guard.start()
        self.addCleanup(guard.stop)

    def tearDown(self) -> None:
        subprocess.run(["rm", "-rf", str(self.worktree)], check=False)
        self.repo.close()

    def cli(self, *args: str) -> int:
        with mock.patch("builtins.print"):
            return dn.main(["--store", str(self.store_path), "--repo", str(self.repo.root), *args])

    def status(self) -> dict:
        return dn.pass_status(dn.Git(self.repo.root), dn.Store(self.store_path))

    def test_status_lists_waiting_questions_until_answered(self) -> None:
        self.assertEqual(self.cli("question", "11111111-a", "Which step is next?"), 0)
        self.assertEqual(self.cli("question", "33333333-c", "Keep the sentence?"), 0)
        self.assertEqual(self.cli("reply", "33333333-c", "keep it"), 0)
        questions = self.status()["questions"]
        self.assertEqual([q["id"] for q in questions], ["11111111-a"], "an answered question is not waiting")
        self.assertEqual(questions[0]["question"], "Which step is next?")
        self.assertEqual(questions[0]["quote"], "then continue to the next step")
        self.assertEqual(questions[0]["kind"], "note")
        self.assertEqual(self.cli("reply", "11111111-a", "the install step"), 0)
        self.assertEqual(self.status()["questions"], [])
        # Asking again after an answer makes it wait again: the latest question is the one shown.
        self.assertEqual(self.cli("question", "11111111-a", "And after that?"), 0)
        self.assertEqual([q["question"] for q in self.status()["questions"]], ["And after that?"])

    def test_create_revise_review_commit_land_finish(self) -> None:
        self.assertEqual(self.cli("pass", "create", "--path", str(self.worktree)), 0)
        self.assertTrue(self.worktree.is_dir())
        self.assertEqual(self.status()["worktree"]["ahead"], 0)
        with self.assertRaises(SystemExit):
            self.cli("pass", "create", "--path", str(self.worktree) + "-2")  # one pass at a time

        agent = f"{sys.executable} {self.worktree / 'agent.py'} {{prompt_file}}"
        self.assertEqual(self.cli("pass", "revise", "--jobs", "2", "--agent-command", agent), 0)
        self.assertEqual(self.repo.git("status", "--porcelain").strip(), "", "the primary checkout was not touched")
        status = self.status()
        paths = {f["path"]: f for f in status["worktree"]["changed"]}
        self.assertEqual(paths["public/docs/guide.md"]["status"], "modified")
        handoff_doc = next(p for p in paths if p.startswith("dev_docs/handoffs/"))
        self.assertEqual(paths[handoff_doc]["status"], "untracked")
        self.assertEqual(status["progress"]["state"], "finished")
        self.assertEqual({p["state"] for p in status["progress"]["partitions"]}, {"done"})
        self.assertEqual(len(status["pass"]["runs"]), 1)

        patch = dn.pass_diff(dn.Git(self.repo.root), "public/docs/guide.md")[0]["patch"]
        self.assertIn("+Install the thing, then go on to the next step.", patch)

        # Discarding the handoff document drops the handoff and releases the note it held.
        self.cli("pass", "discard", handoff_doc)
        notes = {n["id"]: n for n in json.loads(self.store_path.read_text())["annotations"]}
        self.assertEqual(dn.note_state(notes["33333333-c"]), "open")
        self.assertFalse((self.worktree / handoff_doc).exists())

        # main moves on while the pass is open; landing merges it in first.
        self.repo.write("public/docs/unrelated.md", "# Elsewhere\n")
        self.repo.commit("meanwhile on main")

        self.assertEqual(self.cli("pass", "commit"), 0)
        message = subprocess.run(["git", "log", "-1", "--format=%B"], cwd=self.worktree, capture_output=True, text=True).stdout
        self.assertIn("Docs-Note: 11111111-a", message)
        self.assertIn("reworded the step", message)
        # Landing enqueues and stops; nothing moves main until a lander takes the item.
        with mock.patch.object(dn, "ensure_lander", return_value=True) as lander:
            self.assertEqual(self.cli("pass", "land"), 0)
        lander.assert_called_once()
        queued = self.status()["worktree"]["landing"]
        self.assertEqual(queued["state"], "pending")
        self.assertNotIn("go on to the next step", (self.repo.root / "public/docs/guide.md").read_text())
        with self.assertRaises(SystemExit) as early:
            self.cli("pass", "finish")
        self.assertIn("queued for landing", str(early.exception))
        self.land_as_the_lander_would(queued["id"])
        self.assertEqual(self.status()["worktree"]["landing"]["state"], "landed")
        self.assertIn("go on to the next step", (self.repo.root / "public/docs/guide.md").read_text())
        self.assertTrue((self.repo.root / "public/docs/unrelated.md").is_file())
        self.assertTrue(self.status()["worktree"]["landed"])
        after = self.status()["worktree"]
        # main's own new file arrived through the landing merge; it is not the pass's change.
        self.assertEqual(after["changed"], [], "a landed pass has no changes of its own left")
        self.assertEqual(after["ahead"], 0)

        self.assertEqual(self.cli("pass", "finish"), 0)
        self.assertFalse(self.worktree.exists())
        self.assertIsNone(dn.load_pass(self.repo.root))

    def land_as_the_lander_would(self, item_id: str) -> None:
        """What tools/land.py run does with one item, minus regeneration and the guard."""
        queue = Path(self.repo.git("rev-parse", "--path-format=absolute", "--git-common-dir").strip()) / "field-land-queue"
        item = json.loads((queue / "pending" / f"{item_id}.json").read_text())
        self.repo.git("merge", "--no-ff", "-m", f"Land {item['branch']}", item["sha"])
        item.update(landed_as=self.repo.git("rev-parse", "HEAD").strip(), finished="now")
        (queue / "pending" / f"{item_id}.json").unlink()
        (queue / "landed" / f"{item_id}.json").write_text(json.dumps(item))

    def test_a_bounce_comes_back_with_its_reason(self) -> None:
        self.cli("pass", "create", "--path", str(self.worktree))
        (self.worktree / "public/docs/guide.md").write_text("# Guide\n\nchanged\n")
        subprocess.run(["git", "commit", "-qam", "edit"], cwd=self.worktree, check=True)
        with mock.patch.object(dn, "ensure_lander", return_value=True):
            self.cli("pass", "land")
        queue = Path(self.repo.git("rev-parse", "--path-format=absolute", "--git-common-dir").strip()) / "field-land-queue"
        pending = next((queue / "pending").glob("*.json"))
        item = json.loads(pending.read_text()) | {"reason": "ProseNumeralContractTest: logging.md says 970", "log": "/tmp/x.log"}
        pending.unlink()
        (queue / "bounced" / pending.name).write_text(json.dumps(item))
        landing = self.status()["worktree"]["landing"]
        self.assertEqual((landing["state"], landing["reason"]), ("bounced", "ProseNumeralContractTest: logging.md says 970"))
        with self.assertRaises(SystemExit) as refused:
            self.cli("pass", "finish")
        self.assertIn("bounced", str(refused.exception))

    def test_discarding_an_edit_reopens_what_it_resolved(self) -> None:
        self.cli("pass", "create", "--path", str(self.worktree))
        self.cli("pass", "revise", "--page", "guide.md", "--agent-command", f"{sys.executable} {self.worktree / 'agent.py'} {{prompt_file}}")
        self.cli("pass", "discard", "public/docs/guide.md")
        notes = {n["id"]: n for n in json.loads(self.store_path.read_text())["annotations"]}
        self.assertEqual(dn.note_state(notes["11111111-a"]), "open")
        self.assertIn("discarded", notes["11111111-a"]["thread"][-1]["text"])
        self.assertEqual(self.status()["worktree"]["changed"], [])

    def test_finish_refuses_an_unlanded_pass_unless_abandoned(self) -> None:
        self.cli("pass", "create", "--path", str(self.worktree))
        (self.worktree / "public/docs/guide.md").write_text("changed\n")
        with self.assertRaises(SystemExit):
            self.cli("pass", "finish")
        self.assertEqual(self.cli("pass", "finish", "--abandon"), 0)
        self.assertFalse(self.worktree.exists())

    def test_paths_outside_the_checkout_are_refused(self) -> None:
        self.cli("pass", "create", "--path", str(self.worktree))
        for bad in ("../x", "/etc/passwd", ""):
            with self.assertRaises(SystemExit):
                self.cli("pass", "discard", bad)

    def _revise_in_thread(self, seconds: float, control: "dn.RunControl") -> dict:
        self.cli("pass", "create", "--path", str(self.worktree))
        args = dn.build_parser().parse_args(["revise", "--jobs", "1", "--agent-command",
                                             f"{sys.executable} {self.worktree / 'sleepy.py'} {{prompt_file}} {seconds}"])
        outcome: dict = {}
        wt = dn.Git(self.worktree)

        def go() -> None:
            with mock.patch("builtins.print"):
                outcome["code"] = dn.revise(args, dn.Store(self.store_path), wt, control=control)

        import threading
        thread = threading.Thread(target=go)
        thread.start()
        outcome["thread"] = thread
        deadline = time.time() + 20
        while time.time() < deadline:
            progress = dn.latest_progress(self.worktree)
            if progress and any(p["state"] == "running" for p in progress["partitions"]):
                break
            time.sleep(0.05)
        return outcome

    def test_stop_after_current_pages_finishes_the_running_page_and_starts_no_more(self) -> None:
        control = dn.RunControl(dn.notes_state_dir(self.worktree) / "STOP")
        outcome = self._revise_in_thread(1.0, control)
        dn.pass_stop(self.repo.root, now=False)
        outcome["thread"].join(30)
        progress = dn.latest_progress(self.worktree)
        self.assertEqual(sorted(p["state"] for p in progress["partitions"]), ["done", "not started"])
        self.assertEqual(progress["state"], "stopped")
        self.assertEqual(outcome["code"], 3)
        self.assertFalse(control.stop_file.exists(), "the STOP request is consumed")

    def test_stop_now_terminates_the_agents_and_keeps_the_notes_open(self) -> None:
        control = dn.RunControl(dn.notes_state_dir(self.worktree) / "STOP")
        started = time.time()
        outcome = self._revise_in_thread(120.0, control)
        control.kill()
        outcome["thread"].join(30)
        self.assertLess(time.time() - started, 25, "a sleeping agent was terminated, not waited for")
        progress = dn.latest_progress(self.worktree)
        self.assertEqual(progress["state"], "killed")
        self.assertIn("interrupted", {p["state"] for p in progress["partitions"]})
        notes = json.loads(self.store_path.read_text())["annotations"]
        self.assertTrue(all(dn.note_state(n) == "open" for n in notes))
        stopped = [e for n in notes for e in n.get("thread", []) if e.get("kind") == "run"]
        self.assertTrue(any("stopped before recording an outcome" in e["text"] for e in stopped))


class GuardLoopTest(unittest.TestCase):
    """A guard failure goes back through the notes that made the edit (pass docs-pass/20261124-1903:
    two notes on presentation_studio.md fought ktfmt, and the lander's bounce on checkBoxCodeFormat
    left the human to hand-start a fixer with no link to them)."""

    def setUp(self) -> None:
        self.repo = TempRepo()
        self.repo.write("public/docs/guide.md", GUIDE)
        self.repo.write("public/docs/other.md", "# Other\n\nA second page with a sentence.\n")
        self.repo.write(".gitignore", ".field-backdoor/\nstore.json*\n__pycache__/\n")
        self.repo.write("agent.py", GUARDED_AGENT)
        self.repo.write("guard.py", FAKE_GUARD)
        for tool in ("land.py", "field_agent.py", "llms.py"):
            self.repo.write(f"tools/{tool}", (Path(__file__).resolve().parent / tool).read_text())
        catalog = "src/commonMain/resources/llms_catalog.json"
        self.repo.write(catalog, (Path(__file__).resolve().parent.parent / catalog).read_text())
        self.repo.commit("docs")
        self.store_path = self.repo.root / "store.json"
        self.store_path.write_text(json.dumps({"version": 1, "annotations": [
            {"id": "11111111-a", "pageUrl": PAGE, "note": "write }.present()", "anchor": {"exact": "then continue to the next step"}},
            {"id": "33333333-c", "pageUrl": "https://openendedgroup.com/field4/other/", "note": "fine?",
             "anchor": {"exact": "A second page"}}]}))
        self.worktree = self.repo.root.parent / "pass-wt"
        guard = mock.patch.dict(os.environ, {dn.GUARD_ENV: f"{sys.executable} {{root}}/guard.py"})
        guard.start()
        self.addCleanup(guard.stop)
        self.agent = f"{sys.executable} {self.worktree / 'agent.py'} {{prompt_file}}"

    def tearDown(self) -> None:
        subprocess.run(["rm", "-rf", str(self.worktree)], check=False)
        self.repo.close()

    def cli(self, *args: str) -> int:
        with mock.patch("builtins.print"):
            return dn.main(["--store", str(self.store_path), "--repo", str(self.repo.root), *args])

    def notes(self) -> dict:
        return {n["id"]: n for n in json.loads(self.store_path.read_text())["annotations"]}

    def status(self) -> dict:
        return dn.pass_status(dn.Git(self.repo.root), dn.Store(self.store_path))

    def queue(self) -> Path:
        return Path(self.repo.git("rev-parse", "--path-format=absolute", "--git-common-dir").strip()) / "field-land-queue"

    def drained_and_committed(self) -> None:
        self.assertEqual(self.cli("pass", "create", "--path", str(self.worktree)), 0)
        self.assertEqual(self.cli("pass", "revise", "--jobs", "2", "--agent-command", self.agent), 0)
        self.assertTrue(all(dn.is_resolved(n) for n in self.notes().values()))
        self.assertEqual(self.cli("pass", "commit"), 0)

    def test_failure_reopens_its_notes_a_redrain_hands_off_and_the_rest_lands(self) -> None:
        self.drained_and_committed()

        # 1. The check before landing fails on guide.md, and nothing is enqueued.
        with mock.patch.object(dn, "ensure_lander", return_value=True) as lander:
            self.assertEqual(self.cli("pass", "land"), 1)
        lander.assert_not_called()
        self.assertFalse(list((self.queue() / "pending").glob("*.json")) if (self.queue() / "pending").is_dir() else [])
        status = self.status()
        guard = status["pass"]["guard"]
        self.assertEqual((guard["state"], guard["source"], guard["files"]), ("failed", "precheck", ["public/docs/guide.md"]))
        self.assertEqual(guard["reopened"], ["11111111-a"])
        self.assertEqual([n["id"] for n in status["guardNotes"]], ["11111111-a"])

        # 2. Only the note whose edit changed guide.md is back, with the guard's words in its thread.
        notes = self.notes()
        self.assertEqual(dn.note_state(notes["11111111-a"]), "open")
        self.assertTrue(dn.is_resolved(notes["33333333-c"]), "other.md passed; its note stays resolved")
        comment = notes["11111111-a"]["thread"][-1]
        self.assertEqual((comment["kind"], comment["author"]), ("comment", dn.GUARD_AUTHOR))
        self.assertIn("would format public/docs/guide.md", comment["text"])
        self.assertEqual(comment["changedFiles"], ["public/docs/guide.md"])

        # 3. Revise again drains that page only, and its brief carries the output.
        self.assertEqual(self.cli("pass", "revise", "--reopened", "--agent-command", self.agent), 0)
        progress = dn.latest_progress(self.worktree)
        self.assertEqual([p["key"] for p in progress["partitions"]], ["public/docs/guide.md"])
        prompt = next((self.worktree / ".field-backdoor/docs-notes/runs" / progress["runId"]).glob("*.prompt.md")).read_text()
        self.assertIn("## A guard failed on this page's edit", prompt)
        self.assertIn("would format public/docs/guide.md", prompt)
        self.assertNotIn("33333333-c", prompt)

        # 4. Its agent handed the guard off: the page's change leaves the pass, the note waits.
        notes = self.notes()
        handoff = next(n for n in notes.values() if n.get("kind") == "handoff")
        self.assertEqual(handoff["handoff"]["batch"], "code")
        self.assertEqual(dn.note_state(notes["11111111-a"]), "blocked")
        self.assertEqual(dn.blocked_by(notes["11111111-a"]), handoff["id"])
        guard = dn.load_pass(self.repo.root)["guard"]
        self.assertEqual((guard["state"], guard["discarded"]), ("revised", ["public/docs/guide.md"]))
        self.assertEqual((self.worktree / "public/docs/guide.md").read_text(), GUIDE)

        # 5. The rest of the pass checks clean and is enqueued.
        self.assertEqual(self.cli("pass", "commit"), 0)
        with mock.patch.object(dn, "ensure_lander", return_value=True) as lander:
            self.assertEqual(self.cli("pass", "land"), 0)
        lander.assert_called_once()
        self.assertEqual(self.status()["worktree"]["landing"]["state"], "pending")
        self.assertEqual(dn.load_pass(self.repo.root)["guard"]["state"], "passed")
        changed = {f["path"] for f in self.status()["worktree"]["changed"]}
        self.assertIn("public/docs/other.md", changed)
        self.assertNotIn("public/docs/guide.md", changed)
        self.assertTrue(any(p.startswith("dev_docs/handoffs/") for p in changed), "the handoff document lands")

    def test_a_fixed_edit_resolves_again_and_stays_in_the_pass(self) -> None:
        self.drained_and_committed()
        self.assertEqual(self.cli("pass", "check"), 1)
        with mock.patch.dict(os.environ, {"GUARDED_AGENT_FIX": "1"}):
            self.assertEqual(self.cli("pass", "revise", "--reopened", "--agent-command", self.agent), 0)
        notes = self.notes()
        self.assertTrue(dn.is_resolved(notes["11111111-a"]))
        self.assertEqual(notes["11111111-a"]["resolution"], "kept the wording, fixed the shape")
        guard = dn.load_pass(self.repo.root)["guard"]
        self.assertEqual((guard["state"], guard.get("discarded")), ("revised", []))
        self.assertIn("go on", (self.worktree / "public/docs/guide.md").read_text())
        self.assertEqual(self.cli("pass", "commit"), 0)
        self.assertEqual(self.cli("pass", "check"), 0)

    def test_a_bounce_goes_back_to_its_notes_once(self) -> None:
        self.drained_and_committed()
        with mock.patch.dict(os.environ, {dn.GUARD_ENV: f"{sys.executable} -c pass"}), \
                mock.patch.object(dn, "ensure_lander", return_value=True):
            self.assertEqual(self.cli("pass", "land"), 0)
        pending = next((self.queue() / "pending").glob("*.json"))
        log = self.repo.root.parent / (self.repo.root.name + "-lander.log")
        self.addCleanup(lambda: log.unlink(missing_ok=True))
        log.write_text("> Task :checkBoxCodeFormat FAILED\nwould format /lander/wt/public/docs/guide.md\n")
        item = json.loads(pending.read_text()) | {"reason": "checkBoxCodeFormat failed", "log": str(log)}
        pending.unlink()
        (self.queue() / "bounced").mkdir(exist_ok=True)
        (self.queue() / "bounced" / pending.name).write_text(json.dumps(item))

        guard = self.status()["pass"]["guard"]
        self.assertEqual((guard["source"], guard["landId"], guard["reopened"]), ("lander", item["id"], ["11111111-a"]))
        self.assertEqual(guard["tasks"], ["checkBoxCodeFormat"])
        self.status()  # looking again takes nothing twice
        thread = self.notes()["11111111-a"]["thread"]
        self.assertEqual(sum(1 for e in thread if e.get("author") == dn.GUARD_AUTHOR and e["kind"] == "comment"), 1)
        self.assertIn("the lander bounced the pass", thread[-1]["text"])

    def test_paths_in_guard_output(self) -> None:
        output = textwrap.dedent("""\
            would format public/docs/guide.md
            e: file:///Users/x/wt/src/jvmMain/kotlin/afield/A.kt:12:5 unresolved reference
            public/docs/other.md.bak and public/docs/other.mdx are other files
            """)
        mine = ["public/docs/guide.md", "src/jvmMain/kotlin/afield/A.kt", "public/docs/other.md", "public/docs/tour.md"]
        self.assertEqual(dn.guard_files(output, mine), ["public/docs/guide.md", "src/jvmMain/kotlin/afield/A.kt"])
        excerpt = dn.guard_excerpt("noise\n" * 50 + "> Task :checkBoxCodeFormat FAILED\n", [])
        self.assertEqual(excerpt, "> Task :checkBoxCodeFormat FAILED")


# The stand-in agent for the guard loop: a first drain edits each page (guide.md in a shape the fake
# guard refuses) and resolves; a drain whose brief reports a guard failure hands it off with
# --batch code, or, with GUARDED_AGENT_FIX set, fixes the shape and resolves again.
GUARDED_AGENT = textwrap.dedent("""\
    import os, re, subprocess, sys
    prompt = open(sys.argv[1], encoding="utf-8").read()
    cli = re.search(r"^  (.+?) resolve <note-id>", prompt, re.M).group(1)
    path = re.findall(r"^  - (\\S+)$", prompt, re.M)[0]
    ids = re.findall(r"^### note (\\S+)", prompt, re.M)
    text = open(path, encoding="utf-8").read()
    if "## A guard failed on this page's edit" in prompt:
        if os.environ.get("GUARDED_AGENT_FIX"):
            open(path, "w", encoding="utf-8").write(text.replace("BAD SHAPE", "go on"))
            for note_id in ids:
                subprocess.run(cli + f" resolve {note_id} 'kept the wording, fixed the shape'", shell=True, check=True)
            sys.exit(0)
        draft_dir = re.search(r"Write tool under (\\S+)/ ", prompt).group(1)
        os.makedirs(draft_dir, exist_ok=True)
        draft = os.path.join(draft_dir, "formatter.md")
        open(draft, "w", encoding="utf-8").write("The formatter insists on the shape the note asks against.\\n")
        notes = " ".join(f"--note {i}" for i in ids)
        subprocess.run(cli + f" handoff 'Teach the formatter the note shape' --scope project --batch code "
                       f"--body-file {draft} {notes}", shell=True, check=True)
        sys.exit(0)
    marker = "BAD SHAPE" if path.endswith("guide.md") else "fine"
    open(path, "w", encoding="utf-8").write(text.replace("continue to the next step", marker).replace("A second page", marker))
    for note_id in ids:
        subprocess.run(cli + f" resolve {note_id} 'edited'", shell=True, check=True)
    """)

# The stand-in guard: refuses any docs page holding "BAD SHAPE", the way checkBoxCodeFormat names a
# page whose fences it would reformat.
FAKE_GUARD = textwrap.dedent("""\
    import pathlib, sys
    bad = sorted(str(p) for p in pathlib.Path("public/docs").glob("*.md") if "BAD SHAPE" in p.read_text())
    print("precheck: running checkBoxCodeFormat")
    for page in bad:
        print(f"would format {page}")
    if bad:
        print("> Task :checkBoxCodeFormat FAILED")
        sys.exit(1)
    """)


LIMITED_AGENT = textwrap.dedent("""\
    import os, re, subprocess, sys
    prompt = open(sys.argv[1], encoding="utf-8").read()
    cli = re.search(r"^  (.+?) resolve <note-id>", prompt, re.M).group(1)
    ids = re.findall(r"^### note (\\S+)", prompt, re.M)
    marker = sys.argv[2]
    if not os.path.exists(marker):
        open(marker, "w").write("1")
        subprocess.run(cli + f" resolve {ids[0]} 'first, before the limit'", shell=True, check=True)
        print("working...")
        print("You've hit your session limit · resets 7:30pm (Europe/Paris)")
        sys.exit(1)
    for note_id in ids:
        subprocess.run(cli + f" resolve {note_id} 'after the reset'", shell=True, check=True)
    """)


class UsageLimitTest(unittest.TestCase):
    MESSAGE = "You've hit your session limit · resets 7:30pm (Europe/Paris)"

    def test_the_reset_time_is_read_in_its_own_zone(self) -> None:
        from datetime import datetime
        from zoneinfo import ZoneInfo
        paris = ZoneInfo("Europe/Paris")
        now = datetime(2026, 9, 30, 18, 15, tzinfo=paris).timestamp()
        self.assertEqual(datetime.fromtimestamp(dn.limit_resets_at(self.MESSAGE, now), paris).strftime("%d %H:%M"), "30 19:31")
        later = datetime(2026, 9, 30, 20, 0, tzinfo=paris).timestamp()
        self.assertEqual(datetime.fromtimestamp(dn.limit_resets_at(self.MESSAGE, later), paris).strftime("%d %H:%M"), "01 19:31")

    def test_an_unparseable_limit_waits_the_fallback(self) -> None:
        with mock.patch.dict(os.environ, {dn.LIMIT_FALLBACK_ENV: "600"}):
            self.assertAlmostEqual(dn.limit_resets_at("rate limit exceeded", 1000.0), 1600.0)

    def test_the_limit_line_is_found_at_the_end_of_the_log(self) -> None:
        with TemporaryDirectory() as tmp:
            log = Path(tmp) / "a.log"
            log.write_text("$ claude\nWarning: no stdin data received in 3s\n" + self.MESSAGE + "\n")
            self.assertEqual(dn.limit_message(log), self.MESSAGE)
            log.write_text("$ claude\nI changed the rate limit section of the page.\nDone.\n" * 1)
            self.assertEqual(dn.limit_message(log), "", "prose that mentions rate limits is not a limit")

    def test_a_limited_page_waits_and_is_retried_and_nothing_is_recorded_twice(self) -> None:
        repo = TempRepo()
        try:
            repo.write("public/docs/guide.md", GUIDE)
            repo.write(".gitignore", ".field-backdoor/\nstore.json*\n")
            repo.write("agent.py", LIMITED_AGENT)
            repo.commit("docs")
            store_path = repo.root / "store.json"
            store_path.write_text(json.dumps({"version": 1, "annotations": [
                {"id": "11111111-a", "pageUrl": PAGE, "note": "one", "anchor": {"exact": "says hello"}},
                {"id": "22222222-b", "pageUrl": PAGE, "note": "two", "anchor": {"exact": "Install the thing"}}]}))
            marker = repo.root / "limited-once"
            # The fake reset time is hours away; the wait is what is under test, not its length.
            with mock.patch.object(dn, "limit_resets_at", lambda message, now=None: time.time() + 1.0), \
                    mock.patch("builtins.print"):
                code = dn.main(["--store", str(store_path), "--repo", str(repo.root), "revise", "--jobs", "1",
                                "--agent-command", f"{sys.executable} {repo.root / 'agent.py'} {{prompt_file}} {marker}"])
            self.assertEqual(code, 0)
            notes = {n["id"]: n for n in json.loads(store_path.read_text())["annotations"]}
            for note in notes.values():
                self.assertEqual(dn.note_state(note), "resolved")
                self.assertEqual(sum(1 for e in note["thread"] if e["kind"] == "resolution"), 1, note["thread"])
                self.assertFalse([e for e in note["thread"] if e["kind"] == "run"], "no 'left no outcome' noise")
            self.assertEqual({n["resolution"] for n in notes.values()}, {"first, before the limit", "after the reset"})
            progress = dn.latest_progress(repo.root)
            self.assertEqual(progress["state"], "finished")
            run_dir = next((repo.root / ".field-backdoor/docs-notes/runs").iterdir())
            self.assertTrue(list(run_dir.glob("*.attempt-1.log")), "the limited attempt's log is kept")
            self.assertIn("session limit", next(run_dir.glob("*.attempt-1.log")).read_text())
        finally:
            repo.close()


class DetachTest(unittest.TestCase):
    """A drain started by Field must outlive Field: its own session, and no dependence on stdout."""

    def test_a_drain_without_a_terminal_leaves_the_launchers_group_and_survives_a_closed_pipe(self) -> None:
        repo = TempRepo()
        try:
            repo.write("public/docs/guide.md", GUIDE)
            repo.write(".gitignore", ".field-backdoor/\nstore.json*\n")
            repo.write("agent.py", FAKE_AGENT)
            repo.write("sleepy.py", SLEEPY_AGENT)
            repo.commit("docs")
            store = repo.root / "store.json"
            store.write_text(json.dumps({"version": 1, "annotations": [
                {"id": "11111111-a", "pageUrl": PAGE, "note": "reword", "anchor": {"exact": "then continue to the next step"}}]}))
            worktree = Path(repo._dir.name + "-wt")
            base = [sys.executable, str(Path(dn.__file__)), "--store", str(store), "--repo", str(repo.root)]
            subprocess.run(base + ["pass", "create", "--path", str(worktree)], check=True, capture_output=True)
            agent = f"{sys.executable} {worktree / 'sleepy.py'} {{prompt_file}} 3"
            process = subprocess.Popen(base + ["pass", "revise", "--jobs", "1", "--agent-command", agent],
                                       stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            deadline = time.time() + 20
            while time.time() < deadline and not dn.latest_progress(worktree):
                time.sleep(0.1)
            self.assertNotEqual(os.getpgid(process.pid), os.getpgid(0), "the drain is in its own process group")
            process.stdout.close()  # Field quits: its end of the pipe is gone
            self.assertEqual(process.wait(timeout=60), 0)
            progress = dn.latest_progress(worktree)
            self.assertEqual(progress["state"], "finished")
            run_dir = next((worktree / ".field-backdoor/docs-notes/runs").iterdir())
            self.assertIn("done public/docs/guide.md", (run_dir / "harness.log").read_text())
        finally:
            subprocess.run(["rm", "-rf", str(Path(repo._dir.name + "-wt"))], check=False)
            repo.close()


class BatchTest(unittest.TestCase):
    def h(self, title: str, scope: str = "project", blocking: bool = False) -> dict:
        return {"id": "x", "kind": "handoff", "note": title, "handoff": {"scope": scope, "blocking": blocking}}

    def test_the_rules_sort_real_titles_from_the_first_pass(self) -> None:
        cases = {
            ("Decide whether to fold Spatial Navigation into another page", "crosscutting", True): "decisions",
            ("Give the Underfit Mancini page real audio, or retire it", "project", True): "decisions",
            ("Move Linear Algebra out of Reference in the nav", "crosscutting", False): "navigation",
            ("Shorten the keyframes page's sidebar title", "crosscutting", False): "navigation",
            ("Give mid-page h1 headings more space above than below", "crosscutting", False): "site",
            ("Auto-link repo source paths in docs to GitHub", "crosscutting", False): "site",
            ("Rename or rescale the three misnamed dynamic-graph parameters", "project", False): "code",
            ("Add two-keystroke chord sequences to keybindings", "project", False): "code",
            ("Capture the MuScriptor piano roll for the transcription page", "project", False): "elsewhere",
            ("Add a path-traced render of the mounted photo plaque", "project", False): "elsewhere",
            ("Capture a real EnCodec reconstruction of real music for the codec microscope", "project", False): "elsewhere",
        }
        for (title, scope, blocking), expected in cases.items():
            self.assertEqual(dn.classify_handoff(self.h(title, scope, blocking)), expected, title)

    def test_a_chosen_batch_wins_and_survives_grouping(self) -> None:
        with TemporaryDirectory() as tmp:
            store = dn.Store(Path(tmp) / "s.json")
            (Path(tmp) / "s.json").write_text(json.dumps({"version": 1, "annotations": [
                {"id": "aaaa0001", "kind": "handoff", "pageUrl": PAGE, "note": "Move Linear Algebra out of Reference in the nav",
                 "handoff": {"scope": "crosscutting", "state": "open"}}]}))
            dn.set_handoff_batch(store, "aaaa", "code")
            self.assertEqual(dn.group_handoffs(store), 0)
            self.assertEqual(dn.handoff_batch(store.notes()[0]), "code")
            self.assertEqual(dn.group_handoffs(store, force=True), 1)
            self.assertEqual(dn.handoff_batch(store.notes()[0]), "navigation")


class SessionTest(unittest.TestCase):
    def setUp(self) -> None:
        self.repo = TempRepo()
        self.repo.write("public/docs/guide.md", GUIDE)
        self.repo.write(".gitignore", ".field-backdoor/\nstore.json*\n")
        self.repo.write("dev_docs/handoffs/2026-10-01-move-it.md", "# Move it\n\nbody\n")
        self.repo.commit("docs")
        self.store_path = self.repo.root / "store.json"
        self.store_path.write_text(json.dumps({"version": 1, "annotations": [
            {"id": "aaaa0001", "kind": "handoff", "pageUrl": PAGE, "note": "Move the guide in the nav",
             "handoff": {"scope": "crosscutting", "state": "open", "path": "dev_docs/handoffs/2026-10-01-move-it.md", "page": "guide.md"}},
            {"id": "bbbb0002", "kind": "handoff", "pageUrl": PAGE, "note": "Rename the guide page title",
             "handoff": {"scope": "crosscutting", "state": "open", "path": "dev_docs/handoffs/2026-10-01-not-landed.md"}}]}))
        self.store = dn.Store(self.store_path)
        self.git = dn.Git(self.repo.root)

    def tearDown(self) -> None:
        for session in dn.load_sessions(self.repo.root):
            subprocess.run(["rm", "-rf", session["worktree"]], check=False)
        self.repo.close()

    def overview(self) -> dict:
        return {b["key"]: b for b in dn.batch_overview(self.git, self.store.notes())}

    def test_a_handoff_not_on_main_waits_and_the_rest_start(self) -> None:
        # The unlanded document lives on the branch that wrote it, as a nightly sweep's would.
        self.repo.git("checkout", "-q", "-b", "docs/language-test")
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Not landed\n")
        self.repo.commit("sweep files a handoff")
        self.repo.git("checkout", "-q", "main")
        navigation = self.overview()["navigation"]
        self.assertEqual(navigation["notLanded"], ["bbbb0002"])
        self.assertEqual(navigation["notLandedDetail"][0]["branches"], ["docs/language-test"])
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation")
        self.assertEqual(session["handoffs"], ["aaaa0001"])
        brief = (Path(session["worktree"]) / "HANDOFF_SESSION.md").read_text()
        self.assertNotIn("Rename the guide page title", brief)
        states = {n["id"]: (n.get("handoff") or {}).get("state") for n in self.store.notes()}
        self.assertEqual(states, {"aaaa0001": "taken", "bbbb0002": "open"})

    def test_a_session_with_nothing_on_main_names_the_branch(self) -> None:
        self.store.mutate(lambda notes: notes.remove(next(n for n in notes if n["id"] == "aaaa0001")))
        self.repo.git("checkout", "-q", "-b", "docs/language-test")
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Not landed\n")
        self.repo.commit("sweep files a handoff")
        self.repo.git("checkout", "-q", "main")
        with mock.patch("builtins.print"), self.assertRaises(SystemExit) as refused:
            dn.start_session(self.git, self.store, "navigation")
        self.assertIn("docs/language-test", str(refused.exception))

    def test_the_overview_says_who_is_already_running_a_session(self) -> None:
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Now landed\n")
        self.repo.commit("land")
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation", driver="orchestrating agent")
        lsof = ("p101\ncclaude\nfcwd\nn" + session["worktree"] + "/public\n"
                "p102\nczsh\nfcwd\nn" + session["worktree"] + "\n"
                "p103\ncclaude\nfcwd\nn" + session["worktree"] + "-other\n")
        lsof = lsof.replace("p101\ncclaude", "p101\nc2.1.288")  # Claude Code's own name is its version
        ps = "  101 claude Read HANDOFF_SESSION.md\n  102 -zsh\n  103 claude\n"

        def fake_run(argv, *args, **kwargs):
            return subprocess.CompletedProcess(argv, 0, stdout=ps if argv[0] == "ps" else lsof)
        with mock.patch("subprocess.run", side_effect=fake_run):
            shown = self.overview()["navigation"]["session"]
        self.assertEqual(shown["driver"], "orchestrating agent")
        # Only an agent, and only inside this worktree: not the shell, not a sibling with a longer name.
        self.assertEqual(shown["occupants"], ["claude (pid 101)"])

    def _started_then_unregistered(self) -> dict:
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Now landed\n")
        self.repo.commit("land")
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation")
        # What the human hit: git let go of the worktree, and Finder put the folder back.
        self.repo.git("worktree", "remove", "--force", session["worktree"])
        Path(session["worktree"]).mkdir()
        (Path(session["worktree"]) / ".DS_Store").write_bytes(b"\0Bud1")
        return session

    def test_ending_a_session_whose_worktree_git_already_dropped(self) -> None:
        session = self._started_then_unregistered()
        with mock.patch("builtins.print"):
            self.assertEqual(dn.end_session(self.git, self.store, "navigation", abandon=False), 0)
        self.assertFalse(Path(session["worktree"]).exists())
        self.assertEqual(dn.load_sessions(self.repo.root), [])
        self.assertNotIn(session["branch"], self.repo.git("branch", "--list"))

    def test_a_dropped_worktree_holding_real_files_is_refused(self) -> None:
        session = self._started_then_unregistered()
        (Path(session["worktree"]) / "notes.md").write_text("mine\n")
        with mock.patch("builtins.print"), self.assertRaises(SystemExit) as refused:
            dn.end_session(self.git, self.store, "navigation", abandon=False)
        self.assertIn("notes.md", str(refused.exception))
        self.assertTrue((Path(session["worktree"]) / "notes.md").exists(), "nothing of the human's is deleted")

    def _started_then_half_removed(self) -> dict:
        """What the human hit second: git dropped its record, the checkout stayed, caches and all."""
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Now landed\n")
        self.repo.write(".gitignore", ".field-backdoor/\nstore.json*\n.field/\n")
        self.repo.commit("land")
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation")
        worktree = Path(session["worktree"])
        (worktree / ".field" / "filestore").mkdir(parents=True)
        (worktree / ".field" / "filestore" / "filestore_cache.json").write_text("{}")
        admin = self.repo.git("rev-parse", "--git-common-dir").strip()
        subprocess.run(["rm", "-rf", str(Path(self.repo.root, admin, "worktrees", worktree.name))], check=True)
        return session

    def test_a_half_removed_worktree_identical_to_its_branch_is_cleaned(self) -> None:
        session = self._started_then_half_removed()
        self.assertTrue((Path(session["worktree"]) / "public/docs/guide.md").exists())
        with mock.patch("builtins.print"):
            self.assertEqual(dn.end_session(self.git, self.store, "navigation", abandon=False), 0)
        self.assertFalse(Path(session["worktree"]).exists())

    def test_a_half_removed_worktree_with_an_edit_is_refused(self) -> None:
        session = self._started_then_half_removed()
        (Path(session["worktree"]) / "public/docs/guide.md").write_text("# Edited and never committed\n")
        with mock.patch("builtins.print"), self.assertRaises(SystemExit) as refused:
            dn.end_session(self.git, self.store, "navigation", abandon=False)
        self.assertIn("public/docs/guide.md", str(refused.exception))
        self.assertTrue(Path(session["worktree"]).exists())

    def test_a_session_an_agent_is_still_working_in_is_not_ended(self) -> None:
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Now landed\n")
        self.repo.commit("land")
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation")
        with mock.patch.object(dn, "session_occupants", return_value=["claude (pid 75800)"]), \
                mock.patch("builtins.print"), self.assertRaises(SystemExit) as refused:
            dn.end_session(self.git, self.store, "navigation", abandon=False)
        self.assertIn("claude (pid 75800)", str(refused.exception))
        self.assertTrue(dn.is_registered_worktree(self.git, Path(session["worktree"])), "nothing was removed")

    def test_start_and_end_a_session(self) -> None:
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Now landed\n")
        self.repo.commit("land")
        self.store.mutate(lambda notes: dn.apply_op(notes, {"op": "reply", "id": "aaaa0001", "author": "human",
                                                            "text": "Decision: merge it into the tour."}))
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation")
        worktree = Path(session["worktree"])
        brief = (worktree / "HANDOFF_SESSION.md").read_text()
        self.assertIn("Navigation and page structure", brief)
        self.assertIn("dev_docs/handoffs/2026-10-01-move-it.md", brief)
        self.assertIn("handoff-close", brief)
        self.assertIn("reply from the human", brief)
        self.assertIn("Decision: merge it into the tour.", brief)
        self.assertIn("dev_docs/agents/DOCS_WRITING_RULES.md", brief)
        self.assertIn("claude", session["command"])
        self.assertEqual(dn.Git(worktree).status_paths(), {}, "the brief is excluded, not an uncommitted file")
        self.assertEqual({(n.get("handoff") or {}).get("state") for n in self.store.notes()}, {"taken"})
        self.assertEqual(self.overview()["navigation"]["session"]["branch"], session["branch"])
        with mock.patch("builtins.print"), self.assertRaises(SystemExit):
            dn.start_session(self.git, self.store, "navigation")  # everything in it is taken
        # Nothing was committed on the session branch, so it counts as merged: ending it is clean.
        with mock.patch("builtins.print"):
            self.assertEqual(dn.end_session(self.git, self.store, "navigation", abandon=False), 0)
        self.assertFalse(worktree.exists())
        self.assertEqual({(n.get("handoff") or {}).get("state") for n in self.store.notes()}, {"open"},
                         "handoffs the session did not close go back to open")

    def test_an_unmerged_session_is_only_ended_by_abandoning_it(self) -> None:
        self.repo.write("dev_docs/handoffs/2026-10-01-not-landed.md", "# Now landed\n")
        self.repo.commit("land")
        with mock.patch("builtins.print"):
            session = dn.start_session(self.git, self.store, "navigation")
        worktree = Path(session["worktree"])
        (worktree / "public/docs/guide.md").write_text("changed\n")
        subprocess.run(["git", "commit", "-qam", "work"], cwd=worktree, check=True)
        with mock.patch("builtins.print"), self.assertRaises(SystemExit):
            dn.end_session(self.git, self.store, "navigation", abandon=False)
        with mock.patch("builtins.print"):
            dn.end_session(self.git, self.store, "navigation", abandon=True)
        self.assertFalse(worktree.exists())


OUTCOMES_FILE_AGENT = textwrap.dedent("""\
    import json, re, sys
    prompt = open(sys.argv[1], encoding="utf-8").read()
    path = re.search(r"Write tool to\\n(\\S+) as a JSON list", prompt).group(1)
    ids = re.findall(r"^### note (\\S+)", prompt, re.M)
    json.dump([{"op": "resolve", "id": ids[0][:8], "text": "No edit needed (the handoff's commit did it).", "memory": "m"},
               {"op": "resolve", "id": "not-a-note-of-mine", "text": "should be dropped"},
               {"op": "handoff", "id": ids[0], "text": "not accepted from a file"}], open(path, "w"))
    """)


class OutcomesFileTest(unittest.TestCase):
    def test_an_outcome_written_to_the_file_is_recorded_like_a_command(self) -> None:
        repo = TempRepo()
        try:
            repo.write("public/docs/guide.md", GUIDE)
            repo.write(".gitignore", ".field-backdoor/\nstore.json*\n")
            repo.write("agent.py", OUTCOMES_FILE_AGENT)
            repo.commit("docs")
            store = repo.root / "store.json"
            store.write_text(json.dumps({"version": 1, "annotations": [
                {"id": "11111111-a", "pageUrl": PAGE, "note": "one", "anchor": {"exact": "says hello"}}]}))
            with mock.patch("builtins.print"):
                code = dn.main(["--store", str(store), "--repo", str(repo.root), "revise", "--jobs", "1",
                                "--agent-command", f"{sys.executable} {repo.root / 'agent.py'} {{prompt_file}}"])
            self.assertEqual(code, 0)
            note = json.loads(store.read_text())["annotations"][0]
            self.assertEqual(dn.note_state(note), "resolved")
            self.assertEqual(note["resolution"], "No edit needed (the handoff's commit did it).")
            self.assertEqual([e["kind"] for e in note["thread"]].count("resolution"), 1)
            self.assertIn("memory", [e["kind"] for e in note["thread"]])
        finally:
            repo.close()


HANDOFF_FILE_AGENT = textwrap.dedent("""\
    import json, os, re, sys
    prompt = open(sys.argv[1], encoding="utf-8").read()
    path = re.search(r"Write tool to\\n(\\S+) as a JSON list", prompt).group(1)
    drafts = re.search(r"Write the handoff document with your Write tool under (\\S+)/ \\(no title", prompt).group(1)
    ids = re.findall(r"^### note (\\S+)", prompt, re.M)
    os.makedirs(drafts, exist_ok=True)
    open(os.path.join(drafts, "big.md"), "w").write("Why: this needs Field itself to change.\\n")
    open("stray.md", "w").write("Not under the draft directory.\\n")
    json.dump([{"op": "handoff", "title": "Teach Field the thing", "bodyFile": os.path.join(drafts, "big.md"),
                "notes": [ids[0][:8]], "scope": "project", "batch": "code"},
               {"op": "handoff", "title": "Teach Field the thing", "bodyFile": os.path.join(drafts, "big.md"),
                "notes": [ids[0][:8]]},
               {"op": "handoff", "title": "Read anything", "bodyFile": "stray.md", "notes": [ids[1][:8]]},
               {"op": "handoff", "title": "Not my note", "bodyFile": os.path.join(drafts, "big.md"),
                "notes": ["not-a-note-of-mine"]}], open(path, "w"))
    """)


class OutcomesFileHandoffTest(unittest.TestCase):
    """A handoff an agent could not file because its command was refused (the 2026-11-24 drain)."""

    def test_a_refused_handoff_written_to_the_file_is_filed_like_the_command(self) -> None:
        repo = TempRepo()
        try:
            repo.write("public/docs/guide.md", GUIDE)
            repo.write(".gitignore", ".field-backdoor/\nstore.json*\nstray.md\n")
            repo.write("agent.py", HANDOFF_FILE_AGENT)
            repo.commit("docs")
            store = repo.root / "store.json"
            store.write_text(json.dumps({"version": 1, "annotations": [
                {"id": "11111111-a", "pageUrl": PAGE, "note": "needs Field to change", "anchor": {"exact": "says hello"}},
                {"id": "22222222-b", "pageUrl": PAGE, "note": "typo", "anchor": {"exact": "Install the thing"}}]}))
            with mock.patch("builtins.print"):
                code = dn.main(["--store", str(store), "--repo", str(repo.root), "revise", "--jobs", "1",
                                "--agent-command", f"{sys.executable} {repo.root / 'agent.py'} {{prompt_file}}"])
            self.assertEqual(code, 0)
            notes = {n["id"]: n for n in json.loads(store.read_text())["annotations"]}
            handoffs = [n for n in notes.values() if n.get("kind") == "handoff"]
            self.assertEqual([h["note"] for h in handoffs], ["Teach Field the thing"], "filed once, the rest dropped")
            info = handoffs[0]["handoff"]
            self.assertEqual((info["scope"], info["batch"], info["fromNotes"]), ("project", "code", ["11111111-a"]))
            self.assertEqual(info["page"], "guide.md")
            document = (repo.root / info["path"]).read_text()
            self.assertTrue(document.startswith("# Teach Field the thing\n"))
            self.assertIn("Why: this needs Field itself to change.", document)
            self.assertIn("says hello", document, "the note and its quote travel with it")
            self.assertEqual(dn.note_state(notes["11111111-a"]), "blocked", "the handed-off note waits on it")
            entry = next(e for e in handoffs[0]["thread"] if e["kind"] == "handoff")
            self.assertEqual(entry["author"], "agent:custom")
            # A draft outside the partition's handoff directory is not read.
            self.assertEqual(dn.note_state(notes["22222222-b"]), "open")
        finally:
            repo.close()

    def test_the_claude_allowlist_also_takes_the_short_repo_form(self) -> None:
        root = Path("/tmp/some checkout")
        cli = f"/py /x/docs_notes.py --repo {dn.shlex.quote(str(root))}"
        argv = dn._claude_argv("prompt", root, None, cli)
        allowed = argv[argv.index("--allowedTools") + 1]
        self.assertIn(f"Bash({cli}:*)", allowed)
        self.assertIn("Bash(/py /x/docs_notes.py --repo .:*)", allowed)


KOTLIN = textwrap.dedent("""\
    package afield

    /** Already documented. */
    fun other(): Int = 1

    fun scale(x: Double, by: Double = 2.0): Double = x * by

    @JvmStatic
    fun shift(x: Double): Double = x + 1.0
    """)
KT = "src/jvmMain/kotlin/afield/Foo.kt"


def draft_cache(path: Path, records: dict) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({"version": 1, "records": records}), encoding="utf-8")
    return path


def record(name: str, source_path: str, line: int, doc: str = "Scales a value.") -> dict:
    return {"sourceName": name, "sourcePath": source_path, "sourceLine": line, "sourceHash": "h",
            "documentation": doc, "model": "fast-model"}


DRAFT_AGENT = textwrap.dedent("""\
    import re, subprocess, sys
    prompt = open(sys.argv[1], encoding="utf-8").read()
    cli = re.search(r"^  (.+?) resolve <note-id>", prompt, re.M).group(1)
    blocks = re.findall(r"^### note (\\S+)(.*?)(?=^### note |^## Memories)", prompt, re.M | re.S)
    path = "src/jvmMain/kotlin/afield/Foo.kt"
    for note_id, body in blocks:
        if "`afield.scale`" in body:
            text = open(path, encoding="utf-8").read()
            text = text.replace("fun scale(", "/** Multiplies [x] by [by]. */\\nfun scale(")
            open(path, "w", encoding="utf-8").write(text)
            subprocess.run(cli + f" resolve {note_id} 'wrote the KDoc'", shell=True, check=True)
        else:
            subprocess.run(cli + f" resolve {note_id} 'obvious from its name; no KDoc'", shell=True, check=True)
    """)


class KDocDraftTest(unittest.TestCase):
    """Completion's KDoc drafts as `kdoc-draft` notes: import, tracking, and what a run decides."""

    def setUp(self) -> None:
        self.repo = TempRepo()
        self.repo.write(KT, KOTLIN)
        self.repo.write(".gitignore", ".field-backdoor/\n.field/\n")
        self.repo.commit("kotlin")
        self.git = dn.Git(self.repo.root)
        self.store = dn.Store(self.repo.root / "store.json")
        self.cache = draft_cache(self.repo.root / ".field" / "filestore" / dn.DRAFT_CACHE_FILE, {
            "k-scale": record("afield.scale", KT, 6),
            "k-shift": record("afield.shift", KT, 9, "Adds one."),
            "k-other": record("afield.other", KT, 4),
            "k-jar": record("org.lib.Thing.go", "jar:file:///x/lib-sources.jar!/org/lib/Thing.kt", 3),
            "k-declined": record("afield.scale", KT, 6, "An older draft."),
        })
        dn.write_declined(self.cache, ["k-declined"])

    def tearDown(self) -> None:
        self.repo.close()

    def test_import_takes_only_undocumented_declarations_in_our_tree(self) -> None:
        counts = dn.import_drafts(self.store, self.git, self.cache)
        self.assertEqual((counts["imported"], counts["documented"], counts["outside"], counts["declined"]), (2, 1, 1, 1))
        notes = {n["id"]: n for n in self.store.notes()}
        scale = notes[dn.draft_note_id("k-scale")]
        self.assertEqual(scale["kind"], dn.DRAFT_KIND)
        self.assertEqual(scale["tags"], [dn.DRAFT_KIND])
        self.assertEqual(scale["note"], "Scales a value.")
        self.assertEqual((scale["source"]["path"], scale["source"]["startLine"]), (KT, 6))
        self.assertEqual(scale["source"]["page"], "reference/source/jvmMain/afield/Foo.md")
        self.assertEqual(dn.resolve_page_source(scale["pageUrl"], self.git).path, KT, "the page URL leads back to the file")
        self.assertEqual(dn.note_state(scale), "open")
        self.assertTrue(dn.in_queue(scale, ["kdoc-draft"]))
        # The @JvmStatic between declaration and where KDoc would go is looked through.
        self.assertEqual(notes[dn.draft_note_id("k-shift")]["source"]["startLine"], 9)
        self.assertEqual(dn.import_drafts(self.store, self.git, self.cache)["known"], 2, "a second import adds nothing")

    def test_a_draft_cached_before_its_file_moved_is_still_imported(self) -> None:
        # The cache keeps the path completion saw; the package cutover moved src/afield/math/x.kt
        # to src/afield/animation/x/x.kt and every such draft used to count as "outside".
        cache = draft_cache(self.repo.root / "moved" / dn.DRAFT_CACHE_FILE, {
            "k-moved": record("afield.scale", "src/jvmMain/kotlin/afield/old/Foo.kt", 6),
        })
        counts = dn.import_drafts(self.store, self.git, cache)
        self.assertEqual((counts["imported"], counts["outside"]), (1, 0))
        note = next(n for n in self.store.notes() if n["id"] == dn.draft_note_id("k-moved"))
        self.assertEqual((note["source"]["path"], note["source"]["startLine"]), (KT, 6))

    def test_a_draft_whose_file_is_gone_stays_outside(self) -> None:
        cache = draft_cache(self.repo.root / "gone" / dn.DRAFT_CACHE_FILE, {
            "k-gone": record("afield.scale", "src/jvmMain/kotlin/afield/old/Gone.kt", 6),
        })
        self.assertEqual(dn.import_drafts(self.store, self.git, cache)["outside"], 1)

    def test_a_draft_follows_its_declaration(self) -> None:
        dn.import_drafts(self.store, self.git, self.cache)
        draft = next(n for n in self.store.notes() if n["id"] == dn.draft_note_id("k-scale"))
        self.repo.write(KT, KOTLIN.replace("package afield\n", "package afield\n\nimport kotlin.math.abs\n"))
        self.repo.commit("import")
        self.assertEqual(dn.sync_note(draft, dn.Git(self.repo.root))["startLine"], 8)
        # Its line rewritten, blame loses it; the name finds it again.
        self.repo.write(KT, KOTLIN.replace("by: Double = 2.0", "by: Double = 3.0"))
        self.repo.commit("default")
        source = dn.sync_note(draft, dn.Git(self.repo.root))
        self.assertEqual((source["status"], source["startLine"]), ("reanchored", 6))
        self.assertEqual(source["draft"]["symbol"], "afield.scale", "the draft's identity survives a sync")

    def test_drafts_and_notes_on_one_file_share_an_agent(self) -> None:
        dn.import_drafts(self.store, self.git, self.cache)
        human = dn.normalize_note({"id": "h1", "pageUrl": PAGE, "note": "say what by is", "kind": "note",
                                   "source": {"page": "reference/afield.ui.output.md", "path": KT, "startLine": 6, "endLine": 6}})
        partitions = dn.partition_notes([*self.store.notes(), human])
        self.assertEqual(len(partitions), 1)
        self.assertEqual(partitions[0].files, [KT])

    def test_a_run_integrates_one_draft_and_declines_the_other(self) -> None:
        dn.import_drafts(self.store, self.git, self.cache)
        agent = self.repo.root / "agent.py"
        agent.write_text(DRAFT_AGENT)
        self.repo.git("add", "agent.py")
        self.repo.git("commit", "-q", "-m", "agent")
        code = dn.main(["--store", str(self.store.path), "--repo", str(self.repo.root), "revise", "--tag", "kdoc-draft",
                        "--agent-command", f"{sys.executable} {agent} {{prompt_file}}"])
        self.assertEqual(code, 0)
        self.assertIn("/** Multiplies [x] by [by]. */", (self.repo.root / KT).read_text())
        states = {n["id"]: dn.note_state(n) for n in self.store.notes()}
        self.assertEqual(states[dn.draft_note_id("k-scale")], "resolved")
        self.assertEqual(states[dn.draft_note_id("k-shift")], "resolved")
        # Only the one resolved without KDoc is declined, so completion stops offering it.
        self.assertEqual(dn.read_declined(self.cache), {"k-declined", "k-shift"})

    def test_prompt_says_what_a_draft_is(self) -> None:
        self.assertIn("KDoc drafts", dn.AGENT_PROMPT)
        dn.import_drafts(self.store, self.git, self.cache)
        rendered = dn.render_note(next(n for n in self.store.notes() if n["kind"] == dn.DRAFT_KIND), self.git)
        self.assertIn("Draft KDoc for `afield.", rendered)
        self.assertIn("Not the human's words", rendered)


class WritingRulesTest(unittest.TestCase):
    def test_both_prompts_name_a_rules_file_that_exists(self) -> None:
        rules = "dev_docs/agents/DOCS_WRITING_RULES.md"
        self.assertIn(rules, dn.AGENT_PROMPT)
        self.assertTrue((Path(__file__).resolve().parent.parent / rules).is_file(), rules)


class KotlinSchemaTest(unittest.TestCase):
    """Every key this tool writes must exist on the Kotlin side, or the server's next write drops it."""

    SOURCE = REPO_ROOT / "src/jvmMain/kotlin/afield/app/server/docsAnnotations.kt"

    def properties(self, class_name: str) -> set[str]:
        text = self.SOURCE.read_text(encoding="utf-8")
        body = re.search(rf"data class {class_name}\((.*?)\n\)", text, re.S)
        self.assertIsNotNone(body, f"{class_name} not found in {self.SOURCE}")
        return set(re.findall(r"^\s*val (\w+):", body.group(1), re.M))

    def test_annotation_keys(self) -> None:
        missing = dn.WRITTEN_KEYS - self.properties("DocsAnnotation")
        self.assertFalse(missing, f"docs_notes.py writes {sorted(missing)} but DocsAnnotation does not declare them")

    def test_entry_keys(self) -> None:
        item = dn.normalize_note({"id": "a", "pageUrl": PAGE, "note": "x"})
        entry = dn.add_entry(item, "blocked", "t", "agent:x", runId="r", changedFiles=["f"], commit="c", handoff="h")
        missing = set(entry) - self.properties("DocsAnnotationEntry")
        self.assertFalse(missing, f"thread entries carry {sorted(missing)} that DocsAnnotationEntry lacks")
        self.assertEqual(set(dn.ENTRY_KINDS), set(re.findall(r"`(\w+)`", re.search(
            r"/\*\* `comment`.*?\*/", self.SOURCE.read_text(encoding="utf-8")).group(0))))

    def test_anchor_keys_the_panel_sends(self) -> None:
        panel = (REPO_ROOT / "src/commonMain/resources/docsAnnotations.js").read_text(encoding="utf-8")
        capture = re.search(r"const capture = \(\) => \{(.*?)\n    \};", panel, re.S).group(1)
        sent = set(re.findall(r"(\w+):", capture.split("return {")[-1]))
        missing = sent - self.properties("DocsAnnotationAnchor")
        self.assertFalse(missing, f"the panel sends anchor keys {sorted(missing)} the server would drop")


if __name__ == "__main__":
    unittest.main()
