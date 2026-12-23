# Teaching-code catch-up, 23 December 2026

The mailbox was empty. Local `main` was pinned at
`7666f4640cec9f2a4af6869f5d5a23d336d6972f`. The whole-range baseline is
`863485c4bd816a1ac079112f79224af3e258a70d`; no newer whole-range trailer was
present. The frozen inventory contains 25 covered paths, zero revisits, 319
unreviewed paths, 121 prose-only paths and one deletion.

The uncommitted 21 December worktree contains the frame-history reprojection
review and the repeated demo guides. Its README records completed live checks,
but its ledger is absent from local `main`. This pass leaves that worktree alone
and takes the next graphics example suggested by that report, `gpu_probe_bench`.
It reviews the changed pressure-chain body in the transcript and saved demo,
including the mirror and inline fallback. The guide's changed shell fences
remain with the earlier pass.

## Source review

The three seed and error-measurement expressions changed since the baseline to
use the default math imports. The teaching body is the actual staggered-grid
pressure solver. Its three shader strings belong to the probe stages, each of
which compiles once and dispatches with its own barrier. The Kotlin stencil
remains the independent numerical oracle.

- The original `SWEEPS = 12` could be edited to an odd number, which would leave
  the final pressure in `pressureB` while the projection reads `pressureA`.
  The top of the box now has `sweepPairs = 6` and derives `sweepsPerFrame`.
  Every frame returns the newest pressure to `pressureA`.
- `sampleFrames` is next to the sweep count. Readers can see the four independent
  sample durations before reaching the shader strings. Pressure is re-zeroed
  between samples as before.
- The group count rounds up so the shaders' existing tail guards also cover grid
  sizes with a partial final workgroup. The assertion floors are calibrated for
  the original 32-by-32 fixture.
- `phaseX` and `phaseY` name the seed field's angular coordinates, and `PI`
  comes from the box import set. The low- and high-frequency coefficients and
  calculations are unchanged.
- The index links the `GpuProbe` class and its stage, arm and verdict methods.
  It points readers to the sweep-pair edit. The fixed demonstration bounds and
  real probe API make the failures informative when the edit reduces iterations.

No shader source, preamble or fragment boundary changed. The `GpuProbe` stage
owns its shaders so the normal edit path here is relaunching the chain, which
compiles the stage and resets the pressure fixtures.

## Verification checkpoint

Field's actual import formatter and ktfmt ran on the two authored sources with
zero changes. The strict collection-literal check passed. The original setup
transcript was replayed in a new private automation workspace, omitting only
its final persistence operation so the authored demo was never written by the
live check. The renderer was launched and waited for its own presented frames.
I launched the exact prior chain and then replaced and relaunched the same
box with the revised source, eight sweep pairs and three sweep pairs. Every
launch and stopped-strand observation returned a success verdict.

| Sweep pairs | Dispatches per frame | Sweeps at 8 frames | Max absolute divergence | Reduction | Claims passing |
| --- | ---: | ---: | ---: | ---: | ---: |
| 6, original | 14 | 96 | 0.00099 | 2584.5× | 6/6 |
| 6, revised | 14 | 96 | 0.00099 | 2584.5× | 6/6 |
| 8, edited | 18 | 128 | 0.00059 | 4335.6× | 6/6 |
| 3, edited | 8 | 48 | 0.00707 | 360.2× | 4/6 |

The two default outputs match line for line, including the four sweep samples,
the divergence oracle error `1.1921e-7` at index 37, and the initial divergence
`2.546231`. The three-pair case deliberately fails the two convergence floors
(1500× final reduction and 150× improvement along the sweep). Neither its
finite-value nor its sentinel assertion fails. I inspected the exact inline
output events and the real editor screenshots showing each value of the control.
The raw commands, JSON and screenshots are in `build/teaching-code-review/`
in the topic worktree. These are runtime review receipts. This index entry has
no published capture, and the GLSL strings are identical before and after.

The explainer mirror check passed. The scraped completion corpus regenerated
all 22 fixtures byte for byte. The separate completion-box fixture harvest
belongs to the nightly `completion-corpus` routine. The demo metadata codec
rewrote only the changed inline pressure-chain body.

Starting-place regeneration materialized 470 documents and changed only the
GPU probe bundle. All four authored transcript bodies match the demo and
starting-place sidecars, both document mirrors and both inline EDN fallbacks.
The generated preamble fences are byte-for-byte identical. I opened a scratch
copy of the regenerated starting place and launched its stored renderer and
chain verbatim; all six claims held with exactly the original four rows.
Changing the copied box to a 33-by-33 grid exercises the partial last workgroup
(1089 cells, 18 groups). The stencil error was `2.3842e-7`, the final reduction
was 2106.9× and all six claims held, including the sentinel and finite checks.
The graph screenshots from that test show the starting-place launch indicators;
the numerical result is in the corresponding inline output events.

## Field probes API listings

Two fences in `field_probes.md` changed since the baseline, the Kotlin
`fieldStatsHere` signature and the GLSL read helper declarations. I matched the
capacity argument, every declared default including bindings 61 and 62, and
the three new reader signatures to their implementations. The code listing now
explains that the fast quantile interpolates neighbouring centroids, and defines
z-score. The surrounding explanation identifies the lookup and interpolation
and links the actual Kotlin function and return class. These are API listings;
the page's existing capture-driving bodies are unchanged.

A separate small scratch graphics document verified the changed GLSL API and
Kotlin capacity parameter in Field. Its fragment shader records the repeated
0..1 horizontal coordinate distribution in channel zero and records rank,
fast median and z-score in channels 1–3, so the measurements come from the
real graphics recording and reduction path. A 320-by-240 framebuffer resulted
in 76,800 recorded values and zero dropped partials at the default capacity of
1,048,576. Changing the query from 0.25 to 0.75 and relaunching the same box
moved the rank from 0.2451 to 0.7510 and the z-score from -0.8661 to 0.8661.
The mean remained 0.5 and the fast median remained 0.5078. Setting
`maxGraphicsValues = 2048` in the box and relaunching capped the recorded count
at 2,048 and reported 2,336 dropped partials. Both native captures show the
repeating grayscale ramp. The raw return values and native images are in the
same review receipts directory (`starting-and-stats.jsonl`, `stats-default.png`,
`stats-cap.png`). The actual API declarations and the existing Field probes
capture source remain unchanged. The added comments and link checks do not
require recapturing the existing readback figure. The formatter made no changes
in the page and the stricter collection-literal check passed.

## Coverage

This bounded pass reviews five complete files. Four hold the same changed
pressure-chain body, and the fifth is the Field probes page with its two changed
signature fences. Ledger entries use the final content hashes. The other
changed gallery code fences, frame-history batch and generic demo guides remain
open on `main`. This leaves 314 of the frozen inventory's unreviewed paths open;
the whole-range baseline stays at `863485c4bd`.

Publication refresh retained all 324 existing publications (301 captured and
23 code-only), with zero refreshed or deferred. The built site link gate checked
2,464 pages and 5,513 distinct local references. It passed with the single
registered theme 404 fragment gap. I checked all six new reference links
against the actual emitted pages and anchors. The site build used runner mode
`never` because the changed API listings and index entry have no changed capture
bodies, and the publication refresh found no stale recipes. The routine's run
report records precheck and landing outcomes.
