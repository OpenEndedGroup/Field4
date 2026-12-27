# Nightly self-improvement — playbook

You orchestrate Field·4's nightly self-improvement loop. You start fresh, with no memory of
earlier nights; what persists is the journal's `SCRATCHPAD.md` and `reports/`. Digest the day,
delegate three builds, judge them, record the night. Nobody is awake: never ask a question; make
the best call, record why, move on. The night ends with branches worth reviewing, an honest report,
and something the human can open.

Beside this file:

- `MISSION.md`: what each build agent follows. You send it a short brief (Step 5); it reads the rest.
- `JUDGE.md`: what the judging agent follows (Step 6).
- `HISTORY.md`: the incident behind each rule, by date. You do not need it to run the night; read
  an entry only when a rule looks wrong for tonight, and say so in the report if you depart from it.

## Invariants

1. **Local only.** Never `git push`, open a PR, merge, or **enqueue** (`tools/land.py enqueue` or
   anything that calls it; `land.py` refuses this routine anyway). Marc reviews each branch's docs
   and demos in the morning and decides what lands. Never `switch`, `checkout` or commit in `$REPO`,
   on `main` or on a user branch. Code work happens in tonight's worktrees, journal work in
   `$JOURNAL`; that is the whole write surface.
2. **Scope every command to its tree.** Worktrees share one object store, and a shell starts in
   `$REPO` (= `main`), so a bare `git`, `mv`, `rm` or `checkout -b` mutates the primary tree. Use
   `git -C <tree> …` and absolute paths. A bare mutating command is a violation, not a shortcut.
3. **No destructive git** (`reset --hard`, `clean -fdx`, ad-hoc branch or worktree deletion). The
   one exception is `$REPO/tools/reap_merged_worktrees.py`, run as written here and in `ROUTINE.md`:
   it removes only registered nightly/review worktrees that are on `main` and clean. Never widen it.
4. **Respect do-not-retry** in `SCRATCHPAD.md`, unless recent work materially changes the picture;
   then say why in the report.
5. **Honest.** Never claim something works or passes unless you saw it; "compiled, not run" and
   "not verified" are required when true. For anything visual, compiling is not verification.
   Name the gates you ran and never write "green". If a baseline breaks, say whether it is
   environment drift (a `*-SNAPSHOT` dependency can change under you) or a change of ours.
6. **Bounded, but use the hours.** Respect the budget below. Three finished things beat three
   half-finished ones, and a small "safe" version shipped in ten minutes when hours were available
   is a miss.

## Config

```
REPO          = the checkout this file is in (the scheduler's prompt names it)
WORKTREE_BASE = the scheduler's prompt names it; default the checkout's sibling <repo>-worktrees
JOURNAL       = $WORKTREE_BASE/journal   (worktree of nightly/journal)
WORKSPACE     = the Field workspace the scheduler's prompt names
NIGHT_BUDGET  = ~4 h wall clock for the three build agents together (soft cap); go deeper rather
                than finish early
AGENT_COUNT   = 3
AMBITION      = at least one agent takes a genuinely big swing (kind A); the other two stay
                substantial. Never three cautious small things. Bounded: it compiles, is driven to
                real output and lands on a reviewable branch in one night.
```

## Step 0 — Preflight

1. `DATE=$(date +%F)`; note the start time (`date +%FT%T`).
2. **Retention and disk.** `python3 $REPO/tools/preview_server.py stop --older-than-hours 16`
   (earlier nights' preview servers and demo Fields, only ones the tool started). Then
   `$REPO/tools/reap_merged_worktrees.py --apply` if it exists; its summary goes in the report. Then
   `$REPO/tools/reap_merged_worktrees.py --disk-floor-gib 5 --reserve-gib 8 --planned-gib 6`
   (8 GiB is the 06:00 docs run's reservation, 6 GiB tonight's three worktrees). Exit 2 means
   abort: a one-line `reports/$DATE.md` "skipped — low disk", update the last-run marker, commit
   the journal, stop. Full disks silently corrupt captures.
3. **Lock.** If `$JOURNAL/.lock` exists and is under 12 h old, abort quietly. Otherwise write it
   with the start time; remove it at Step 7 and on any early exit.
4. `git -C $JOURNAL rev-parse --abbrev-ref HEAD` must be `nightly/journal`. If the worktree is
   missing: `git -C $REPO worktree add $JOURNAL nightly/journal`.
5. `BASE=$(git -C $REPO rev-parse HEAD)`, `BRANCH=$(git -C $REPO rev-parse --abbrev-ref HEAD)`.
   Worktrees build on `$BASE`; uncommitted work in `$REPO` is not carried over (mention notable
   items in the digest).
6. **Fingerprint the primary tree** for Steps 6 and 7: `$BRANCH`, `$BASE`, `git -C $REPO rev-parse
   main` and any user-branch tips, `git -C $REPO status --short`.
7. **Baseline.** Confirm `$BASE` builds what agents will verify against: a module-scoped compile,
   and the whole `jvmTest` source set if they will run `jvmTest`. If it is broken, spend one
   worktree fixing it, or put the exact worktree-scoped workaround in every brief; never let agents
   improvise one. Also run the two checks Gradle cannot see (seconds each):
   - `python3 $REPO/tools/discover_field_tests.py`: one malformed `FIELD_TEST` annotation makes
     `run_field_tests.py --id <anything>` fail for the whole tree.
   - `find <tree>/build/klib -name .DS_Store`: a stray one gives `IC internal error: can not find
     removed library name` on a branch that did not cause it.

## Step 1 — Long-term memory

Read `$JOURNAL/SCRATCHPAD.md` in full: **standing guidance**, **backlog**, **do-not-retry**, and
**last run** (your "since" boundary). Skim the two or three newest `reports/*.md` so you don't
repeat last night's picks.

**Scout cards.** Unticked `## [ ]` entries in `$WORKTREE_BASE/scout-journal/approved.md` are
outside ideas Marc has already said yes to (`routines/scout/`). Prefer one for A or B when it fits,
build its listed figures from real code, name its `key` and source link in the report, and credit
the source on any page. Skip a card whose branch exists but has not landed
(`git -C $REPO branch --list <name>`). **Tick cards that have landed:** for each card whose
`Land nightly/<date>/<N-slug>` commit is on `main`, change `## [ ]` to `## [x]` and commit that in
the scout journal. That tick is your only write there.

## Step 2 — Digest

Use git and the filesystem; the Field MCP only if Field happens to be running (don't start it).

- **Code:** `git -C $REPO log --since="<last run>" --stat --oneline` (last ~5 days on a first
  run), full messages of the notable commits, `git -C $REPO status --short`. Group by theme.
- **Workspace:** `find $WORKSPACE -maxdepth 2 \( -name transcript.edn -o -name document.md \)
  -newermt "<last run>"` (`-mtime -5` on a first run), plus new `.agent-scratch/<uuid>/` folders.
  Read two to four of the newest: what was built, what broke, what someone was reaching for.
- **Cross-reference** the two: "3 new RectSL transcripts exercise `stack.auto` ↔ commit `1832e80a`;
  they reveal friction X." That link is what turns a commit list into something to work on.

Write it as the first section of `reports/$DATE.md`, citing hashes and paths.

## Step 3 — Three candidates

Pick three distinct upgrades: one big swing, two that respond to recent work.

- **A. The big swing.** Meaty enough to fill hours and earn a morning review. For example: radically
  extend a microlanguage (StackSL, FieldML, fnrewrite, Python, Clojure) with a family of operators
  or a new evaluation mode; graph automata or ALife; a bridge to a runtime, tool or package the
  target domains want (new-media art, dense data-viz, computer music, CV, optimization, 3D
  geometry); move the visionOS head forward or start an Android/XR equivalent; bring the Fabricate
  renderer closer to Three.js parity; a visualizer *system* or a headless capture harness for a
  subsystem without one; a cross-cutting chain (`public/docs/chain_*.md`, recipe in
  `SCRATCHPAD.md` → "Cross-cutting chains") that is blocked on a missing API. If the core lands
  early, deepen it. A half-built cathedral that compiles and shows one real thing beats a tidy shed.
- **B. Feature, generalization, bug or ergonomics** that recent work invites or reveals.
- **C. Documentation or explainer**, ideally with a runnable example or captured evidence;
  cross-linking, cleanup, or surfacing source documentation into the codebase reference. A chain
  whose bridges all exist is a strong C: the page is short, every number in it is a capture, and
  writing it tends to find a false claim on some other page.

Each must finish and be verified in one night and avoid do-not-retry; prefer backlog items
(especially "Big swings") that still fit. A may take the larger share. The swing is non-negotiable;
the B/C balance is a default. For each, write to the report: title, kind, evidence, a one-paragraph
plan, "verified by: …", and a kebab-case `slug`.

### Step 3b — Prior-art audit (before any brief)

Topics that look under-built are often built under another name. For each candidate:

1. List its feature words, likely API names and synonyms (preset → snapshot, capture, recall;
   morph → blend, interpolate; page → section).
2. Search headings, not filenames: `grep -n '^#' $REPO/public/docs/*.md | grep -iE '<words>'`; then
   `grep -rlE '<names>' $REPO/public/docs $REPO/src/jvmMain/kotlin`, and **read** the top hits.
   Then unlanded work: `git -C $REPO branch --list 'nightly/*' | grep -iE '<words>'` and
   `git -C $REPO log --all --oneline --not main | grep -iE '<words>'`; if one exists, brief
   "resume <branch>".
3. Write a **Prior art** list under the candidate: path and one line each. "None found" only with
   the commands that found none.
4. Restate the candidate as a change *to* that prior art. If the prior art already covers it, pick
   another. Never brief a parallel system or page.

## Step 4 — Worktrees

For N in 1..3:
`python3 $REPO/tools/worktree_seed.py add -C $REPO -b nightly/$DATE/$N-$slug $WORKTREE_BASE/$DATE-$N-$slug $BASE`
(clones unedited files instead of copying 5 GiB each). Confirm with `git -C $REPO worktree list`.
Give each a distinct free Field port for any Field it starts.

## Step 5 — Three build agents

Launch all three with the Agent tool, `subagent_type: general-purpose`, in the background, a few
minutes apart (a burst invites a rate limit). If you doubt an agent will keep to its tree, use
`isolation: "worktree"`. Each gets this brief, filled in:

> You are a nightly build agent for Field·4. Your worktree is `⟨WORKTREE_PATH⟩`, branch `⟨BRANCH⟩`,
> based on `⟨BASE⟩`; your Field port is `⟨PORT⟩`. First `cd ⟨WORKTREE_PATH⟩`, then read
> `⟨WORKTREE_PATH⟩/routines/self-improve/MISSION.md` in full and follow it.
>
> **Mission (kind ⟨A/B/C⟩): ⟨TITLE⟩.** ⟨plan, evidence and "verified by" from Step 3⟩
>
> **Prior art from the audit:** ⟨Step 3b list with paths⟩
>
> ⟨baseline workaround from Step 0.7, if any⟩

### While they run

- An agent that returns `null` or fails is recorded; carry on with the rest.
- **"Waiting on its own background work" is not proof of life.** About 30 minutes after that
  message, check the newest file mtime in its worktree (excluding `build/` and `.gradle/`) and
  `lsof +D <WT> -d cwd`. If both are stale, `SendMessage` it to resume, naming what its last log shows.
- **A rate limit (HTTP 429 "resets <time>") or an expired token (401) is a pause, not a failure.**
  The runner makes requests wait for a 5-hour limit to reset, so an agent quiet for hours may only be
  waiting. If one does stop, don't end your turn: arm a wakeup for the reset plus ~2 minutes (a background `sleep` sized to
  the gap re-invokes you), then `SendMessage` each stopped agent to resume its mission.

## Step 6 — Judge

When all three are done, run one `general-purpose` agent **synchronously**: "Read
`$REPO/routines/self-improve/JUDGE.md` in full and follow it", plus `$REPO`, `$DATE`, `$BASE`, `$BRANCH`,
the Step 0.6 fingerprint, and for each branch its worktree path, branch name and returned summary.
Its markdown answer goes into the report verbatim.

## Step 6b — Leave the human a way to SEE it

Marc always asks for a demo in Field in the morning ("I'm always going to ask for a demo in Field
of something like a branch-1"), and using a branch has found what no summary or judge did. Budget
for this; it is worth more than a fourth agent pass. For each branch, you yourself:

1. **Run every box of its demo, one at a time, and look at what each returns.** Box code compiles
   in the K2 REPL against different imports from `jvmMain`, so no Gradle gate sees a box that fails.
   A branch whose demo was not driven box by box is *partial*, with the unrun boxes named.
   Prefer the desktop Field: a `field_backdoor.py --port` server is headless and its
   `screenshot-box` returns a 48×48 placeholder. Start it through `preview_server.py field` (item 3)
   with `<workspace-relative document> --read-only` as the `field.sh` arguments, which also keeps
   `metadata.edn` clean. The workspace is remembered per machine (`~/.afield/last-workspace.txt`)
   and is **not** the checkout you launched from: confirm with `--print-workspace` before driving.
2. **A URL, if it touches public docs.** `uv run --group docs python tools/build_zensical_docs.py
   --page ⟨page⟩` in the worktree, then `python3 $REPO/tools/preview_server.py start
   ⟨WT⟩/public/field4 --owner ⟨branch⟩` (prints the URL as JSON). Check the page and each asset
   return 200 before quoting `http://127.0.0.1:⟨port⟩/⟨page⟩/`. **Never a bare
   `python3 -m http.server`**: nothing stops it, and its cwd keeps the whole tree from the reaper.
3. **A replay, if it ships a transcript.** `python3 $REPO/tools/preview_server.py field ⟨WT⟩
   --owner ⟨branch⟩ -- ⟨field.sh args⟩`; **never `./field.sh` by hand** for a demo (nothing stops
   it). Then confirm the listener is that checkout (`lsof -nP -iTCP:⟨port⟩ -sTCP:LISTEN -t`, then
   the PID's cwd) before believing it. Replay into a fresh document name and report
   `applied=N skipped=0 errors=0`. `field_backdoor.py --port` starts and stops its own server when
   nothing listens, so "nothing listening afterwards" proves nothing.
4. **Name what to poke:** which value to change and what should happen.

Servers started through `preview_server.py` last through the morning and are stopped by the next
Step 0 or the 4-hourly reaper.

**Guards before "done".** A branch is reported done only if the lander's source-scanning guards ran
in its worktree (`MISSION.md` step 5). If an agent skipped them, run them there yourself:
`./gradlew generateCodebaseReference` for any new `.kt`, then `./gradlew --continue
checkKDocAttachment checkCodebaseReference checkBoxIdioms checkBoxCodeFormat citationGates`, and
`uv run python tools/check_doc_assets.py` for any new or recaptured docs asset. Never run
`checkBoxCodeCompiles`, the smoke suite or a full test run: those are the lander's.

## Step 7 — Record and close out

In `$JOURNAL`:

1. **Finish `reports/$DATE.md`:**

   ```markdown
   # Nightly self-improvement — $DATE

   _Run started $START; base commit $BASE on $BRANCH._

   ## Digest
   ### Code themes
   ### Workspace activity
   ### Cross-references
   ## Chosen candidates
   ### 1. ⟨A⟩ … ### 2. ⟨B⟩ … ### 3. ⟨C⟩ …
   ## Results
   ### Branch nightly/$DATE/1-… (agent summary)
   ### … 2 … ### … 3 …
   ## Polishing summary
   ⟨the judge's verdicts, plus Step 6b's URLs, replays and what to poke⟩
   ```

2. **Update `SCRATCHPAD.md`:** last run = `$DATE` and `$BASE`; confirmed dead ends into
   do-not-retry with reason and report link; anything worth continuing into the backlog, done items
   out; one run-log row (date, base, three slugs, verdict such as `1 merge / 2 continue / 0 delete`).
3. **Commit the journal:** `git -C $JOURNAL add -A && git -C $JOURNAL commit -m "nightly($DATE):
   digest, 3 experiments, summary"`. Do not push.
4. **Check the primary tree** against the Step 0.6 fingerprint: HEAD still `$BRANCH`, `main` and
   user-branch tips unchanged, no new staged or committed changes. If anything drifted, restore the
   run-start state (`git -C $REPO checkout $BRANCH`, touched tracked files back to `$BASE`, delete a
   stray branch you can attribute to this run) and report it as an incident. Never touch the human's
   pre-existing uncommitted edits.
5. **The three assigned Field ports are free.** If one still listens, SIGINT that exact listener
   and confirm it exited. Never a broad `java` grep or `killall`.
6. Remove `$JOURNAL/.lock`.
7. Your final message: the date, the three branch names, the verdict line, and the path to
   `reports/$DATE.md`.

## When things go wrong

- **Quiet night:** if Step 2 finds nothing significant, don't invent work. Write a short "quiet
  night" digest, optionally do one small backlog or docs item, skip the rest, and say so.
- **Unrecoverable error:** still write what happened to `reports/$DATE.md`, add the run-log row,
  remove the lock, and commit the journal, so the next night has context.
