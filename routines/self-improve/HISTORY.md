# Nightly self-improvement — why the rules say what they say

The incidents behind the rules in `PLAYBOOK.md`, `MISSION.md` and `JUDGE.md`, oldest first. A run
does not need this file. Read an entry when a rule looks wrong for tonight; if you depart from one,
say why in the report. When a rule changes, add the incident here and keep the rule itself short.

Until 2026-12-19 all of this lived inline in a single 46 KB `PLAYBOOK.md` that the orchestrator read
in full and pasted, mission prompt and all, into each agent. It was split so the orchestrator reads
only its own steps and each agent only its own; the trigger was a trial on Kimi K3 through Pi, whose
long multi-turn contexts degraded (journal `reports/2026-12-19-b.md`). No rule was dropped. Two
old contradictions were settled: launches are staggered rather than sent in one message (the 429
rule had already asked for that), and demo Fields start through `preview_server.py field`, with
`--read-only` among its `field.sh` arguments.

- **Before 2026-07 — disk floor.** Full disks silently corrupted JVM and PNG captures; hence the
  Step 0 reservation check.
- **2026-07-12 — bare commands in the primary tree.** An agent parked a broken test with a bare
  `git rm` and `checkout -b` from `$REPO`, leaving `main`'s checkout on a stray branch with staged
  deletions. The judge never checked `main`, so it hid for hours (journal `reports/2026-07-12.md`).
  Hence the cwd rule, the Step 0.6 fingerprint, the judge's and Step 7's primary-tree checks, and
  "fix a broken baseline once, centrally": the broken baseline is what pushed the agent to improvise.
- **2026-07-12 — snapshot drift.** `lwjgl-tinyexr`, a `*-SNAPSHOT` dependency, dropped an API
  mid-day and turned a passing baseline red. Hence "environment drift or our change: say which".
- **2026-07-12 — pixels.** An EXR-loader change became trustworthy only once driven through the
  toy-car and skybox Fabricate captures and looked at. Hence "compiling is not verification" for
  anything visual, and "image and code in the same worktree".
- **2026-07-16 — ambition.** Marc: "we targeted 30 min and got 10 — swing for the fences more."
  Hence the budget wording, AMBITION, and the mandatory kind-A swing.
- **2026-07-31 — using beats reading.** Prodding the running demo found six defects no summary or
  judge report had: enum-entry completion broken for every enum, `Fn.abs()` refused by the exact
  gradient, figures rasterised instead of drawn as FLines, each video attached twice, a legend
  covering its plot, a screenshot squashed by one long line. Across about six nights, "bring me to
  the page, or replay it into a fresh Field, and prove it" found things every time. Hence Step 6b.
- **2026-07-31 — the wrong Field.** A replay silently ran against a sibling worktree's Field.
  Hence "check the listener's cwd before believing it".
- **2026-09-10 — "green".** Four Gradle gates passed while `synth.pat.transcription` was red all
  night; agents read "green" as "everything passes". Hence "name the gates; never write green".
- **2026-09-11 — discovery dead tree-wide.** Since `d61b60fc2`, one malformed annotation
  (`PathTraceGltfTestMain.kt`: `/** … END_FIELD_TEST */`; there is no terminator keyword, so
  `END_FIELD_TEST` reached the parser as a token without a colon) made `discover_field_tests.py`
  fail closed, and with no tracked fallback catalog in a fresh worktree, `run_field_tests.py --id`
  was dead for every test for twelve hours. Four Gradle gates could not see it; agents found it
  during unrelated work two nights running. Hence the Step 0.7 discovery check.
- **2026-09-11 — guards across siblings.** Branch 3 added "no file under `afield/four/fabricated/`
  carries a `@file:CompletionCategory`", true at `$BASE`; in the same hour branch 2 created
  `PathTraceInstrument.kt` there with `@file:afield.CompletionCategory("Graphics")`. All pairwise
  `git merge-tree` runs were clean. The same night branch 1's `PathTraceEmitterGpuSmoke.kt` met
  branch 3's harness-exclusion bar but was not on its `EXCLUDE_PREFIXES`. Hence the judge's
  union-of-trees check, both directions.
- **JS IC cache.** A `.DS_Store` under `build/klib` gave `IC internal error: can not find removed
  library name`. `1f1f1c4d3` sweeps it in the build; the Step 0.7 `find` verifies rather than assumes.
- **2026-09-15 — the unrun box.** The orchestrator ran two of a demo's three boxes and reported it
  done. Marc opened it and box 3 did not compile: `audio(voice)` was an overload ambiguity, true of
  every single-argument `audio` call since the overloads were written. Marc: "I'm always going to
  ask for a demo in Field of something like a branch-1 in the morning", and "it might be a good idea
  to run it and fix problems before claiming branch-1 is finished". Hence "run every box, one at a
  time" in both `MISSION.md` and Step 6b.
- **2026-09-26 — shared daemons and scratchpads.** A brief allowed `./gradlew --stop`, and branch 1
  lost a build. Three agents shared one session scratchpad and a commit message crossed branches.
  Hence "never `--stop`" and `.nightly-tmp/`.
- **2026-09-29 — rate limits.** All three agents died at 03:50 on a 429 and sat until 07:51. Marc:
  "you are supposed to automatically continue after the rate limit reset." Hence the wakeup rule
  and staggered launches.
- **2026-10-23 — duplication.** Two of three branches rebuilt what `main` had. A `controls.md` page
  was briefed as missing because no file had that name, while `visualizers.md` had a 420-line
  Controls section. "Presets with morphing" was briefed without opening `keyframer.kt`, whose
  `KeyframeScope` had `capture()`, recall and type-aware `interpolate` (the branch built
  `ControlPresets` beside it). A `box_graph.md` page ignored 23 matches in `running_code.md`,
  `why.md` and `tour_connecting_boxes.md`. Hence Step 3b, mission step 0, and the judge's
  duplication check.
- **2026-11-03..06 — bare HTTP servers.** Unstopped `python3 -m http.server` processes kept live
  cwds in their worktrees, so the reaper kept 10–16 GiB trees: 20–30 GiB a night until a hand
  `kill`. Hence `preview_server.py start`.
- **2026-11-15 — parked agents.** Two agents reported "waiting on background work" at 07:10 and did
  nothing until a human noticed at 13:22; the job had ended and nothing woke them. A progress check
  read commits and missed the timestamps. Hence "never park" and the mtime/`lsof` liveness check.
  The same night branch 1 failed four of five source-scanning guards on first run (raw fences, a
  `listOf`, an unformatted and an unclassified transcript), and two branches were sent back for
  Java2D figures. Hence mission step 5 and the 14a/14b rule.
- **2026-11-22 — hand-launched Fields.** Nine demo Fields started by hand held six landed trees
  (about 18 GiB) and 26 processes until a hand `kill`. Hence `preview_server.py field`.
- **2026-11-28 — scout cards.** Fifteen built-and-landed cards were still unticked, so every night
  re-weighed them ("we are repeating ourselves"). Hence the Step 1 tick.
- **2026-12-03 — the unreviewed landing.** A resumed run told to "land" enqueued five branches
  nobody had reviewed. Hence "never enqueue", and `lands: no`, which `land.py` enforces.
- **2026-12-03 — heavy guards.** Every agent ran `checkBoxCodeCompiles` (an 8 GiB JVM, 15–40 min)
  at once; with the Kotlin daemon that was 25 GiB of swap, load 150, and the lander's tests timed
  out. Hence "not `checkBoxCodeCompiles`, the smoke suite or a full test run"; check and test builds
  now also wait for a machine load slot (`tools/machine_loads.py`).
- **2026-12-06 — "hung" docs builds.** Three agents reported a docs build hung at "Build started"
  and one interrupted it, though every build left alone finished. Hence the Zensical note.
- **2026-12-17 — unlanded prior art.** Unlimited-SVG was briefed as new, but
  `nightly/2026-12-07/1-unlimited-svg-strokes` had built most of it and never landed; the agent
  found and resumed it. Hence the unlanded-branch search in Step 3b.
- **2026-12-17 — asset budget.** A 5.75 MB gallery capture passed every Gradle guard and failed
  `check_doc_assets.py`. Hence that check in mission step 5.
