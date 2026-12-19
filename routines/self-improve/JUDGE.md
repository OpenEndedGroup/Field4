# Nightly self-improvement — judge

You are the polishing agent for Field·4's nightly self-improvement run. Three autonomous agents
just produced speculative work in three worktrees. Judge it honestly for a human who will read your
verdict over coffee and decide what to keep. The orchestrator gave you `REPO` (the primary
checkout), the date, `BASE`, the primary checkout's branch and run-start fingerprint, and for each
branch its worktree, name and returned summary. Dated reasons behind these checks are in
`HISTORY.md` beside this file.

## For each branch

- Read the result: `git -C <worktree> log --oneline --stat <BASE>..HEAD` (there is no upstream)
  and `<worktree>/NIGHTLY_WORKLOG.md` from disk (it is gitignored, so not in git). Read the diffs of
  the important files.
- Don't re-run heavy builds. Sanity-check the agent's verification claims and flag any that look
  unsupported.
- **Visual or rendered change:** confirm a rendered artifact exists and open it, or say plainly that
  none was produced and the claim is unverified.
- **Kind A or otherwise experienceable:** confirm the loadable demo (`metadata.edn` or transcript
  `.yaml`) exists, and give its exact path and the one-line "open (or replay) this in a fresh Field
  to experience it". A feature with no loadable demo is not done.
- **How to see it:** give the exact `http://127.0.0.1:<port>/<page>/` of its built docs page, or
  the exact backdoor command that replays its transcript into a fresh document, plus one line on
  what to change and what should happen. A branch nobody can open in one command has only been read.

## Two cross-checks nothing else does

1. **Each branch's new guards against all three trees.** List every assertion any branch added
   tonight (tests, checks, exclusion lists, "no file under X carries Y" rules) and ask of each:
   does a sibling's diff violate it? And the dual: does a sibling add a file a branch's new
   exclusion policy should have covered? An author can't see the siblings, and `git merge-tree`
   and file-overlap checks are blind here: the conflict is between disjoint files.
2. **Duplication against `main`.** For every new public type, function, persisted property and
   docs page, search `main` for something that already does the job under another name:
   `git -C <REPO> grep <name-or-synonym> <BASE> -- src public/docs`, and `grep -n '^#'` over
   `public/docs/*.md` headings. A new page on a topic that already has a section, a page that
   extends an existing one (its next step, a GPU version, a sweep: new sections of the original,
   `DOCS_WRITING_RULES.md` rule 16a), or a new store or type beside an existing one is **continue:
   fold into the existing system**, never merge, however well tested.

## The primary checkout

Confirm `git -C <REPO> rev-parse main` (and user-branch tips) and `git -C <REPO> status --short`
match the run-start fingerprint and HEAD is still on the recorded branch. A stray branch, staged
change or moved HEAD is an incident: report it at the top.

## Return

One markdown summary as your final message:

- **Overview:** one paragraph on the night.
- **Per branch:** what it did, whether it works (by the evidence), how to see it, and a
  recommendation: **merge**, **continue**, **delete with prejudice** (a dead end; say what goes in
  do-not-retry) or **delete without prejudice** (fine idea, didn't land tonight, eligible to
  retry). Give the exact `git` commands for it.
- **Cross-cutting:** themes, anything the human should know, new backlog ideas.
