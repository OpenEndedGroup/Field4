# Routines

Work that runs on a schedule, unattended, against this checkout: the overnight loops that improve,
test and benchmark Field, and the housekeeping that keeps their worktrees from filling the disk.
Each folder here is one routine. Field's own scheduler runs them: the operating system wakes its
dispatcher once a minute, and `/routines.html` (Welcome → AI → Routines) is where you choose which
routines it runs on this machine, when, and with which agent and model, read their run histories,
and answer their mailboxes. The public page is `public/docs/routines.md`.

| Routine | What it does | Kind |
| --- | --- | --- |
| [`self-improve`](self-improve/ROUTINE.md) | Three agents make ambitious changes in their own worktrees overnight; a judge writes the morning report | agent |
| [`consolidate`](consolidate/ROUTINE.md) | self-improve's inward twin: three agents improve code quality, existing systems' features and the paths between them; no new dependencies | agent |
| [`nightly-ci`](nightly-ci/ROUTINE.md) | Clean build of `main`, new Kotlin warnings fixed, the docs build and smoke catalog as the test suite | agent |
| [`feel-bench`](feel-bench/ROUTINE.md) | `tools/feel_bench.py` against this computer's baseline, once the machine is quiet | command |
| [`weekly-changelog`](weekly-changelog/ROUTINE.md) | The week's entries for the public What's New page, through the landing queue | agent |
| [`docs-voice`](docs-voice/ROUTINE.md) | A reader-focused language catchup for new and extended public docs | agent |
| [`docs-teaching-code`](docs-teaching-code/ROUTINE.md) | A runnable-example and starting-place catch-up | agent |
| [`completion-corpus`](completion-corpus/ROUTINE.md) | The completion-corpus fixtures re-harvested from `main` and landed, before nightly CI checks them | command |
| [`reap-worktrees`](reap-worktrees/ROUTINE.md) | Merged, idle worktrees removed; build output stripped from idle ones | command |
| [`scout`](scout/ROUTINE.md) | Links from HN, lobste.rs, feeds and topic queries; every plausible page read, a card for each worth bringing into Field, a digest every three days for Marc to answer | agent |

## The format

`ROUTINE.md` starts with a frontmatter block of flat `key: value` lines (values are literal, so a
regex needs no quoting), then the instructions a run follows.

| Key | Meaning |
| --- | --- |
| `name` | The folder name. |
| `title`, `summary` | What `/routines.html` and `routines.py list` show. |
| `kind` | `agent`: a coding agent follows the body. `command`: a scheduler runs `command` directly, no agent. |
| `runner` | Agent routines: the runner this routine recommends, `claude`, `codex`, `pi` or `field`. A choice for the routine, or for Routines, in the LLM registry wins over it. |
| `claude-model`, `codex-model`, `pi-model` | The model it recommends with that runner (for example `opus`, `gpt-6.2-sol`, `openai/gpt-6.1-sol`). |
| `effort` | The reasoning effort it recommends: `low`, `medium`, `high`, `xhigh` or `max`. |
| `command` | For `command` routines: an argv, relative to the checkout. |
| `schedule` | The suggested time, as five-field cron in local time. |
| `runtime-hours` | How long a run takes, used to spot clashes. |
| `quiet` | `yes` if the routine measures the machine and must not overlap any other routine. |
| `lands` | `no` if the routine's branches wait for Marc's review (self-improve, consolidate): `land.py enqueue` refuses inside its run. `yes` if it lands its own work through the queue (nightly-ci). |
| `branches` | A regex matched against the start of a branch name: the branches this routine's agents make (`^nightly/ci/\d`). When one bounces, `land.py` posts the bounce to this routine's mailbox even if someone else enqueued it. |
| `disk-gib` | Free space a run needs when it starts. |
| `needs`, `cost` | Plain words for the reader: what must be true, and what a run uses. |
| `journal` | The orphan branch an agent routine keeps its reports and scratchpad on. |
| `reports` | Where status finds past runs: `git:<branch>:<folder>`, `file:<glob>`, `log:<regex over main's commit subjects>`, or `runs` (only the logs `routines.py run` keeps). |
| `verdict` | A regex whose first matching group is a run's one-line outcome. |
| `status-command` | A command whose last line says how things stand now. |

The body is written to the agent (or, for a command routine, to an agent asked to run the command
when that is the only scheduler available). It uses `$REPO`, `$WORKTREE_BASE` and `$WORKSPACE`; the
scheduler's prompt says what each one is on this machine. A long routine keeps its step-by-step
playbook in a `PLAYBOOK.md` beside it, and may split off upper-case companions (`self-improve` has
`MISSION.md` for its build agents, `JUDGE.md` and `HISTORY.md`) so each reader loads only its part.

## Journals

An agent routine remembers across nights through its journal: an orphan branch (`nightly/journal`,
`nightly/consolidate-journal`, `nightly/ci-journal`) checked out under `$WORKTREE_BASE`, holding `SCRATCHPAD.md` (standing
guidance, backlog, what not to retry) and `reports/<date>.md`. The journal is that machine's state,
so it is never on `main` and never pushed; the routine creates it on its first run. The definition,
the playbook and the safety rules are here, on `main`, so they are reviewed and land like any other
change.

The review routines (`docs-voice`, `docs-teaching-code`) remember something different: which files
of `main` they have already reviewed. That lives on `main` itself, in `coverage.json` beside the
routine, and lands in the same commit as the batch, so it never claims work that bounced.
`tools/review_coverage.py` reads it (`status`), adds to it (`record`) and closes a finished range
(`complete`). Each entry is the git blob the file was reviewed as, so a file somebody changes later
comes back as *to revisit*, and only that change needs reading. Without it, a pass that ran out of
time left nothing behind, and the next one started again from the last whole-range trailer.

## Changing a routine

Edit the files here on a branch and land it. A scheduled run reads `main`'s instructions the next
time it starts. If the time changes, update the scheduler too. For `launchd`, run the install
command again to load the new calendar interval. A run never edits its own definition: when it learns
something the playbook should say, it commits the change on a branch of its own and names it in
its report.

`python3 tools/routines.py check` validates every routine; `tools/test_routines.py` runs it, so a
routine naming a script that does not exist fails the build rather than the night.

## Field's scheduler

```bash
python3 tools/routines.py install-scheduler --apply      # once per machine; the page has a button for it
python3 tools/routines.py configure nightly-ci --enabled yes --runner claude --model opus
python3 tools/routines.py status
```

This installs one macOS LaunchAgent, `com.field4.scheduler`, that runs `tools/routines.py tick`
every minute. With no names, `tick` dispatches whatever this machine's configuration enables:
`~/.afield/routines/config.json`, which the Routines page edits. An entry per routine holds

| Field | Meaning |
| --- | --- |
| `enabled` | Field's scheduler runs it. |
| `schedule` | Five-field cron that replaces the routine's suggested `schedule` on this machine (daily, weekly or every N hours). |
| (runner) | Who runs an agent routine is `routine.<name>` in the LLM registry (`tools/llms.py`, `/llms.html`): its registration, else `routines`, `FIELD_AGENT`, the routine's own `runner`, then `agent`. The routine's `<runner>-model` and `effort` apply when the registration names none. Entries written before the registry kept `runner`, `model` and `effort` here; the registry imported them. |
| `note` | A standing note from Marc, appended to every run's prompt. For a one-off, use the mailbox. |

launchd hands a job none of your shell's environment, so a variable every run needs goes into the
job itself: `install-scheduler --apply --env CLAUDE_CODE_OAUTH_TOKEN` asks for its value without
echoing it (or reads the first line of a piped stdin) and stores it in the job's
`EnvironmentVariables`. A run started from the page or a shell gets them too. The plist is written owner-only, a reinstall (the page's button included)
keeps what is there, `--unset-env NAME` removes one, and without `--apply` the printed job shows
names, never values. For Claude runs, make the token once with `claude setup-token`; the
interactive sign-in can lapse overnight. The page's **This machine** section takes the token
(whitespace removed, since the terminal wraps it), stores it this way and tests it;
`routines.py check-sign-in --runner claude|codex` is the same test: one short request, made the
way a scheduled run makes it. Its answer is kept in `~/.afield/routines/sign-in/<runner>.json` until the
job changes, so a refused token stays red on the page after a reload. A run whose log ends in a sign-in refusal reads "could not sign in"
in its history.

An older install that passed names (`install-scheduler docs-voice ... --agent codex`) keeps that
fixed list until it is reinstalled; the first configuration written keeps those routines on, with
that runner. Existing launchd, cron and agent-managed schedules keep working independently, and
the page says when a routine is scheduled twice. Move a routine to Field's scheduler only once its
previous schedule has been retired or paused. Field finds a Claude scheduled task by its prompt but
cannot see whether the app has paused it, so the page asks: **It's paused** records it in the entry's
`pausedElsewhere` (`configure <name> --paused-elsewhere "<scheduler>"`), and it stops counting as a
second scheduler until **It's back on** (`--resumed-elsewhere`).

Field reads the routine schedules on each wake. It checks the latest daily, weekly or every-N-hours
slot and starts work while the slot is still within `runtime-hours`. It records a claim before
launching, so a repeated wake or a restart won't replay a failed or interrupted slot. Each due
routine starts in a process of its own, so routines whose windows overlap (nightly CI, consolidation
and self-improvement all run through the small hours) run side by side; a `quiet: yes` routine waits
until nothing else runs, and nothing starts while it does. Runs record exit codes and deadlines in
`~/.afield/routines/<name>/`, and are bounded by `runtime-hours`. Claude runs may use the Agent tool,
which the routines that launch their own agents need. On its own, `claude -p` stops a run's
background agents 10 minutes after its last turn and exits 0; the runner sets
`CLAUDE_CODE_PRINT_BG_WAIT_CEILING_MS` to the routine's `runtime-hours`, plus the usage-limit wait below, so a run waits for its agents'
reports, and a run whose agents were stopped anyway reads "could not finish" on the page. A run
past its `runtime-hours` is stopped with everything it started, found by parent process: an agent's
shell commands each run in a process group of their own, and a Gradle build left behind would keep
the machine slot. The LaunchAgent runs at the standard process type, which every run inherits;
under `Background`, macOS gives a run's builds almost no CPU while they hold the machine slot
everything else waits on.

An agent run waits out a 5-hour usage limit and carries on by itself. For Claude the runner sets
`CLAUDE_CODE_RETRY_WATCHDOG`, so the refused request waits for the reset, in the run and in each of
its subagents, and nothing dies; **Continue** on the page opens a session with the same setting. Codex
exits at a limit, so the runner waits until the reset it named and resumes its session. The wait, at
most 5¼ hours, comes on top of `runtime-hours`. A limit that resets later than that, such as a weekly
one, still ends the run.

A routine runs under the same contract as an interactive session on this machine, because that
is where its playbook was written and proven. Claude runs with `--permission-mode auto` and every
tool, so what it may do without asking is decided by your own auto-mode rules in
`~/.claude/settings.json`, as in the Code tab or a terminal. Codex runs with
`--sandbox danger-full-access`. A machine whose Claude has no auto-mode setup refuses whatever
those rules would have allowed, so set that up before enabling a Claude routine there. Before
2026-12-04 a Claude routine ran with `acceptEdits` and a fixed list of ten tools. That night,
`Monitor` was denied and sleep-based waits were blocked, so three long runs lost their way of
waiting on a build. The lander's fixer keeps that narrower list.

Each wake also writes `scheduler-heartbeat.json`, which
the page reads to say whether anything is listening. On other systems, call
`tools/routines.py tick` from a system timer once a minute.

`start <name>` runs a routine now in the background (the page's **Run now**), and `stop <name>`
sends its runner SIGTERM, which ends the agent's whole process group and records exit 130. Editing
a `ROUTINE.md`, `PLAYBOOK.md` or companion on the page commits it on a branch `routines/<name>-<stamp>` off
`main` (git plumbing; no checkout is touched) and enqueues it with `tools/land.py`, so a routine's
definition changes the way everything else on `main` does.

With Codex the dispatcher uses ephemeral CLI sessions. Routines that seed worktrees and use the
lander need an executor that can run those repo commands.

## Picking a run up again

Each agent run keeps its session: the runner gives Claude a `--session-id` and writes it in the log
(`# session: claude <id>`), and Codex runs without `--ephemeral`, so its banner's `session id:` stays
resumable. `routines.py resume <name> <log>` checks the log is that routine's, sets the scheduler
job's environment and becomes `claude --resume <id>` or `codex resume <id>` in the folder the run used;
`routines.py handoff <name> <log>` writes `~/.afield/routines/<name>/handoffs/<log>.md` and starts a
fresh interactive session told to read it. The Runs tab runs either in a Field terminal page
(`continue` and `handoff` on `POST /api/routines/action`); `--print` shows the command instead.

When the log is the routine's latest run and that run failed or was interrupted, `resume` and
`handoff` first add `pickedUp: {by, at}` to `last-run.json`. Health then reports `picked-up`
instead of `failed` or `interrupted`, so `audit` exits 0 for it and `--notify` stays quiet. The
note acknowledges the failure; it does not claim the work then succeeded. `routines.py picked-up
<name> <log> [--by TEXT]` writes the same note for a run taken over another way, such as a
headless `claude -p --resume`.

## Mailboxes

Each routine has a mailbox, `~/.afield/routines/<name>/mailbox/`: what an unattended run leaves for
Marc to decide, and what he tells the next run. Every agent routine starts with
`tools/routines.py mail inbox <name>` and posts with `mail post`; the page's Mailbox tab is where
Marc reads and answers. The convention a run follows is [`MAILBOX.md`](MAILBOX.md).

## Adopting one through another scheduler

```bash
python3 tools/routines.py status
python3 tools/routines.py install self-improve --harness prompt      # paste into your agent
python3 tools/routines.py install reap-worktrees --harness launchd --apply
python3 tools/routines.py install feel-bench --harness cron          # a crontab line
python3 tools/routines.py run nightly-ci --dry-run                   # what a scheduler would start
```

`run` is what launchd and cron call. A command routine runs its command; an agent routine goes to
the agent the LLM registry picks for `routine.<name>` (`tools/llms.py`) as one unattended
session that may edit and run commands in the checkout. Its output is kept in
`~/.afield/routines/<name>/` for 30 days.

## Missing runs and catch-up

`python3 tools/routines.py audit` prints routine health and exits 1 when an adopted routine is
overdue, interrupted or has a failed runner attempt, and 2 when health is unknown. `status --json` exposes the same `health`
records. Daily, weekly and every-N-hours schedules use the local timezone (or
`FIELD_ROUTINE_TIMEZONE`, an IANA timezone such as `Europe/Paris`), explicit UTC offsets, and a
grace window of the routine's `runtime-hours` (at least one hour). Unsupported schedules remain
unknown. These times come from the routine definition; an external scheduler's actual configured
slot is not verified by discovering its prompt.

A dated external report proves an attempt on that day, including an explicit skip; it does not
prove scheduler timing or successful certification. A dated report cannot establish a particular
hourly slot. Completed older runner logs with a start time and exit line are checked against the
specific slot. Journal run reports are named `YYYY-MM-DD.md` (with an optional same-day letter,
with or without a preceding hyphen);
dated audits and archives do not count as runs. A routine whose only evidence is a commit on
`main` has unknown health when there is no new commit: it might have run with no changes.
The runner records start/completion timestamps and exit status, and an OS lock
separates a live runner from an interrupted attempt. Unfinished logs alone never establish success.

`python3 tools/routines.py run nightly-ci --catch-up` explicitly runs only the latest missing
slot, once. It does nothing during the normal runtime window, after a report or failed attempt,
or while another runner holds the lock. It never replays every missed night. Existing external
agent schedulers retain their journal locks and their own catch-up policy. A journal lock younger
than the routine's `runtime-hours` plus that wait (and never less than the 6 h after which the nightly-ci playbook
takes one over) leaves health unknown, blocks catch-up, and stops a scheduled run: that run claims
its slot and logs `# not run: journal lock ...`, so the scheduler does not dispatch it again. An
older lock cannot belong to a live run, so the next run deletes it and says so in its log, and a
run that ends without finishing (timed out, interrupted or failed) deletes the lock it wrote; on
2026-12-05 one timed-out night's leftover lock silently stopped the next. These independent locks
cannot eliminate races with an external scheduler. This command does not
install or alter a scheduler. The existing worktree-reaper schedule runs `audit --notify` after its
cleanup and sends a local macOS notification when an overdue, interrupted or failed state first
appears or changes. It stays quiet while the state is unchanged and on recovery. Unknown health
does not generate a notification; the audit returns 2 so other monitoring can surface it. Delivery
depends on the existing reaper schedule and macOS notification settings. If no reaper is scheduled,
run `audit` from another monitoring system to route its exit into that system's notifications.

`run` enforces a routine's declared `disk-gib` before launching its command or agent, and owns
keep-awake protection until that process exits. This initial check does not reserve filesystem
blocks or cover arbitrary concurrent writers. Smoke/docs runners separately coordinate their
declared disk claims and monitor the live environment. No new cleanup authority is granted.
