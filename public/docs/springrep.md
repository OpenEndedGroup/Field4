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

Start with springrep's own example, a 60 × 40 × 8 mm plate with a 12 mm hole through it.
Round the top edge of the hole with a radius of 1.5 mm. Faces are named `feature.role`, and `fillet` picks an edge by
the two faces that meet there: `plate.end` is the top of the plate, `bore.side` the wall of the
hole.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/bracket.png" embed=true capture="editor" outputs="inline" w="760" h="360" padding="10" wait="3" timeout="120" name="springrep-bracket" alt="The bracket code in Field's editor, with inline output under the println lines reading volume 18276.001643 mm³, area 6452.128187 mm², and the STEP file written with 8 faces" embed=true}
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

The volume and area come directly from the surfaces and agree with springrep's native build
to every printed digit. The STEP file keeps the faces exact: the fillet
is a torus, the bore a cylinder.

## Cut, round, draw

`-` cuts, `+` joins, `intersect` keeps what two solids share. `mesh(tolerance)` turns the exact
part into a `TriMesh` within `tolerance` of its surfaces, which `showMesh`, the
[Three.js viewer](three_output.md) and the [path tracer](chain_rhino_render.md) all draw.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/block.png" embed=true capture="box" open-outputs="true" padding="16" wait="4" timeout="180" name="springrep-block" alt="A grey block seen from above and to one side, with two round holes whose top rims are smoothly rounded and a straight slot cut across its middle" embed=true}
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
    `native/field-springrep` is a small Rust crate over springrep at a pinned revision, plus the
    fixes in its `patches/` folder that springrep does not have yet. It exposes one text command
    per call (`block ...`, `difference 3 4`, `mesh 7 0.05`) through a C ABI, built for
    `wasm32-wasip1` by `native/field-springrep/build.sh` and vendored
    as `src/jvmMain/resources/springrep/field_springrep.wasm` (about 4.4 MB). The JVM side hosts
    it in a JS + wasm GraalVM context the way [Faust](faust.md) hosts its compiler. A Rust panic
    traps the instance; Field starts a fresh one on the next call, and the solids of the old one
    are gone.

## springrep and SolidCraft

We can build the bracket three ways in Field: with springrep, [SolidCraft](solidcraft.md) and
[Manifold](manifold.md). The Manifold version is just the plate with a hole through it (Manifold
has no edge fillet), built with three different numbers of segments around the bore. We can
work out the volume of the unrounded bracket by hand. The box prints volume, area and time for
each kernel, measures the meshes from the two exact kernels, and draws the filleted parts side
by side.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/compare.png" embed=true capture="box" open-outputs="true" padding="16" wait="4" timeout="300" requires="solidcraft,manifold" name="springrep-compare" alt="A table of volume, area and time for springrep, SolidCraft and Manifold, then two grey plates side by side, each with a bore whose top rim is rounded, labelled springrep and SolidCraft, both watertight genus 1" embed=true}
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
        rows.joinToString("\n") +
        "</pre>",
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
For a better idea of each kernel's speed, try the repeated measurements below.

| | springrep | SolidCraft | Manifold |
| --- | --- | --- | --- |
| faces | exact planes, cylinders, cones, spheres, tori, NURBS | exact | triangles |
| install | none, it ships as WebAssembly | optional native build per OS | `brew install manifold` |
| fillet or chamfer a chosen edge | yes, by face names | yes, by a point near the edge | no |
| STEP out | yes, and back in | yes | no, mesh formats |
| editable feature tree and parameters | no, each call is a new solid | yes | no |
| level sets, SDFs, Minkowski sums, mesh offsets | no | no | yes |
| booleans on any closed mesh | no, B-rep only | no | yes, guaranteed closed |
| 64 sequential hole cuts, median (load 23) | 1.4 s | 5.3 s | 0.57 s |

## How fast each kernel is

This box times the same operations on each kernel: a box, a cylinder, a difference, a fillet of
one edge, volume and area, tessellation at 0.1 and 0.01 mm, and STEP output. Manifold gets the
operations it has. The cold time is the first call. For springrep that includes starting the
WebAssembly instance; for SolidCraft it is the first design opened in that run. Each warm time
is the median and the minimum of 10 runs after 2 discarded ones. The scaling case cuts N holes
from a plate one after another. The box runs off Field's main loop, so Field stays responsive
while it measures, and its first line names the GraalWasm runtime and the machine's load.

```diffstatic_runner {data-lang=kotlin screenshot="assets/springrep/bench.png" embed=true capture="box" scale="1.5" open-outputs="true" padding="16" wait="2" wait-output=true wait-output-contains="GraalWasm runtime" timeout="1500" requires="solidcraft,manifold" name="springrep-bench" alt="Two tables of milliseconds, cold, median and minimum, for each operation on springrep, SolidCraft and Manifold, and for a plate with 1, 4, 16 and 64 holes, with a line chart of median milliseconds against the number of holes for the three kernels" embed=true}
import afield.geometry.brep.Brep
import afield.geometry.brep.Springrep
import afield.geometry.solid.manifold.Solid
import afield.geometry.solid.solidcraft.SolidCraftBuilder
import afield.geometry.solid.solidcraft.SolidCraftOperation
import afield.geometry.solid.solidcraft.solidCraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

// Median and min of `runs` warm runs after `warm` discarded ones, in ms.
fun bench(warm: Int = 2, runs: Int = 10, op: () -> Any?): Pair<Double, Double> {
    repeat(warm) { op() }
    val ms =
        (1..runs)
            .map {
                val t = System.nanoTime()
                op()
                (System.nanoTime() - t) / 1e6
            }
            .sorted()
    return ms[ms.size / 2] to ms.first()
}

fun once(op: () -> Any?): Double {
    val t = System.nanoTime()
    op()
    return (System.nanoTime() - t) / 1e6
}

markdown("Measuring … (a few minutes; Field stays responsive)")
go {
    val load = java.lang.management.ManagementFactory.getOperatingSystemMXBean().systemLoadAverage
    val rows = mutableListOf<String>()
    val curves = mutableMapOf<String, MutableList<Double>>()
    val scale = mutableListOf<String>()
    val ns = [1, 4, 16, 64]
    runInterruptible(Dispatchers.Default) {
        fun row(op: String, kernel: String, cold: Double?, warm: Pair<Double, Double>) =
            rows.add("| $op | $kernel | ${cold?.f1 ?: ""} | ${warm.first.f2} | ${warm.second.f2} |")

        // springrep. Cold is the first call after a restart: WebAssembly instantiation included.
        Springrep.restart()
        val srCold = once { Brep.block(vec(60, 40, 8)).close() }
        fun srPlate() = Brep.extrudeRect(60, 40, 8, feature = "plate")
        fun srBore() = Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
        fun srCut() = srPlate() - srBore()
        val srPart = srCut().fillet(1.5, "plate.end" to "bore.side")
        row("box", "springrep", srCold, bench { srPlate().close() })
        row("cylinder", "springrep", null, bench { srBore().close() })
        val p0 = srPlate()
        val b0 = srBore()
        row("difference", "springrep", null, bench { (p0 - b0).close() })
        val c0 = srCut()
        row("fillet one edge", "springrep", null, bench { c0.fillet(1.5, "plate.end" to "bore.side").close() })
        row("volume + area", "springrep", null, bench { srPart.measure() })
        row("mesh 0.1 mm", "springrep", null, bench { srPart.mesh(0.1) })
        row("mesh 0.01 mm", "springrep", null, bench { srPart.mesh(0.01) })
        row("STEP write", "springrep", null, bench { srPart.step("bracket") })

        // SolidCraft builds a design and evaluates it whole when opened, so each operation is timed as
        // the design that ends in it; mesh, measure and STEP are calls on one opened design.
        fun SolidCraftBuilder.plate() = extrude(sketch { rectangle(-30.0, -20.0, 30.0, 20.0) }, "8")
        fun SolidCraftBuilder.bore() =
            extrude(sketch { circle(0.0, 0.0, 6.0) }, "20", SolidCraftOperation.CUT, symmetric = true)
        val scBox = solidCraft("box") { plate() }
        val scCyl = solidCraft("cyl") { extrude(sketch { circle(0.0, 0.0, 6.0) }, "10") }
        val scCut = solidCraft("cut") {
            plate()
            bore()
        }
        val scFillet = solidCraft("fillet") {
            plate()
            bore()
            fillet("1.5", doubleArrayOf(6.0, 0.0, 8.0))
        }
        val scCold = once { scBox.open().close() }
        row("box", "SolidCraft", scCold, bench { scBox.open().close() })
        row("cylinder", "SolidCraft", null, bench { scCyl.open().close() })
        row("difference", "SolidCraft", null, bench { scCut.open().close() })
        row("fillet one edge", "SolidCraft", null, bench { scFillet.open().close() })
        val scPart = scFillet.open()
        row("volume + area", "SolidCraft", null, bench { scPart.summary() })
        row("mesh 0.1 mm", "SolidCraft", null, bench { scPart.mesh(tolerance = 0.1) })
        row("mesh 0.01 mm", "SolidCraft", null, bench { scPart.mesh(tolerance = 0.01) })
        row("STEP write", "SolidCraft", null, bench { scPart.exportStep() })

        // Manifold: the operations it has, at three bore resolutions.
        for (segments in [32, 128, 512]) {
            val w = bench {
                Solid.scope {
                    val m =
                        Solid.cube(60.0, 40.0, 8.0, center = true) -
                            Solid.cylinder(10.0, 6.0, segments = segments, center = true)
                    m.volume + m.surfaceArea
                }
            }
            row("difference + volume/area, $segments seg", "Manifold", null, w)
        }

        // Scaling: a 60 × 60 plate with N holes, cut one after another.
        fun centres(n: Int): List<Pair<Double, Double>> {
            val k = sqrt(n.toDouble()).toInt()
            return (0 until n).map { i -> (-30.0 + 60.0 * (i % k + 0.5) / k) to (-30.0 + 60.0 * (i / k + 0.5) / k) }
        }
        for (n in ns) {
            val holes = centres(n)
            val d = 24.0 / sqrt(n.toDouble())
            val sr = bench(warm = 1, runs = 10) {
                var part = Brep.extrudeRect(60, 60, 8, feature = "plate")
                holes.forEachIndexed { i, (x, y) ->
                    part = part - Brep.extrudeCircle(d, 10, cx = x, cy = y, z = -1, feature = "h$i")
                }
                part.close()
            }
            val design = solidCraft("holes$n") {
                extrude(sketch { rectangle(-30.0, -30.0, 30.0, 30.0) }, "8")
                holes.forEach { (x, y) ->
                    extrude(sketch { circle(x, y, d / 2) }, "20", SolidCraftOperation.CUT, symmetric = true)
                }
            }
            val sc = bench(warm = 1, runs = 10) { design.open().close() }
            val mf = bench(warm = 1, runs = 10) {
                Solid.scope {
                    var m = Solid.cube(60.0, 60.0, 8.0, center = true)
                    holes.forEach { (x, y) ->
                        m = m - Solid.cylinder(10.0, d / 2, segments = 128, center = true).translated(x, y, 0.0)
                    }
                    m.volume
                }
            }
            curves.getOrPut("springrep") { mutableListOf() }.add(sr.first)
            curves.getOrPut("SolidCraft") { mutableListOf() }.add(sc.first)
            curves.getOrPut("Manifold, 128 seg") { mutableListOf() }.add(mf.first)
            scale.add(
                "| $n | ${sr.first.f1} | ${sr.second.f1} | ${sc.first.f1} | ${sc.second.f1} | ${mf.first.f2} | ${mf.second.f2} |",
            )
        }
    }
    val head =
        "GraalWasm runtime: ${Springrep.runtime} · load average ${load.f2} on " +
            "${Runtime.getRuntime().availableProcessors()} cores · warm = median / min of 10 runs after 2 discarded"
    val table =
        "| operation | kernel | cold ms | median ms | min ms |\n| --- | --- | --- | --- | --- |\n" +
            rows.joinToString("\n")
    val scaling =
        "| N holes | springrep median | min | SolidCraft median | min | Manifold median | min |\n" +
            "| --- | --- | --- | --- | --- | --- | --- |\n" +
            scale.joinToString("\n")

    val chart = Chart(title = "plate with N holes, cut one at a time", xLabel = "N holes", yLabel = "median ms")
    curves.forEach { (name, ys) -> chart.line(name, ns, ys).points(name, ns, ys) }
    showChart(chart, channel = "scaling")
    markdown("$head\n\n$table\n\n$scaling", width = 1000)
}
```

In the capture above, GraalWasm runs on GraalVM CE, so it compiles the kernel rather than
interpreting it. The machine was loaded, with a load average of 22.9 on 10 cores. The two exact
kernels are close on single operations, and each wins different ones. springrep's first call took
177 ms, most of it the WebAssembly instance starting. After that a box takes 4.9 ms and a
difference 23 ms, against SolidCraft's 3.4 and 16. springrep's fillet of one edge takes 15 ms
against SolidCraft's 60. SolidCraft meshes and writes STEP far faster: 6.0 ms against 228 for a
0.01 mm mesh, and 0.6 ms against 11 for STEP. As the number of holes grows, springrep pulls ahead.
At 64 holes it takes 1.4 s against SolidCraft's 5.3 s, because SolidCraft evaluates the whole
design each time it opens. Manifold is fastest at 0.57 s, because it cuts polygons rather than
exact surfaces. An earlier run at load 52 put the same three at 4.3, 14.6 and 3.4 s. The absolute times depend on the machine's load. Look at the relative speeds.

## Where to go next

* [SolidCraft](solidcraft.md), the other exact kernel, compared [above](#springrep-and-solidcraft): a parametric CAD kernel with a feature tree, as an optional native bridge.
* [Manifold](manifold.md) for fast mesh booleans on triangle solids.
* [Rhino files](rhino_files.md) to read exact geometry someone else made.
