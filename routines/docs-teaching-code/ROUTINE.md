---
name: docs-teaching-code
title: Field teaching code and starting places
summary: Reviews new runnable examples and starting places for clarity, live editing and accurate API links.
kind: agent
runner: codex
codex-model: gpt-6.2-sol
schedule: 0 14 * * 3
runtime-hours: 3
disk-gib: 20
quiet: no
needs: Field toolchains and the local landing queue
cost: one seeded worktree, focused Field runs and recaptures, and landing checks
reports: runs
---

# Field teaching code and starting places

Before anything else, read Marc's mail: `python3 $REPO/tools/routines.py mail inbox
docs-teaching-code`. Messages there override this routine's defaults; post what only he can decide
with `mail post` (`$REPO/routines/MAILBOX.md`).

Read the teaching-code handoff in
`dev_docs/handoffs/2026-11-26-catch-up-recent-field-teaching-code-and-starting-places.md`
for the review and verification rules. This routine owns its recurring follow-up. Leave the
original handoff and its notes alone.

1. Pin the target to local `main` at the start. Where to start is in the ledger,
   `routines/docs-teaching-code/coverage.json` on `main`: its `baseline` is the last whole-range
   checkpoint, and its `files` are the files earlier bounded passes already reviewed, each with the
   git blob it was reviewed as. Run
   `python3 $REPO/tools/review_coverage.py status $REPO/routines/docs-teaching-code/coverage.json --target <target>`
   (`--json` for the full lists). It inventories authored code changed since the baseline in public
   docs, authored documents under `public/docs/assets/`, transcripts, demos and templates, leaving
   out generated reference, starting places and publications. A Markdown page counts only when a
   changed line is inside a code fence. It sorts that into *covered* (skip it), *to revisit*
   (changed since its review: read only that change, with the `git diff` it prints) and
   *unreviewed*. Start with what is to revisit. A landed `Docs-Code-Reviewed-Through: <SHA>`
   trailer newer than the ledger's baseline means the ledger is stale: report it and stop.
   Review rendered copies only to verify them against the authored source.
2. Seed an isolated worktree at the target with `$REPO/tools/worktree_seed.py`, using
   a unique `docs/teaching-code-*` branch and a path under `$WORKTREE_BASE`. Follow the
   Field box-code house style. Preserve generated preambles, fragments and reset behavior.
   Check that editing a meaningful input gives the expected result in Field. Match changed
   published outputs to real captures and link delegated teaching examples to reference
   classes and methods.
3. Take files whole: a file is reviewed when every changed body in it has a disposition. After
   your last edit to a file, record it in the worktree's ledger:
   `python3 tools/review_coverage.py record routines/docs-teaching-code/coverage.json <path> [--edited] [--note ...]`.
   Never record a file with bodies still pending; every later pass would skip them. Commit the
   ledger with the batch, and record checks and deferred work in the pass's README as before.
   When `status` in the worktree reports nothing to revisit and nothing unreviewed, run
   `python3 tools/review_coverage.py complete routines/docs-teaching-code/coverage.json --target <target>`
   and add `Docs-Code-Reviewed-Through: <target SHA>` to the commit. A bounded pass omits the
   trailer, and the landed ledger is what lets the next pass carry on from where it stopped. A pass
   that reviewed files but changed none still lands its ledger.
4. Precheck, enqueue and wait for the lander. Repair source bounces on the topic branch.
   Keep the primary checkout untouched and report the landing result plus concrete before
   and after examples. Exit with a useful report if the work is blocked.
