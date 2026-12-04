# Backlog repairs: September 2026

This is a historical record of the 20–22 September backlog work, not a current work queue or
verification report. For current commands and contracts see [testing strategy](TESTING_STRATEGY.md),
[backdoor](../agents/FIELD_BACKDOOR.md), and [capture freshness](../docs_capture_staleness.md).
The original reports, with detailed fixtures, measurements, limitations and contemporaneous
landing status, are in Git at `369df6e11bf3`; for example:

```bash
git show 369df6e11bf3:dev_docs/testing/BACKLOG_CAPTURE_OWNERSHIP_2026_09_20.md
```

## Capture and renderer diagnosis

- Renderer readiness began reporting a target box's execution errors rather than waiting on a
  screenshot; transcript and macro verdicts also included box execution errors. The isolated live
  checks did not reproduce a physically disconnected display.
- Native capture gained per-window progress tracking, bounded requests and queue cleanup. A paused
  renderer produced a terminal stall in a targeted live test. Slow encoding after dequeue was not
  treated as an unchanged frame.
- A separate two-document experiment reproduced a wrong-window failure: readiness for a rendering
  document checked another document's paused window. Targeted window resolution and document
  isolation were tested. The original Fabricate stall could not be attributed conclusively because
  its client and worktree logs had been removed. The wrong-window repair was a reproduced cause of
  the same symptom, not proof of that incident's cause.
- Screenshot readiness began requiring populated, stable content, apart from explicit handle-only
  captures. Four real macOS shared-texture browser captures were inspected; the earlier black-frame
  problem did not reproduce, so its root cause was not claimed. A separate stereo orientation error
  was fixed and both eyes inspected. These native observations were on macOS, not a cross-platform
  or headset certification.

## Honest verification and capture publication

- A smoke expectation passed because the asserted word appeared in a source echo, not in rendered
  output. The checker was narrowed to output-bearing events; the same retained run failed the old
  expectation when re-evaluated. This was not proof of the earlier intermittent failure's timing.
- Environment checks distinguish missing prerequisites (`NOT RUN`) and interruption from product
  failures. Sampled disk protection is not a reservation and cannot rule out sudden concurrent
  disk exhaustion. See the current testing guide for defaults and scope.
- Docs capture output was staged and validated before publication, preserving previous media on
  failure. A deliberately failed recapture left the earlier image and cache unchanged. Individual
  replacements were atomic; a multi-file publication was not claimed crash-atomic.
- A docs-guard pass widened detection of API names and kept saved media available in continuing
  builds when recapture failed. It did not address that report's W3 ray-tracing excerpt guards;
  their present status requires a fresh check. A separate W5 report records migration of five GPU
  probes to `GpuProbe`, with real compute/readback checks on that machine. It did not claim visual
  or cross-platform certification. See [GPU probes](../GPU_PROBE.md) for the current harness.

## Other work in the reports

The batches also covered completion receiver truncation, Python import preflight, multiline source
attribution, per-evaluator compiler-rejection memoization, and registration of the Marf field-clock
transcript. The completion/capture report says the preceding five-fix batch landed through
`afa7712a7`, superseding its earlier pending status. Historical test counts and short-lived local
log paths are in the original reports rather than repeated as current guarantees.

Original reports at the Git revision above:

- `BACKLOG_CAPTURE_OWNERSHIP_2026_09_20.md`
- `BACKLOG_CAPTURE_PROGRESS_2026_09_20.md`
- `BACKLOG_COMPLETION_CAPTURES_2026_09_21.md`
- `BACKLOG_DISK_MARF_2026_09_21.md`
- `BACKLOG_DOCS_GUARDS_2026_09_22.md`
- `BACKLOG_ENVIRONMENT_2026_09_20.md`
- `BACKLOG_NEXT_FIVE_2026_09_20.md`
- `BACKLOG_RENDERER_ERRORS_2026_09_20.md`
- `BACKLOG_SMOKE_OUTPUT_2026_09_20.md`
- `GPU_PROBE_MIGRATIONS_2026_09_22.md`
