# Split canvas panes

Split panes are implemented. The original 2026-10-04 scouting, phases, measurements and negative
controls are preserved in Git:

```bash
git show 369df6e11bf3:dev_docs/workspace/SPLIT_PANES_PLAN.md
```

The current camera model is owned by
[`CanvasCamera`](../../src/jsMain/kotlin/afield/app/canvas/canvasCamera.kt); consult it and the
regressions below before changing the implementation. For the user-facing interface see
[Moving around the canvas](../../public/docs/moving_around_the_canvas.md).

## Model and interaction

There are up to two dividers per axis. Each column and row shows a band of the same world; a box
belongs to the pane containing its frame origin. Panes in a column share horizontal translation,
panes in a row share vertical translation, and zoom is shared. A pane can be unlinked on either
axis. Panes clamp their view to their bands; the unused end of a narrow band is grey.

The palette offers **Split Canvas Here**, **Split Canvas Columns Here**, **Split Canvas Rows Here**,
**Remove Canvas Split**, and commands to unlink or relink the pane under the pointer. The corner
grip creates a split; divider handles move or remove dividers. Dragging a box across a divider
uses an unclipped drag canvas and recomputes its frame in the destination camera on drop.

## Camera and rendering ownership

A pane maps `screen = world * zoom + (tx, ty)`, with translations in window pixels. Convert
screen positions and rectangles through `CanvasCamera.paneAt`/`paneOf` and the pane's
`worldX`, `worldY` or `worldRect`; use `pane.rect` for its visible screen bounds. Outside `Main.kt`, move the camera through `moveCanvasCamera`; inside it, camera movement
routes through `applyViewportTranslation`.

Connections and related overlays map the boxes' on-screen positions through the main camera so
cross-pane lines meet their boxes. The drawing layer mounts an Excalidraw view per pane and syncs
the scene; only the main pane shows the toolbar. Box reparenting uses `moveBefore` where available
to preserve iframe state; the fallback can reload an iframe.

## Persistence and limits

The root `panes` property persists split positions and world lines, including unlinked panes;
bookmarks also save camera state. Older documents without it load unsplit, and older bookmarks
without split data keep the current split. Split writes use marked client messages so stale server
echoes do not restore an earlier layout.

The `viewport` property exposed to box code describes the main (bottom-right) pane in world units
at any zoom, with its position negated. `viewportWorld` returns that pane's ordinary world-space
rectangle, and `viewports` lists every pane's world-space rectangle, with the main pane last. A box
crossing a band boundary belongs to its origin pane and can be clipped by that pane.

## Verification

Run one browser regression at a time through the repository environment:

```bash
uv run --project . --group backdoor python tools/run_ui_regressions.py --id canvas-split
```

`canvas-camera` checks camera and drawing-layer synchronization; `canvas-split` checks splitting,
linked scrolling, dividers, connections and bookmarks; `canvas-split-3up` checks additional
dividers and unlinked panes; `canvas-split-drag` checks crossing a divider; and
`canvas-split-drawing` checks drawing mounts and scene synchronization. These checks are independent
browser views; verify Electron-specific iframe behavior in Electron when that behavior is relevant.
