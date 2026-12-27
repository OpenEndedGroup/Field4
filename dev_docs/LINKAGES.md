# Planar linkages: solving, searching and building

Code: `src/jvmMain/kotlin/afield/geometry/kinematics/Linkage.kt`, `LinkageDrawing.kt`, `LinkageSearch.kt`, `LinkageLayers.kt`
and `LinkageAssembly.kt`. Page:
`public/docs/explainer_machines.md`. Tests: `LinkageTest`, `LinkageSearchTest`, `LinkageLayersTest`, `LinkageAssemblyTest`
(all in `jvmFastTest`).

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

## Building one from plates

`Linkage.assemble` stacks a machine. `LinkageLayers.kt` decides, `LinkageAssembly.kt` makes the solids and the sheet.

**Rigid parts.** Pivots are grouped as the parts are read: a joint or pen hung from two pivots of one group joins it, and every crank pin about one axle is one group. The
outline is the convex hull of a group's pivots, pushed out by half the width.

**What meets what.** Three kinds of pair, each a distance in the plane against a limit: plate–plate, pin–plate and pin–pin. A pass at 241 angles finds most clashes. The rest are settled by halving
intervals of crank angle with a bound on how far each pivot can have moved (`Linkage.travel`). A joint's bound comes from the overlap of two rings: its two pivots have each moved at most a known
distance, so the joint is in the overlap of the two thickened circles, and on its own side while the overlap is in two pieces. That needs no derivative, so it holds at change points and locks, where the speed
is infinite. In a kite, whose two pivots coincide once a turn, no halving helps and the pair is called a clash. That is right: the real joint is free there. A pair within a twentieth of `clearance` of its
limit is called a clash too.

**The layers.** Unknowns are the layer of each plate, and with two boards the board each post stands on. A pin fills every layer from its lowest plate to its highest, or from its board. Heads and washers sit in the gaps, so two pins that come close may
not share even a gap. `LayerSearch` narrows each plate's possible layers until nothing changes and then branches, from the size of the largest mutually clashing set upwards. More than
2n − 1 layers never help n plates, so failure at 2n − 1 is a proof that there is no order. Every count is marked as proved or not (`isFewest`); the search stops at 400 000 visits, which no machine here has come near.

**A refusal** drops clashes one at a time while the rest still have no answer, so the ones it prints are all needed.

Measured on 2026-12-27, bars 12 across, washers 8.16:

| machine | plates | layers |
| --- | --- | --- |
| four-bar, Watt | 3 | 2 |
| drag link, two boards (refused on one) | 3 | 3 |
| Peaucellier, crank within ±63° | 7 | 4 |
| Jansen's leg | 7 | 3 |
| two of Jansen's legs on one crank pin | 13 | 5 |

- `assemble` without solids took 1 to 60 ms for these, the longest being the two legs.
- 1500 made-up problems of 2 to 4 plates, on one board and on two: the same count, or the same refusal, as trying every order.
- 41 machines, 1436 pairs: nothing called clear comes within its limit at 20 001 angles, and nothing called a clash misses by 0.03 or more.
- Solids, by `ClearanceBody`, at 121 angles: every pair not pinned together stays apart in all seven machines. Moving one plate of a four-bar, Watt's, Peaucellier's or Jansen's machine to each
  other layer in turn gave 40 bad orders and 21 good ones, and the solids agreed about all 61. (Peaucellier's share of that takes a minute and is not in the test.)
- Taking the first free layer in the order the plates were built: of 334 random four- and six-bar machines that can be stacked on one board, it got stuck on 45 and used more layers than needed for 2. It
  found the same 3 and 5 layers for one leg and two.

The board is not checked against what hangs below it, because nothing reaches behind it. Bending, friction and how the crank is driven are not considered. A plate is always convex, so a frame of thin bars that would let a pin through its middle is not tried.

## Knots

`public/docs/chain_machine_knots.md` weaves a four-bar's trace. What it rests on:

- **A four-bar's curve has at most three crossings.** It is a sextic (arithmetic genus 10) with triple points at the two circular points at infinity, which take
  off 3 each. A machine's poses form a curve of genus 1, so 10 − 6 − 1 = 3 double points are left, some of them often complex or on the other
  assembly. The only knot with a diagram of three crossings or fewer is the trefoil.
- **Trefoils are rare.** Of 36,869 random machines whose crank turns fully (bars log-uniform from 0.15 to 6 times the ground, `along` in −3..4, `off` in
  −3..3, numpy seed 7, traced at 160 angles), 89% had no crossing, 10% one, and 15 had three that all interlock: about 1 in 2,500. Thirteen counted more than three,
  which is the polygon being too coarse where the curve nearly runs along itself.
- The one on the page came from the first of those by hill-climbing on the shortest gap between crossings: ground 1, crank 1.8005,
  coupler 1.3161, follower 1.7085, pen 0.6248 along and 1.2945 off. It is a double crank. Moving any one pivot in eight directions, in steps of 8 for a ground of 110,
  took the count from 3 to 1 or locked the crank, and never gave 2.
- **On paper that turns `step/places` of a turn for each turn of the crank** there are gcd(places, step) ropes, and crossings come in multiples of `places`
  unless one is at the centre. Counted over 500 positions of the centre for each of 5/1, 5/0 and 6/1: no exception, every drawing consistent, and `FaceTracker` kept
  the colour of all 60,455 faces that it matched. One such frame (ropes, arrangement, tracking and one weave) took 13 to 18 ms.

## Not done

Six-bar synthesis, open curves (an open stroke is closed with a straight line), timing along the curve, and links with sliders.

`leastSquares` tries all twelve damping values on every iteration even after one has been accepted (`return@repeat` leaves one pass, not the loop). It costs time here and nothing else;
changing it would move numbers on other pages, so it is left for its own change.
