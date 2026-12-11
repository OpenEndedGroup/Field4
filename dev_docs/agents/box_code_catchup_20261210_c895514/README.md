# Teaching-code catch-up from c89551413f

The run pinned local `main` at `c89551413fcf03d6cae40cb9afcec2504c901222`. The mailbox was empty.
The whole-range baseline is `863485c4bd816a1ac079112f79224af3e258a70d`, with no newer checkpoint
trailer. The starting inventory had eight covered paths, zero revisits and 262 unreviewed paths.

This bounded pass grouped the interpolant and animation time pages. Both had changed examples
about the difference between counting evaluations and reading a clock. All four changed bodies
run in the same scratch Field session without a native renderer.

## What changed

- The smooth family previously repeated the step counts in the plot legend and buried the
  target cadence in an index expression. The target values, cadence and three settling times are
  now together, and the legend uses the actual step counts. The sample count follows the length
  of the target sequence.
- The inertia comparison previously repeated 64 in three interpolants. One setting now holds
  the blend duration. Named sample arrays make it clear which preceding value each restart uses.
  The carried case still re-aims without an explicit reset. The surrounding text links to
  `Interpolant`, `smoothTo`, `inertialTo` and `startAt` in the generated reference.
- The animation page's two changed bodies use Field's default imports for `cos` and `sin`.
  The loop, cancellation callback and generator composition already show the mechanisms
  directly. Their source and existing published media were retained after live checks.

## Live checks

Field ran the authored before and after bodies in separate boxes, then reran the revised boxes
with edited controls. Every default Plotly trace sample, series name and title matched across the
two interpolant charts and the velocity panel. Smooth target changes moved from every 60
evaluations to every 40, with 200 samples and a 12-step legend entry. In the inertia example,
setting the cadence to 75 and the blend to 50 moved the target changes to 75, 150, 225 and 300.
The linear trace reached 0.9 by evaluation 130 and the velocity traces changed.

On the animation page, the final SVG stayed red and byte-for-byte stable across successive reads.
The dot position matched approximately 4.504 seconds at the default stop and 1.503 seconds when
`stopAfter` was set to 1.5. The published clip stops in the same position at the default. The
generator chart's three 240-sample traces showed nine crossings, as in the published still.
Removing the noise reduced that count to two.

The selected Kotlin bodies went through Field's import and ktfmt formatter. The collection
literal and box idiom checks passed. The explainer mirrors and default completion scrape match.
The two starting-place Guides entries are redirects whose page headings and anchors were retained.
Live command results, browser screenshots and numeric assertions are under
`build/teaching-code-review/` in the topic worktree.

The first browser startup was waiting on a WebKit download. The successful checks used
Field's JVM-owned Playwright with the already installed Chromium and headless shell, revision
1255. The first docs build was interrupted while bringing up the completion sidecar. The two
plot captures use no completion probes.

## Published figures

The focused docs build regenerated `smooth_family.png` and `inertial_family.png` through
Field, with zero capture failures. Both stills were inspected. The smooth plot shows its
20-, 60- and 160-evaluation defaults. The inertia still shows both the value and velocity
panels, including the velocity carried through a change of target.

The built page contains both figures and all four API links. The site link gate passed across
2,408 pages with the source mirror and resolved all 5,367 local targets. The 404 template's
skip link is the registered fragment exception. The asset checker reported an unrelated
Solid Notation still as unused, and the rendered Solid Notation page includes it.
The publication index retained all 306 entries.

Precheck against newer `main` found a bare shortcut on Walk on Spheres. The branch includes
the keycap markup repair so the docs shortcut gate can pass. That page arrived after the pinned
revision and remains outside this pass's code coverage.

## Remaining review

The pinned inventory has 260 unreviewed paths after this pass. It includes the geometry,
GPU and Text One examples. The whole-range baseline stays in place for the next pass.
