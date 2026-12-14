# Vehicle dynamics: measurements and traps

Code: `src/jvmMain/kotlin/afield/simulation/vehicles/` (`Pacejka.kt`, `Car.kt`, `CarDrawing.kt`).
Page: `public/docs/vehicle_dynamics.md`. Tests: `src/jvmFastTest/kotlin/afield/simulation/vehicles/PacejkaCarTest.kt`
(`./gradlew fastTest --tests 'afield.simulation.vehicles.*' -PfastTestRoots=src/jvmFastTest`).
Method: textbook Pacejka, as presented in Wassim Alhajomar's "Programming vehicles in games"
(no code or figures taken from it).

## Numbers (default `CarParams`, dt = 1 ms)

- Magic Formula peak: matches `tan(π/2C)/B` to 1e-12 with E = 0; with E ≠ 0 the bisected peak
  satisfies the peak condition to 1e-9. Default lateral peak 0.146 rad (8.4°).
- Steady cornering, 15 m/s, steer 0.05 rad, speed held by a P throttle: fitted path radius
  52.55 m (Kåsa circle fit over 8 s), mean ay 4.3425 m/s², v²/R 4.3425 m/s². All slip angles under
  the peak; front slip > rear (understeer).
- Power oversteer, 14 m/s, 2nd gear, steer 0.12, full throttle for 1.5 s: rear slip 1.40 rad vs
  peak 0.143, yaw rate 3.9 x the neutral-steer `v·δ/L`, sideslip 79° (a spin).
- Held drift (scripted proportional driver on sideslip error, target -0.35 rad, plus rate damping):
  7-12 s mean sideslip -30.1°, rear past peak 100% of samples, countersteering 100%, speed
  bleeds 15 -> 10 m/s. The driver hunts at ~2 Hz (front slip saws 0-15°).
- Same bend floored, FRONT drive: radius 23 -> 41 m (runs wide); REAR: 23 -> 5.5 m (spins).

## Traps

- Wheel spin must be integrated implicitly in the tyre reaction (k = Fz·μ·BCD·R/|vx|); explicit
  at 1 ms is unstable near standstill because of the 1 m/s slip floor.
- A first countersteer attempt had the sign wrong (`-k·sideslip`): sideslip is negative in a
  left-hand drift, so countersteer is `+k·sideslip`.
- Chart: a `line(label, [a, b], [c, d])` with collection literals is an overload ambiguity in box
  code; name `x =` and `y =`. `vrule`/`rule` labels did not render in the captures.
- `LinesFraming.fixed` did not keep a follow camera in the panel; `CarView` draws car-relative
  with an invisible window frame instead.
