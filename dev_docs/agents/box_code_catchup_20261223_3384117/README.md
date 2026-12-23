# Teaching-code catch-up, 23 December 2026 (evening)

The mailbox was empty. Local `main` was pinned at
`3384117acc9013947828b1fe9fa145f903eb8885`. The whole-range baseline is
`863485c4bd816a1ac079112f79224af3e258a70d`. There was no newer whole-range
trailer. The frozen inventory found 30 covered paths, zero revisits, 315
unreviewed paths, 121 prose-only paths and one deletion.

This bounded pass takes the performer's control surface. The earlier
frame-history review and repeated workspace guides are in a separate,
uncommitted worktree, and the rest of the graphics and docs inventory is large.
The two-box surface can be checked without native rendering or audio devices.
Its changed body appears in the transcript, the demo build operation, the
saved demo sidecar and its inline fallback and narrative mirror. The only
change to the box since the baseline was the default math import in the
radius expression. I reviewed the corresponding code and both saved-box
properties, and kept the second box's gain-rebuild example intact.

## Source revisions

- The cutoff slider's 20 Hz and 20,000 Hz bounds now have names, shared by the
  slider and the figure's mapping.
- The radius calculation exposes normalized log-frequency travel. The original
  mapping from the three decades of frequency to 10–50 drawing pixels still
  gives the same result, and changing the frequency range changes both the
  slider and the drawing together.
- All five controls start from the variables at the top of the box. The
  previous code repeated the cutoff, orbit, armed state, title and colour in
  the group, requiring two edits for each initial value.
- A comment explains the existing cache-first behaviour. On a rerun Field
  restores the current widget values, and a slider reset uses the newly
  declared initial value. The reset policy remains the ordinary control-group
  policy.
- The transcript index now links `controlGroup`, `ControlGroupBuilder`,
  `slider` and `vec2Control` to their reference entries.

## Live verification

Field's import formatter and ktfmt ran against all four source/mirror files
and reported zero further changes. The stricter collection-literals check
passed. Regeneration through the EDN codec updated the saved demo fallback,
and the narrative mirror's line count, character count and digest match its
sidecar. Both YAML bodies, the saved demo and the regenerated starting place
match exactly. Regenerating 471 starting places changed only the surface
bundle. Its preambles and the second box's code match the pinned versions.

The exact original transcript and revised first box ran in one isolated Field
session. Both showed cutoff 800 Hz, the same five control values, and caption
`orbit · cutoff 800 Hz`. The real SVG path coordinates and colours were identical
(the screenshot layout sizes differed). The disc centre was (186,126) and its
radius was 31.36079 drawing pixels. Dragging the slider to 6703.05 Hz changed
the caption to 6703 Hz and radius to 43.66991 pixels. Rerunning the same box
with a 200–20,000 Hz range and a 2000 Hz initial value preserved the dragged
value, as the control-group restoration policy specifies. Reset then selected
2000 Hz and the radius was 30 pixels. The edited initial title took effect in
a fresh box while the existing box kept its cached title.

I then opened a private copy of the regenerated starting place and launched
both boxes from their stored code. The default figure coordinates, slider and
caption agreed with the original. Dragging gain beyond 0.5 replaced its slider
DOM, and the continued drag reached 0.93 with `gain 0.93  rebuilt 1` in the
Kotlin-generated output.

In a fresh scratch document I ran the first box with all five initial values
edited: cutoff 2000 Hz, orbit (-0.40, 0.50), armed false, title `edited orbit`
and tint (0.85, 0.20, 0.10, 1.0). The visible controls and caption reflected
the changes, the arm ended at (102,90), and the initial figure had only the
arm. Clicking the actual checkbox added the red disc at (102,90), with radius
30 and fill `#D9331A`. I inspected the default and edited screenshots as well
as the live SVG geometry. Commands, JSON receipts and images are under
`build/teaching-code-review/` in the topic worktree. The earlier combined
fresh-box screenshot overlapped another box, so the isolated second experiment
provided the clean visual check.

The explainer mirror check passed and the scraped completion corpus regenerated
all 22 fixtures byte for byte. The separate completion-box harvest remains
owned by the nightly routine. The publication refresh rebuilt the four actual
output channels of `controls_surface`, with no warnings, and retained all 323
other publications. The published and prior retained figure have identical
path geometry and the refreshed figure matches the live default. There were
no other stale publication recipes or changed capture-driving docs fences.

## Coverage and remaining work

The four unreviewed inventory paths for this example and its narrative mirror
are recorded at their final reviewed content hashes. The mirror had been
classified as prose-only by the Markdown detector because its EDN metadata
contains binary characters, but the changed code was reviewed as well. This
leaves 311 of the pinned unreviewed paths open. The whole-range baseline stays
at `863485c4bd`; the next pass can pick another complete group. The link/index
change is scoped to this entry and does not claim review of any other fenced
bodies on a page.

The initial site-rendering attempt was interrupted by the tool-session reset.
A full rebuild installed the site, but the link gate caught two missing
method anchors in the generated `ControlGroupBuilder` table. The method links
now use the exact published source-mirror locations of the grouped slider and
XY-pad methods. The final site build passed the rendered link gate. I also resolved all four links from the emitted index page to their actual HTML targets, including the exact grouped methods. The registered theme 404 gap was the only remaining missing fragment.
