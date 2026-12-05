# Build and verification infrastructure

This is a map of the machinery, not a task inventory. Start with [AGENTS.md](../AGENTS.md) for
the commands and repository rules, [testing strategy](testing/TESTING_STRATEGY.md) to choose a
check, and [the landing queue](../public/docs/landing_queue.md) to land a branch. Their owning
scripts and build files decide the current behavior.

The longer 2026-10-09 survey, its measurements and then-open findings are historical evidence:
`git show 369df6e11bf3:dev_docs/BUILD_INFRASTRUCTURE.md`. In particular, its task counts, nightly
schedule, gap list and claims about locks should not be read as current.

## Build and launch

- [`settings.gradle.kts`](../settings.gradle.kts), [`build.gradle.kts`](../build.gradle.kts) and
  [`gradle.properties`](../gradle.properties) define the Gradle build. Use `./gradlew`.
- `field.sh` provisions the pinned toolchain when needed, builds the application and launches the
  server; `runJvm` is the Gradle entry point used by automation. [Installation](../public/docs/installation.md)
  covers platform prerequisites and optional components.
- `libs/` contains locally built Kotlin components. Some are Git LFS objects. When Gradle sees
  an LFS pointer among its build libraries, it attempts to restore the object from the local cache;
  if that fails it names the missing content and the recovery command. A normal `field.sh` launch
  also attempts local LFS checkout. Neither operation downloads objects; `--check-install` is a
  read-only check.
- Native prerequisites use the shared, checksummed download cache owned by
  [`native_download_cache.py`](../tools/native_download_cache.py). Preparing a dependency is not
  evidence that a specific GPU or native feature works on the current machine.

## One verification at a time

Smoke, UI and docs wrappers use `.field-backdoor/verification.lock` through
[`verification_runtime.py`](../tools/verification_runtime.py). Gradle respects that lock and takes
its own `.field-backdoor/gradle-build.lock`, so two raw builds in one checkout serialize too.
A wrapper's own Gradle subprocess is identified and can proceed. `AFIELD_VERIFICATION_LOCK=fail`
refuses to wait; `=off` bypasses protection and risks corrupting shared build outputs. Exact lock,
nesting and IDE behavior is in `settings.gradle.kts`.

The checks are not interchangeable. `./gradlew certify` runs the deterministic check graph;
smoke tests, browser UI regressions and docs captures have separate runners. Expected JVM and smoke
failures belong in the explicit registers, which are enforced in both directions. The
[testing strategy](testing/TESTING_STRATEGY.md) gives commands, scope and limitations.

## Hooks, generated files and landing

[`install_git_hooks.py`](../tools/install_git_hooks.py) installs the repository's hooks and merge
drivers. The normal pre-commit hook **reports** selected guards; it does not run them unless
`FIELD_PRECOMMIT_FULL=1`. A report is not a test result.

Commit work on a topic branch, run `uv run python tools/land.py precheck`, then
`uv run python tools/land.py enqueue`. The lander integrates queued branches, regenerates affected
artifacts, runs its selected guards, and advances `main` or reports a bounce. Use the printed
`land.py wait <id>` for the result. Bring `main` into a branch with `tools/merge_regen.py main`.
The [landing guide](../public/docs/landing_queue.md) and [`land.py`](../tools/land.py) own the
queue, batching, failure and push details.

Examples of generated outputs include the public KDoc reference, `dev_docs/kdoc_worklist.md` and
materialized transcript starting points. Edit their sources and use their generators; do not
hand-edit a generated copy. The staged-artifact guard and merge/regeneration tooling define the
current population and checks.

## Field automation and documentation

- [Agent automation map](agents/README.md): operation transcripts, the backdoor, the MCP bridge and
  runnable examples. `metadata.edn` is a saved document; transcript YAML is an operation sequence.
- [Backdoor reference](agents/FIELD_BACKDOOR.md): managed server lifecycle, output and error
  verdicts, Playwright, screenshots and JVM entry points. Browser screenshot support uses Field's
  JVM-owned Playwright.
- [Documentation writing rules](agents/DOCS_WRITING_RULES.md),
  [capture freshness](docs_capture_staleness.md) and [GPU captures](DOCS_RUNNER_GPU_CAPTURES.md):
  authoring and capture contracts. The docs builder's `never` mode reuses media, `incremental` and
  `strict` decide when to recapture, and `always` recaptures. A screenshot must exercise the real
  code; unavailable captures are omitted or retained according to the capture rules, never faked.
- [Docs notes](../public/docs/docs_notes.md): annotations and their revision queue. Larger requests
  are filed as handoffs; use the queue to determine their state rather than treating the existence
  of a file as an open task.
- [Scheduled routines](../routines/README.md): definitions live in `routines/<name>/ROUTINE.md`;
  `tools/routines.py` reports and manages the installed schedules. Check the actual routine and
  machine state rather than assuming a dated schedule or run result is still current.
