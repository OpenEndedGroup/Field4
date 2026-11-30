# Folding Hinged Cubes

The magic photo cube is eight small cubes joined along their edges by hinges. Unfold it in the
right order and it closes up again as a cube showing faces that were hidden inside it. Field
models toys like this as rigid cells on ideal hinges: you say which group of cells turns about
which hinge, by how much, and in what order, and Field moves every cell, keeps track of where
each hinge has got to, and tells you whether two folded results are the same object.

The model follows Ergun Akleman's paper
[Representing and Animating Piano-Hinged Solids as Non-Manifold Cell Complexes: The Magic Photo Cube](https://arxiv.org/abs/2611.33505)
(arXiv:2611.33505, CC BY 4.0), which describes the cube, its two three-stage folding sequences,
and the test that shows they end in the same labelled cube. The same model turns a kaleidocycle,
a ring of six tetrahedra, at the end of the page.

## Two ways to fold the photo cube

The eight cells are named by the bit string `xyz` of their place in the starting block, with `y`
up as in the paper's figures, so cell `011` starts at the left, top, front. They are joined in a
ring by two red hinges along the top, between the front and back layers; two green ones down the
front and back, between the left and right halves; and four blue ones along both sides, between
the bottom and top layers. `MagicPhotoCube` builds the cells and both routes from the paper, with
its angles: red −90°, green −180°, blue −180°; and blue −180°, red −90°, green +90°.

An angle is how far each group turns about its own hinge. In the red stages, and in the last
stage of the second route, both groups move, a quarter turn each in opposite senses, so they
close or open like the two leaves of a book and end half a turn apart.

This box draws each route at its start and after each of its three stages, in one contact sheet:

```diffstatic_runner {data-lang=kotlin screenshot="assets/hinged_cubes/stages.png" alt="Two rows of four three.js panels. Top row, red then green then blue: a 2 by 2 by 2 cube of tinted cells, a flat 4 by 2 slab, an upright 4 by 2 wall, and a cube with different cells on its faces. Bottom row, blue then red then green: the same starting cube, a flat 4 by 2 slab, the slab again with its cells turned over in place, and a cube" wait="6.0" capture="box" open-outputs="true" padding="20" name="hinged-cubes-stages" embed=true}
import afield.geometry.kinematics.*

val cube = MagicPhotoCube.cells()
val routes =
    ["red, green, blue" to MagicPhotoCube.redGreenBlue(cube), "blue, red, green" to MagicPhotoCube.blueRedGreen(cube)]
val block = boxMesh(0.96, 0.96, 0.96)

// A contact sheet: each route at its start and after each stage, one panel per state.
three(name = "photo-cube-stages", width = 980, height = 520) {
    columns(4)
    var panel = 0
    for ((label, route) in routes) for (k in 0..3) {
        val state = route.after(k)
        for (cell in cube.cells) {
            val tint = ThreeSurfaceMaterial(
                color = floatArrayOf(
                    0.35f + 0.6f * (cell.index shr 2),
                    0.35f + 0.6f * ((cell.index shr 1) and 1),
                    0.35f + 0.6f * (cell.index and 1),
                ),
            )
            mesh(
                block,
                id = "${cell.name}-$panel",
                wireframe = false,
                material = tint,
                panel = panel,
                transform = state.cellTransform(cell.index),
            )
        }
        val title = if (k == 0) "$label: start" else "after ${route.stages[k - 1].name}"
        // Frame each panel on its own state, which sits in a different place after every stage.
        val corners = cube.cells.flatMap { c -> CubeFace.entries.flatMap { f -> state.faceCorners(c.index, f) } }
        val bounds = ThreeBounds(
            floatArrayOf(
                corners.minOf { it.x }.toFloat(),
                corners.minOf { it.y }.toFloat(),
                corners.minOf { it.z }.toFloat(),
            ),
            floatArrayOf(
                corners.maxOf { it.x }.toFloat(),
                corners.maxOf { it.y }.toFloat(),
                corners.maxOf { it.z }.toFloat(),
            ),
        )
        val shape = if (state.isCube()) "a cube" else if (state.isCompact()) "a solid block" else "open"
        panel(
            title = title,
            caption = shape,
            bounds = bounds,
            fitBounds = true,
            camera = ThreeCameraSpec(35.0, 25.0, 3.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        panel++
    }
}

val match = routes[0].second.end.rigidMatch(routes[1].second.end)
println("the two folded cubes match: $match")
```

Each stage turns some cells through half a turn, so between stages the ring lies as a tower or a
slab: solid blocks, but not cubes. `isCompact()` says a configuration packs its bounding box with
no gaps; `isCube()` says, in addition, that the box is a cube.

## The same cube, placed differently

The two routes finish in different places, with different faces towards you. The last line of the
box above asks whether they are nonetheless the same object:

```diffstatic {data-lang=text}
the two folded cubes match: RigidMatch(rotation [[0.0, 1.0, 0.0], [-1.0, 0.0, 0.0], [0.0, 0.0, 1.0]], 90°, frame error 0.0e+00, centre error 0.0e+00)
```

`rigidMatch` looks for one rotation and one translation that take every cell of one configuration
onto the cell with the same name in the other, frame and all. It finds a quarter turn, −90° about
the vertical axis, which is the rotation the paper reports, so the two folded cubes are one
labelled object in two places: the first route closes above where the cube started, the second
below it. A mirror image, or the same shape with two
cells swapped, has no match and gives `null`.

The faces agree too. `exteriorFaces()` lists the cell faces on the outside, as `CellFace(cell,
face)`, and both folded cubes show the same 24. None of them was on the outside of the starting
cube: every face hidden at the start is a picture tile at the end, which is what the toy is for.

## Fold it yourself

This box puts a slider on each stage and one to choose the route. Each cell is drawn with its own
tint, and each hinge as a line in its family's colour, wherever the folds have carried it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/hinged_cubes/fold.png" alt="Field sliders for route and three stages above a three.js view: the first stage made and the second half made: four cubes lie in a row and the other four are half way through turning over on a green hinge" wait="6.0" capture="box" open-outputs="true" padding="20" name="hinged-cubes-fold" embed=true}
import afield.geometry.kinematics.*

val cube = MagicPhotoCube.cells()
val routes = [MagicPhotoCube.redGreenBlue(cube), MagicPhotoCube.blueRedGreen(cube)]
var route = 0
// How far each stage of the chosen route is made, 0 to 1.
val made = doubleArrayOf(1.0, 0.5, 0.0)

// One polished metal cube per cell, each tinted so a reader can follow it through the folds.
val block = boxMesh(0.96, 0.96, 0.96)
val tints = [
    [0.95f, 0.64f, 0.54f],
    [0.95f, 0.78f, 0.34f],
    [0.56f, 0.57f, 0.58f],
    [0.91f, 0.92f, 0.92f],
    [0.95f, 0.93f, 0.88f],
    [0.72f, 0.45f, 0.20f],
    [0.62f, 0.75f, 0.85f],
    [0.80f, 0.50f, 0.62f],
]
val hingeColours =
    mapOf("red" to vec(1.0, 0.25, 0.2, 1.0), "green" to vec(0.3, 0.9, 0.35, 1.0), "blue" to vec(0.3, 0.55, 1.0, 1.0))

fun draw() {
    val now = routes[route].at(made)
    three(name = "photo-cube-fold", width = 760, height = 460) {
        for (cell in cube.cells) {
            val metal =
                ThreeSurfaceMaterial(color = tints[cell.index].toFloatArray(), roughness = 0.35f, metalness = 0.3f)
            mesh(block, id = cell.name, wireframe = false, material = metal, transform = now.cellTransform(cell.index))
        }
        // Hinges drawn where they are now, in their family's colour.
        lines(
            cube.hinges.map { h ->
                val (a, b) = now.hingeLine(h.index)
                fline {
                    moveTo(a.x, a.y, a.z)
                    lineTo(b.x, b.y, b.z)
                    color = hingeColours.getValue(h.family)
                    thickness = 4.0
                }
            },
        )
        // Frame the space the fold sweeps, so the view holds still while the sliders move.
        val swept = ThreeBounds(floatArrayOf(-3f, -3.5f, -3f), floatArrayOf(3f, 3.5f, 3f))
        panel(
            bounds = swept,
            fitBounds = true,
            camera = ThreeCameraSpec(35.0, 25.0, 2.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        studio()
    }
}

controlGroup("Photo cube") {
    slider(
        "route: 0 red-green-blue, 1 blue-red-green",
        min = 0.0,
        max = 1.0,
        step = 1.0,
        initialValue = route.toDouble(),
    ) {
        route = it.toInt()
        draw()
    }
    for (k in 0..2) slider("stage ${k + 1}", min = 0.0, max = 1.0, initialValue = made[k]) {
        made[k] = it
        draw()
    }
}
draw()
println("route ${route}: ${routes[route].stages.map { it.name }}, compact = ${routes[route].at(made).isCompact()}")
```

`route.at(made)` folds stage one by `made[0]` of its angle, then stage two by `made[1]` about its
hinges wherever stage one has left them, and so on. `route.at(1.5)` does the same with one number:
stage one made, stage two half made. The same box, with the path-traced render below, is the
[hinged_photo_cube](agent_transcripts.md#hinged_photo_cube) starting point.

## Describing your own hinged cells

A `HingedCells` holds the parts that do not change. `cube(name, centre, size)` adds a cell, and
`hinge(a, b, from, to, family)` joins two cells along a segment of an edge they share; Field
refuses a segment that is not on the surface of both. A `Fold(group, hinge, degrees)` turns the
cells of `group` about `hinge`, right-handed about its `from → to` direction. A `FoldStage` makes
several folds together, each about its hinge as the ones before it have left it, so a stage can
swing two independent wings or a chain of cells in which one fold rides on another. A
`FoldSequence` plays stages in order.

Every fold is a [`RigidMotion.rotation`](swept_clearance.md#describing-a-motion) about the hinge
line where it lies now: the line is carried by the cell on the hinge's far side from the group.
Nothing stops a sequence from tearing a hinge or pushing one cube through another, so
`FoldSequence.problems()` samples each stage and reports both. Both photo-cube routes report none.

Here a sequence for the photo cube is written out by hand, and checked:

```diffstatic {data-lang=kotlin}
import afield.geometry.kinematics.*

val cube = MagicPhotoCube.cells()
val front = cube.group("011", "001", "101", "111")
val back = cube.group("110", "100", "000", "010")
val rightHalf = cube.group("101", "111", "100", "110")
val route = FoldSequence(
    cube.rest(),
    [
        FoldStage("red", [Fold(front, 5, -90.0), Fold(back, 5, 90.0)]),
        FoldStage("green", [Fold(rightHalf, 7, -180.0)]),
        FoldStage("blue", [Fold(cube.group("100", "000"), 6, -180.0), Fold(cube.group("101", "001"), 2, -180.0)]),
    ],
)
println(route.problems()) // [] — no hinge opens, no cube passes through another
println(route.end.isCube()) // true
println(route.end.sides().getValue("+y")) // the four cell faces that make the top picture
```

This is route A as `MagicPhotoCube.redGreenBlue` builds it. The paper gives its angles and most
of its groups in the text, and its hinges only in a figure of the starting cube; the hinge
positions here are read from that figure. Where the text leaves a group out (which half turns in
route A's green stage, which cells fold in route B's blue stage) it is read from the paper's
figures of each stage, and the test `HingedCellsTest` checks the result against the paper: no
hinge opens and no cube passes through another, both routes close into cubes, above and below the
start, and they match by the paper's quarter turn.

## Path traced in metal

Field's [path tracer](path_tracing.md) renders the fold in polished metals, with reflections of
the checkerboard and of the neighbouring cubes in every face. The scene is built from
`faceCorners`, four corners per cell face, at the start, half way through the green stage, and
folded:

```diffstatic_runner {data-lang=kotlin screenshot="assets/hinged_cubes/path_traced.png" capture="native-window" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="photo cube trace converged" embed=true hidden=true timeout="300" name="hinged-cubes-path-traced" max-width=1600 alt="Three photo cubes path traced in copper, gold, iron, silver, aluminium, bronze and two lacquers on a checkerboard under a Venice sunset: closed, half way through a fold with one tower swung open, and folded shut showing other cells. The checkerboard is reflected in the metal faces" macro-file="../../dev_docs/agents/transcripts/hinged_photo_cube.yaml" capture-box="photo_cube_trace"}
// Built and launched from dev_docs/agents/transcripts/hinged_photo_cube.yaml.
```

The box runs beneath a renderer box, as in the [path tracing](path_tracing.md) examples:

```diffstatic {data-lang=kotlin}
import afield.geometry.kinematics.*
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val cube = MagicPhotoCube.cells()
val route = MagicPhotoCube.redGreenBlue(cube)
val scene = PathTraceScene()

// Polished metals, one per cell, over a checkerboard their reflections can show; colours are linear RGB.
val dark = scene.material(PathTraceMaterial.diffuse(0.06f, 0.06f, 0.07f))
val light = scene.material(PathTraceMaterial.diffuse(0.45f, 0.45f, 0.45f))
val metals = [
    PathTraceMaterial.metal(0.95f, 0.64f, 0.54f, 0.12f), // copper
    PathTraceMaterial.metal(1.0f, 0.78f, 0.34f, 0.10f), // gold
    PathTraceMaterial.metal(0.56f, 0.57f, 0.58f, 0.20f), // iron
    PathTraceMaterial.metal(0.97f, 0.96f, 0.91f, 0.05f), // silver
    PathTraceMaterial.metal(0.91f, 0.92f, 0.92f, 0.30f), // aluminium
    PathTraceMaterial.metal(0.80f, 0.45f, 0.20f, 0.15f), // bronze
    PathTraceMaterial.plastic(0.05f, 0.18f, 0.55f, 0.08f), // blue lacquer
    PathTraceMaterial.plastic(0.60f, 0.04f, 0.05f, 0.08f), // red lacquer
].map { scene.material(it) }
for (z in -12..6) for (x in -10..10) {
    val (x0, z0) = x.toFloat() to z.toFloat()
    scene.quad(
        Vector3f(x0, 0f, z0),
        Vector3f(x0, 0f, z0 + 1),
        Vector3f(x0 + 1, 0f, z0 + 1),
        Vector3f(x0 + 1, 0f, z0),
        if ((x + z) and 1 == 0) dark else light,
    )
}

// The fold at its start, half-way through the green stage, and folded; both the model and the tracer are y-up.
for ((slot, progress) in [0.0, 1.5, 3.0].withIndex()) {
    val shape = route.at(progress)
    val lowest = cube.cells.minOf { c -> CubeFace.entries.minOf { f -> shape.faceCorners(c.index, f).minOf { it.y } } }
    val shift = (slot - 1) * 4.2f
    fun place(p: Vector3d) = Vector3f(p.x.toFloat() + shift, (p.y - lowest).toFloat(), p.z.toFloat())
    for (c in cube.cells) for (face in CubeFace.entries) {
        val (a, b, cc, d) = shape.faceCorners(c.index, face).map { place(it) }
        scene.quad(a, b, cc, d, metals[c.index])
    }
}

val camera = Camera(renderer).also {
    it.at.set(2.0f, 4.4f, 12.5f)
    it.target.set(0f, 1.0f, 0f)
    it.p.fov = 0.62
}
val environment = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
val tracer = PathTracingRenderer(renderer, scene, environment, width = 1280, height = 786, camera = camera).install()
tracer.samplesPerFrame = 4
tracer.maxBounces = 8
tracer.indirectClamp = 10f
tracer.blitToScreen()
frames {
    while (tracer.samples < 768) {
        frame()
    }
    tracer.paused = true
    println("photo cube trace converged: ${tracer.samples} samples")
}
```

Environment: Venice Sunset by Greg Zaal / Poly Haven (CC0), from the
[Fabricate demo assets](assets/fabricate_demo/ATTRIBUTION.md).

## A kaleidocycle: cells that are not cubes

Cells need not be cubes. `polyhedron(name, vertices, faces)` adds any convex solid, with each face
listed counter-clockwise seen from outside, and hinges, folds, overlaps and `rigidMatch` work the
same way. `Kaleidocycle` uses it for the folding toy of six tetrahedra joined in a ring, which
turns over and over through its own centre.

Each tetrahedron is hinged to its neighbours along two opposite edges. A ring of six such hinges
can only move in step: going round, the joint angles alternate `θ, φ, θ, φ, θ, φ`, and the ring
stays closed exactly when two neighbouring links together make a third of a turn. That leaves one
free parameter, `turn`, which runs once round the cycle from 0° to 360°. Field places five of the
tetrahedra by rotations about their hinges and leaves the sixth hinge, from the last tetrahedron
back to the first, unused; its gap says whether the loop has stayed closed.

This box draws six moments of a turn, with that gap under each:

```diffstatic_runner {data-lang=kotlin screenshot="assets/hinged_cubes/kaleidocycle_turns.png" alt="Six three.js panels of a ring of six coloured tetrahedra at turns of 0 to 150 degrees, each seen from above and to one side: the ring opens a hole at its centre, closes it and turns over. Under each, the closing hinge gap is below 1e-15" wait="6.0" capture="box" open-outputs="true" padding="20" name="hinged-cubes-kaleidocycle-turns" embed=true}
import afield.geometry.kinematics.*

val ring = Kaleidocycle()
val tints = [
    [0.9f, 0.45f, 0.3f],
    [0.95f, 0.8f, 0.35f],
    [0.4f, 0.75f, 0.45f],
    [0.35f, 0.65f, 0.9f],
    [0.6f, 0.45f, 0.85f],
    [0.9f, 0.5f, 0.7f],
]

// Each tetrahedron as its own flat-shaded mesh, one triangle per face.
fun tetrahedron(shape: Configuration, i: Int): TriMesh {
    val faces = shape.facePolygons(i)
    val positions = faces.flatMap { f -> f.flatMap { p -> [p.x.toFloat(), p.y.toFloat(), p.z.toFloat()] } }
    return TriMesh(positions.toFloatArray(), IntArray(positions.size / 3) { it })
}

// Six moments of one turn of the ring, each checked for a closed loop.
three(name = "kaleidocycle-turns", width = 980, height = 520) {
    columns(3)
    val turns = [0.0, 30.0, 60.0, 90.0, 120.0, 150.0]
    for ((panel, turn) in turns.withIndex()) {
        val shape = ring.at(turn)
        for (i in 0 until 6) {
            mesh(
                tetrahedron(shape, i),
                id = "t$i-$panel",
                wireframe = false,
                flatShading = true,
                panel = panel,
                material = ThreeSurfaceMaterial(color = tints[i].toFloatArray()),
            )
        }
        val gap = "%.1e".format(shape.maxHingeGap())
        panel(
            title = "turn ${turn.toInt()}°",
            caption = "closing hinge gap $gap",
            bounds = ThreeBounds(floatArrayOf(-1.6f, -1.6f, -1.6f), floatArrayOf(1.6f, 1.6f, 1.6f)),
            fitBounds = true,
            camera = ThreeCameraSpec(30.0, 55.0, 1.6, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
    }
}
println("largest closing gap over a full turn: ${(0 until 360).maxOf { ring.at(it.toDouble()).maxHingeGap() }}")
```

Regular tetrahedra are too fat for six to turn through the centre: `Kaleidocycle(1.0, sqrt(2.0))`
stays closed, but `overlaps()` reports its tetrahedra passing through one another. The default
makes the hinge edges as long as they are apart, and turns all the way round.

The same ring with a slider:

```diffstatic_runner {data-lang=kotlin screenshot="assets/hinged_cubes/kaleidocycle.png" alt="A turn slider at 40 degrees above a three.js view of six coloured tetrahedra joined edge to edge in a ring around a diamond-shaped hole" wait="6.0" capture="box" open-outputs="true" padding="20" name="hinged-cubes-kaleidocycle" embed=true}
import afield.geometry.kinematics.*

val ring = Kaleidocycle()
var turn = 40.0
val tints = [
    [0.9f, 0.45f, 0.3f],
    [0.95f, 0.8f, 0.35f],
    [0.4f, 0.75f, 0.45f],
    [0.35f, 0.65f, 0.9f],
    [0.6f, 0.45f, 0.85f],
    [0.9f, 0.5f, 0.7f],
]

fun draw() {
    val shape = ring.at(turn)
    three(name = "kaleidocycle", width = 760, height = 460) {
        for (i in 0 until 6) {
            val positions =
                shape.facePolygons(i).flatMap { f -> f.flatMap { p -> [p.x.toFloat(), p.y.toFloat(), p.z.toFloat()] } }
            mesh(
                TriMesh(positions.toFloatArray(), IntArray(positions.size / 3) { it }),
                id = "t$i",
                wireframe = false,
                flatShading = true,
                material = ThreeSurfaceMaterial(color = tints[i].toFloatArray(), roughness = 0.3f, metalness = 0.5f),
            )
        }
        panel(
            bounds = ThreeBounds(floatArrayOf(-1.6f, -1.6f, -1.6f), floatArrayOf(1.6f, 1.6f, 1.6f)),
            fitBounds = true,
            camera = ThreeCameraSpec(30.0, 28.0, 2.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        studio()
    }
}

// One parameter drives the whole closed ring.
controlGroup("Kaleidocycle") {
    slider("turn (degrees)", min = 0.0, max = 360.0, step = 1.0, initialValue = turn) {
        turn = it
        draw()
    }
}
draw()
println(
    "turn $turn°: joint angles ${ring.jointAngles(turn).map { Math.toDegrees(it).toInt() }}, closing gap ${ring.at(turn).maxHingeGap()}",
)
```

## How this relates to elastic hinges

[`HingedPlates`](chain_kirigami_solid.md) also joins rigid pieces with hinges, but its hinges are elastic:
they twist and stretch under load, and it relaxes a cut sheet to where it settles. `HingedCells`
has ideal hinges and prescribed folds, and answers where a sequence of folds takes the cells and
whether two results are the same object.

## Where to go next

* [Moving Parts and Clearance](swept_clearance.md) for `RigidMotion`, and for measuring how close
  a moving part comes to its neighbours.
* [Progressive path tracing](path_tracing.md) for materials, environments and the tracer's
  settings.
* [Three.js scenes](three_output.md) for the viewer, its panels and its own browser path tracer.
* The paper, [arXiv:2611.33505](https://arxiv.org/abs/2611.33505), for cell complexes,
  connectivity graphs and the photo cube's picture tiles.
