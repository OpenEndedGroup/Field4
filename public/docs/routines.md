# Overnight Routines

Want Field to run its tests overnight, keep an eye on performance, or look through the day's
links for ideas? The checkout comes with routines for these jobs and more. Each one is a folder in
[`routines/`](https://github.com/OpenEndedGroup/Field4/blob/main/routines/README.md), with instructions
you can read and change. Field runs them with its own scheduler. You choose which ones run on
your computer, when, and which agent and model run each, on the **Routines** page: open the
welcome page, then the **AI** panel, then **Routines**. On macOS one `launchd` job wakes the
scheduler every minute; the page installs it, or from your checkout:

```diffstatic {data-lang=bash}
python3 tools/routines.py install-scheduler --apply
python3 tools/routines.py configure nightly-ci --enabled yes --runner claude
python3 tools/routines.py status
```

Before the first night, open the page and check **This machine**: a Claude routine needs a sign-in
that lasts, and [the page sets one up](#this-machine).

For each routine that is due, the scheduler starts a fresh headless agent (or the routine's script),
keeps the run's log, and leaves delivery to the landing queue.

None of them is needed to use Field. They are for people who work on Field, or on a fork of it,
and want the same overnight help. [How Field Is Built](how_field_is_built.md#while-nobody-is-looking)
shows where they fit among the tests, the landing queue and the docs build.

## The routines

| Routine | What it does | Needs an agent | Suggested time |
| --- | --- | --- | --- |
| `self-improve` | Reads the day's commits and your workspace, gives three agents an ambitious change each in its own worktree, and has a fourth judge them. In the morning there is a report and three branches to merge, continue or delete. | yes | 00:45 |
| `consolidate` | The inward-facing twin of `self-improve`. Three agents work on what Field already has: a bridge between two systems, one shared form for several parallel ones, a system's missing feature, code quality with a number that moved, and docs that point at each other. It adds no new dependencies and takes no scout cards. | yes | 05:30 |
| `nightly-ci` | Builds `main` from clean, fixes Kotlin warnings that are new since the last run, then runs the full docs build and the smoke catalog as the test suite. Fixes go on a branch of their own, which it lands through the queue. | yes | 00:32 |
| `feel-bench` | Times first runs, reruns, edits and shader compiles 100 times over and compares them with your computer's baseline. It waits for the machine to go quiet first. | no | 23:00 |
| `weekly-changelog` | Writes the week's entries for the [What's New](changelog.md) page and sends them to the [landing queue](landing_queue.md). | yes | Sundays 21:30 |
| `completion-corpus` | Re-harvests the completion-corpus fixtures from `main`'s transcripts and templates and sends any change to the [landing queue](landing_queue.md) ahead of nightly CI. | no | 21:00 |
| `reap-worktrees` | Removes worktrees that are merged, clean and idle, and deletes rebuildable build output from idle ones. | no | every 4 hours |
| `docs-voice` | Reads the public docs pages that are new or have grown since its last run, revises their prose for voice and for a clear path through the page, and lands the edits through the [landing queue](landing_queue.md). | yes | Saturdays 14:00 |
| `docs-teaching-code` | Reviews new runnable examples and starting places for clarity, live editing and accurate API links, and lands its revisions through the queue. | yes | Wednesdays 14:00 |
| `scout` | Collects the day's links from Hacker News, lobste.rs, a list of feeds and searches for topics Field already works on, reads every page that might matter, and writes a card for each one worth bringing into Field: what it is, what Field would add, the figures a version in Field must reproduce, and its license. Every three days the cards become a digest you answer with yes, no or later. | yes | 19:15 |

None of the agent routines pushes, opens a pull request or commits on `main`. The routines that
land (`nightly-ci`, `weekly-changelog`, `completion-corpus`, `docs-voice`, `docs-teaching-code`)
land only through the queue. `self-improve` and `consolidate` never land anything: their work is
speculative and usually wants another round, so each leaves branches, a recommendation for each
(merge, continue or delete) and a preview of its docs or a demo Field for you to look at first.
Their `ROUTINE.md` says `lands: no`, and `land.py enqueue` refuses inside their runs. Their heavy
builds and tests, like everyone's, wait for the machine's
[load slot](landing_queue.md#one-heavy-job-at-a-time), so three agents at once take turns rather
than filling the machine. The
details, and the rules each run must follow, are in that routine's `ROUTINE.md` (for example [`routines/nightly-ci/ROUTINE.md`](https://github.com/OpenEndedGroup/Field4/blob/main/routines/nightly-ci/ROUTINE.md)).

## The Routines page

The page opens on the scheduler and on this machine's setup, then lists every routine beside the
one you have chosen.

![The top of the Routines page: Field's scheduler running seven routines, last woken just now, with Reinstall and Stop the scheduler; then This machine, where Claude Code signs in with a stored token for five routines and Codex with its own login for two, each with Test sign-in](assets/routines/overview.jpg)

The scheduler's line names the routines it dispatches, when it last woke, and the variables it hands
each run (by name only). **Reinstall** rewrites its `launchd` job and keeps those variables;
**Stop the scheduler** retires the job and keeps your choices. A schedule clash, such as a routine
that needs a quiet machine overlapping another, shows in yellow below.

### This machine

This section lists each agent that the routines you turned on will use, and whether it can sign in
with nobody there. Claude Code's everyday sign-in lapses after a few days, and a scheduled run cannot
renew it, so a Claude routine needs a token that lasts a year:

1. In a terminal, run `claude setup-token` and sign in in the browser it opens.
2. Copy the token it prints. The terminal may wrap it onto a second line; copy both lines.
3. Paste it into **This machine** and choose **Save and test**.

Field keeps the token in the scheduler's job file, readable only by you, and hands it to every run,
including one you start with **Run now**. It then asks Claude Code for one word, the way a scheduled
run would. If Claude Code refuses the token, the Claude row turns red, says when and why, and opens
the field for a new one, and it stays that way until a token passes. Codex signs in with what
`codex login` stored. **Test sign-in** asks either agent again whenever you like; a Codex test is one
short request, but Codex sends its whole instructions with it, about 20,000 tokens. A run that could
not sign in reads "could not sign in" in its history, since it did nothing else.

### Choosing when, and who runs it

Choose a routine in the list, and its **Schedule & runner** tab is where you decide whether Field
runs it on this machine, when, and with which agent.

![The Schedule & runner tab for Nightly CI: Field runs it is ticked, the schedule is 32 0 * * * (every day at 00:32), the runner claude, the model claude-opus-5-5 and the effort the agent's default, with Run now and Save; below, on black, what it runs as, its next run, its health, what schedules it (Field's scheduler, and a paused Claude scheduled task), what it is allowed and what it needs. The list on the left shows each routine's schedule, runner and recent runs](assets/routines/schedule.jpg)

Turn on **Field runs it**, and set the time if the suggested one does not suit you; the line under
the schedule reads it back in words. An agent routine also takes a runner (Claude Code, Codex or
Field's own AI4), a model and a reasoning effort. A routine can recommend all three in its
`ROUTINE.md`, and the recommendation shows in a field you leave empty; what you type wins, for this
computer. **Save** and **Run now** sit beside the settings, and while a run is going **Run now**
becomes **Stop this run**.

The facts underneath say what it runs as and when it runs next, how its last run went and what
schedules it, and what it is allowed and needs. Once a routine has finished a few runs here, they
also say how long it usually takes: the median, mean and standard deviation of the runs that
exited cleanly. While one is running, its clock ticks and a bar fills towards that median, then
stripes; more than one standard deviation past the median, both turn yellow, and the run is worth
a look.

### What a run is told

The **Prompt** tab shows the short prompt the agent is handed. It only points at the routine's
definition on `main`, so an edit to the routine reaches the next run without rescheduling anything.

![The Prompt tab for Nightly CI: the prompt the runner is given (run the routine unattended, the three paths, read routines/nightly-ci/ROUTINE.md and follow it, read the mailbox first), an empty standing note with Save note, and the start of ROUTINE.md in an editor](assets/routines/prompt.jpg)

Below it are a **standing note**, added to every run's prompt on this machine, and the routine's
`ROUTINE.md` and `PLAYBOOK.md`, which you can edit here. **Land this edit** puts your change on a
branch of its own and sends it through the [landing queue](landing_queue.md); runs follow it once it
is on `main`.

### Reading what a run did

The **Runs** tab lists every report and run log on this computer, newest first, with how each run
ended and how long it took; the list scrolls on its own, so the log you open stays close. The run going now is lit, with its clock and its bar; open its log and
it follows the run as it writes.

A Codex log opens folded. Codex's final answer comes first, as the outcome, and its messages along
the way read as formatted text. Each command it ran is one line: whether it worked, what it was,
how long it took and how much it printed, with failures in red. Open a line to see its output, and
a Markdown file it read appears formatted, with **raw** beside it.

![The Runs tab for the teaching-code routine: one scheduled run of 2 h 59 min. Its log is folded: 138 commands, 27 failed and 10 messages, with show the first 711,465 bytes, open all and close all; the outcome in a green-edged block (the Pinwheel Calculator lesson revised, 79 × 123 = 9717 reproduced, 10 of 357 code occurrences reviewed); then one line per command, failed ones in red, and Codex's messages between them](assets/routines/codex-log.jpg)

A long log starts from its last 256 kB; **show the first …** reads the rest. Claude's runs write
their reports as Markdown, and those read as documents. Here is the nightly CI report from its
journal:

![The Runs tab for Nightly CI with the night's journal report open: the heading Nightly AI-CI with the date, the verdict, the build and Kotlin warning sections, a triage table of three warnings with their class, the fix and whether it was verified, and the gate reds it fixed on its branch](assets/routines/report.jpg)

### Picking a run up again

Open a run's log, and two buttons sit above it. **Continue in Claude Code** (or **in Codex**)
opens that run's own conversation again in a Field terminal page, in the folder it ran in, so you
can ask what it was thinking or tell it to try something else; it signs in with the same token the
run used. Every run started by Field's runner from 3 December on keeps its session for this.
**Hand off to a new session** is for a run whose session is gone, or one too long to carry on
usefully: it writes a brief of the run (how it ended, what it said last, the branches it names and
what it left in its mailbox) and starts a fresh session of the same agent that reads the brief and
begins by telling you what the run did.

The same two are a command away: `python3 tools/routines.py resume <routine> <log>` and
`python3 tools/routines.py handoff <routine> <log>`, where `<log>` is a run's log under
`~/.afield/routines/<routine>/`.

Picking up a failed or interrupted run also marks it **picked up**, so the health check stops
raising it and you get no notification for it. That marks the run as taken over, not as finished
successfully. If you carry on some other way, say with `claude -p --resume` in a terminal, mark it
yourself with `python3 tools/routines.py picked-up <routine> <log>`.

### The mailbox

A routine writes to you when a run reaches a decision that is yours: the scout's digest of idea cards
every three days, or a branch it wants you to look at before it lands. On the **Mailbox** tab you
can answer a message as a whole, or select a passage and write a note beside it, so each part gets
its own answer. A routine's message is written in Markdown and shown formatted; **raw** beside it
shows the text as written, with your notes in the same places. You can also write a message of your
own.

Nothing you write acts at once. Your messages wait until that routine's next run, which reads them
before it does anything else and marks them delivered: a reply to the scout's digest tonight is read
at tomorrow's scout run. The routines that run a script, such as `feel-bench` and `reap-worktrees`,
do not read mail. For guidance every run should follow, use the standing note on the **Prompt** tab
instead.

### From a terminal

The same state is a command away, in your checkout:

```diffstatic {data-lang=bash}
:::static
python3 tools/routines.py status
```

```diffstatic {data-lang=text}
:::static
completion-corpus  every day at 21:00           command  last 2026-12-02: already current at 8e0ad65978
                   recorded: Runner exited 0 (expected 2026-12-02T21:00:00+01:00; timezone Europe/Paris)
                   scheduled here by: launchd
feel-bench         every day at 23:00           command  last 2026-11-25: skipped: load never held under 4 before 23:51 (load 5.91)
                   unscheduled: No scheduler found on this machine (expected 2026-12-02T23:00:00+01:00; timezone Europe/Paris)
nightly-ci         every day at 00:32           agent    last 2026-12-03: …
                   scheduled here by: Field scheduler
```

Each routine gets its last run, how that run's slot went (for example recorded, failed or
unscheduled) and which scheduler runs it here. This excerpt is from 3 December. If a routine that needs a quiet machine overlaps another routine at their suggested times,
`status` says so. A benchmark taken while three agents are compiling measures the agents.

## Running one from another scheduler

If you would rather a different scheduler ran a routine, the page's **Other schedulers** tab, and
`tools/routines.py install`, produce what that scheduler needs, in one of three forms. Schedule a
routine in one place only: the page warns you when two schedulers both run it. Field can see a
Claude scheduled task but not whether you have paused it, so for one of those the warning asks;
choose **It's paused** and the task stops counting until you say **It's back on**.

**An agent's scheduled tasks.** If your agent can schedule its own tasks (Claude Code's scheduled
tasks, for example), ask it to create one:

```diffstatic {data-lang=bash}
:::static
python3 tools/routines.py install self-improve --harness prompt
```

This prints a request to paste into the agent. The task it asks for has a short prompt that names
your checkout and tells the agent to follow `routines/self-improve/ROUTINE.md`. Because the prompt
only points at the routine, a change to the routine reaches the schedule the next night, with no
re-scheduling. Allow the task to edit files and run commands without asking: nobody will be there
to answer.

**launchd**, on a Mac:

```diffstatic {data-lang=bash}
:::static
python3 tools/routines.py install reap-worktrees --harness launchd --apply
```

This writes a LaunchAgent to `~/Library/LaunchAgents/` and loads it. Leave out `--apply` to see the
file first. The printed comment says how to remove it.

**cron**, anywhere:

```diffstatic {data-lang=bash}
:::static
python3 tools/routines.py install feel-bench --harness cron
```

This prints a line to add with `crontab -e`.

Both `launchd` and `cron` run `tools/routines.py run <name>`. A routine that needs no agent runs
its script directly. One that does is handed to an agent as a single session that may edit and
run commands in your checkout. The runner is the first of: `--runner` on that run, the registration
chosen for the routine on the [LLMs page](llms.md) (or its **Runs on** here), the one chosen for
**Routines**, `FIELD_AGENT`, the routine's own recommendation, then **Coding agent**, which is
Claude Code until you choose Codex, Pi or Field AI4. Each run's output is kept in
`~/.afield/routines/<name>/` for 30 days. To see what a run would start without starting it:

```diffstatic {data-lang=bash}
:::static
python3 tools/routines.py run nightly-ci --dry-run
```

!!! note "Long agent routines have mostly run as scheduled agent tasks"
    `self-improve` and `nightly-ci` run for hours and start agents of their own. They have been
    run night after night as an agent's scheduled tasks. Running them from `launchd` or `cron`
    through a one-shot agent session is newer. Try one with `run --dry-run`, then once by hand,
    before you leave it to the night.

## What they need

The agent routines use your agent's allowance: `self-improve` runs three or four agents for up to
four hours, and `nightly-ci` one agent for up to four. Each routine's `runtime-hours` is also
how late the scheduler will still start a slot it missed, say after the Mac slept. Both need the computer awake and on power.
`nightly-ci` also needs the display on, because the docs build captures GPU output. Each run
checks free disk space before it starts and skips the night if there is too little. That is 11 GiB
for `self-improve` and `consolidate`, and 36 GiB for `nightly-ci`, whose docs build and captures grow
a worktree by about 27 GiB. A built worktree takes 2 to 16 GiB, so if you run
the agent routines, run `reap-worktrees` too.

`feel-bench` compares each run with a baseline recorded on your computer. Until you have made one,
its result is "check not comparable". Record a baseline from three runs, as described in
[`dev_docs/testing/FEEL_BENCHMARKS.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/testing/FEEL_BENCHMARKS.md).

## Their memory

An agent routine starts every night with no memory of the last, so it keeps a journal. This is a
branch of its own (`nightly/journal` for `self-improve`, `nightly/consolidate-journal` for `consolidate`,
`nightly/ci-journal` for `nightly-ci`),
checked out beside your checkout. It holds a `SCRATCHPAD.md` of standing guidance, a backlog and
ideas not to try again, plus a report for every night. The routine creates the journal on its first
run. It stays on your computer: it is never merged into `main` and never pushed.

To steer a routine for one night, write to its mailbox on the Routines page. For standing
guidance, edit its journal's `SCRATCHPAD.md`: add a theme, a backlog item, or something it should
stop trying. To read a night, open `reports/<date>.md` there, then
`git diff main...<branch>` for each branch it recommends.

## Changing a routine

What a routine does is in `routines/<name>/ROUTINE.md`, and the long ones keep a step-by-step
`PLAYBOOK.md` beside it. Change them on a branch and land it like any other change, and the next
scheduled run follows the new version. A routine never rewrites its own instructions. When a run
learns something its playbook should say, it commits the change on a branch of its own and names it
in its report. The file format, and how to add a routine of your own, are in [`routines/README.md`](https://github.com/OpenEndedGroup/Field4/blob/main/routines/README.md).

## Where to go next

- [How Field Is Built](how_field_is_built.md#while-nobody-is-looking): where the routines sit among
  the tests, the landing queue and the docs build.
- [The landing queue](landing_queue.md): how a routine's branches reach `main`.
- [What's New](changelog.md): the entries `weekly-changelog` writes.
- [Building and Testing](building_and_testing.md): the gates `nightly-ci` runs, and the
  completion-corpus check that `completion-corpus` keeps current.
- [`routines/README.md`](https://github.com/OpenEndedGroup/Field4/blob/main/routines/README.md): the
  routine file format, the scheduler's configuration and how to add a routine of your own.
- [`routines/MAILBOX.md`](https://github.com/OpenEndedGroup/Field4/blob/main/routines/MAILBOX.md):
  what a run may post to you, and how it reads your answers.
- Open questions: a run's session is kept only from 3 December, so older runs can only be handed off;
  Pi is not yet a routine runner, though it can resume sessions the same way; and **Continue** opens a
  terminal of its own rather than a box on your canvas.
