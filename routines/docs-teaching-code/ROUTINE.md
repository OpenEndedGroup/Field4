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

1. Pin the target to local `main` at the start. Use the most recent landed
   `Docs-Code-Reviewed-Through: <SHA>` trailer whose SHA is an ancestor of that target.
   On the first run, start from `863485c4bd`, the Nov 29 catch-up after conflict repair.
   Inventory changed authored code in public docs, transcripts, demos and templates.
   Review rendered copies only to verify them against the authored source.
2. Seed an isolated worktree at the target with `$REPO/tools/worktree_seed.py`, using
   a unique `docs/teaching-code-*` branch and a path under `$WORKTREE_BASE`. Follow the
   Field box-code house style. Preserve generated preambles, fragments and reset behavior.
   Check that editing a meaningful input gives the expected result in Field. Match changed
   published outputs to real captures and link delegated teaching examples to reference
   classes and methods.
3. Record the coverage, checks and any deferred work. Use `Docs-Code-Reviewed-Through` only
   when every authored body through the target has a disposition. A bounded or blocked pass
   omits the trailer. If a complete review has no edits, report the result and leave the
   checkpoint where it is.
4. Precheck, enqueue and wait for the lander. Repair source bounces on the topic branch.
   Keep the primary checkout untouched and report the landing result plus concrete before
   and after examples. Exit with a useful report if the work is blocked.
