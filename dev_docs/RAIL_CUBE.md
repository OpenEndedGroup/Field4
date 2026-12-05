# Rail Cube (afield.geometry.railcube)

Model of Chen's Rail Cube (https://chen.cat/prolog/railcube/, license unstated: built from the
method and piece tables, no code copied). User page: public/docs/rail_cube.md.

- Reproduced: TREFOIL_47 = 32 close calls, 15 orientations, 1 repeat, 9x7x6, Δ = t^2 - t + 1,
  score 47; its canonical form scores 47; the Prolog program's article track scores 42
  (src/jvmFastTest/.../RailCubeTest.kt, `./gradlew fastTest --tests 'afield.geometry.railcube.*'`).
- Search counts are of directed layouts (a layout and its L/R-swapped reversal both appear unless
  self-reverse); the page's canonical count (14,137,062,002 for the full set) counts the pair once.
  The full-set count is out of reach (~15.6 M nodes/s); exhaustive medium counts are in the page table
  (S8 L3 R3 I4 O2: 5,328 layouts, 701 M nodes, ~62 s).
- Knot test: views are a generic spiral, not the page's; diagram choice differs but the invariant does not.
- Ideas: random restarts / parallel jobs by prefix for the full set; canonicalisation to match page counts.
