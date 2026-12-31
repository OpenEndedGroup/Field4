# Drawn currents (`afield.simulation.flow.Current`)

The user page is [`drawn_currents.md`](../public/docs/drawn_currents.md). This note is for whoever changes the code.
The description of a flow by divergence-free kernels follows SimDFKs (https://arxiv.org/abs/2601.17693); the line fit, the walls and
`adrift` are Field's own and none of them is a fluid solver.

## The kernel

`ψ = Σ s h² φ(|x − c| / h)` with the Wendland C⁴ function `φ(r) = (1−r)⁶(35r² + 18r + 3)`, and `u = (∂ψ/∂y, −∂ψ/∂x)`. With `y = (x − c)/h`:

- `u = s h a(r) (y₂, −y₁)` where `a(r) = φ′/r = −56 (1−r)⁵ (5r+1)`, and `a′/r = 1680 (1−r)⁴`. Neither divides by `r`, so the middle needs no special case.
- vorticity is `56 s (1−r)⁴ (2 + 8r − 40r²)`.
- the speed peaks at `r = (4 + √156)/70 ≈ 0.236`. `Eddy.speed` is the speed there; `Eddy.strength` is `s`, and is what the shader gets.
- positive turns x towards y, the same sense as marbling's `Swirl`.

`gradient` returns `−∂u/∂x` for `∂v/∂y`, so an analytic divergence of zero proves nothing. `CurrentTest` takes the divergence by finite
differences of the double-precision velocity instead: at most 2.0e-9 a second with a step of 1e-4. A coarser step measures its own error (about 2e-4 with 0.25).

## The line fit

`currentAlong` puts rows of eddies at 0.5, 1.5 and 3 widths either side, with radii of 2, 4 and 8 widths, and solves one ridge
least-squares problem for their speeds. Targets that sit beside the line but on another part of it (inside a bend) are dropped, or
the fit is asked for two things in one place. The cost grows with the cube of the number of eddies. Medians
of 15 in a box on an M1 Max that was busy with other builds, over four runs: the page's first line (144 eddies) 4 to 8 ms, the GPU river's two
strokes 6 to 13 ms, its wall 3 to 5 ms. Redrawing the tray of `currents_by_hand` took 6 to 27 ms while an eddy is dragged and 90 to 230 ms while
a stroke is drawn, nearly all of it carrying the ink. The machine's load decides where in the range it falls.

A line is cut into 96 chords for each cubic before any of this. With 16 the flow followed the chords: the worst sideways speed on the
test's line was 6.1 for 100 along it, against 3.3 with 96 (exact tangents, 4,002 places). The worst place is where the two cubics join.

## Traps

- **A window needs a wall.** Dust in an unwalled current leaves through the window's edges and leaves black lanes where the water comes in
  from outside. `wrap()` does not help, since the flow is not periodic. `walledBy(rect)` fixes it.
- **`MarblingBath.raster` with a current in it is slow** (it stalled the runloop for 30 s): it walks back through the flow for every sample.
  Use `bath.lines()`.
- **`RecordBuffer.on` registers its per-frame producer only once the buffer exists.** It used to do so first, and a current too big for the initial
  buffer failed on every frame after. Closures, maps and pigments share that class.
- **`path` steps by the turning rate where it is.** It used to take the step that the sharpest turn anywhere needs, which gave the portrait's short strokes
  118 nodes each on average. `Img.drawFLines` stamps 12 capsules a node, so 14,000 strokes took 32 s of the runloop (29 s of it drawing) and
  Field's watchdog fired. It is about 6 s now, and the box paints inside `go { }` on `Dispatchers.Default`. (Load 17 to 20 before, 11 to 12 after.)
- **Optical flow is a poor thing to fit.** A solid body crossing the frame is not divergence-free, so the fit smears it. The turned gradient of an image is
  divergence-free already.
- **Browsers cannot reach the native window.** Dragging in the GPU window goes through GLFW, and no automation drives it without
  moving the user's pointer (conjecture, 2026-12-31). The box's own redraw path is checked by assigning `strokes` and `river`.

## Rebuilding the figures

`drawn_currents.yaml` is the demo; `currents_by_hand.yaml`, `currents_layer.yaml` and `currents_dust.yaml` in `docs_capture/` hold the same boxes alone, for
the page's captures.
Change a box in all the places it appears.
