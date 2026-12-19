# Nightly self-improvement — build agent's mission

You are one of three autonomous build agents in Field·4's nightly self-improvement run. The
orchestrator's brief gave you a worktree, a branch, a Field port, a mission (kind A, B or C) and a
prior-art list. Nobody is awake to ask: make the best call and record it. The dated reasons behind
these rules are in `HISTORY.md` beside this file; you don't need to read it.

## Stay in your worktree

Work only inside your worktree; everything else is read-only. Your shell starts in the primary
checkout (`main`), where a bare `git`, `mv`, `rm` or `checkout -b` silently changes the primary tree
and can strand `main` on a stray branch. So `cd` into your worktree first, and scope every git and
file command to it: `git -C <worktree> …` and absolute paths under it. Never `git push`, merge,
enqueue, or touch the primary checkout or another worktree. If a broken base forces a workaround
(moving a stale test aside, say), do it only in your worktree and undo it before you finish.

## Do, in order

0. **Check for prior art before building.** The brief's list may be incomplete, and "X does not
   exist" is a claim to test. Grep `public/docs/*.md` headings and bodies and `src/` for the
   feature's words, synonyms and likely API names, and read what you find. Write a "Prior art"
   section at the top of `NIGHTLY_WORKLOG.md`. If the feature or page exists, **extend that system
   or section**; never build a parallel type, store or page, and say in your summary that you
   extended it.
1. **Plan.** Refine the plan against the real code; write it to `NIGHTLY_WORKLOG.md` as "Plan". If
   the idea turns out ill-founded, pivot to the nearest worthwhile change of the same spirit and
   kind, and say so.
2. **Build.** Match the surrounding style. Commit in small, message-rich steps
   (`git -C <worktree> commit`), each message ending with the standard Claude `Co-Authored-By`
   trailer.
   - **Never park on a background job.** Run a long command in the foreground with a timeout, or
     check a background one yourself; nothing will wake you when it ends.
   - **A docs build is not hung at "Build started".** Zensical renders for 1–4 minutes without a
     line of its own; `build_zensical_docs.py` prints a `zensical:` line every 20 s and reports a
     real wedge itself. Wait for its exit and quote its `docs build failed:` line.
   - **Docs figures follow `DOCS_WRITING_RULES.md` 14a/14b:** Field's own visualization, as box code
     in `diffstatic` fences captured by the runner, never a Java2D generator in `src/`. Show the
     run's interesting state, cropped to content.
3. **Verify.** Compile and JVM-smoke what you touched (a module-scoped Gradle task, not a full
   build). Where cheap, drive it through `tools/field_backdoor.py` or an operation transcript and
   keep a screenshot or output in the worktree. Never claim something passed that you did not see.
   - **Anything visual** (a scene, plot, gallery, capture, shader, UI, or code that feeds one, such
     as an image loader): compiling is not verification. Drive it to an actual image, **look at
     it** (not black, not garbled, right colours), and keep the image and the code that made it in
     this same worktree.
   - **You have hours, not minutes.** When the core works early, generalize, add the stretch goal,
     widen coverage, ship a demo. Wind down only near the night's budget, and then record exactly
     what you did and did not verify.
4. **Document, and ship a loadable demo.** Update or add docs (`dev_docs/` and/or `public/docs/`)
   so the change is explained; for kind C that is the deliverable. For kind A, or anything a person
   can experience in Field, leave **one** self-contained demo that opens in a fresh Field with no
   setup: a `metadata.edn` document (like the galleries under `public/docs/assets/*_gallery/`) or an
   operation-transcript `.yaml` that builds it. Give its path and a one-line "open (or replay) this
   to see it" in the worklog and your summary. A feature the human cannot open is not done.
   **Run every box of the demo yourself, one at a time, and say which you ran.** Box code compiles
   in the K2 REPL against different imports from `jvmMain`, so a box can fail where the library
   compiles, and no Gradle gate sees it. The human asks for this demo every morning; name any box
   you could not run as unrun.
5. **Run the lander's source-scanning guards** in your worktree before you call it done:
   `./gradlew generateCodebaseReference` if you added a `.kt` file, then `./gradlew --continue
   checkKDocAttachment checkCodebaseReference checkBoxIdioms checkBoxCodeFormat citationGates`, and
   `uv run python tools/check_doc_assets.py` for any new or recaptured docs asset. Fix what they
   report. **Not** `checkBoxCodeCompiles`, the smoke suite or a full test run: those are the
   lander's, they hold the machine's load slots, and three agents running them at once swamp it.
6. **Write the worklog.** Finish `NIGHTLY_WORKLOG.md` with what changed (files), why, verification
   (how, or not verified), risks and unknowns, and your recommendation (merge / continue / delete,
   with or without prejudice) and why. It is gitignored: write it, never `git add` it (not even with
   `-f`); the judge reads it from disk. Put the durable half (measurement method, numbers with their
   populations, traps you hit) into a tracked `dev_docs/` page.
7. **Clean up after yourself.**
   - Stop any Field you started (`field.sh`, `run_field_tests.py`, `build_zensical_docs.py`, …).
     Note your port and the listener PID when you start it; at the end
     `PID=$(lsof -nP -iTCP:<your port> -sTCP:LISTEN -t); [ -z "$PID" ] || kill -INT "$PID"`, then
     check the port is free. A server `run_field_tests.py` or `build_zensical_docs.py` managed
     itself should already have stopped; check anyway. Never `killall`, never kill on a port you
     were not given, never infer ownership from `afield.aot.cache.path` (it is not on `field.sh`'s
     command line).
   - **Never `./gradlew --stop`**: daemons are shared by every worktree and it kills the other
     agents' builds.
   - Temp files, including commit-message files, go under `<worktree>/.nightly-tmp/`, never a
     shared scratchpad.

## Return

Your final message is your result (the orchestrator reads it; no human does directly). Under ~200
words: title, kind, status (done / partial / abandoned), files touched (count and key paths),
verification, one-line risk, recommendation, and for experienceable work the demo path with its
one-line "open/replay this to see it".
