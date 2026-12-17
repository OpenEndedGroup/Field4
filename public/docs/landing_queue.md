# Landing on `main`

Field is developed by [several people and many agents at once](how_field_is_built.md), each working in a separate
worktree on a topic branch. None of them merge into `main` themselves. Instead they hand the
branch to `tools/land.py`, which keeps one queue per clone and has a single process, the
*lander*, put branches onto `main` one at a time.

```diffstatic {data-lang=bash}
:::static
uv run python tools/land.py enqueue
```

That queues the current branch at its current commit and returns immediately. You can go back to
work; the lander will merge it, regenerate the generated artifacts, run the full guard once, and
fast-forward `main`, or bounce it back with a reason. Because only the lander writes to `main`,
branches never race each other to land, and nobody has to wait for their own landing.

## Watching it

```diffstatic {data-lang=bash}
:::static
uv run python tools/land.py status --watch
```

![The landing queue in `status --watch`](assets/landing_queue/status_watch.webp)

The top line says whether the lander is running (here under `launchd`, up for 25 hours). Below
it are three sections:

- **landing**: the item in progress, with its branch, commit, who queued it, and its commit
  subject. The bar compares elapsed time with how long landings typically take, so a branch that
  goes past that is easy to spot ("32s over typical"). `step` is what the lander is doing now and
  `last` is the newest line in its log, whose path is printed below.
- **queued**: what is waiting, oldest first, with an estimate of when each starts.
- **recent**: what has landed (✓) or bounced, with the `Land ...` commit on `main`, how long it
  took, and which guard ran: the full Gradle `guard`, or `no gradle` when nothing the guard cares
  about changed.
- **loads**: the machine's heavy jobs, by name (see [Heavy jobs take turns](#heavy-jobs-take-turns)).
  A line names who holds the load slot and for how long, and who waits for it. Below them come the
  Java processes over 1 GiB that hold no slot, each with its checkout and branch: a build an agent
  started outside the queue shows up here.

Press `h` to ask what is going on, which sends the queue's state and logs to [the agent](#which-agent) and
prints the answer (`land.py huh` does the same from the command line, and `huh --context` shows
what it would send without asking). Press `q` to quit.

## Heavy jobs take turns

Checks can run in several worktrees at once, so the machine makes them take turns. A **load slot**
is a place to run a Gradle check, test or guard, the smoke suite, a UI regression or a docs build.
There are two slots by default. Two ordinary checks fit side by side. `checkBoxCodeCompiles`, the
smoke suite and a full docs recapture each need both slots. The lander's guard gets first pick.
Other jobs wait in arrival order, even if the first in line needs both slots. While a job waits,
it tells you who has the slot and how long it has been waiting. For example,
`WAIT machine slot: 3 min, held by self-improve · gradle checkBoxCodeCompiles · nightly/… in …`.
Compiles, generators and running Field never take a slot.

```diffstatic {data-lang=bash}
:::static
python3 tools/machine_loads.py status
```

lists who holds the slots and who waits, as the **loads** section of `status --watch` does.
`AFIELD_MACHINE_SLOTS=3` gives the machine three slots (set it where every shell and the lander see
it); `AFIELD_MACHINE_SLOT=off` runs one job without waiting, though not inside a routine, where it is
refused. The heaviest checks, such as
`checkBoxCodeCompiles` and the smoke suite, are the lander's to run: enqueue and let a bounce tell
you, rather than running them in your own worktree first.

## The commands

| command | what it does |
| --- | --- |
| `enqueue [branch] [--note "..."] [--push]` | queue a branch at its current commit; `--push` pushes `main` to `origin` once it lands |
| `status [id] [--watch]` | the queue, or one item (exit 0 landed, 1 bounced, 3 pending) |
| `wait <id>` | block until the item lands (exit 0) or bounces (exit 1) |
| `mine [branch]` | every attempt to land this branch, newest first |
| `sync [--push]` | fetch `origin/main` and land it through the queue |
| `huh [--context]` | ask [the agent](#which-agent) what the queue is doing |
| `run [--once]` | the lander itself; one per clone |

Follow an item with `wait <id> --timeout 540`. You'll see a line as it moves up the queue and as
the lander starts each step. Exit 0 means it landed and exit 1 means it bounced. If `wait` exits 3,
run it again to keep following the same item. When you come back to a branch later, `mine` shows
its attempts.

## What the lander does

For each round the lander:

1. resets its own worktree to `main` (it never touches yours);
2. skips any item whose commit is already on `main`;
3. runs `tools/merge_regen.py` on the commit, which merges it, regenerates the committed
   generated artifacts on the merged tree (see
   [Building & Testing](building_and_testing.md#running-the-tests)), runs the guard once, and
   commits `Land <branch> (<who>)`;
4. fast-forwards `main` to that commit, starting over if `main` moved in the meantime;
5. on a red guard, gives [the fixer](#the-fixer) one chance; otherwise bounces the item with the
   reason and log path and leaves `main` alone.

It takes up to eight of the oldest items per round, merges each as its own commit, and runs one
regeneration and one guard for all of them. If the round fails, it splits the batch in half and
retries from the oldest until the branch responsible bounces on its own. A branch that conflicts
only with another branch in the same batch waits for a later round instead of bouncing.

The commit is fixed when you enqueue. Later commits on the branch are not landed until you
enqueue again, and re-enqueueing keeps the branch's place in the queue.

## The fixer

Many bounces are small slips: a count nobody updated, a citation pointing at a function that
moved, a KDoc above the wrong declaration. When a round goes red, the lander hands the failure to
[the agent](#which-agent) before it bounces anything, so a slip like that can be fixed without sending the
branch back and halving the batch to find it.

The fixer works in the lander's own worktree, on the exact tree that failed, with the build still
warm. It decides whether the failure is a mechanical slip that one branch plainly made. If it is,
it makes the smallest edit that fixes it and re-runs just the check that failed. If the failure is
about behaviour, timing, or design, it declines and says why, and that diagnosis goes into the
bounce.

An edit is only accepted if it stays small (at most 6 files and 60 lines), deletes nothing, does
not switch a test off, and leaves alone what decides whether a change is acceptable: the registers
of accepted test failures, the guard scripts, the git hooks, the Gradle build, and the lander
itself. The lander, not the fixer, commits it, as a commit by `Field lander fixer` on top of the
culprit's own commit, on a new branch `fixup/<branch>`. The culprit's branch is never moved, since
it is usually checked out in someone's worktree. If the edit does not apply to that branch on its
own, it was not that branch's slip alone, and the round falls back to bisecting.

Then the whole round goes again with the full guard, which is what decides whether it lands. Each
item gets one attempt. The `Land ...` commit on `main` records the fixup, and `mine` tells the
branch's owner about it, with the command to take it: `git merge fixup/<branch>`.

Every attempt, fixed, declined or rejected, is a line in `fixer.jsonl` in the queue directory, and
the most recent ones go back into the fixer's prompt. `FIELD_LAND_FIXER=off` in the lander's
environment turns the fixer off, and `FIELD_LAND_FIXER_MIN` changes its time limit.

## Which agent

Choose **Landing queue fixer** on the [LLMs page](llms.md) to set the agent that tries a repair.
Choose **Landing queue questions** for `huh` and `bouncy`. Both inherit **Coding agent**, which
starts out as Claude Code (`claude -p`). You can choose Codex (`codex exec`), Pi (`pi -p`) or
Field's own AI4. The lander reads `~/.afield/llms.json` each time it starts an agent. A lander
started by `launchd` uses that same file. You can set both choices from a terminal:

```diffstatic {data-lang=bash}
:::static
uv run python tools/llms.py use lander.fixer codex
```

For one run of the lander, `FIELD_LLM_LANDER_FIXER=pi` (or `FIELD_AGENT=codex` for every agent it
starts) overrides the choice.

The [overnight routines](routines.md) that land their work (`nightly-ci`, `weekly-changelog`,
`docs-voice`, `docs-teaching-code`, `completion-corpus`) send it through this same queue, so their
branches arrive like anyone else's. `self-improve` and `consolidate` never do: their branches wait
for you to look at them, and `land.py enqueue` refuses inside their runs.

To fix a bounce yourself, fix the branch, commit, and enqueue again. To bring `main` into your
branch while you work, use `tools/merge_regen.py main`, which regenerates generated files
instead of making you hand-merge them.

??? aside "Where the queue lives"
    The queue is plain JSON files in the clone's common git directory
    (`.git/field-land-queue/`), so every worktree of the clone sees the same queue, and the batch
    logs live next to it under `logs/`. The full reference is `uv run python tools/land.py --help`.
