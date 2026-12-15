# Flat kinodynamic planning: method, numbers, traps

Source: Clayton Ramsey, "Kinodynamic planning shouldn't scare you"
(https://claytonwramsey.com/blog/flat-planning/, arXiv 2603.16059). Code:
`src/jvmMain/kotlin/afield/geometry/path/planning/FlatPlanning.kt`; tests:
`src/jvmFastTest/kotlin/afield/geometry/path/planning/FlatPlanningTest.kt` (8, fast lane); page:
`public/docs/vehicle_dynamics.md` ("Planning a route in flat space"); boxes steer, plan, plan_sliders
and plan_drive in `dev_docs/agents/transcripts/vehicle_dynamics.yaml`; the car follows a plan with
`src/jvmMain/kotlin/afield/simulation/vehicles/PathFollower.kt` (`PathFollowerTest`).

## Method as implemented

- Hermite basis on s in [0,1] for degree 2r-1: invert the 2r x 2r boundary matrix once per r (cached).
  Boundary derivative k is scaled by T^k going into s-space.
- Effort: with Gram matrix G_ij = integral of H_i^(r) H_j^(r), the effort is
  sum_m a_m T^(m+1-2r), a_m = sum over (i,j) with k_i+k_j=m of G_ij (d_i . d_j). Checked against a
  20,000-step midpoint integral to 1e-6 relative for r = 1..4.
- T*: the polynomial rho T^2r + sum a_m (m+1-2r) T^m. Durand-Kerner gives all roots; keep positive
  near-real ones, Newton-polish, take the cheapest. r=1 reproduces T = |d|/sqrt(rho).
- CarState gives derivatives 0..2 (position, v(cos, sin), a t + v^2 kappa n); r=4 matches a zero jerk.
- RRT: sample (pos, heading within headingSpread = 60 degrees of the direction away from the nearest node,
  speed in [minSpeed, maxSpeed]), pull to maxEdge, best-cost parent among 8 nearest whose edge is
  collision-free and within speed / curvature / lateral-acceleration limits, try the goal from every
  node within maxEdge. Then greedy shortcutting: from each waypoint join the furthest later waypoint
  reachable more cheaply. Uniform heading sampling left only 77 edges from 6000 samples in the car yard
  (most edges needed U-turns); the biased sampling found the plan.

## Numbers (seeded, as captured)

- (0,0,east,1) to (4,3,north,1), r=3, rho=1: T* = 5.08, cost 5.76; 0.6 T* costs 26.5 at peak speed 2.46.
- Three-wall 10 x 10 room, clearance 0.3, seed 3, 2500 samples: 7 legs, 34.9 s, cost 45.0, 995 tree edges.
- At rest, both headings give the same steering and leave at 126 degrees toward a westbound goal at (-3, 1.5).

## Traps

- rho carries units (length^2 / time^(2r)): in pixel coordinates rho = 1 makes every leg dawdle and loop;
  the squiggle figure uses 20000.
- `FLine.samplePoints` with `FLineSamplers.byDistance` produced out-of-order or short gaps at cubic joins
  for the squiggle; sampling 2000 points uniformly and then picking by distance was reliable.
- Two `slider(...)` calls on the default channel replace each other: give each its own `channel`.
- `screenshot-box` in one scratch session with two boxes at the same frame overlaid both outputs; use one
  invocation per box or distinct frames.
- The RRT used to keep small loops where it joined poorly matched samples; the shortcut pass removes them.
- Car yard (80 x 48 m, clearance 2.5, R >= 5 m, lateral <= 4 m/s^2, rho = 300, seed 3): 11 legs, 28.3 s plan;
  the Pacejka car with PathFollower drives it in 33.6 s, worst 0.54 m and rms 0.19 m off the planned line
  (same numbers in PathFollowerTest and the live box).
- In metres rho must be large (300-2000): rho = 1 gives slow edges that loop to burn time, which then fail the
  curvature limit. rho = 2000 with lateral limit 4 found no plan (fast mid-edge speeds); rho = 2000 without
  the lateral limit gave plans the car could not follow (understeer, 7.9 m worst).
- Full throttle in a bend spins the rear-driven car; PathFollower caps throttle at 0.6 and brakes on the
  slowest planned speed over the next 1.2 s of travel.
