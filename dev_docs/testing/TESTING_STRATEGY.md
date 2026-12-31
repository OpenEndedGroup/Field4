# Field Testing Strategy

This is the canonical testing map for Field. Start here when deciding how to
verify a change, add regression coverage, or debug a failing automation run.

Always run agent-facing Python tooling through the repo uv project. The
backdoor, UI runner, and docs runner need the same dependency environment.
Browser screenshots and UI regressions do not require the Python `playwright`
package in that environment; they go through `tools/field_backdoor.py` and
Field's JVM/server-owned Playwright instance. If `python -c "import playwright"`
fails, that is not a valid reason to skip `--with-playwright`,
`tools/run_ui_regressions.py`, or docs capture checks.

## Fast Command Matrix

| Situation | Command | What it proves |
| --- | --- | --- |
| Kotlin/JVM compile check | `./gradlew compileKotlinJvm` | Source compiles without starting the full app UI. |
| Fast JVM-only unit tests | `./gradlew fastTest` (narrow with `--tests 'afield.geometry.*'` or `-PfastTestRoots=src/personal/fastTest`) | kotlin.test classes in `src/jvmFastTest` and every personal/extension `fastTest` root pass, without jvmTest's compilation or a Field server. |
| Complete compiler-warning audit | `./gradlew --no-daemon --rerun-tasks warningGates` | Force-compiles the JVM, JS, JVM-test, and standalone default-completion source sets so incremental caching cannot hide warnings. |
| Complete deterministic repository certification | `./gradlew certify` | Runs the full `check` graph with continuation enabled, so JVM/JS tests, documentation contracts, generated-source drift guards, and Python tool tests all receive a verdict even when an independent task fails. Benchmark/measurement fixtures remain excluded. |
| Generated artifacts and documentation contracts before commit | `uv run --project . --frozen python tools/check_staged_generated_artifacts.py` | Selects every generated-artifact or citation/documentation guard affected by staged paths and rejects a worktree/index mismatch. Install it as the shared pre-commit and post-merge hooks with `uv run --project . --frozen python tools/install_git_hooks.py`; both hooks use this same pinned interpreter. |
| All artifact and documentation-contract guards | `uv run --project . --frozen python tools/check_staged_generated_artifacts.py --all` | Runs every registered guard with Gradle `--continue`, so independent failures are reported in one pass. |
| Tests left the tree clean | `./gradlew jvmTest` | `checkTestTreeWrites` runs automatically after every `Test` task and fails on any write into a tracked path, including a rewrite whose bytes did not change. |
| Opt-in JVM measurements | `./gradlew jvmMeasurements -i` | Slow, non-asserting measurement fixtures regenerate publishable timing/search evidence. |
| Backdoor can start/attach Field | `uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9477 --command status` | Field server, websocket, scratch setup, and logs are reachable. |
| One runtime snippet | `uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9477 --command 'new-box --name Test' --command 'run @last --file path/to/snippet.kt'` | Live-code execution, stdout, display events, and runtime errors. |
| FIELD_TEST catalog | `uv run --project . --group backdoor python tools/run_field_tests.py --refresh-catalog` | Annotated examples and smoke tests still execute. |
| Browser UI regressions | `uv run --project . --group backdoor python tools/run_ui_regressions.py --port 9490 --timeout 45` | Monaco, command palette, panels, controller outputs, focus, and screenshots. |
| One UI regression | `uv run --project . --group backdoor python tools/run_ui_regressions.py --id macro-transcript-panel --port 9680 --timeout 45` | Focused browser workflow while iterating. |
| One browser screenshot smoke | `uv run --project . --group backdoor python tools/field_backdoor.py --json --with-playwright --port 9477 --command 'new-box --name Visual' --command 'run @last --value "display(\"main\", \"<div>hello</div>\")"' --command 'screenshot-box @last /tmp/field-smoke.png'` | Server-owned Playwright can render and capture a box. |
| Docs native prerequisite preparation | `./gradlew buildDocsNativePrerequisites` | Builds Ceres and TetGen, checks Manifold and JEP, and reuses checksummed source archives from a clean-safe cache shared by worktrees. |
| Docs without captures | `FIELD_DOCS_RUNNER_MODE=never uv run --project . --group docs python tools/build_zensical_docs.py --clean` | Zensical content renders without starting Field. |
| Docs incremental captures | `FIELD_DOCS_RUNNER_MODE=incremental FIELD_DOCS_RUNNER_PORT=9477 uv run --project . --group docs python tools/build_zensical_docs.py` | Changed/missing examples recapture through Field. |
| Docs strict recapture | `FIELD_DOCS_RUNNER_MODE=strict FIELD_DOCS_RUNNER_PORT=9477 uv run --project . --group docs python tools/build_zensical_docs.py` | Runner/API changes invalidate cached captures. |
| Full docs recapture | `FIELD_DOCS_RUNNER_MODE=always FIELD_DOCS_RUNNER_PORT=9477 uv run --project . --group docs python tools/build_zensical_docs.py --clean` | Regenerates eligible screenshots/videos; captures protected by disabled or unavailable profiles are retained. |
| Capture freshness audit | `uv run --project . --group docs python tools/docs_capture_audit.py --repeat 2` | Separates identical/jitter, reproducible layout reflow, stale renders, and nondeterministic captures; `layout` remains a failing, non-adoptable verdict. |
| Offline asset check | `uv run python tools/check_offline_assets.py` | Canonical offline viewer assets are present and generated copies are not tracked. |
| Field Audio core | `./gradlew fieldAudioCoreTest fieldAudioDocsCheck` | Opt-in service tests and contract drift check; no worker environment or model checkpoint. |
| Field Audio analysis | `./gradlew fieldAudioAnalysisTest` | Opt-in Python 3.10 librosa/Basic Pitch environment and import check. |
| Field Audio AudioCraft import | `./gradlew fieldAudioAudioCraftImportTest` | Opt-in pinned PyTorch/AudioCraft environment; checkpoint access is forced offline. |
| Field Audio model smoke | `FIELD_AUDIO_ALLOW_MODEL_DOWNLOAD=1 ./gradlew fieldAudioModelSmoke` | Explicit heavyweight MusicGen-Style checkpoint download/load. |

Full-recapture runtime is a measured capacity input, not a fixed one-hour promise. On 2026-09-04,
`docs_capture_audit.py --inventory` counted 531 runner-managed assets. A quiet two-run audit of the
DataFrame page rewrote three captures in 77.5s and 78.1s (about 26s per rewritten asset); even the
historical best whole-corpus rate of 7.5s per asset now exceeds an hour at this corpus size. Nightly
planning therefore uses a four-hour envelope and must remeasure rather than presenting a partial
run as a completed full recapture.

Use custom high ports for automation. Avoid the default `9092` unless you
explicitly want to attach to a developer-owned Field. This applies to tests too: a test that
runs `field.sh` without `PORT` meets `run_field`'s preflight, which refuses to start when
`https://localhost:9092/health` answers. `tools/test_field_sh_launcher.py` failed over 150 of
its subtests that way on any machine with Field open, until its sandbox started passing a free
`PORT`.

The Python tool suites (`uv run --project . --group backdoor python tools/run_python_tests.py`,
the Gradle `checkPythonTools` task) run each `tools/test_*.py` module in its own process, several
at once: about 2 minutes for all of them. Opt-in live classes inside them are skipped there: `LiveMacroErrorContractTests`
(`tools/test_field_backdoor.py`, `AFIELD_RUN_LIVE_BACKDOOR_TESTS=1`) drives a real Field through the
macro and transcript verbs and pins the error-reporting contract (exit code, `ok`, `errors=N`, the
failing box) for six failure cases and a control. The lander picks guards by changed path
(`guards_for_paths` in `tools/check_staged_generated_artifacts.py`). `checkPythonTools` is selected
by Python tooling, build files, and the corpora some suites read (demos, the generated reference
pages, the completion scrape). When only corpora changed, it runs only the suites that name that
corpus (`python_tool_modules_for_paths`); `--all` or a run with no change list runs every suite. A
branch that lands green has therefore not necessarily run every `tools/test_*.py`, which is how the
(since retired) `CARRIER_PAGES` ledger in `tools/check_doc_offline_links.py` stayed stale on `main`
after f9f3910c5. If you touch `field.sh` or a page those suites read, run the suite yourself before
enqueueing.

Incremental capture keys hash capture-affecting syntax from
`public/docs_hooks.py`, not its diagnostic prose, logging calls, or
failure-report-only helpers. Those helpers have focused Python tests; editing a
post-mortem no longer invalidates every successful capture, while operational
runner edits still change the key.

Run the command matrix **serially within one checkout**. The smoke, UI, and docs
entrypoints acquire `.field-backdoor/verification.lock`; if another supported
verification command is active, they print its owner and wait with heartbeats.
This is intentional: all three compile into or execute from the same Gradle/Kotlin
outputs, and concurrent builds can corrupt incremental-compiler backups and class
directories. Since 2026-09-28 raw `./gradlew ...` honours the lock too
(`settings.gradle.kts`): while another live process holds it, a build prints
`WAIT gradle: waiting on verification lock held by {...} for N min` every minute and
continues when it is released. The wait has no limit unless
`AFIELD_VERIFICATION_LOCK_WAIT_SEC` is set (a fixed give-up made a long guard ahead
in the queue into a red of its own). Builds the owner
itself spawns carry `AFIELD_VERIFICATION_LOCK_OWNER=<owner pid>` and go straight
through. `AFIELD_VERIFICATION_LOCK=fail` stops immediately instead of waiting,
`AFIELD_VERIFICATION_LOCK=off` disables the check, IDE sync never waits, and a lock
file naming a dead (or reused) pid is ignored as stale.

That check only waits on a wrapper; it never stopped two raw builds from
overlapping, which crashed `compileKotlinJs` (Fir2Ir) beside `checkBoxCodeCompiles`
on 2026-11-28. Since 2026-11-29 every root build also *holds*
`.field-backdoor/gradle-build.lock` (an OS file lock, so a dead daemon cannot leave
it stale) from settings evaluation to build end, printing
`WAIT gradle: waiting on {holder pid, command, tasks} (holds gradle-build.lock) for N min`
while it waits; the same `AFIELD_VERIFICATION_LOCK` modes and wait rule apply. A wrapper
that starts while one is held says so (`gradle_build_lock_holder` in
`tools/verification_runtime.py`). A task that runs an app releases it as it starts:
every task in the `application` group and any task setting
`extra["afield.releasesBuildLock"] = true` (`runJvm` does). Checks, generators and
tests keep it, since they load classes from `build/` lazily. Processes a build forks
carry `AFIELD_GRADLE_BUILD_LOCK_TOKEN`, so a nested `./gradlew` here goes through.
`AFIELD_RUN_GRADLE_LOCK_TEST=1 uv run --project . python tools/test_gradle_build_lock.py`
checks it against the real build.

Both locks are per checkout, so nothing stopped five checkouts from running their heaviest
guards at once: on 2026-12-03 five `checkBoxCodeCompiles` JVMs (8 GiB heaps), one per agent
worktree, ran beside an 11 GiB Kotlin daemon, 25 GiB went to swap, load reached 150, and the
lander's own `test_docs_notes` timed out. Since then heavy jobs also take a **machine-wide load
slot** (`tools/machine_loads.py`): the smoke, UI and docs wrappers inside `verification_lock`
(after the checkout lock), and any Gradle build that asks for a `check*`, `*Test(s)`, `*Gates` or
`build` task (`settings.gradle.kts`, after the build lock, through `machine_loads.py hold`).
`AFIELD_MACHINE_SLOTS` (default 2) is how many slots the machine has, and a job takes as many as
its weight (`machine_loads.weight_for`): `checkBoxCodeCompiles`, the smoke catalog and a full
`FIELD_DOCS_RUNNER_MODE=always` docs build (no `--page`) take two, so two 8 GiB jobs never run
together; everything else takes one (`AFIELD_LOAD_WEIGHT` / `hold --weight` overrides). Until
2026-12-08 there was one slot, and nightly-ci's two-hour recapture starved every agent two nights
running. Waiters are served strictly by priority, then arrival: nobody takes a slot a waiter ahead
of it still needs, so later light jobs never overtake a waiting heavy one, and the lander runs with
`AFIELD_LOAD_PRIORITY=0`. A slot is a kernel lock on
`~/.afield/loads/slot-<n>.lock`, so a dead holder frees it; its text names the holder (label,
checkout, branch, `FIELD_ROUTINE_NAME`, agent). A waiter prints `WAIT machine slot: N min, held by
<routine> · <label> · <branch> in <checkout>` every minute. Jobs a holder starts carry
`AFIELD_MACHINE_SLOT_TOKEN` and run inside its slot; `AFIELD_MACHINE_SLOT=off` skips it, except under a routine
(`FIELD_ROUTINE_NAME` set), where it prints `REFUSED ...` and takes the slot anyway.
`machine_loads.py status` lists holders and waiters, and the lander's `status --watch` shows them
under "loads", with the JVMs over 1 GiB that run outside any slot. `run_python_tests.py` gives the
suites a private loads directory, so a test never waits on the machine's real slot.

The Runloop watchdog (`BoxInterrupt.Watchdog`) interrupts box code after its
allowance (30 s by default) only once the Runloop thread has spent half of it on
CPU, or at four times the allowance regardless, so a host-load starvation stall is
reported (with CPU ms, wall ms and load average) rather than read as a hung box.

Python tool tests that start processes run at that load too, so they wait on conditions, never on
a stopwatch. `tools/test_routines.py` has a `wait_until(condition, timeout=60)` helper that polls
on a monotonic deadline and returns at once when idle; prove concurrency with a rendezvous (each
child exits 0 only if it sees the other start) rather than "started within 1 s"; and when a test
needs a timeout to fire *after* a child has started, lengthen the cap until it has. A plain CPU
burner rarely reproduces these reds, because the cost under load is process start-up. Model it
instead with a `sitecustomize.py` on `PYTHONPATH` that sleeps a random 0–6 s at each Python start:
on 2026-12-05 that failed the capped-run test 3 of 6 runs before the change and 0 of 6 after, and
30 busy loops on 10 cores failed nothing either way. Each rewritten test was checked against a
deliberate break in `tools/routines.py` (sequential dispatch, no descendant kill, a no-op `stop`).

Smoke `expect.outputContains` / `outputNotContains` inspect emitted text only:
`output` and `peer-output` HTML, `set-output` values, and notification text. Source
echoes, topology updates, output controls, and batch envelopes are not output
evidence. Use `eventKinds` to assert a protocol event rather than its rendered
content. A substring check establishes presence, not a row-to-value relationship;
pair it with a behavioral assertion when that relationship is the claim.

### Continuous verification prerequisites

The smoke and docs capture runners check the checkout volume's free space on every
15-second sample, on all operating systems. The default protected floor is 8 GiB.
Configure `FIELD_VERIFY_DISK_FLOOR_GIB`, `FIELD_VERIFY_DISK_RESERVE_GIB` (default 0),
and `FIELD_VERIFY_DISK_PLANNED_GIB` (default 0) with finite non-negative GiB values.
Before the first action, free space must cover **floor + reserve + planned growth**;
throughout execution it must cover **floor + reserve**. Planned growth is charged
once per runner invocation, not once per capture. Admission is serialized across checkouts
on the same volume under `~/.afield/verification-budgets/` (override the metadata location with
`FIELD_VERIFY_BUDGET_DIR`). Active runners' reserve and planned-growth claims are added to the
highest protected floor. Claims retain their full declared amounts until close: observed volume
loss cannot safely be attributed to one claimant. OS locks expire after a crash, allowing stale
claim metadata to be reclaimed without guessing from PID or age. This is deliberately conservative.
Zero planned growth means no
growth estimate was supplied, not that the run is expected to allocate nothing.

**Node for the JS harnesses.** A Python tool or test under `tools/` that runs JavaScript takes its
`node` from `verification_runtime.field_node(repo)`, never `shutil.which("node")` or a bare
`"node"`. `AFIELD_NODE` / `NODE` is honoured verbatim; otherwise it takes the first candidate that
starts and reports at least `NODE_MINIMUM_MAJOR` (16): every `node` on `PATH` in order, Gradle's
`.gradle/nodejs` downloads, nvm installs, then Homebrew. With none it returns `None` and a reason
naming the floor and each rejected binary, which tests pass to `skipTest`. So an nvm default of
v10 first on `PATH` no longer fails the JS suites with a `SyntaxError` in a temp file.
`run_field_tests.py` exports what it finds as `AFIELD_NODE`, which the JVM's `NodeTool` honours.
`NodeTool.DEFAULT_MIN_MAJOR` is the same floor (16), and
`test_verification_runtime.NodeFloorAgreementTests` fails if the two numbers part.

Generated blocks are checked, not only written: `python tools/guard_corpora.py --check` exits 1
without printing when `dev_docs/GUARD_CORPORA.md` is stale (`tools/test_guard_corpora.py` asserts
the same in `checkPythonTools`, and `land.py precheck` / the lander regenerate it with `--write`).

Budget the expected **whole-run volume loss**, including build outputs, downloads,
temporary files and concurrent writers, not merely the checkout footprint. The
2026-09-21 nightly observed about 22 GiB of volume loss against 6.82 GiB in its three
worktrees: a six-GiB worktree estimate was not a sufficient run budget. The monitor
records initial/minimum free bytes and maximum observed volume loss in the environment
report; these are shared-volume measurements, never an attribution to Field or an
estimate of reclaimable space. Sampling cannot prevent a sudden loss between probes
or reserve actual filesystem blocks. A low/unknown disk reading refuses new work or
interrupts an owned capture/test; it never deletes anything. Raw Gradle, standalone
backdoor and UI-regression commands are not covered by this smoke/docs monitor.

On macOS each smoke/docs monitor owns `caffeinate -dims -w <runner-pid>` until close;
`tools/routines.py run` also covers the agent's build gaps. There is no fixed keep-awake timeout.
The environment report records its owned PID and whether it is active or could not start.
Idle-sleep prevention does not override lid closure or replace the continuous prerequisite checks.

The smoke and docs capture runners sample power and display state every 15 seconds,
including while starting Field and between tests. Long verification requires AC or
at least 80% battery. The smoke runner applies that rule by test size
(`smoke_size` in `tools/discover_field_tests.py`). A test is **short** when its `timeoutSec` is
at most 60 (the default is 20), and short tests run on battery at any charge. A test is **long**
when its `timeoutSec` is over 60 or its annotation says `size: long`; a long test is NOT RUN below
80% on battery, and loss of power during it is an interruption. `size: short` with a budget over 60
is a discovery error, so an unmarked slow test stays gated. `--allow-battery <id>` (repeatable, and
only for selected ids) runs a named long test on battery anyway. Each result records its `size` and
`requiresPower`. Native prerequisite builds are gated whenever any selected test is. The docs runner
keeps the AC-or-80% rule for every capture. A native-window capture or `graphicsContext` smoke also needs
an online primary display; standalone JVM smokes opening a `Window` declare
`requiresDisplay: true` in their `FIELD_TEST` annotation. Headless Playwright
captures (`box`, `window`, `editor`, `ui`) do not need a physical display merely
because they capture a browser. Optional GPU compute without a window is not
automatically classified as display-dependent.

Unknown macOS probe results fail closed. Other operating systems are explicitly
reported as unsupported by the power/display probe (disk checks still apply); they
are not claimed certified by a macOS check. A closed laptop lid with a working external primary display is
not rejected solely because of the lid state.

Missing prerequisites yield **NOT RUN**, and observed loss during a test yields
**INTERRUPTED**, even if the prerequisite returns before the test finishes. Neither
is a pass, an accepted product failure, or a completed coverage-ledger entry. Smoke
reports include `environmentIncomplete`, `complete`, and environment observations;
an environment-incomplete run exits 2 (ordinary test failures still exit 1).
Independent headless cases continue when only the display is absent.

The monitor also records observation gaps over 45 seconds, with matching macOS
Sleep/Wake log entries when available. A gap can be sleep, scheduling delay, or a
clock change: it is not labelled sleep without evidence, and is never silently
subtracted to produce a guessed active runtime. Interrupted smoke timings are
`durationMs: null`, with a separate `observedWallMs`.

Docs record each affected page/block in `build/docs-environment.json`, continue
other fences, and finish nonzero if anything was not run or interrupted. Interrupted
captures lose their cache certification; existing images are not evidence of a new
pass. HTML-only `FIELD_DOCS_RUNNER_MODE=never` builds do not require these capture
prerequisites. Warm-session requests are checked before and after their bounded
request; the normal per-process path also interrupts its owned child during the
request. No monitor changes power settings or kills an unrelated Field process.

The Field Audio rows are deliberately not dependencies of `check` or the docs builder. Field's
published reference is the committed `public/docs/field_audio_service_reference.md`; ordinary docs builds
use it unchanged even when the private submodule is not initialized. Refreshing that snapshot is
an explicit integration operation: `./gradlew fieldAudioDocsRefresh`, followed by
`./gradlew fieldAudioDocsCheck`. The model smoke refuses to run unless
`FIELD_AUDIO_ALLOW_MODEL_DOWNLOAD=1` is present.

## Testing Layers

### 1. Compile and Static Sanity

Use `./gradlew compileKotlinJvm` for ordinary Kotlin/JVM compile confidence.
For frontend-sensitive work, remember that the UI is Kotlin/JS plus resource
JavaScript; a compile pass does not prove browser behavior.

For a warning census, use `./gradlew --no-daemon --rerun-tasks warningGates`.
The `--rerun-tasks` on the aggregate forces Field's three audited source sets;
the task separately force-compiles `tools/code-use-semantic-sidecar`, whose own
Gradle settings make it invisible to root compile tasks. That sidecar is the
default completion backend, so a warning count that omits it is incomplete.
The task prints its remaining boundary explicitly: Gradle caches Kotlin DSL
script compilation independently of `clean` and `--rerun-tasks`, and offers no
supported force-recompile switch, so this is a Kotlin **source** warning census;
it does not certify compiler diagnostics from `build.gradle.kts` itself.

Gradle process ownership and daemon cleanup rules live in `AGENTS.md`.
Do not replace runtime checks with Gradle-only checks when the change affects
websocket RPC, live-code execution, Monaco, output areas, or rendering.

### Fast JVM-only lane

`./gradlew fastTest` compiles and runs kotlin.test classes in one test JVM. It has its own
compilation, so a run costs only its own sources, not jvmTest's thousand test files, and it
starts no Field server. It is for code that needs no running Field: geometry, solvers, parsers,
and domain models built on them. Manifold-backed solids work in it: the lane takes every `Test`
task's worker setup (JVM args, Smile and Steam Audio natives, the tree-write guard), and
`ManifoldLibrary` finds `libmanifoldc` as it does in jvmTest. A test should skip and say why when
`ManifoldLibrary.isAvailable` is false, as `FastLaneSolidTest` does.

Sources are `src/jvmFastTest/kotlin`, plus `fastTest/kotlin` under `src/personal` and under every
`AFIELD_EXTENSION_DIRS` / `-PfieldExtensionDirs` root. The compilation is associated with core and,
when one exists, with the personal compilation (`personalJar`'s sources), so personal and extension
tests see `internal` declarations in the code they test. Kit jars are on its classpath too.

```bash
./gradlew fastTest                                                    # every fastTest root
./gradlew fastTest --tests 'afield.geometry.solid.manifold.*'         # one package
./gradlew fastTest -PfastTestRoots=src/personal/fastTest              # one root (path-separated list)
AFIELD_EXTENSION_DIRS=~/my-extension ./gradlew fastTest -PfastTestRoots=$HOME/my-extension/fastTest
```

A `--tests` pattern that matches nothing fails the task rather than passing it. The public example
is `src/jvmFastTest/kotlin/afield/geometry/solid/manifold/FastLaneSolidTest.kt`; with core already
compiled, `./gradlew fastTest --tests 'afield.geometry.solid.manifold.FastLaneSolidTest'` runs it
in about 6 s (measured warm: core compiled, Gradle daemon running). `fastTest` is not part of `check`: personal and extension roots are local, and a
landing must not depend on them. Put a test that should guard `main` in jvmTest.

### 2. Field Backdoor Runtime Checks

Use `tools/field_backdoor.py` when you need to prove behavior in a real Field
server session without manually driving the browser.

The backdoor can:
- start or attach to Field on a custom port
- create scratch boxes and set properties
- run or launch snippets
- inspect stdout, display events, runtime errors, and running state
- open the server-owned Playwright browser with `--with-playwright`
- capture window, editor, box, native-window screenshots, and videos
- run standalone JVM entrypoints with `run-jvm-main`
- run transcript macros (`macro write` / `macro run`) for semantic document operations

For screenshot and DOM commands, the Python script sends websocket requests to
Field; the browser is owned by the running JVM. Do not install or probe Python
Playwright unless you are working on a separate Python-only browser tool.

Default command:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9477 --command status
```

Use `--json` for automation, read `events` for output/errors, and inspect
`.field-backdoor/logs/` when behavior is confusing.

Detailed reference: `dev_docs/agents/FIELD_BACKDOOR.md`.

### 3. FIELD_TEST Smoke Catalog

Use the smoke catalog for examples and runtime checks that can be annotated
near their source with a `FIELD_TEST` block.

Run:

```bash
uv run --project . --group backdoor python tools/run_field_tests.py --refresh-catalog
```

Before running selected `slug` or `steamaudio` smoke tests, the runner builds their
native prerequisites with Gradle. A full catalog run builds both through
`buildSmokeNativePrerequisites`; unrelated targeted tests skip that setup.

`tools/run_field_tests.py` does not accept a top-level `--timeout` flag. Per-test
timeouts come from each `FIELD_TEST` annotation's `timeoutSec` value, and the
runner passes that value through to `tools/field_backdoor.py` for the individual
test execution. The catalog runner adds an outer process watchdog and prints a
heartbeat every 15 seconds by default (`--heartbeat-interval` changes that). If
all command results have arrived but the backdoor wrapper does not exit, the
runner reports that exact condition and terminates the whole child process group
after a short grace period instead of hanging indefinitely.

When `--port` is omitted, the catalog chooses the first free automation port starting
at `9477`, reports it, records it in `results.json`, starts a fresh Field there, and
shuts down the process group afterward. It checks both Field's HTTPS port and the
default loopback HTTP mirror. Passing `--port` makes that choice exact: ownership and
source-identity checks fail closed rather than silently moving it. The automatic path
never selects the developer-owned `9092` port. Gallery/video smoke artifacts are redirected to
`build/field-tests/generated-doc-assets/`; only the docs runner writes the tracked
captures under `public/docs/assets/`.

Unfiltered catalog runs record each completed verdict in
`build/field-tests/coverage-state.json`. The next run puts tests with no recorded
verdict first, followed by the least-recently-completed tests. Thus stopping a
long run does not make every later partial run recheck the same catalog prefix
while leaving the tail stale. Targeted `--id`, `--tag`, and `--runner` runs retain
catalog order and do not rewrite this full-catalog ledger. Use `--catalog-order`
for an unfiltered diagnostic run that deliberately preserves discovery order.
Progress and `results.json` report the unseen count and oldest-verdict age at the
start of a coverage-ordered run.

When an image expectation names a concrete output path, the runner deletes the
old output before launch and waits for the new file to become stable. It does not
also sleep for `waitSec`: the artifact is the readiness signal. `waitSec` remains
the bounded settle mechanism for tests that have no concrete file evidence.

Artifacts:
- catalog: `build/field-tests/catalog.json`
- results: `build/field-tests/results.json`
- coverage ledger: `build/field-tests/coverage-state.json`
- generated snippets: `build/field-tests/generated/`
- captures: `build/field-tests/captures/`

Supported runner shapes:
- `jvm-main` for standalone smoke entrypoints
- `backdoor-box` for scratch-box snippets

#### Every smoke entrypoint is run by something

`uv run python tools/check_smokes_run.py` fails when a smoke entrypoint exists that no `FIELD_TEST` block reaches.
An entrypoint is a `main`, or a `run...` function that is not private, in a file named `*Smoke*`, `*TestMain`, `*Test` or `*UnitTest`
under `src/jvmMain/kotlin` or `src/personal/kotlin`. It counts as run when it carries an annotation, or when an annotated
entrypoint or a box snippet calls it. The guard also fails on a `RayTracingGpuAudit` stage no annotation selects,
and on a Kotlin `assert(...)` in a smoke: Field starts its JVMs without `-ea`, so it never fires. `--list` prints
every entrypoint and what runs it. `tools/test_check_smokes_run.py` runs the guard over the tree, so
`checkPythonTools` covers it.

A smoke that cannot run unattended, because it needs a headset, another GPU, an input file or a native build this repository
does not make, goes into `dev_docs/testing/smokes_not_in_catalog.json` with its reason and the command that runs it. An
entry whose smoke is gone or is now in the catalog fails the guard.

#### Structured check records

A smoke can state its assertions as check records instead of a pass sentence:
`afield.tools.testing.Checks` (`src/jvmMain/kotlin/afield/tools/testing/Checks.kt`) makes one
`CheckRecord` per assertion: `name`, `measured`, `expected` (a value, or a description of the rule),
`tolerance`, `passed`, `note`, and `provenance` (who or what states the rule: an architect's
sentence, a standard, a saved model, a solver target). Each record is printed as it is made, as one
line `FIELD_CHECK {json}`. In a box that line goes to the box's output; in a `jvm-main` entrypoint
it goes to stdout. The runner reads those lines from a `jvm-main`'s stdout and from a box's `output`
events. It prints a table of each test's records under its result line, writes them into
`results.json` (`results[].checks`, with `checkCount` and `failedChecks` at the top), fails a
test with any failed record, and names every failed record under `Failed checks:` in the summary.
A malformed `FIELD_CHECK` line fails the test as well; it is never skipped.

```kotlin
import afield.tools.testing.Checks

val checks = Checks()
checks.near("cost", result.cost, 0.0, tolerance = 1e-10, provenance = "solver convergence target")
checks.equal("joint count", skeleton.size, 27, provenance = "skeleton definition")
checks.that("area grew", shapedArea, "> base + 0.025", note = "shaped=$shaped") { it > baseArea + 0.025 }
checks.requireAll()  // a jvm-main then exits non-zero, naming each failed check
```

`stdlib.least-squares-fmchirp.smoke` (`LeastSquaresAndFMChirpSmokeTest.kt`) is the worked
example. Keep an `expect.stdoutContains` / `outputContains` sentence as well, so that a smoke that
never reaches its checks still fails.

Personal and extension smokes use the same API. `src/personal` and `AFIELD_EXTENSION_DIRS`
roots compile against core (`personalJar`), so `import afield.tools.testing.Checks` works there
unchanged, and `run-jvm-main` puts the personal jar on the launched JVM's classpath. `src/personal/kotlin`
is a default discovery root, so its `FIELD_TEST` blocks are catalogued with the public ones; pass an
extension root with `--refresh-catalog --root <dir>/kotlin` (repeatable; `--root` replaces the
default roots for that run). Nothing about checks is specific to the public tree.

### Deliberately accepted JVM test failures

`./gradlew check` normally requires every JVM test to pass. If preserving a
known production defect as a red test is an explicit decision, add its exact
Gradle selector, reason, and durable documentation pointer to
`dev_docs/testing/expected_test_failures.json`. Ordinary `jvmTest` excludes only
those exact selectors; `expectedFailureTests` runs them separately, and
`checkExpectedTestFailures` accepts the run only when every registered test
still fails. A registered test that passes, is renamed, or does not execute makes
the gate fail because the register is stale. Any test absent from the register
still fails through ordinary `jvmTest`.

The register is intentionally empty while `main` has no accepted red. Wildcards
are forbidden: each entry must name one test, explain why its failure remains
intentional, and point to a repository document that owns the decision.

Smoke tests have the same two-sided contract in
`dev_docs/testing/expected_smoke_failures.json`. `tools/run_field_tests.py` reports a registered,
still-failing smoke as `XFAIL`; a registered smoke that passes, disappears, is platform-skipped, or
fails before its assertions run makes the smoke gate fail. Targeted runs enforce entries among the
selected ids, while an unfiltered catalog run checks the whole register.

Documentation-contract tests run through `citationGates`, which is a dependency
of both `check` and `docsGates`. They are excluded from broad `jvmTest` so they run
once, with their real Markdown, JavaScript, and build-script inputs declared;
therefore a docs-only edit cannot inherit a stale JVM-test result.

### Native-gated tests

A JVM test that needs an optional native library (paint, libpd, Csound, Steam Audio, TetGen,
Manifold, openNURBS, Morse-Smale, principal curves, polyvector, Syphon, LuaJIT, ...) must say
SKIPPED when the library is missing, never pass. Use a JUnit assumption: a file-local
`assumeAvailable()` over the file's `available()` check, or a shared helper such as
`requirePaintLibrary()` in `afield/graphics/paint/PaintTestSupport.kt`. The old
`if (!available()) return` (and `if (!X.isAvailable) return`, or the block form
`{ println(...); return }`) counted every such test as a pass on a machine without the library.
The same goes for any early return that announces itself as a skip, whatever its condition (no
`glslangValidator`, no MIDI port, an opt-in environment variable): write
`if (validator == null) throw org.junit.AssumptionViolatedException("...")`, which keeps the smart cast,
or `Assume.assumeTrue(...)`.
`tools/check_native_gated_tests.py` fails on any of these, and on a block or one-line
`return println(...)` that says "skip" before a bare return.

Where the native **is** built, a skip means it did not load, and that is a failure. One parameterised
Gradle function, `registerNativeGatedTests` in `build.gradle.kts`, registers a task per library that
builds the native, runs its package's tests and fails if any still skipped:

| Task | Builds | Runs |
| --- | --- | --- |
| `checkPaintTests` | `buildPaintNative` (cargo) | `afield.graphics.paint.*` |
| `checkPdTests` | `buildLibpdNative` | `afield.audio.pd.*` |
| `checkCsoundTests` | `buildCsoundNative` | `afield.audio.csound.*` |
| `checkTetgenTests` | `buildTetgenNative` | `afield.geometry.mesh.tetgen.*` |
| `checkLorisTests` | `buildLorisNative` | `afield.audio.analysis.loris.*` |
| `checkPolyvectorTests` | `buildPolyvectorNative` | `afield.geometry.vectorize.polyvector.*` |
| `checkMorseSmaleTests` | `buildMorseSmaleNative` | `afield.geometry.topology.morsesmale.*` (not `*Benchmark`, opt-in) |
| `checkPrincipalCurvesTests` | `buildPrincipalCurvesNative` | `afield.geometry.curves.principal.*` (not `*Benchmark`) |
| `checkOpenNurbsTests` | `buildOpenNurbsNative` | `afield.geometry.rhino.*` (not `Rhino3dmLocalFilesTest`, opt-in) |

Add a library by adding one call; do not copy the task body. The negative control is the same for
each: with the native absent (`-x build<Lib>Native` in a tree without `build/field-<lib>`, or, for
paint, `AFIELD_PAINT_LIBRARY=/nonexistent`), the task fails naming every skipped test. On 2026-11-26 it
fired for all nine (paint 65 of 76 skipped, libpd 17/35, Csound 28/41, TetGen 24/36, Loris 5/13,
polyvector 9/14, Morse-Smale 11/13, principal curves 12/13, openNURBS 28/36); with each native built,
all nine ran with no skip. Do not skip the build step to save time: a stale openNURBS library from an
older checkout made 13 tests skip and 14 fail, and a stale paint library failed 5.

Both `tools/land.py precheck` and the lander select `checkPaintTests` for a diff under
`native/field-paint` or `afield/graphics/paint`. The others are not landing guards yet (their builds
need cmake and, once, the network): before enqueueing a change to one of those families, run its
task locally. The lander's fixer may not add an assumption, for the same reason it may not add
`@Ignore`.

### Tests must not write into the working tree

A test renders into a temp directory and inspects it there. `proofDir()` and
`docsAssetDir()` in `src/jvmTest/kotlin/afield/tools/docs/TestProofDir.kt` are how; their KDoc
carries the history.

`checkTestTreeWrites` enforces it. Every `Test` task depends on
`recordTestTreeBaseline`, which snapshots the tree, and is `finalizedBy` the check,
which snapshots it again and fails on the difference. `finalizedBy` because a red
test must not be able to skip the guard.

Three rounds of this bug shipped before the guard existed, each found by a human
noticing a dirty `git status` and fixed one class at a time:

1. Relative-path proof writes (`File("sparkline-proof")`,
   `File("chebyshev-proof.svg")`), which resolved against whatever tree the suite ran
   in and left junk in the checkout and in every nightly agent worktree.
2. `ArraySparklineVisualizerTest`, the same thing in a class the first fix missed.
3. `ValueVisualizerDocCaptureTest` and `VectorAlgebraDocCaptureTest`, which wrote
   their docs-capture PNGs into `public/docs/assets/…` on every `./gradlew jvmTest`.
   Fixed 2026-09-04.

It is a tree diff, not a scan of the test sources, so it does not care how a test
names its destination: `File(root, computeName())` is caught as well as a literal.
A static scan cannot promise that here — `GateInputDeclarationTest` counts
non-literal `File(root, x)` sites precisely because it cannot see through them.

It reads mtimes as well as `git status`, because a content diff is only half the
problem. On the third case above, all five `vector_algebra` PNGs were rewritten on
every run and only two differed in bytes; the other three unconditional writes into
committed paths produced no diff at all, and would have stayed invisible for as long
as that renderer stayed deterministic. Such a row is reported as `rewritten with
identical bytes`.

Regenerating a committed artifact from a test is legitimate, and is an explicit
request. `tools/check_test_tree_writes.py` holds the register of variables that
authorize it — `AFIELD_DOCS_ASSETS=1`, `FIELD_CITATIONS_WRITE=1`, the
directory-valued `AFIELD_PROOF_DIR`, and the six `-Dafield.*` system properties the
RectSL, tessellation and physics harnesses use — together with the paths each one
may write. A regenerate run that writes somewhere else still fails, and so does one
whose variable is not in the register. That is the safe direction: the cost is one
loud failure in a run somebody deliberately asked for, rather than a hole nobody
sees. Add the variable to `ESCAPES` when adding such a gate to a test;
`AFIELD_ALLOW_TREE_WRITES=path,path` is the way through a one-off in the meantime,
and it still has to name its paths.

The system properties need forwarding because the check runs in its own process:
`checkTestTreeWrites` passes every `-Dafield.*` on to it, mirroring what
`build.gradle.kts` already does for the test workers.

Two things the guard does not claim. It cannot tell a test write from an edit you
made while the suite was running, so it says so in the failure and asks for a
re-run. And when no `Test` task executed — the ordinary `UP-TO-DATE` case — it
prints that it observed nothing rather than reporting a pass, because a green there
would be a verdict about a run that did not happen. That also means the documented
regenerate commands need `--rerun`: an unchanged classpath leaves `jvmTest`
`UP-TO-DATE`, and setting an environment variable invalidates nothing.

Add a `FIELD_TEST` when the behavior is primarily code/runtime correctness,
example health, stdout/event assertions, or a simple capture connected to a
snippet. Keep the annotation explicit and stable; discovery is marker-based,
not filename-based.

Annotation reference: `dev_docs/testing/SMOKE_TEST_ANNOTATION_STRATEGY.md`.

### 4. Browser UI Regression Suite

Use `tools/run_ui_regressions.py` when the risk lives in the frontend workflow:
Monaco, command palette dispatch, focus, keyboard routing, panels, controller
iframes, output resizing, or screenshot capture behavior.

Run:

```bash
uv run --project . --group backdoor python tools/run_ui_regressions.py --port 9490 --timeout 45
```

The runner uses the backdoor plus server-owned Playwright internally. Non-JSON
mode prints `RUN`, heartbeat, `PASS`, and `FAIL` lines; tune progress output
with `--heartbeat-interval <seconds>`. An outer watchdog gives Playwright one
startup allowance plus one overall test budget; it does not multiply the budget
by every setup command. Once all command results arrive, the wrapper has only a
short exit grace before its process group is cleaned up.

Artifacts:
- generated fixtures: `build/ui-regressions/generated/`
- results: `build/ui-regressions/results.json`
- per-test artifacts: `build/ui-regressions/artifacts/<test-id>/`
- newest passing screenshot: `latest-pass.png`
- newest failure screenshot: `latest-failure.png`
- rolling pass history: `passes/` with the most recent 5 passing screenshots

The retained screenshot is test evidence, not a ceremonial artifact. If the
test concerns a transient palette, menu, toast, or panel, leave a representative
instance visible for the final capture (or take a supplemental capture at the
assertion point). The runner rejects missing, undecodable, and implausibly tiny
screenshots; DOM assertions still own the semantic pass/fail decision.

Current coverage includes command palette binding/smoke tests, editor sync,
insert stack mark, output areas, `/controllers` editable/static lines and
control widgets, screenshot selection, history panel, macro/transcript panel,
inline visualizers, and focus/keyboard contracts.

Selected coverage and operating notes: `dev_docs/testing/UI_REGRESSION_ROADMAP.md`. The current test IDs are in `tools/run_ui_regressions.py`.

### 5. Zensical Executable Documentation

Public docs are a testing surface. Examples using `diffstatic_runner` execute
through Field and can regenerate screenshots/videos during docs builds.

The supported build path is a uv one-liner. Do not create a manual venv or
install Zensical dependencies by hand:

```bash
FIELD_DOCS_RUNNER_MODE=never uv run --project . --group docs python tools/build_zensical_docs.py --clean
```

For a full evidence rebuild, run:

```bash
FIELD_DOCS_RUNNER_MODE=always FIELD_DOCS_RUNNER_PORT=9477 uv run --project . --group docs python tools/build_zensical_docs.py --clean
```

Zensical currently does not run Python page hooks directly, so the uv command
enters `tools/build_zensical_docs.py` first. The wrapper preprocesses Markdown
through `public/docs_hooks.py`, writes generated sources under
`public/.zensical-generated/`, writes `public/zensical.generated.yml` (and its
build twin, which renders into `public/.zensical-generated/site/`), and then
runs `python -m zensical build` using the same interpreter. The finished site
replaces `public/field4/` whole, and only when its pages are all there. The docs dependency
group intentionally includes the backdoor dependencies because docs captures
launch `tools/field_backdoor.py` from that interpreter.

Modes:
- `FIELD_DOCS_RUNNER_MODE=never`: build HTML only; reuse existing assets
- `FIELD_DOCS_RUNNER_MODE=incremental`: rerun changed or missing captures
- `FIELD_DOCS_RUNNER_MODE=strict`: invalidate captures when runner logic changes
- `FIELD_DOCS_RUNNER_MODE=always`: regenerate every eligible capture; retain captures protected by
  disabled or unavailable profiles

When `FIELD_DOCS_RUNNER_PORT` is unset, the docs runner chooses and logs the first
free automation port starting at `9477`, checking both Field's HTTPS port and its
loopback HTTP mirror. Set `FIELD_DOCS_RUNNER_PORT=<high-port>` when the port itself is
part of the contract; an explicit choice remains exact and rejects a foreign or
source-stale Field rather than moving. The runner shuts down its own process group at
the end either way.

Treat broken docs captures as real failures. If a screenshot is blank, red,
tiny, stale, or visually wrong, inspect the backdoor events/logs and fix the
example or capture path rather than hand-editing generated assets.

Each capture and shared-server start gets one attempt. A failed invocation is evidence, not a vote:
diagnose it and change the code, environment, or command before running again.

**Warm-session capture** (moved from `AGENTS.md`, 2026-09-28). Opt-in, default OFF: set
`FIELD_DOCS_RUNNER_SESSION=1` to route eligible non-graphics captures through one persistent
`tools/field_session.py` daemon (JVM + WebSocket + Playwright page attached once) instead of a
fresh `field_backdoor.py` process per capture. It is safe: each attempt fast-fails and falls back
to the authoritative per-process path, and a circuit breaker (`SESSION_MAX_FAILURES=1`) stops the
daemon on the first miss so the warm daemon and a per-process fallback never share one Field.
Each capture creates its box at the origin and deletes it after the screenshot (the `delete-box`
backdoor command), so boxes never accumulate and one never-re-reset scratch doc serves an
unbounded run. Measured ~2.0–2.4x on a forth+fline build (56 captures: 321–376 s → 153–159 s,
pixel-identical). Still default OFF pending a full 236-capture clean-build validation; the
residual risk is a slow graphics/SVG capture false-missing and handing off to the per-process
path, which can hang on a Field already degraded by heavy cumulative graphics captures.
Graphics-context and video captures always use the per-process path.

### 6. Graphics and Native Rendering Checks

Graphics checks often need more than "the snippet printed something." Use the
backdoor's graphics helpers when renderer topology matters:
- `--graphics-context` for disposable scratch setup with a launched renderer
- transcript macros such as `dev_docs/agents/transcripts/graphics_renderer_launch.yaml`
- `wait-native-renderer <box> --frames 3` to prove frames are advancing
- `native-screenshot <path> --wait-frames 4` for native-window evidence

For coroutine-based graphics examples, capture the inherited renderer before leaving the box
context: `val r = renderer` before `start(...)`, then pass `r` into async helpers.

### 7. Transcript and Macro Regression Checks

Use transcript macros when a test should describe semantic Field document
operations instead of low-level browser gestures. The backdoor should remain the
transport/capture harness; the transcript should own the durable operation
sequence.

Useful references:
- `dev_docs/agents/transcripts/README.md`
- `dev_docs/agents/TRANSCRIPT_SELF_IMPROVEMENT_LOOPS.md`

The UI regression suite already covers the macro/transcript panel itself. Add
new transcript files when the reusable workflow matters outside one test.

Every shipped demo transcript under `dev_docs/agents/transcripts/` is now
executed (or, for graphics demos, compiled) end-to-end by the four FIELD_TESTs
`examples.demo-transcript.exec-1` to `-4` (`--tag demo-transcript` runs them all;
`src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt`).
**"Shipping a demo" means its box bodies run/compile with no diagnostics in CI**,
not just that the `code` string round-trips — `OperationTranscriptMacroSmokeTest`
only *applies* ops and diffs `code`, which is how `fn_differentiable_fit_demo`
shipped with two compile errors on 2026-07-18. When you add a transcript, add its
name to `EXECUTE` or `COMPILE_ONLY` in that harness (see the transcript README's
"Verified in CI" section). `uv run python tools/check_transcript_registration.py`
(Gradle `checkTranscriptRegistration`, a landing guard and a precheck check)
names every register a new top-level transcript is missing from in under a
second, without the JVM; see `dev_docs/testing/LANDING_ASSET_GUARDS.md`.

### 8. Offline Viewer and Asset Ownership

The offline viewer has generated copies of Monaco/fonts/docs assets. Verify
ownership with:

```bash
uv run python tools/check_offline_assets.py
```

Build and verify a disposable standalone distribution when changing ownership:

```bash
./tools/build-offline-docs.sh
uv run python tools/check_offline_assets.py --target dist/offline-viewer
```

Local generated copies under `public/` and `dev_docs/` may be refreshed with
`uv run python tools/sync_offline_assets.py --target public --target dev_docs --no-docs`;
the checker rejects those copies if they become tracked. The docs build emits its own site-local
copy under `public/field4/`.

Committed docs figures and videos also have a size budget (PNG 2 MiB and
3840x2160, video 4 MiB), with today's offenders in
`dev_docs/testing/doc_asset_budget_exceptions.json`:
`uv run python tools/check_doc_assets.py --budget-only` (Gradle
`checkDocAssetBudget`). Shrink a capture with `max-width=` on its fence; see
`dev_docs/testing/LANDING_ASSET_GUARDS.md`.

A docs image shown with `![](...)` or `<img src>` that no runner fence declares
(`screenshot=`/`video=`/`poster=`, which includes retained capture-profile
assets) is a hand-placed image. The ones that existed on 2026-11-12 are listed
in `dev_docs/testing/doc_hand_images.json`; a new one fails until it is made by
a runner fence or registered on purpose as a deliberate hand screenshot, and an
entry whose image is gone fails too:
`uv run python tools/check_doc_assets.py --hand-images-only`
(`--write-hand-image-register` rewrites the list).

`page.md#anchor` links written in source (docs pages, `dev_docs/**.md`, KDoc in
`src/**.kt`) are checked against the target page's heading slugs, explicit
`{#id}`s and raw-HTML ids without a docs build:
`uv run python tools/check_doc_source_anchors.py`. The built-site check in
`tools/check_doc_site_links.py` still owns rendered links on published pages.
Both run in `checkPythonTools` and in `tools/land.py precheck`.

### 9. Specialized Manual References

Some older feature notes are still useful as manual checklists or as source
material for future automation. Treat this guide as the index, and promote
high-value checks from these notes into `FIELD_TEST`, UI regressions, or
executable docs when they start catching real regressions.

Current specialized references:
- `dev_docs/HISTORY_TESTING_GUIDE.md`: history invariants and the remaining manual restore workflows. The browser UI regression suite has automated `history-panel` coverage for the panel smoke path.
- `dev_docs/FileWatchManager.md`: manual external sidecar edit, internal save, rapid edit, and watcher cleanup scenarios.
- `dev_docs/LAYERS_TESTING.md`: manual layer visibility, active-layer frame persistence, animated transitions, and connection visibility scenarios.
- `dev_docs/VALUE_VISUALIZER.md`: implementation ownership and current verification gaps; public runner-backed examples live in `visualizers.md` and `linear_algebra.md`.
- `dev_docs/manual_tests/test-offline-viewer.html`: manual offline viewer fixture.

## Choosing Where to Add Coverage

Add or update a `FIELD_TEST` when:
- the assertion is mostly runtime/code behavior
- stdout, display events, or a simple screenshot are enough evidence
- the test belongs near an example or documented snippet
- the browser UI is incidental

Add or update `tools/run_ui_regressions.py` when:
- the regression depends on real Monaco/editor state
- command palette `this` binding, focus, keyboard behavior, or panel lifecycle matters
- `/controllers`, iframes, resizing, output DOM, or screenshots are the risk
- representative screenshots should be retained across passing runs

Add or update executable docs examples when:
- the behavior is part of user-facing documentation
- the screenshot/video is documentation and regression evidence
- the example should stay visible on the public docs page

### A JVM test of a program a docs page prints

When a unit test exercises a program that a page also shows (a Datalog program, a Petri net, a
shader), the test reads it from the page instead of keeping a copy. Give the fence a `name="..."`
and call `DocsFences.string("<page>.md", "<fence-name>")`
(`src/jvmTest/kotlin/afield/tools/docs/DocsFences.kt`): it returns the fence's first
triple-quoted string, `trimIndent`ed, the value the box passes on (`index =` for a later one;
`DocsFences.body(...)` for the whole fence without its `:::` markers). Now an edit to the page is
an edit to the test's input, and the test's assertions say whether the page still does what its
prose claims. A copy cannot do that: it stays green on the old text while the page shows new text.
When the same program sits in several fences of a page (a `:::before`/`:::after` sequence), assert
they agree, as `DatalogLinearScanTest` does over the four register-allocation fences.

Keep a copy only when the test deliberately varies the program; then it is a different program and
should not look like the page's. Current users: `DatalogLinearScanTest` (`datalog.md`),
`PetriNotationTest` (`petri_nets.md`). `FieldMLSmokeExamplesTest` and `MarfDocsGuardTest` are the
older, page-wide forms of the same idea (compile every fence; require a snippet verbatim).

Use a one-off backdoor command when:
- you are diagnosing a bug
- the scenario's preconditions and assertions have not yet been made deterministic enough for
  permanent coverage
- you need to inspect events/logs before deciding on permanent coverage

## Failure Triage

1. Check the first concrete failure, not the last cascade.
2. For backdoor failures, read JSON `events`, `timedOut`, and the newest
   `.field-backdoor/logs/*.managed-server.log`.
3. For UI regression failures, inspect `latest-failure.png` and
   `build/ui-regressions/results.json`.
4. For docs failures, inspect the generated screenshot/video and backdoor logs. After identifying a
   cause or changing an explicit precondition, use the smallest affected page/mode to verify it.
5. If a snippet timeout wedges later `is-running` probes, restart the managed
   Field JVM or choose a fresh high port before trusting follow-on failures.
6. If Playwright output DOM is missing, attach with `--with-playwright` before
   the `run` or `launch` that creates the output.
7. If keyboard tests miss their target, use selector-targeted input such as
   `input-key press Escape --selector .afield-palette-input --wait-ms 250`.

## Long-Term Rule

Every regression that costs real debugging time should end up in one of these
three durable places: `FIELD_TEST`, the browser UI regression suite, or an
executable docs example. Keep the one-off command in the bug transcript only
long enough to understand which durable layer owns it.
