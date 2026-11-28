# Exact solids with springrep

Build a solid whose faces are real planes, cylinders and tori, cut and round it, measure it
exactly, and write it out as STEP. [springrep](https://springcraft-ai.github.io/springrep/) is a
boundary-representation kernel written in safe Rust by Springcraft and released under MIT
(or Apache-2.0). Field runs it as WebAssembly on GraalWasm, so there is nothing to install: the
kernel ships inside Field, and `afield.geometry.brep.Brep` works on every platform Field runs on.

Every operation's result passes springrep's validity check before you get it back. When an
operation cannot be done, the box gets a `BrepException` with the kernel's own reason.

Open [springrep_intro](agent_transcripts.md#springrep_intro) from the welcome screen to try it.

## The bracket

This is springrep's own example: a 60 × 40 × 8 mm plate, a 12 mm bore cut through it, and the
bore's top rim rounded at 1.5 mm. Faces are named `feature.role`, and `fillet` picks an edge by
the two faces that meet there: `plate.end` is the top of the plate, `bore.side` the wall of the
hole.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/bracket.png" capture="box" open-outputs="true" padding="16" wait="2" timeout="120" name="springrep-bracket" alt="Box output reading volume 18276.001643 mm³, area 6452.128187 mm², and the STEP file written with 8 faces"}
import afield.geometry.brep.Brep

val plate = Brep.extrudeRect(60, 40, 8, feature = "plate")
val bore = Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
val part = (plate - bore).fillet(1.5, "plate.end" to "bore.side")

val m = part.measure()
println("volume  ${"%.6f".format(m.volume)} mm³")
println("area    ${"%.6f".format(m.area)} mm²")
val file = part.writeStep("~/Downloads/bracket.step", name = "bracket")
println("wrote ${file.path}, ${m.faces} faces")
```

The volume and area are computed from the surfaces, not from triangles, and they agree with
springrep's native build to every printed digit. The STEP file keeps the faces exact: the fillet
is a torus, the bore a cylinder.

## Cut, round, draw

`-` cuts, `+` joins, `intersect` keeps what two solids share. `mesh(tolerance)` turns the exact
part into a `TriMesh` within `tolerance` of its surfaces, which `showMesh`, the
[Three.js viewer](three_output.md) and the [path tracer](chain_rhino_render.md) all draw.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/block.png" capture="box" open-outputs="true" padding="16" wait="4" timeout="180" name="springrep-block" alt="A grey block seen from above and to one side, with two round holes whose top rims are smoothly rounded and a straight slot cut across its middle"}
import afield.geometry.brep.Brep

val block = Brep.extrudeRect(80, 50, 20, feature = "block")
val left = Brep.extrudeCircle(16, 30, cx = -22, z = -5, feature = "left")
val right = Brep.extrudeCircle(16, 30, cx = 22, z = -5, feature = "right")
val slot = Brep.extrudeRect(10, 60, 12, z = 10, feature = "slot")
val part = (block - left - right - slot)
    .fillet(2, "block.end" to "left.side", "block.end" to "right.side")

println(part)
showMesh(part.mesh(0.02), view = MeshView(yawDegrees = 35.0, pitchDegrees = 32.0), renderer = MeshRenderer.CPU)
```

## What a `Brep` offers

| call | what it does |
| --- | --- |
| `Brep.block`, `cylinder`, `sphere`, `cone`, `torus` | primitives, each with a `feature` name for its faces |
| `Brep.extrudeRect`, `extrudeCircle` | a rectangle or circle in a plane of constant z, pushed up |
| `Brep.extrude(fline, height)` | a closed `FLine` profile pushed up; straight sides stay exact, curves are sampled; side `i` is `feature.e<i>` |
| `a + b`, `a - b`, `a intersect b` | booleans |
| `fillet(r, "a" to "b", ...)`, `chamfer(d, ...)` | round or bevel the edges between named faces |
| `measure()`, `volume`, `area`, `faceCount` | exact measures |
| `check()` | springrep's validity findings; empty when valid |
| `step(name)`, `writeStep(path)`, `Brep.readStep(text)` | STEP AP214 out and back in |
| `mesh(tolerance)`, `meshWithFaces(tolerance)` | triangles, optionally with each triangle's face index |

Solids live inside one WebAssembly instance shared by the whole Field process; `close()` frees
one. Calls are serialised, so two boxes using springrep at once take turns.

??? aside "How the kernel gets into Field"
    `native/field-springrep` is a small Rust crate over springrep at a pinned revision. It
    exposes one text command per call (`block ...`, `difference 3 4`, `mesh 7 0.05`) through a
    C ABI, built for `wasm32-unknown-unknown` by `native/field-springrep/build.sh` and vendored
    as `src/jvmMain/resources/springrep/field_springrep.wasm` (about 3.3 MB). The JVM side hosts
    it in a JS + wasm GraalVM context the way [Faust](faust.md) hosts its compiler. A Rust panic
    traps the instance; Field starts a fresh one on the next call, and the solids of the old one
    are gone.

## Where to go next

* [SolidCraft](solidcraft.md), a parametric CAD kernel with a feature tree, as an optional native bridge.
* [Manifold](manifold.md) for fast mesh booleans on triangle solids.
* [Rhino files](rhino_files.md) to read exact geometry someone else made.
