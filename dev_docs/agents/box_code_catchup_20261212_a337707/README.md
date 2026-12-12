# Teaching-code catch-up from a337707bb6

The mailbox was empty. This pass pinned local `main` at
`a337707bb69da4c8c2ea4b6d92ccbe5160278c7e`. The whole-range baseline is
`863485c4bd816a1ac079112f79224af3e258a70d`; there was no newer checkpoint trailer.
The pinned inventory had ten covered paths, no revisits and 271 unreviewed paths.

I grouped two examples that let a reader see what happened as soon as a box runs: a missing
property running its supplier and an output panel following its content. Both can be tested in
the same scratch Field without a native renderer. The only changed bodies in those pages were
the Plot box and the sizing animation. The Plot macro also contains Scale, so I checked both
its supplier and reader against the page. No changes to a shader, fragment or persisted study
were needed. Field's scratch server used the topic worktree, not Marc's workspace.

## What lands

- **Scale** now uses `runs += 1` in both the page and the capture macro. The macro formerly used
  a nullable fallback, so it could pass without demonstrating the page's default-value idiom.
- **Plot** names the fetched scale and the supplier's run count separately. It shows a Markdown
  readout instead of an HTML paragraph. The read of `scale` still comes first, and the page links
  `propUp` and `named` to their reference entries.

## Live checks

The original Plot showed `scale = 2.5 (Scale has run 1 time)`. The revised default showed
`scale = 2.5 (Scale runs: 1)`. On a fresh pair of boxes, editing Scale to `4.0` and running only
Plot gave `scale = 4.0 (Scale runs: 1)`; running Plot again gave the same result, without calling
Scale twice. The Scale and Plot code in the macro matches the page verbatim. An initial harness
attempt reused tombstoned UIDs and therefore retained the old scale; the successful test used
fresh UIDs for every case.

The docs runner regenerated `public/docs/assets/reactive_properties/plot.png` from the macro.
I inspected it: the output card shows `scale = 2.5 (Scale runs: 1)` without clipping. The full
site link gate checked 2,416 pages with the source mirror and all 5,397 local targets resolved.
Both new API links resolve in the rendered page. The 404 skip link remains the known exception.
The HTML events, test script, screenshots and capture logs are in `build/teaching-code-review/`
in the worktree.

The selected files went through Field's import and Kotlin formatter and passed the stricter
collection-literal and box-idiom check. Neither page changes an explainer mirror or the 22-fixture
default completion scrape. Neither changes a generated starting place or its published document:
the Plot macro is a docs capture and the sizing example is inline.

## Remaining review

**Output panel sizing stays open.** The candidate moved the list length, table width and refresh
interval to the top, keeping the HTML table because the lesson measures it. The original and
revised code emitted the same 32 HTML updates byte for byte: eight each for tall, short, wide and
short. With `tallRows = 20` and `tableColumns = 16`, the tall stage emitted 20 rows rather than
14, and the wide stage emitted 48 cells rather than 36. Each clock sequence still read 0.0
through 1.4 seconds.

The first regenerated sizing video, like the original, cut off the table after about seven
columns. The candidate fence waits for `wide ·` before framing and pads the crop for the tall
stage, but the recorder stopped at 79% battery. It needs AC or at least 80%. I restored the
shipped source and clip rather than land a framing change without seeing its result. The patch
is `build/teaching-code-review/output-panel-sizing.pending.patch` in the topic worktree. With
power available, apply it on top of the reviewed source, rerun the focused docs capture, and
check that all twelve columns, all fourteen list rows and both shrink events fit the frame
before recording the page in the ledger.

This is a bounded pass. It leaves 269 unreviewed paths at the pinned target, including the
sizing page and new GPU and geometry examples. The baseline remains unchanged; only the
reactive-property page and its capture macro advance in the ledger.
