# Worktree retention policy

`tools/reap_merged_worktrees.py` deletes checkouts. This page is the statement of what it will and
will not touch, and the measurements behind each rule. `--explain-policy` prints the short version
without scanning anything; read that before you trust a run.

## What may be removed

A worktree is a candidate only if some **enabled retention family** claims it. A family is a named
rule pairing a set of worktree **roots** with a set of **branch prefixes**, and it claims a worktree
only when both match.

| family | roots | branch prefixes | branch after removal |
|---|---|---|---|
| `nightly` | `<repo>-worktrees` | `nightly/` `review/` `integration/nightly` | deleted |
| `docs-blast` | both roots | `docs/language-` `docs/voice-` `docs-pass/` `docs/kdoc-` | deleted |
| `agent-session` | `<repo>/.claude/worktrees`, `~/.claude-worktrees` and the siblings `<repo>-*` | `claude/` | kept |
| `any-merged` | both roots, and `~/.codex/worktrees/*/` | any branch, or a detached HEAD | kept |

All four are on by default since 2026-10-03; until then only `nightly` was, and every cull went by
hand. The 2026-10-02 hand cull found 16 merged, clean trees — 45 GiB of free space — on `codex/`,
`viewers/`, `arch/`, `fix/` and detached HEADs, which no prefix list would ever have finished
covering. So the safety moved from *which branch names may be touched* to the guards below, which
apply to every family. `--only-family` narrows a run to the named families; `--family` adds one.
`land/lander`, `nightly/journal`, `nightly/ci-journal` and `nightly/consolidate-journal` are
excluded above every family; `--completed` on one of them says so rather than hinting at a flag.

"Both roots" means `<repo>-worktrees` plus the agent roots (the two directories and the siblings below). `~/.claude-worktrees` is where the
desktop app also creates checkouts; it joined on 2026-11-06, when it held three merged, clean trees
(12.5 GiB) that no root reached and that were culled by hand. That directory is shared by every
repository the app opens, so the orphan scan counts a directory there only when its `.git` file points
into this repository.

The agent roots also include the repository's **siblings**: a checkout beside it named
`<repo>-<slug>` (`~/field4-nest-list`), or one level inside such a directory
(`~/field4-wt/creature-marathon`), except `<repo>-worktrees`, which keeps its own families. They
joined on 2026-12-19, when 44 checkouts there held 56 GiB of private bytes (`worktree_seed.py
measure`) and the dry run that day found 38 merged, clean and idle; interactive sessions had made
them with `worktree_seed.py add ... ../field4-<slug>`. Because the parent is the home folder this is
matched by name (`SiblingArea`), not by directory, and the orphan and disk reports list only the
gitfile directories there. `worktree_seed.py add` now refuses any path that `reaper_reaches` rejects
(`--anywhere` overrides it, for a checkout you will remove yourself), so a fifth location cannot open
the same gap unnoticed.

Agent-session and catch-all branches are kept because the desktop app checks a resumed session's
branch out again; the ref is what lets the session come back.

Matching a family is necessary, not sufficient. A candidate must also be clean, merged into main, be
free of any live process cwd, be **idle**, hold **no ignored work**, and have **no submodule commit
that exists only in the checkout**. There is still no force mode and no dirty tier, and dry run is
still the default.

## Ignored work

"Clean" used to mean `git status --porcelain` printed nothing, and that is blind to gitignored files.
`src/personal/` is gitignored and holds real hand-written source. On 2026-10-02 a merged, clean tree,
`codex-inflatable-tapes-2026-09-28`, held 1,205 files of it that main lacked — a whole package, all
edited that week — and the reaper as it stood would have deleted them.

So every ignored entry (`git status --porcelain --ignored=matching`) is matched against
`REGENERABLE`: build output, caches and logs. A directory that matches covers everything under it,
which matters because caches that carry their own `.gitignore` (`public/.cache`, `.pytest_cache`) are
reported file by file. Anything that does not match refuses the tree, and the refusal names it. The
list is deliberately short; adding a pattern is a decision that the files it matches are worthless.

The reverse case matters too: git reports a wholly ignored directory as one entry, so a directory
that does not match is opened and judged file by file. On 2026-10-21, 13 merged, clean trees (21 GiB)
were refused for `.afield-local/`, whose only content was the 4 KB `last-workspace.txt` that
`field.sh` rewrites. `.afield-local/last-workspace.txt` and `.afield-local/*.log` are now regenerable,
but the folder as a whole is not: kept intermediate renders are copied there, and one such file still
refuses its tree.

Expected precious files, `ARCHIVED_FILES`, are copied out instead of refusing:
`NIGHTLY_WORKLOG.md` (deliberately untracked, so it exists only on that disk) to
`<repo>-archive/worklogs/`, and `.claude/settings.local.json` and `.claude/launch.json` to
`<repo>-archive/settings/`.

`.nightly-tmp/`, the nightly agents' scratch directory, used to make every nightly tree read as dirty
— it was untracked, not ignored. It is now in `.gitignore`, and is also skipped by the dirty check for
trees checked out before that.

## Submodules

`services/field-audio-ai` made every fresh tree fail removal with "working trees containing
submodules cannot be moved or removed". A worktree's submodule git dir lives under
`.git/worktrees/<name>/modules` and is deleted with it, so `submodule_problem` requires each
initialized submodule to be at its recorded commit (`git submodule status` shows no `+` or `U`) and
that commit to exist in the primary checkout's submodule or on a fetched remote branch. `--apply`
then runs `git submodule deinit -f --all` and `git worktree remove --force`.

## Cleaning build output: `--clean-builds`

Most of a worktree is regenerable build output, and deleting it from a tree nobody is using is safe
whether or not the branch is merged. `--clean-builds` (dry run unless `--apply`) runs
`git clean -xdff -q -- <CLEAN_PATHS>` in each registered tree, as literal paths and never a bare
clean, repeating until git prints nothing (`-xdff` needs a second pass about half the time). It never
touches a tracked file, untracked source, or `src/personal`, and it fails loudly if
`git status --porcelain` differs afterwards.

A tree is skipped when it has a live cwd, when its branch (or detached HEAD) moved inside the idle
window, or when any file under `src`, `tools`, `dev_docs`, `public/docs`, `build` or `.gradle` was
modified inside it. Both age signals are needed: a landing tree's branch moves with few file writes,
and a session that never commits writes files on a branch that reads as ancient.

The modification check uses `/usr/bin/find -newermt "<local date>"`. The first cut passed
`@<epoch>`, which `bfs` and GNU find accept and macOS find rejects; the error printed nothing on
stdout, so every tree read as quiet. It now fails closed on a `find` error, and
`test_a_find_that_cannot_answer_reads_as_active` pins that.

First run, 2026-10-03: 23 quiet trees, 28 GiB by `du`, free space 18 → 42 GiB, `git status`
unchanged in all 23, and the 1,206 files under one tree's `src/personal` byte-identical before and
after.

Note that the policy keys on the branch, never on the directory name. On 2026-09-09 the machine held
a directory called `.claude/worktrees/docs-language-blast` whose branch was `docs/nav-dissolve-
staging`; `docs-blast` correctly declined it. A suggestive directory name is not evidence.

## Why the family has two axes

The obvious way to widen retention is to add prefixes to a list, and it would not have worked. Until
2026-09-09 the candidate loop refused on `path.parent != base`, where `base` was only
`<repo>-worktrees`. Census that day, across 68 registered worktrees:

| root | trees | size |
|---|---|---|
| `/Users/marc/field4-worktrees` | 32 | 52.3 GiB |
| `/Users/marc/field4/.claude/worktrees` | 33 | 61.4 GiB |

Every one of the 33 trees holding the larger half — and the half that grows, since each interactive
agent session creates one — was unreachable no matter what its branch was called. The scope gap was
the root. Widening only the prefix list would have freed nothing at all.

## The idle guard

Before 2026-09-09 the only thing preventing the reaper from offering an in-flight worktree was the
`lsof` check for a live process cwd inside it. That is a race rather than an invariant. Agent shells
reset cwd to the primary repo between commands, so a working agent's worktree is unguarded at most
instants.

It was not theoretical. Two things were observed directly that morning, over the three worktrees of
that night's own cohort.

The first dry run, against the tool as it then stood, **listed
`2026-09-09-1-kratos-parameter-studies` as a candidate for removal** — about a minute before that
agent committed to it. `git branch -d` would have refused the unmerged branch afterwards, so the
commits were never at risk, but the checkout would have gone out from under a running agent.

The second, eight minutes later, showed why that is not bad luck. `2026-09-09-3-tetgen-public-page`
had four process cwds inside it in the first run and none in the second; it was saved the first time
by `lsof` and the second time only by the idle guard. The set of worktrees `lsof` covers changes from
run to run, over an unchanging set of live agents.

`branch_idle_hours` adds a guard with no dependence on process timing: the newest sign of life on the
branch, taken as the more recent of its reflog tip and its commit date. The reflog is the load-bearing
half, because it moves when a branch is *created* — a worktree whose agent has not committed anything
yet is precisely the case that reads as ancient by commit date alone, since its HEAD is still main's.
The two populations are not close together:

```
nightly/2026-09-09/1-kratos-parameter-studies    0.02 h   in flight
nightly/2026-09-09/2-worktree-retention-scope    0.17 h   in flight, never committed
nightly/2026-09-09/3-tetgen-public-page          0.01 h   in flight
nightly/2026-09-07/1-four-pass-chain            45.75 h   finished
nightly/2026-08-25/3-impossibility-claim-...   372 h      finished
```

`--min-idle-hours` defaults to 12, which sits three orders of magnitude away from either edge, so the
value is not delicate. A branch with neither signal is **refused**, not assumed stale: losing the age
signal must fail closed, because the branch with the thinnest history is the newest one.

## The report is what `--apply` will do

`disk_rows` used to decide `reclaimable` from the branch name alone while the candidate loop also
required the nightly root. A clean, merged, `nightly/`-prefixed worktree under `.claude/worktrees`
was therefore printed into the "safe reclaimable total … enough to close the requirement" subtotal
and then never touched. The report could promise space the tool had no way to free — which matters,
because that subtotal exists to be quoted by an orchestrator deciding whether tonight can run.

Both callers now go through `classify_worktree`, so they cannot disagree, and
`test_the_report_subtotal_equals_what_apply_would_select` pins it. The report distinguishes three
quantities that used to be one:

- **reclaimable now** — what `--apply` would free with the families currently enabled.
- **withheld by families that are not enabled** — per family, what naming it would additionally
  offer, and whether that would close the gate. Only genuinely removable rows are counted here, so
  enabling a family is never advertised as freeing something dirty or unmerged.
- **refused** — a tally by reason: outside every family, live cwd, dirty, in flight, undatable,
  clean but unmerged, unregistered.

Alongside these, `ORPHANED` still reports worktree-shaped directories that have fallen out of
`git worktree list` — the residue of git unregistering a worktree before it finishes deleting it.
Nothing reclaims those automatically and the report is the only way they resurface.

**The Finder race, and why `--apply` now finishes what git starts.** On 2026-09-28, with a Finder
window open on `field4-worktrees`, six of seven removals orphaned: Finder writes `.DS_Store` into
directories while `git worktree remove` empties them, and git stops at the first "Directory not
empty", after unregistering, with half the tree still there (2.11 of 4.39 GiB in one). The sweep
before the attempt cannot win a race that happens during it. So when git abandons a removal it has
already unregistered, `finish_interrupted_removal` re-sweeps, removes and retries (6 attempts, 0.5 s
apart) — for that one candidate, which this run has just verified clean, merged, idle and free of
live cwds, and only after re-checking that it sits directly under a worktree root, is not the repo,
has a gitfile `.git` or none (never a directory), and has no live cwd inside. That is finishing git's
own deletion, not a force mode. Orphans found by the startup scan are still only reported.
Reproduced end to end against a throwaway repo with a thread playing Finder: the old code orphaned
2 of 2 runs, with real files left; the new code finished 2 of 2, in 2 attempts each. The unit tests
are `FinishInterruptedRemovalTests` in `tools/test_reap_merged_worktrees.py`.

## Measured effect

Dry runs against the live 68-worktree set, 2026-09-09, `--disk-floor-gib 19`:

| policy | candidates | reclaimable |
|---|---|---|
| default (`nightly`) | 3 | 6.04 GiB |
| `--family agent-session --family docs-blast` | 6 | 11.57 GiB |

`docs-blast` contributed nothing that night: 32 `docs/language-*` branches existed and not one had a
checkout left, the family having already been cleaned up by hand. That is the honest answer for that
night rather than a defect. The harness that produces them runs 45 units 8-wide and reaps none, so
the family recurs in bursts, and naming it means the next burst is reachable without editing code.

## Worktrees whose directory was deleted by hand

The reverse of an orphan: git still lists the worktree (`git worktree list --porcelain` marks it
`prunable`), but its directory is gone. On 2026-10-08 four of these had built up in one day, and
the first `git status` inside one exited 128 and stopped the whole run, including the build clean.
`classify_worktree` now checks for the directory before running anything in it, and calls the
tree `prunable`. `--apply` runs `git worktree prune` first, which is lossless: it drops only the
admin entries of worktrees whose directories no longer exist, and their branches and commits stay.
A dry run lists them and leaves them alone. `--clean-builds` skips them.

## Keeping a worktree: `.reaper-keep`

Merged, clean and idle is not the same as unused. On 2026-10-12 the reaper removed
`.claude/worktrees/split-panes-p0`, a tree Marc had asked to keep. It was safe only while an
`http.server` held its cwd, and the day that server stopped, nothing distinguished it from any other
finished tree. The list of trees to keep lived in an agent's notes, where the tool could not see it.

A file named `.reaper-keep` in a worktree's root now refuses it, ahead of every other check, with the
verdict `kept`: it is never removed, `--completed` naming it is an error, and `--clean-builds` leaves
its build output alone. The file is gitignored, so it does not make the tree dirty. To keep a tree,
`touch <tree>/.reaper-keep`; to release it, delete the file.

## Running it

```
tools/reap_merged_worktrees.py --explain-policy          # the policy, no scan
tools/reap_merged_worktrees.py --disk-floor-gib 19       # dry run + ranked report
tools/reap_merged_worktrees.py --apply                   # remove merged, clean, idle trees
tools/reap_merged_worktrees.py --clean-builds --apply    # strip build output from quiet trees
tools/reap_merged_worktrees.py --only-family nightly     # the old, nightly-only scope
```

Tests are `tools/test_reap_merged_worktrees.py`, run with pytest from the repository root with
`PYTHONPATH=.`. They build throwaway repos with real `git worktree add` and set `GIT_COMMITTER_DATE`
so reflog timestamps, and therefore idle times, are deterministic. No test invokes `--apply`; one
asserts that a full dry run leaves the directory listing byte-identical. `CleanBuildsTests` calls
`clean_builds(apply=True)` directly, against a throwaway tree holding a `src/personal` file,
untracked notes and an uncommitted edit, and asserts that only build output went.
