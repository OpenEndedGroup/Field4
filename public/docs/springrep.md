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

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/bracket.png" capture="editor" outputs="inline" w="760" h="360" padding="10" wait="3" timeout="120" name="springrep-bracket" alt="The bracket code in Field's editor, with inline output under the println lines reading volume 18276.001643 mm³, area 6452.128187 mm², and the STEP file written with 8 faces"}
import afield.geometry.brep.Brep

val plate = Brep.extrudeRect(60, 40, 8, feature = "plate")
val bore = Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
val part = (plate - bore).fillet(1.5, "plate.end" to "bore.side")

val m = part.measure()
println("volume  ${m.volume.f6} mm³")
println("area    ${m.area.f6} mm²")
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
val part = (block - left - right - slot).fillet(2, "block.end" to "left.side", "block.end" to "right.side")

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

## springrep and SolidCraft

Field has two exact kernels and one mesh kernel for solids. This box builds the bracket in all
three: springrep, [SolidCraft](solidcraft.md) and [Manifold](manifold.md). Manifold has no edge
fillet, so it builds only the plain cut, whose volume is exact by hand, at three bore
resolutions. The box prints each kernel's exact volume, area and wall time, then each B-rep
kernel's mesh measured as a mesh, and draws the two filleted parts side by side.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/compare.png" capture="box" open-outputs="true" padding="16" wait="4" timeout="300" requires="solidcraft,manifold" name="springrep-compare" alt="A table of volume, area and time for springrep, SolidCraft and Manifold, then two grey plates side by side, each with a bore whose top rim is rounded, labelled springrep and SolidCraft, both watertight genus 1"}
import afield.geometry.brep.Brep
import afield.geometry.solid.manifold.Solid
import afield.geometry.solid.solidcraft.SolidCraftOperation
import afield.geometry.solid.solidcraft.solidCraft

// The bracket three ways: 60 × 40 × 8 mm plate, a 12 mm bore through it, the bore's top rim
// rounded 1.5 mm. Without the fillet the volume is exact by hand: 60·40·8 − π·6²·8.
val plain = 60.0 * 40 * 8 - PI * 36 * 8
fun ms(t0: Long) = (System.nanoTime() - t0) / 1e6

val rows = mutableListOf<String>()
fun row(kernel: String, part: String, volume: Double, area: Double, time: Double) =
    rows.add("| $kernel | $part | ${volume.f6} | ${area.f6} | ${time.f1} |")

// springrep: exact B-rep on GraalWasm. The first call starts the WebAssembly instance, so warm it.
Brep.block(vec(1, 1, 1)).close()
var t = System.nanoTime()
val cut = Brep.extrudeRect(60, 40, 8, feature = "plate") - Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
val tCut = ms(t)
t = System.nanoTime()
val sr = cut.fillet(1.5, "plate.end" to "bore.side")
val tFillet = ms(t)
row("springrep", "plate − bore", cut.volume, cut.area, tCut)
row("springrep", "+ fillet 1.5", sr.volume, sr.area, tFillet)

// SolidCraft: exact B-rep, native Rust bridge.
t = System.nanoTime()
val scDesign = solidCraft("bracket") {
    extrude(sketch { rectangle(-30.0, -20.0, 30.0, 20.0) }, "8")
    extrude(sketch { circle(0.0, 0.0, 6.0) }, "20", SolidCraftOperation.CUT, symmetric = true)
    fillet("1.5", doubleArrayOf(6.0, 0.0, 8.0))
}
val sc = scDesign.open()
val scBody = sc.summary().getJSONArray("bodies").getJSONObject(0)
row("SolidCraft", "plate − bore + fillet 1.5", scBody.getDouble("volume"), scBody.getDouble("area"), ms(t))

// Manifold: mesh solids. No edge fillet, so the plain cut, at three bore resolutions.
for (segments in [32, 128, 512]) {
    t = System.nanoTime()
    val m = Solid.scope {
        (Solid.cube(60.0, 40.0, 8.0, center = true).translated(0.0, 0.0, 4.0) -
                Solid.cylinder(10.0, 6.0, segments = segments).translated(0.0, 0.0, -1.0))
            .copy()
    }
    row("Manifold", "plate − bore, $segments segments", m.volume, m.surfaceArea, ms(t))
}

// Each B-rep kernel's mesh, measured as a mesh, at two tolerances.
for (tol in [0.1, 0.01]) {
    val a = sr.mesh(tol)
    val b = sc.mesh(tolerance = tol).toTriMesh().weld()
    rows.add("| springrep mesh | tolerance $tol, ${a.indices.size / 3} tris | ${a.signedVolume().f6} | | |")
    rows.add("| SolidCraft mesh | tolerance $tol, ${b.indices.size / 3} tris | ${b.signedVolume().f6} | | |")
}

println("plate − bore by hand: ${plain.f6} mm³")
println("| kernel | part | volume mm³ | area mm² | ms |")
println("| --- | --- | --- | --- | --- |")
rows.forEach { println(it) }
display(
    "numbers",
    "<pre style='font-family:Iosevka,monospace;padding:12px'>plate − bore by hand: ${plain.f6} mm³\n" +
        rows.joinToString("\n") + "</pre>",
)

val view = MeshView(yawDegrees = 30.0, pitchDegrees = 38.0, wireframe = true)
showMeshGrid(
    "springrep, 0.01 mm" to sr.mesh(0.01),
    "SolidCraft, 0.01 mm" to sc.mesh(tolerance = 0.01).toTriMesh().weld(),
    columns = 2,
    cellWidth = 420,
    view = view,
    renderer = MeshRenderer.CPU,
)
sc.close()
```

On this build the two exact kernels agree on the filleted bracket to every printed digit:
18276.001643 mm³ and 6452.128187 mm². springrep gives the plain cut's volume exactly, and
Manifold comes closer to it as the bore gets more segments (18301.02 at 32, 18295.24 at 512),
because its bore is a polygon. The mesh rows show how far a drawn mesh is from the exact part.
In one run on a loaded machine, a warm springrep cut took tens of milliseconds and SolidCraft's
whole design a few hundred. Treat the times as rough: they move with load.

| | springrep | SolidCraft | Manifold |
| --- | --- | --- | --- |
| faces | exact planes, cylinders, cones, spheres, tori, NURBS | exact | triangles |
| install | none, it ships as WebAssembly | optional native build per OS | `brew install manifold` |
| fillet or chamfer a chosen edge | yes, by face names | yes, by a point near the edge | no |
| STEP out | yes, and back in | yes | no, mesh formats |
| editable feature tree and parameters | no, each call is a new solid | yes | no |
| level sets, SDFs, Minkowski sums, mesh offsets | no | no | yes |
| booleans on any closed mesh | no, B-rep only | no | yes, guaranteed closed |
| speed on large boolean chains | interpreted WebAssembly | native | native, multithreaded |

## Where to go next

* [SolidCraft](solidcraft.md), the other exact kernel, compared [above](#springrep-and-solidcraft): a parametric CAD kernel with a feature tree, as an optional native bridge.
* [Manifold](manifold.md) for fast mesh booleans on triangle solids.
* [Rhino files](rhino_files.md) to read exact geometry someone else made.
