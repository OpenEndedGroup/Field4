# Output panel sizing: implementation and coverage

For user-facing sizing behavior, see [Output panel sizing](../public/docs/output_panel_sizing.md).
The implementation is in `src/commonMain/resources/outputareas2.js`; iframe output is created in
`src/jsMain/kotlin/outputareas.kt`.

## Fixed iframe panels

A fixed iframe panel adopts its declared size through `adoptDeclaredSizeForFixedPanel`. Adoption
only grows the panel, respects a manually chosen size, and is clamped to available space. It does
not apply to the div-based editor disclosure. Previously a fixed iframe panel could remain at the
480 × 174 default because fixed mode disabled content measurement before the panel took the iframe's
size. A browser trace of the failing case showed repeated `iframe-report` events with content
auto-sizing disabled and no sizing pass scheduled. The `viewer-panel-sizing` browser regression
checks the fix.

## Browser coverage

Run a case with `uv run --project . --group backdoor python tools/run_ui_regressions.py --id <id>`.

- `output-area-basics`: channel creation and replacement, embedded scripts, visible output.
- `viewer-panel-sizing`: an embedded viewer adopts its declared size.
- `h2-panel-sizing`: a value explorer tracks box width and retains its iframe height.
- `value-viewer-panel-sizing`: the fill frame opened from a `.h` listing tracks box width and
  retains its height.
- `output-panel-shrink`: growth, shrinkage, fill content, wrapping, rapid changes, the window cap,
  zoom and a manually sized panel.

These are browser checks, not assertions about the crop of a documentation screenshot. When
investigating a capture, start Playwright before running the box so the browser session sees its
output; use the [backdoor guide](agents/FIELD_BACKDOOR.md) for capture and session details.

## A hidden panel has no size

`rememberSize` and the auto-size passes do nothing while a panel has no layout (`hasLayout`). Its box's layer can hide it, and
so can a screenshot that leaves one channel out: AI4's look at a box's output hides `ai-chat` with `display: none !important`.
The panel then measures 0 by 0. The resize observer used to take that for a drag, clamp it to the smallest size and save it,
so a chat came back 320 by 180 (`run_ui_regressions.py --id ai-chat-resize`).
