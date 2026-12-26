# Planar linkages and the search for a machine that draws a curve

Code: `src/jvmMain/kotlin/afield/geometry/kinematics/Linkage.kt`, `LinkageDrawing.kt` and `LinkageSearch.kt`. Page:
`public/docs/explainer_machines.md`. Tests: `LinkageTest`, `LinkageSearchTest` (both in `jvmFastTest`).

## Solving a pose

A linkage is a list of parts, each placed from earlier ones: fixed pivots, crank pins, joints (two circles crossing) and pens (a point
fixed to a bar). There is no iteration, so a pose is as exact as doubles allow. Mechanisms that need several joints solved at once
(most six-bars driven from an odd place) cannot be written this way. Watt's, Peaucellier's, Jansen's, Hart's and Klann's can.

`reach` is the squared half-gap between a joint's two places, by Heron's formula in factors. Following it from the start angle each way at
construction (360 samples a turn, each local minimum refined) gives three things:

- **A lock**, where it goes negative. The edge is bisected, and the message names the bars that are too short or too long.
- **A change point**, where it touches zero and comes back. The joint passes to its other side there. A joint kept to one side would bounce: a
  parallelogram would become a crossed one, and Peaucellier's P would turn back where it passes through Q.
- **The base passing through zero**, when a joint's two bars are equal and its pivots coincide. That also swaps the side. It happens once a turn in a
  kite, which therefore repeats every two turns (`Linkage.turns`).

"Touches zero" means within 1e-6 of the bar length squared. It was 1e-11 at first, which was right for machines given by exact lengths and wrong for ones
cut to fit dragged pivots: those places are floats, and a parallelogram measured from them locks, or misses its change point, by about 1e-7.

`trace(whole = true)` follows a locking machine through the lock onto the other branch until it closes. A joint folds there if its bars are in line or its
two pivots coincide.

## The search

Nine numbers: two fixed pivots, three bars, and the pen on the coupler. Random machines (bars log-uniform over ten to one, kept when Grashof's rule lets the crank turn fully) are traced
at 48 angles, respaced to 64 points by length, and fitted to the target by the best similarity over every start, both directions and the mirror image, in closed
form. The best sixteen wait to be polished: four rounds of `leastSquares` matching points by length along the curve, then rounds on nearest distances in both
directions until a round gains less than 3%. Half the time the next one to polish is one of the best four with its numbers shaken.

Measured on 2026-12-26:

- Curves of 12 random crank-rockers (seed 11, bars up to five to one, 150 steps, one search seed): all 12 drawn again. The largest distance
  between the two curves, measured outside the search on 1500 points each, was at most 0.04% of the curve's size.
- Eight shapes, 300 steps, seed 1, typical miss: ellipse and egg under 0.05%, drop 0.4%, triangle 2.3%, eight 2.8%, heart 3.5%, square 5.4%, star 7.2%.

Before the bars at B were kept six degrees from lining up, the square did better on paper (3.8% to 4.7%) with a machine that flung its pen far off the page and back
between two of the 192 samples. The search's own measure could not see it and the picture could. `aSquaresMachineHasNoSpikes` compares the search's number with one
measured from the finished machine's trace.

Only machines whose crank turns fully are considered, so of Roberts' three cognates of a crank-rocker the search can find two.

## Not done

Six-bar synthesis, open curves (an open stroke is closed with a straight line), timing along the curve, and links with sliders.

`leastSquares` tries all twelve damping values on every iteration even after one has been accepted (`return@repeat` leaves one pass, not the loop). It costs time here and nothing else;
changing it would move numbers on other pages, so it is left for its own change.
