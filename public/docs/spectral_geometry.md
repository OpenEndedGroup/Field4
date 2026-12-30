# Spectral Geometry

<!-- capture-sources: src/jvmMain/kotlin/afield/geometry/spectral/ public/docs/assets/spectral_geometry/bun_zipper.ply src/jvmMain/kotlin/afield/geometry/kinematics/ templates/spectral-geometry/ -->

Build shapes from oscillations, fit surfaces with plane waves, and take a mesh apart into its
lowest modes. Open **spectral-geometry** from [**Templates**](templates.md#insert-a-template) on the Field welcome screen, then
launch **Ellipse chain**, **Plane-wave instrument**, **Discover plane waves**,
**Manifold harmonics**, **Growing shell**, **Brain coral**, **Curvature growth**, or **Whole Bunny** with
++alt+arrow-up++ (Option for Alt on macOS).
Change a coefficient and watch what it does to the geometry.

| Box | What to try |
| --- | --- |
| Ellipse chain | Compare the 3:2 clock ratio with √2 on the same torus. Set an oscillator's rate to zero to freeze that link, or zero its gain to remove it. Select the third preset to see the trail accumulate through a volume. |
| Plane-wave instrument | Pick the Schwarz or gyroid field, then rotate one wavevector, change its wavelength, or solo it. **Animate lobes through their saddle** moves the level through a split and a merge while particles follow the surface. |
| Discover plane waves | Compare Cartesian FFT, fixed shells, and adaptive discovery with the same wave budget and held-out sample set. Edit `shape` to try a sphere or a mesh with concavities. |
| Manifold harmonics | Bring back position modes one eigenspace at a time. Increase **Heat time** to smooth the embedding. Switch the standing wave to move the zero contour and the particle flow. |
| [Growing shell](#growing-a-shell-from-its-rest-metric) | Increase **Rest stretch** to buckle a confined surface. Use **Growth stage** to inspect the folds as they form. |
| [Brain coral](#brain-coral) | Grow deep walls around a maze. Compare zero and positive **Curvature bias**, then adjust **Growth depth**. |
| [Curvature growth](#curvature-growth) | Grow a coral lip forward with **Tip feeding** and **Curvature response**. Lower **Target edge length** and show the triangulation to see refinement. |
| [Whole Bunny](#the-whole-bunny) | Move **Area step** to 0 and the ears vanish. Move it to the other end and look for ridges along them. Drop **Degree** to watch the shape simplify. |

## Ellipses and clocks

An `EpicycleGeometry` maps periodic phases into 3D. Each `EllipseHarmonic` stores two
vectors and an integer lattice mode. A separate `PhaseClock` supplies angles in radians.
The endpoint is the sum of all links. `partialSums` gives their intermediate endpoints.

```diffstatic {data-lang=kotlin}
import afield.geometry.spectral.EpicycleGeometry
import afield.geometry.spectral.PhaseClock

val geometry = EpicycleGeometry.torus(major = 1.15, minor = 0.38)
val clock = PhaseClock(doubleArrayOf(1.0, sqrt(2.0)))
val phase = clock.phase(2.3)
three {
    mesh(geometry.sampleSurface().withVertexNormals(), opacity = 0.23, wireframe = false)
    lines(geometry.orbits(phase) + geometry.chain(phase))
}
```

`EpicycleGeometry.fit` takes a regularly sampled periodic function. Pass power-of-two sample
counts and a lambda from phase to position. The first axis varies fastest. The fit keeps one
mode per conjugate pair and handles the DC and Nyquist terms separately. The two-phase
`sampleSurface` closes both seams in its triangle indices. The [drawing machine comparisons](#more-drawing-machines)
show what changes when you change the links or how they carry rotation.

### Fit an epicycle to an FLine

For a single closed contour, use an `FLine` cursor to turn phase into distance around the
path. Equal phase steps give equal distances along the source curve. The gray line is the
original, and the white line is the fit. Try changing `maxDegree` from 5 to 20 to recover
more of the sharp corners.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/fline-epicycle-fit.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" padding="10" embed=true name="fline-epicycle-fit" alt="A closed gray FLine overlaid with a white five-harmonic fit that rounds the sharp corners."}
:::static
import afield.geometry.spectral.EpicycleGeometry
import afield.geometry.spectral.PhaseClock

val outline = fline {
    moveTo(28, 140)
    cubicTo(88, 24, 195, 23, 300, 69)
    lineTo(386, 82)
    cubicTo(338, 132, 326, 189, 235, 191)
    cubicTo(167, 193, 131, 148, 114, 115)
    close()
    color = vec(0.48, 0.48, 0.48, 1.0)
    thickness = 4.0
}

val cursor = outline.cursor()
val perimeter = cursor.lengthD()
val turn = 2 * PI
val machine =
    EpicycleGeometry.fit(intArrayOf(256), maxDegree = 5.0) { phase ->
        cursor.setD((perimeter * phase[0] / turn).toFloat()).position()
    }

val clock = PhaseClock(doubleArrayOf(1.0))
val points = machine.trace(clock, start = 0.0, step = turn / 384, count = 384)
val fitted = polylineFrom(points, closed = true).apply {
    color = vec(1, 1, 1, 1)
    thickness = 1.7
}
lines(outline, fitted, w = 640.0, h = 274.0, fitToSize = true)
```

Here every arm turns at its own steady speed. [Machines that draw](explainer_machines.md) uses bars and pivots
turned by a single crank, and searches for the ones that draw a given curve.

Astronomers used wheels on wheels for two thousand years. [Where is Mars?](explainer_mars.md#a-wheel-on-a-wheel) turns
Ptolemy's machine beside the real sky and measures how far it misses.

### A torus drawing machine

Follow the links from the fixed hub to the bright tip. The first arm describes a circle. The
second slides along a straight guide, the degenerate ellipse in the chain. Two smaller circular
arms finish the chain. Each guide is centred on the joint that carries it, and the four joint
positions are the successive partial sums. The right-hand view keeps the tip's path as the two
clocks carry it around the torus.

```diffstatic_runner {data-lang=kotlin video="assets/spectral_geometry/torus-drawing-machine.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" restart-target="false" wait="0.8" duration="16" fps="24" timeout="300" padding="10" embed=true name="torus-drawing-machine" alt="A four-link drawing machine with luminous joints and circular guides on the left. Its bright tip travels around a torus. The right view builds up the actual tip path until it wraps around the torus many times."}
:::static
import afield.geometry.spectral.EpicycleGeometry
import afield.geometry.spectral.PhaseClock

val machine = EpicycleGeometry.torus(major = 1.12, minor = 0.44)
val clock = PhaseClock(doubleArrayOf(1.0, sqrt(2.0)), initialPhase = doubleArrayOf(0.62, 1.05))
val speed = 4.8
val sweepSeconds = 16.0
val sampleStep = 0.024
val track = machine.trace(
    clock,
    start = 0.0,
    step = sampleStep,
    count = (sweepSeconds * speed / sampleStep).toInt() + 1,
)

:::fold view, joints, and clock
val camera = ThreeCameraSpec(
    yawDegrees = 32.0,
    pitchDegrees = 35.0,
    padding = 1.0,
    upAxis = ThreeUpAxis.Z,
)
val min = vec(-1.58, -1.58, -0.51)
val max = vec(1.58, 1.58, 0.51)
val bearing = icosphereMesh(subdivisions = 1, radius = 0.048)
val tip = icosphereMesh(subdivisions = 1, radius = 0.077)
val steel = ThreeSurfaceMaterial(color = floatArrayOf(0.68f, 0.68f, 0.68f))
val bearingMaterial = ThreeSurfaceMaterial(color = floatArrayOf(0.88f, 0.88f, 0.88f))
val started = AnimationClock.nowSeconds()
var opened = false

:::endfold

animate {
    // The live view holds the first pose while the viewer opens. Recording uses the frame clock.
    val now = AnimationClock.nowSeconds()
    val elapsed = if (AnimationClock.isFrameIndexed()) now else now - started - 2.0
    val seconds = elapsed.coerceIn(0.0, sweepSeconds)
    val time = seconds * speed
    val phase = clock.phase(time)
    val joints = machine.partialSums(phase)
    val last = (time / sampleStep).toInt().coerceIn(0, track.lastIndex)
    val recent = track.subList((last - 155).coerceAtLeast(0), last + 1) + joints.last()
    val guides = machine.orbits(phase, segments = 64).onEach {
        it.color = vec(0.76, 0.76, 0.76, 0.66)
    }
    val tail = polylineFrom(recent).apply { color = vec(1, 1, 1, 0.9) }
    val history = polylineFrom(track.subList(0, last + 1) + joints.last()).apply {
        color = vec(0.88, 0.88, 0.88, 0.76)
    }

    three(name = "drawing-machine", width = 940, height = 486) {
        background("#080808")
        helpers(false)
        columns(2)
        panel(title = "Four linked oscillators", camera = camera)
        fitTo(min, max, panel = 0)
        lines(guides, id = "moving-orbits")
        for (i in 0 until joints.lastIndex) {
            val start = joints[i]
            val end = joints[i + 1]
            if (start.distance(end) > 1e-6) {
                val rod = tubeMesh([start, end], radius = 0.021, sides = 10)
                mesh(rod, wireframe = false, material = steel, id = "rod-$i")
            }
        }
        for ((i, joint) in joints.withIndex()) {
            val isTip = i == joints.lastIndex
            mesh(
                if (isTip) tip else bearing,
                wireframe = false,
                material = bearingMaterial,
                unlit = isTip,
                id = "joint-$i",
                transform = translation(joint.x.toDouble(), joint.y.toDouble(), joint.z.toDouble()),
            )
        }
        lines([tail], id = "trailing-tip")
        panel(title = "Accumulated tip path", camera = camera)
        fitTo(min, max, panel = 1)
        lines([history], id = "accumulation")
        val pen = joints.last()
        mesh(
            tip,
            wireframe = false,
            unlit = true,
            material = bearingMaterial,
            id = "pen",
            transform = translation(pen.x.toDouble(), pen.y.toDouble(), pen.z.toDouble()),
        )
    }
    if (!opened) {
        displayOpen("main")
        opened = true
    }
}
```

## Bounded fields from plane waves

A `PlaneWaveField` stores a DC value and sine and cosine coefficients on freely oriented
wavevectors. The zero level is one surface you can extract. The field has analytical `gradient`,
`hessian`, and `laplacian` methods. Use `projectToSurface` for local, damped projection,
or `extractSurface` for a bounded marching-cubes mesh. The former can fail at critical points.
The field value is generally unsuitable as a sphere-tracing distance. `lipschitzBound` gives a
conservative bound on the gradient magnitude.

`fitCartesian` takes a regular grid and keeps the strongest conjugate pairs. Pad a
closed mesh inside the FFT cell and truncate the signed distance so the cell faces agree.
`fitDirectional` uses weighted QR ridge regression on a fixed wavevector dictionary.
`discoverPlaneWaves` adds waves by residual correlation and refits all the coefficients.
With `refinementRadius` set, it also moves the selected wavevectors using variable projection.
Every nonlinear evaluation solves the linear coefficient problem again. The callback receives
the fitted field after each addition. Use `runInterruptible(Dispatchers.Default)` in a
background box job for larger fits.

A fitted representation rotates by transforming its wavevectors. A finite dictionary still has
directional sampling error. `PlaneWaveField.random` draws directions uniformly on the sphere and
normalizes the sum of the phase-averaged wave energies to the requested variance. Supply a constant
radial frequency to get a single shell, or a radial sampler and energy weights for a broadband field.
The resulting distribution is isotropic. A particular draw has finitely many directions.

## Manifold harmonics

`CotangentLaplacian(mesh).basis(count)` computes the lowest modes of a welded triangle
mesh. Its stiffness and mass are the mesh module's shared `cotangentLaplacianMatrix()` and
`barycentricVertexAreas()`, the same operator smoothing and geodesics use. Open boundaries have
natural Neumann conditions. Disconnected components each
contribute a constant mode. Degenerate faces, isolated vertices, and non-manifold inputs
raise an error. For large meshes request a partial basis, since both its size and the cost
of reconstruction scale with vertices times modes.

Analyze a vertex-major interleaved signal with `basis.analyze(signal, channels)`, then
`basis.reconstruct(spectrum)`. The position spectrum is `basis.positions()`. When a cutoff
falls inside a repeated eigenvalue, `basis.truncate` keeps the entire cluster. Individual
eigenfunctions in such a cluster can vary with the eigensolver or the triangulation. The
whole eigenspace has a consistent meaning. See [Vallet and Lévy, *Spectral Geometry Processing
with Manifold Harmonics*](https://onlinelibrary.wiley.com/doi/10.1111/j.1467-8659.2008.01122.x).

### Growing a shell from its rest metric

The [**Growing shell**](https://github.com/OpenEndedGroup/Field4/blob/main/templates/spectral-geometry/growing-shell_code_.kt)
box in the spectral-geometry template starts with a slightly lumpy sphere and grows its surface
until it folds, without passing through itself. Select it and launch it
with ++alt+arrow-up++. The shell grows in front of you for 240 cycles, and then **Growth stage**
scrubs back through it. With the box's starting settings it reaches about 2.6 times
the seed's area:

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/growing-shell.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="smoothing" execution="launch" wait="1" timeout="900" padding="10" embed=true hidden=true name="growing-shell" scale="1.5" document="docs-spectral-growing-shell" fresh-document=true source-box="../../templates/spectral-geometry/growing-shell" source-box-properties="code" alt="The Growing shell box after its 240 cycles. Its controls hold sliders for growth stage, rest stretch, curvature bias, Laplacian smoothing, bending and core stiffness, core growth, metric creep, curvature neighborhood, wall spacing and target edge length. Below them, the shell is a pale sphere covered in rounded, crowded folds, captioned with its area against the seed and its triangle count, and under that the smoothing output shows the same shell before and after one smoothing pass."}
// Runs the Growing shell box from templates/spectral-geometry.
```

Every cycle runs five passes in order:

1. **Laplacian smoothing** moves each vertex part of the way toward the average of its neighbors.
2. The box measures cotangent mean curvature on the smoothed surface and averages it over
   **Curvature neighborhood**.
3. Every edge's rest length grows by the same factor in each direction around a vertex. With
   **Curvature bias**, the rest lengths grow faster where the surface bends.
4. The mesh relaxes toward its new rest lengths under a small **Bending stiffness**, held on a
   soft core: every vertex is pulled toward its starting distance from the center with
   **Core stiffness**, and the core swells slowly by **Core growth** over the run. The skin
   outgrows the core, so the extra area has to fold. Parts of the surface that face each other
   closer than **Wall spacing** push apart.
5. Edges that have grown past 1.4 × **Target edge length** split at their midpoints, and edges
   flip toward six neighbors per vertex. The triangles keep their size while the area grows.

**Metric creep** lets each rest length drift toward the edge's current length. A shell that
stores its growth as compression buckles all at once, and a compressed spring network buckles
at the size of one triangle. With a little creep and bending, the folds stay round.
**Wall spacing** sets how wide the folds are: around 0.2 they crowd into fine wrinkles, and
raising it toward 0.5 with a stronger **Rest stretch** gives broad, branching ridges.

Every move is limited by the swept clearance between unconnected vertex–face and edge–edge
features, so the surface never passes through itself. Folds can turn back over their own
channels. The **smoothing** output shows both sides of the smoothing pass for the cycle on
display, with a count of edges that bend more than 45°.

### Brain coral

The [**Brain coral**](https://github.com/OpenEndedGroup/Field4/blob/main/templates/spectral-geometry/brain-coral_code_.kt)
box grows a maze of walls out of a sphere, like the ridges of a brain coral. It grows a fold
pattern and a layer of material over the sphere for 1,800 steps, then builds the walls from them. **Area pressure** amplifies small folds and bending sets their spacing.
Material accumulates where the folds rise. The box measures cotangent mean curvature on the
current 3D mesh, and **Curvature bias** feeds faster growth where that surface bends. Increase
**Growth depth** to let the walls build up around the channels. Scrub **Growth stage** to
follow the accumulation, and enable **Show triangulation** to see the extra faces along the walls.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/brain-coral.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="main" execution="launch" wait="1" timeout="900" padding="10" embed=true hidden=true name="brain-coral" scale="1.5" document="docs-spectral-brain-coral" fresh-document=true source-box="../../templates/spectral-geometry/brain-coral" source-box-properties="code" alt="The Brain coral box with its controls for growth stage, area pressure, curvature bias, growth depth, crest ribs, refinement tolerance, seed and lip spread, and checkboxes for undercut walls and triangulation. Below, a lumpy sphere carries deep, winding walls separated by narrow channels, with overhanging lips along their crests."}
// Runs the Brain coral box from templates/spectral-geometry.
```

The growing material field sets the outline and height of the walls. With **Undercut walls**
enabled, **Lip spread** lets the upper wall grow sideways into the channel. The wall narrows
again at the crest, leaving a lip that can hide part of the channel when viewed from outside.
The simulation samples curvature at the lip and uses it to update the next round of growth.

The box cuts each seed triangle along the wall outline and builds the wall in several depth
bands. Each band stays inside the cone over that seed triangle, and neighbors share their
edge cuts. The wall footprint keeps a gap at every depth, so the overhanging lips stay
embedded and the closed core remains genus zero. Switch off **Undercut walls** to see the
material field directly, with controls for crest ribs and shared edge refinement.

### Curvature growth

The [**Curvature growth**](https://github.com/OpenEndedGroup/Field4/blob/main/templates/spectral-geometry/growth_code_.kt)
box grows a coral head upward one ring at a time. The resulting surface of revolution flares at
the lip as it rises. Each new ring's radius comes from the rings below it: **Tip feeding** adds
material in pulses over the growth, and **Curvature response** widens or narrows the ring depending on how
the profile bends there. Every ring has its own height, so even a lip that curls outward never
meets the wall beneath it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/curvature-growth.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="main" execution="launch" wait="1" timeout="300" padding="10" embed=true hidden=true name="curvature-growth" document="docs-spectral-curvature-growth" fresh-document=true source-box="../../templates/spectral-geometry/growth" source-box-properties="code" alt="The Curvature growth box with sliders for growth stage, height, tip feeding, curvature response, fluting, flute drift and target edge length. Below, a coral head 88 percent grown rises from a narrow rounded base and flares into a wide, fluted lip with six lobes."}
// Runs the Curvature growth box from templates/spectral-geometry.
```

**Fluting** ripples each ring around its circumference, and **Flute drift** turns the ripples as
the head rises. When a ring's edges grow longer than **Target edge length**, the next ring
doubles its number of sides; switch on **Show triangulation** to see where. **Growth stage**
plays the head from its base to its tip.

### Stanford Bunny in manifold harmonics

Start from the scanned mesh, drop unused vertices, and decimate before solving for the lowest
modes. Each panel keeps the same triangles. As more modes come in, the ears separate and the
creases around the head and paws return. The captions report the area-weighted RMS position error
against the decimated source.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/stanford-bunny-harmonics.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="180" padding="10" embed=true name="stanford-bunny-harmonics" alt="Four aligned views of the Stanford Bunny. From left to right, the input and reconstructions with 12, 36, and 96 manifold harmonics show the ears, face, and paws returning as more modes are added."}
:::static
import afield.geometry.spectral.CotangentLaplacian
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val scan = "public/docs/assets/spectral_geometry/bun_zipper.ply"
val modeCounts = [12, 36, 96]
go {
    val (source, reconstructions) = runInterruptible(Dispatchers.Default) {
        val source = meshFromAnyFile(scan).repaired().normalized(2.0).decimate(2400).repaired().withVertexNormals()
        val basis = CotangentLaplacian(source).basis(modeCounts.last())
        val positions = basis.positions()
        val reference = DoubleArray(source.positions.size) { source.positions[it].toDouble() }
        val reconstructions = modeCounts.map { count ->
            val projected = basis.truncate(positions, count)
            basis.reconstructMesh(projected) to basis.reconstructionError(reference, projected)
        }
        source to reconstructions
    }

    three(name = "bunny-harmonics", width = 960, height = 365) {
        background("#080808")
        helpers(false)
        columns(4)
        val camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 10.0, padding = 1.13)
        val bounds = source.bounds()
        panel(title = "Stanford Bunny", caption = "Decimated source", camera = camera)
        fitTo(bounds.min, bounds.max, panel = 0)
        mesh(source, wireframe = false, id = "source")
        for ((i, result) in reconstructions.withIndex()) {
            val (reconstruction, error) = result
            panel(title = "${modeCounts[i]} modes", caption = "RMS ${error.f3}", camera = camera)
            fitTo(bounds.min, bounds.max, panel = i + 1)
            mesh(reconstruction, wireframe = false, id = "reconstruction-$i")
        }
    }
    displayOpen("main")
}
```

Decimation keeps the outline and leaves uneven triangles, which the higher modes notice. Against the
full scan's 34,834 vertices, the first 95 eigenvalues above zero are off by 4.9% rms on this mesh, and
the 95th is 9% low. Add [`.remesh(0.098)`](mesh_examples.md#even-triangles-with-remesh) before
`withVertexNormals()` and that becomes 2.6% rms and 4.5% low, with slightly fewer vertices. Do this when you use the
eigenvalues themselves, for a heat time or a frequency. The lowest 35 modes gain nothing: they are 1.4%
off as they are and 1.8% off remeshed.

Scan and zippered reconstruction courtesy of Greg Turk and Marc Levoy at the Stanford University
Computer Graphics Laboratory. [Stanford 3D Scanning Repository](https://graphics.stanford.edu/data/3Dscanrep/).

## Two abstractions of the Bunny

The two forms share a scan. On the left, one unbroken stroke links targets spread over the mesh.
Each leg follows triangle edges and costs more if it reuses an edge, so the stroke explores the
ears, paws, and back instead of taking the same routes. A single-clock Fourier machine learns the
closed walk. Its smoothed tip path is lofted as a thin tube, with open space where the scan had skin.

On the right, quieten the broadest position modes and amplify the finer ones. Give each coordinate
a different phase delay, then pull thickened patches apart. Change `phaseDrift` and run the box
again to find another frame of the scattering. Fit two continuous plane-wave fields to the
high-band displacement samples on the scattered shells. At each ray hit, StackSL evaluates
the fields in world space. The signed displacement winds a blue-green patina through polished
copper. Its magnitude controls roughness, and a second, finer wave curls through the polished areas.

Both forms are rendered together with Field's [progressive path tracer](path_tracing.md).

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/bunny-abstractions.png" capture="native-window" graphics-context=true execution="launch" native-wait-frames="3" wait-output=true wait-output-kind="all" wait-output-contains="Bunny abstractions converged" trim-native=true max-width="1540" embed=true timeout="240" name="bunny-abstractions" alt="Two Stanford Bunny abstractions on a dark stage. The left is a single long metallic tube winding over the original surface. The right is split into floating shells with copper and blue-green bands with dark gaps."}
:::static
import afield.geometry.spectral.CotangentLaplacian
import afield.geometry.spectral.FieldSample
import afield.geometry.spectral.PhaseClock
import afield.geometry.spectral.PlaneWaveField
import afield.geometry.spectral.fitSurfaceDrawing
import afield.geometry.spectral.toStackSL
import afield.graphics.scene.fabricated.PathTraceEnvironment
import afield.graphics.scene.fabricated.PathTraceMaterial
import afield.graphics.scene.fabricated.PathTraceScene
import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.graphics.scene.fabricated.importTriMesh

val source =
    meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
        .repaired()
        .normalized(2.0)
        .decimate(2400)
        .repaired()
        .withVertexNormals()
val points = List(source.vertexCount, source::position)

val surfaceDrawing = source.fitSurfaceDrawing(targetCount = 72, seed = 11, maxDegree = 172.0)
val anchors = surfaceDrawing.targets
val machine = surfaceDrawing.machine
val drawing = machine.trace(PhaseClock(doubleArrayOf(1.0)), 0.0, 2 * PI / 2304, 2304)
val wire = tubeMesh(drawing, radius = 0.012, sides = 8, closed = true)

val basis = CotangentLaplacian(source).basis(112)
val spectrum = basis.positions()
val phaseDrift = 0.151
val frequencies = spectrum.modes.map { it.frequency }
val maxFrequency = frequencies.last()
val edited = spectrum.edit { mode, axis, a, b ->
    val frequency = frequencies[mode]
    val high = frequency / maxFrequency
    val weight = if (mode == 0) 1.0 else 0.74 + 2.9 * high * high
    val drift = if (mode == 0) 1.0 else cos(phaseDrift * frequency * (0.32 + axis * 0.18))
    a * weight * drift to b
}
val resonant = basis.reconstructMesh(edited)
val highSignal = basis.reconstruct(spectrum.bandPass(maxFrequency * 0.47, maxFrequency))
:::fold Separate the phase-shifted surface into capped fragments
val pieceCount = 21
val seeds = anchors.take(pieceCount).map(points::get)
val faceGroups = List(pieceCount) { mutableListOf<Int>() }
for (face in 0 until source.triangleCount) {
    val center = Vec3(points[source.ia(face)]).add(points[source.ib(face)]).add(points[source.ic(face)]).div(3f)
    val nearest = seeds.indices.minBy { seeds[it].distanceSquared(center) }
    faceGroups[nearest] += face
}

data class Shell(val mesh: TriMesh, val sourceVertices: List<Int>)

fun shellPiece(piece: Int, faces: List<Int>): Shell {
    val oldIds = faces.flatMap { [source.ia(it), source.ib(it), source.ic(it)] }.distinct()
    val local = oldIds.withIndex().associate { it.value to it.index }
    val front = faces.flatMap {
        [local.getValue(source.ia(it)), local.getValue(source.ib(it)), local.getValue(source.ic(it))]
    }
    val count = oldIds.size
    val center = Vec3(seeds[piece])
    val direction = Vec3(center).normalize()
    val spin = quat(0.44 * sin(piece * 1.81 + phaseDrift * 10), vec(0.27, 1.0, 0.41).normalize())
    val shift = direction.mul((0.085 + 0.23 * abs(sin(piece * 1.11 + phaseDrift * 20))).toFloat())
    val vertices = FloatArray(count * 6)
    for ((i, id) in oldIds.withIndex()) {
        val normal = resonant.normal(id)!!
        val point = resonant.position(id)
        for (layer in 0..1) {
            val j = 3 * (i + layer * count)
            val p = Vec3(point).fma(-0.026f * layer, normal)
            spin.transform(p.sub(center)).add(center).add(shift)
            vertices[j] = p.x
            vertices[j + 1] = p.y
            vertices[j + 2] = p.z
        }
    }
    val indices = ArrayList(front)
    // The back face is reversed. Close all the boundary edges between the two skins.
    val seams = LinkedHashMap<Pair<Int, Int>, Pair<Int, Int>>()
    for (face in front.chunked(3)) {
        indices.addAll([face[2] + count, face[1] + count, face[0] + count])
        for (i in 0..2) {
            val a = face[i]
            val b = face[(i + 1) % 3]
            val key = minOf(a, b) to maxOf(a, b)
            if (seams.remove(key) == null) seams[key] = a to b
        }
    }
    for ((a, b) in seams.values) indices.addAll([b, a, a + count, b, a + count, b + count])
    return Shell(TriMesh(vertices, indices.toIntArray()).withVertexNormals(), oldIds)
}

:::endfold

val pieces = faceGroups.mapIndexedNotNull { i, group -> if (group.isEmpty()) null else shellPiece(i, group) }

val bottom = pieces.minOf { it.mesh.bounds().min.y }
val rightOrigin = vec(1.22f, -bottom + 0.11f, 0f)

:::fold Fit the high-band signal in world space
val signedRms = sqrt(
    points.indices
        .map { vertex ->
            val value = highSignal[3 * vertex + 2]
            value * value
        }
        .average(),
).coerceAtLeast(1e-8)

val phaseSamples = mutableListOf<FieldSample>()
val reliefSamples = mutableListOf<FieldSample>()
for (piece in pieces) {
    for ((local, original) in piece.sourceVertices.withIndex()) {
        val point = piece.mesh.position(local).add(rightOrigin)
        val x = 13.0 * highSignal[3 * original]
        val y = 8.0 * highSignal[3 * original + 1]
        phaseSamples += FieldSample(point, highSignal[3 * original + 2] / signedRms)
        reliefSamples += FieldSample(point, sqrt(x * x + y * y))
    }
}
val wavevectors = PlaneWaveField.frequencyShells(doubleArrayOf(4.0, 8.0, 13.0, 20.0), 12)
val phaseField = PlaneWaveField.fitDirectional(phaseSamples, wavevectors, ridge = 0.18) {
    1.0 + 0.08 * it
}
val reliefField = PlaneWaveField.fitDirectional(reliefSamples, wavevectors.take(36), ridge = 0.18) {
    1.0 + 0.08 * it
}
:::endfold

:::fold Set up the two forms, lights, and camera
val scene = PathTraceScene()
val wireMaterial = scene.material(PathTraceMaterial.metal(0.79f, 0.82f, 0.85f, 0.26f))
val fragmentMaterial = scene.material(PathTraceMaterial.plastic(0.78f, 0.78f, 0.78f, 0.30f))
val floor = scene.material(PathTraceMaterial.plastic(0.027f, 0.027f, 0.027f, 0.73f))
val left = Matrix4f().translate(-1.30f, -wire.bounds().min.y, 0f)
val right = Matrix4f().translate(rightOrigin)
scene.importTriMesh(wire, wireMaterial, transform = left)
for (piece in pieces) scene.importTriMesh(piece.mesh, fragmentMaterial, transform = right)
scene.quad(vec(-12, -0.025, -12), vec(-12, -0.025, 12), vec(12, -0.025, 12), vec(12, -0.025, -12), floor)

val environment = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
prop<Renderer>(renderer)
val camera = Camera(renderer).also {
    it.at.set(-0.75f, 2.35f, 6.7f)
    it.target.set(0f, 0.91f, 0f)
    it.p.fov = 0.57
}
val tracer = PathTracingRenderer(renderer, scene, environment, 960, 540, camera).install()
tracer.showEnvironment = false
tracer.background = vec(0.01, 0.01, 0.01, 1)
tracer.environmentRotation = 2.1f
tracer.environmentIntensity = 1.35f
tracer.exposure = 1.16f
tracer.indirectClamp = 8f
tracer.maxBounces = 6
tracer.samplesPerFrame = 4

:::endfold

// StackSL gets the hit position. Both fields and the glaze run after intersection.
val stack = compileStackSL(
    """
    ${phaseField.toStackSL()}
    >bands
    ${reliefField.toStackSL()}
    >relief
    <bands 5.4 * cos 0.23 * 0.57 +
    <relief 0.20 + 5 sigmoid.2 0.48 * 0.22 +
    0 1 vec4
    """.trimIndent(),
    StackSLCompileOptions(prefix = "bunny_glaze"),
)
check(stack.ok) { stack.diagnostics.joinToString() }
val integrator = tracer.integratorSource()
val material =
    """
    ${stack.glsl}
    Material shadeMaterial(Material material, PathTraceSurface surface) {
        if (surface.materialId == $fragmentMaterial) {
            vec4 glaze = bunny_glaze(vec4(surface.position, 1.0));
            float oxide = smoothstep(0.39, 0.72, glaze.x);
            float grain = 0.5 + 0.5 * cos(63.0 * surface.position.y + 18.0 * glaze.x);
            vec3 copper = vec3(0.82, 0.44, 0.22);
            vec3 patina = vec3(0.12, 0.38, 0.43);
            material.base.rgb = mix(copper, patina, oxide) * (0.88 + 0.12 * grain);
            material.base.w = mix(0.90, 0.25, oxide);
            material.emission.w = clamp(glaze.y + 0.14 * oxide - 0.10 * grain, 0.18, 0.78);
        }
        return material;
    }
""".trimIndent()
val replacement =
    integrator.substringBefore("// MATERIAL_BEGIN") +
        material +
        System.lineSeparator() +
        integrator.substringAfter("// MATERIAL_END")
val reloaded = tracer.reloadIntegrator(replacement)
check(reloaded.ok) { reloaded.errors.joinToString() }
tracer.blitToScreen()

frames {
    while (tracer.samples < 256) frame()
    tracer.paused = true
    println("Bunny abstractions converged at ${tracer.samples} samples")
}
```

### Drawing the Bunny in one stroke

The bright tip follows the same closed route as the silver tube in the still. The camera
orbits as the tip lays down a warm filament that cools to steel. Each film frame starts a
fresh path trace, takes 32 samples per pixel, and runs Field's GPU OIDN denoiser with
albedo and normal guides. Stroke time controls visibility for camera, reflection, and
shadow rays alike.

<video controls muted playsinline preload="metadata" width="720" aria-label="A bright tip lays down a metallic Stanford Bunny stroke while the camera orbits" src="assets/spectral_geometry/bunny-drawing-orbit.mp4"></video>

### When the Bunny repeats

Fit a plane-wave field to the sealed scan's signed distance over a padded Fourier cell.
The fitted wavevectors sit on the cell's reciprocal lattice, so every term repeats across
each face. Crossfade their sum into a gyroid field with the same period. The ears and body
open into passages that join across cell faces. By the end, a little of the fitted scan
still perturbs every copy.

<video controls muted playsinline preload="metadata" width="720" aria-label="The Stanford Bunny opens into a gyroid and the camera pulls back to reveal its repeating cells" src="assets/spectral_geometry/bunny-periodic-lattice.mp4"></video>

The lattice film renders a finite view of the infinite periodic field. The Vulkan
renderer sphere-traces a trilinear grid holding one period. A Fourier fit changes the
distance function, so the marcher divides the absolute field value by a bound on its
rate of change along each ray. That bound comes from grid edge slopes, including the
edges across the wrap. Normals come from the same scalar field. The film's lighting
uses direct shading.

??? aside "Re-render the films"
    Run from the repository root with a Vulkan display and FFmpeg on the path. The
    arguments give the output file, frame count, width, and height. Use
    `afield.examples.four.SpectralBunnyLattice` as the entry point for the periodic film.

    ```sh
    uv run --project . --group backdoor python tools/field_backdoor.py --scratch --json \
      --command 'run-jvm-main afield.examples.four.SpectralBunnyFilm --timeout 420 --arg /tmp/bunny.mp4 --arg 144 --arg 640 --arg 360'
    ```

## More drawing machines

The torus machine adds its links as vectors. A joint can also carry the rotation of the link
before it, or two circular motions can stand in for one elliptical motion.

### Rotations in different orders

Each joint turns in the coordinate frame carried by the previous joint. Both machines have the
same axes, clocks, and link lengths. The second machine connects the same joints in reverse
order. Their traces differ because rotating around one axis changes the direction of the next.
The faint lines show the tip paths over the same interval of time.

```diffstatic_runner {data-lang=kotlin video="assets/spectral_geometry/rotation-order.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" restart-target="false" wait="1.2" duration="10" fps="24" timeout="240" padding="10" embed=true name="rotation-order" alt="Two machines with three articulated joints. Connecting the same joints in reverse order gives a different spatial tip path."}
:::static
import afield.geometry.spectral.PhaseClock
import kotlin.math.sin
import kotlin.math.sqrt

val clock = PhaseClock(doubleArrayOf(1.0, sqrt(2.0), sqrt(3.0)), doubleArrayOf(0.6, 1.8, 2.4))
val axes = [vec(0, 0, 1), vec(0.23, 1, 0.16).normalize(), vec(0.57, 0.33, 1).normalize()]
val orders = [[0, 1, 2], [2, 1, 0]]
val titles = ["A → B → C", "C → B → A"]
val duration = 24.0

fun joints(time: Double, order: List<Int>): List<Vec3> {
    val phases = clock.phase(time)
    val frame = Quat()
    val position = vec(0, 0, 0)
    return buildList {
        add(Vec3(position))
        for (joint in order) {
            frame.mul(quat(1.15 * sin(phases[joint]), axes[joint]))
            position.add(frame.transform(vec(0.68, 0, 0)))
            add(Vec3(position))
        }
    }
}

:::fold Tip paths and camera
val poses = orders.map { order -> List(1000) { joints(duration * it / 999, order) } }
val traces = poses.map { chain ->
    polylineFrom(chain.map { it.last() }).apply { color = vec(0.82, 0.82, 0.82, 0.74) }
}
val bearing = icosphereMesh(subdivisions = 1, radius = 0.056)
val camera = ThreeCameraSpec(yawDegrees = 19.0, pitchDegrees = 24.0, upAxis = ThreeUpAxis.Z)
val pointsInBothViews = poses.flatten().flatten()
val margin = vec(0.08, 0.08, 0.08)
val low = vec(pointsInBothViews.minOf { it.x }, pointsInBothViews.minOf { it.y }, pointsInBothViews.minOf { it.z }).sub(margin)
val high = vec(pointsInBothViews.maxOf { it.x }, pointsInBothViews.maxOf { it.y }, pointsInBothViews.maxOf { it.z }).add(margin)
val started = AnimationClock.nowSeconds()
var opened = false
:::endfold

animate {
    val now = AnimationClock.nowSeconds()
    val t = if (AnimationClock.isFrameIndexed()) now else (now - started).coerceAtLeast(0.0)
    three(name = "rotation-order", width = 900, height = 430) {
        background("#080808")
        helpers(false)
        columns(2)
        for ((i, order) in orders.withIndex()) {
            panel(title = titles[i], camera = camera)
            fitTo(low, high, panel = i)
            lines([traces[i]], id = "trace-$i")
            val points = joints(t, order)
            for (j in 0 until points.lastIndex) {
                mesh(tubeMesh([points[j], points[j + 1]], radius = 0.029, sides = 8),
                    wireframe = false, id = "link-$i-$j")
            }
            for ((j, p) in points.withIndex()) {
                mesh(bearing, wireframe = false, unlit = j == points.lastIndex, id = "joint-$i-$j",
                    transform = translation(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()))
            }
        }
    }
    if (!opened) {
        displayOpen("main")
        opened = true
    }
}
```

### Two circles draw one ellipse

Watch the hub and the moving joint on the right. The first link turns one way and the second
turns the other way. Both machines use the same clock, and their bright tips stay in step
around the same tilted ellipse. Each link starts where the previous one ends.

```diffstatic_runner {data-lang=kotlin video="assets/spectral_geometry/two-circles.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" restart-target="false" wait="1.2" duration="10" fps="24" timeout="240" padding="10" embed=true name="two-circles" alt="An elliptical oscillator beside two linked circles turning in opposite directions. The white tips follow the same ellipse in step."}
:::static
import afield.geometry.spectral.EllipseHarmonic
import afield.geometry.spectral.EpicycleGeometry
import afield.geometry.spectral.PhaseClock
import kotlin.math.PI

val ellipse = EllipseHarmonic(intArrayOf(1), vec(1.4, 0.16, 0.18), vec(-0.04, 0.20, 0.63))
val pair = ellipse.counterRotatingCircles()
val machines = [
    EpicycleGeometry(1, vec(0, 0, 0), [ellipse]),
    EpicycleGeometry(1, vec(0, 0, 0), pair.toList()),
]
val clock = PhaseClock(doubleArrayOf(2 * PI / 10), doubleArrayOf(0.32))
val trace = polylineFrom(machines[0].trace(clock, 0.0, 10.0 / 256, 256), closed = true).apply {
    color = vec(0.94, 0.94, 0.94, 0.83)
}

:::fold Show the moving links
val camera = ThreeCameraSpec(yawDegrees = 9.0, pitchDegrees = 70.0)
val hub = icosphereMesh(subdivisions = 1, radius = 0.045)
val pen = icosphereMesh(subdivisions = 1, radius = 0.067)
val start = AnimationClock.nowSeconds()
var opened = false

animate {
    val now = AnimationClock.nowSeconds()
    val time = if (AnimationClock.isFrameIndexed()) now else (now - start).coerceAtLeast(0.0)
    val phase = clock.phase(time)
    three(name = "two-circles", width = 900, height = 364) {
        background("#080808")
        helpers(false)
        columns(2)
        for ((i, machine) in machines.withIndex()) {
            panel(title = ["One ellipse", "Two counter-rotating circles"][i], camera = camera)
            fitTo(vec(-1.52, -0.34, -0.75), vec(1.52, 0.34, 0.75), panel = i)
            val guides = machine.orbits(phase, segments = 72).onEach {
                it.color = vec(0.65, 0.65, 0.65, 0.63)
            }
            lines(guides + trace, id = "guides-$i")
            val joints = machine.partialSums(phase)
            for (j in 0 until joints.lastIndex) {
                val rod = tubeMesh([joints[j], joints[j + 1]], radius = 0.026, sides = 8)
                mesh(rod, wireframe = false, unlit = true, id = "rod-$i-$j",
                    material = ThreeSurfaceMaterial(color = if (j == 0) floatArrayOf(0.72f, 0.72f, 0.72f)
                        else floatArrayOf(0.40f, 0.40f, 0.40f)))
            }
            for ((j, p) in joints.withIndex()) {
                val isTip = j == joints.lastIndex
                mesh(if (isTip) pen else hub, wireframe = false, unlit = true, id = "joint-$i-$j",
                    transform = translation(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()))
            }
        }
    }
    if (!opened) {
        displayOpen("main")
        opened = true
    }
}
:::endfold
```

## Spherical harmonics

Start with a sphere, twist it, and add a belt of folds. Fit the three output coordinates as
functions of direction on the original sphere. At low degrees the reconstruction keeps the
broad silhouette. Higher degrees recover the pleats around the belt.
[`SphericalHarmonics.fit`](reference/graphics.md#sphericalharmonics-kt--sphericalharmonics--fit) computes the coefficients once. Each panel calls [`evaluate`](reference/graphics.md#sphericalharmonics-kt--sphericalharmonics--evaluate) with its own cutoff degree.
The grid shows degrees 1 through 16 in order on the same sphere mesh, scale, and camera.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/spherical-shell.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="1.0" padding="10" embed=true name="spherical-shell" alt="A four by four grid of the folded shell at every degree from 1 through 16. The pleats reappear as the degree rises."}
:::static
import afield.geometry.spectral.SphericalHarmonics
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

fun shell(direction: Vec3): Vec3 {
    val z = direction.z.toDouble()
    val phi = atan2(direction.y.toDouble(), direction.x.toDouble())
    val ring = (1 - z * z).coerceAtLeast(0.0)
    val fold = exp(-9 * (z - 0.18).pow(2)) * ring.pow(4) * cos(8 * (phi - 0.60 * z))
    val radius = sqrt(ring) * (1 + 0.27 * fold + 0.13 * ring * cos(2 * phi))
    val twist = phi + 0.65 * z
    return vec(radius * cos(twist), radius * sin(twist), 0.89 * z + 0.21 * fold)
}

val basis = SphericalHarmonics(maxDegree = 16)
val spectrum = basis.fit { shell(it) }
val sphere = icosphereMesh(subdivisions = 3)
val degrees = 1..16

:::fold Rebuild on the same directions and display
fun surface(point: (Vec3) -> Vec3): TriMesh {
    val vertices = FloatArray(sphere.vertexCount * 3)
    for (i in 0 until sphere.vertexCount) {
        val p = point(sphere.position(i))
        vertices[3 * i] = p.x
        vertices[3 * i + 1] = p.y
        vertices[3 * i + 2] = p.z
    }
    return TriMesh(vertices, sphere.indices).withVertexNormals()
}

val surfaces = degrees.map { degree ->
    surface { basis.evaluate(spectrum, it, throughDegree = degree) }
}
three(name = "spherical-shell", width = 880, height = 822) {
    background("#080808")
    helpers(false)
    columns(4)
    shot(keys = [ThreeShotKey(0.0, distance = 0.81), ThreeShotKey(1.0, distance = 0.81)])
    val camera = ThreeCameraSpec(yawDegrees = 22.0, pitchDegrees = 24.0, padding = 0.99, upAxis = ThreeUpAxis.Z)
    for ((i, geometry) in surfaces.withIndex()) {
        panel(title = "Degree ${i + 1}", camera = camera)
        fitTo(vec(-1.33, -1.33, -1.0), vec(1.33, 1.33, 1.0), panel = i)
        mesh(geometry, wireframe = false, id = "shell-$i")
    }
}
displayOpen("main")
:::endfold
```

### The Stanford Bunny in spherical harmonics

To fit the scan the same way, first turn each direction into a position. Start inside the head
and take the farthest scan intersection in each direction to make a radial envelope. Where a ray crosses the scan several times, it keeps the last
crossing, so deep occluded gaps can fill in. Read the grid left to right, top to bottom,
from degree 1 to 16. Each row uses the same camera and scale.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/spherical-bunny-grid.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="1.0" timeout="150" padding="10" embed=true name="spherical-bunny-grid" alt="A four by four grid of spherical harmonic reconstructions of the Stanford Bunny's radial envelope, one view for each degree from 1 through 16."}
:::static
import afield.geometry.spectral.SphericalHarmonics

val scan = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
    .repaired().normalized(2.0).decimate(3200).repaired().fillHoles().mesh
val bounds = scan.bounds()
val bvh = scan.bvh()

:::fold Pick a point inside the head
// Sample a small box under the ears in normalized scan coordinates.
val candidates = buildList {
    for (ix in 0..6) for (iy in 0..6) for (iz in 0..6) {
        add(vec(-0.80 + 0.047 * ix, 0.27 + 0.042 * iy, -0.04 + 0.060 * iz))
    }
}
val origin = candidates.minBy(bvh::signedDistance)
check(bvh.signedDistance(origin) < 0.0)
:::endfold

val basis = SphericalHarmonics(maxDegree = 16)
val spectrum = basis.fit(latitudes = 68) { direction ->
    bvh.raycastAll(origin, direction).last().point
}
val sphere = icosphereMesh(subdivisions = 3)

:::fold Put all sixteen cuts on the same scale
three(name = "spherical-bunny-grid", width = 880, height = 822) {
    background("#080808")
    helpers(false)
    columns(4)
    shot(keys = [ThreeShotKey(0.0, distance = 0.81), ThreeShotKey(1.0, distance = 0.81)])
    val camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 10.0, padding = 1.04)
    val margin = vec(0.11, 0.11, 0.11)
    val low = Vec3(bounds.min).sub(margin)
    val high = Vec3(bounds.max).add(margin)
    for (degree in 1..16) {
        val positions = FloatArray(3 * sphere.vertexCount)
        for (i in 0 until sphere.vertexCount) {
            val position = basis.evaluate(spectrum, sphere.position(i), throughDegree = degree)
            positions[3 * i] = position.x
            positions[3 * i + 1] = position.y
            positions[3 * i + 2] = position.z
        }
        panel(title = "Degree $degree", camera = camera)
        fitTo(low, high, panel = degree - 1)
        mesh(TriMesh(positions, sphere.indices).withVertexNormals(), wireframe = false, id = "bunny-$degree")
    }
}
displayOpen("main")
:::endfold
```

#### A low orbit around the paws

The sealed scan turns beside the spherical fit. Both make two low turns while the fit advances
one degree per second, from 1 through 32. Compare the paws and haunches each time they pass through
profile. The radial envelope still bridges some of the space between the paws, which
[the next section](#the-whole-bunny) opens up.

```diffstatic_runner {data-lang=kotlin video="assets/spectral_geometry/spherical-bunny-turntable.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" restart-target="false" wait="1.2" duration="32" fps="24" timeout="360" padding="10" embed=true name="spherical-bunny-turntable" alt="Two low turns around the Stanford Bunny scan and its spherical fit, advancing one degree per second from 1 through 32."}
:::static
import afield.geometry.spectral.SphericalHarmonics
import kotlin.math.PI
import kotlin.math.sin

:::fold Fit the same radial envelope through degree 32
val scan = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
    .repaired().normalized(2.0).decimate(3200).repaired().fillHoles().mesh.withVertexNormals()
val bvh = scan.bvh()
val candidates = buildList {
    for (ix in 0..6) for (iy in 0..6) for (iz in 0..6) {
        add(vec(-0.80 + 0.047 * ix, 0.27 + 0.042 * iy, -0.04 + 0.060 * iz))
    }
}
val origin = candidates.minBy(bvh::signedDistance)
check(bvh.signedDistance(origin) < 0.0)
val basis = SphericalHarmonics(maxDegree = 32)
val spectrum = basis.fit(latitudes = 68) { direction ->
    bvh.raycastAll(origin, direction).last().point
}
val sphere = icosphereMesh(subdivisions = 4)
val reconstructions = mutableMapOf<Int, TriMesh>()
fun atDegree(degree: Int): TriMesh = reconstructions.getOrPut(degree) {
    val positions = FloatArray(3 * sphere.vertexCount)
    for (i in 0 until sphere.vertexCount) {
        val p = basis.evaluate(spectrum, sphere.position(i), throughDegree = degree)
        positions[3 * i] = p.x
        positions[3 * i + 1] = p.y
        positions[3 * i + 2] = p.z
    }
    TriMesh(positions, sphere.indices).withVertexNormals()
}
:::endfold

val start = AnimationClock.nowSeconds()
var opened = false
animate {
    val now = AnimationClock.nowSeconds()
    val time = if (AnimationClock.isFrameIndexed()) now else (now - start).coerceAtLeast(0.0)
    val elapsed = time % 32.0
    val degree = elapsed.toInt() + 1
    val fitted = atDegree(degree)
    val angle = 2 * PI * elapsed / 16.0
    val transform = Matrix4f().rotateY(angle.toFloat()).get(FloatArray(16))
    val camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 3.0 - 12.0 * sin(angle))
    three(name = "spherical-bunny-turntable", width = 920, height = 400) {
        background("#080808")
        helpers(false)
        columns(2)
        shot(keys = [ThreeShotKey(0.0, distance = 0.82), ThreeShotKey(1.0, distance = 0.82)])
        for ((i, geometry) in [scan, fitted].withIndex()) {
            panel(title = ["Stanford Bunny scan", "Spherical fit · degree $degree"][i], camera = camera)
            fitTo(vec(-1.22, -1.03, -1.22), vec(1.22, 1.03, 1.22), panel = i)
            mesh(geometry, transform = transform, wireframe = false, id = "bunny-turn-$i")
        }
    }
    if (!opened) {
        displayOpen("main")
        opened = true
    }
}
```

### The whole Bunny

Rays from one point miss the hollows hidden behind the surface. To keep them, give every point of
the surface a direction of its own: `sphereMap()` spreads the closed scan over the sphere without folding it, and `fit` then
reads the surface through that map. Both fits below have the same number of coefficients.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/whole-bunny.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="2.0" timeout="180" padding="10" embed=true name="whole-bunny" alt="Three Bunnies in a row. The degree 24 fit to rays from the head looks like a sheet draped over the body, with no haunch or separate paws. The degree 24 fit through the sphere map has ears, haunch, tail and paws, close to the scan beside it."}
:::static
import afield.geometry.spectral.SphericalHarmonics
import afield.geometry.spectral.sphereMap

val scan = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
    .repaired().normalized(2.0).decimate(6000).repaired().fillHoles().mesh.withVertexNormals()
val basis = SphericalHarmonics(maxDegree = 24)
val sphere = icosphereMesh(subdivisions = 5)

// The whole surface, spread over the sphere so that no part of it gets left out.
val map = scan.sphereMap(areaWeight = 1.0)
val whole = basis.surface(basis.fit(map), sphere).mesh

:::fold The envelope from the last section, at the same degree
val bvh = scan.bvh()
val candidates = buildList {
    for (ix in 0..6) for (iy in 0..6) for (iz in 0..6) {
        add(vec(-0.80 + 0.047 * ix, 0.27 + 0.042 * iy, -0.04 + 0.060 * iz))
    }
}
val origin = candidates.minBy(bvh::signedDistance)
val outermost = basis.fit(latitudes = 68) { bvh.raycastAll(origin, it).last().point }
val envelope = basis.surface(outermost, sphere).mesh
:::endfold

three(name = "whole-bunny", width = 960, height = 400) {
    background("#080808")
    helpers(false)
    columns(3)
    val camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 10.0, padding = 1.02)
    val bounds = scan.bounds()
    for ((i, shape) in [envelope, whole, scan].withIndex()) {
        panel(title = ["Rays from the head", "The whole surface", "Scan"][i], caption = ["degree 24", "degree 24", null][i], camera = camera)
        fitTo(bounds.min, bounds.max, panel = i)
        mesh(shape, wireframe = false, id = "bunny-$i")
    }
}
displayOpen("main")
```

`sphereMap` needs one closed surface with no handles, so the scan is welded and the holes in its base
are filled first. The map starts from
[conformalized mean curvature flow](https://arxiv.org/abs/1203.6819), which flows the surface into a
sphere while nearly keeping the angles of its triangles.

#### Making room for the ears

Keeping angles costs the Bunny its ears. A long limb shrinks as it flattens onto the sphere, and
here both ears end up in a speck too small for degree 32 to see. `areaWeight` trades some angle for
area. As the points slide to make room, the ears grow out of the head. Yellow marks the top of the scan.

```diffstatic_runner {data-lang=kotlin video="assets/spectral_geometry/bunny-ears-return.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" restart-target="false" wait="4.0" duration="10" fps="24" timeout="360" padding="10" embed=true name="bunny-ears-return" alt="A sphere coloured by height on the scan, beside the degree 32 Bunny. The yellow ear regions swell across the sphere, and two ears grow out of a bare round head, then shrink back."}
:::static
import afield.geometry.spectral.SphericalHarmonics
import afield.geometry.spectral.sphereMap
import afield.graphics.color.Colormaps

val scan = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
    .repaired().normalized(2.0).decimate(6000).repaired().fillHoles().mesh.withVertexNormals()
val basis = SphericalHarmonics(maxDegree = 32)
val sphere = icosphereMesh(subdivisions = 5)

// Stop the relaxation early, and later, to see the ears claim their room. Every stop is a map.
val conformal = scan.sphereMap()
val maps = [0, 60, 120, 200, 260, 280, 295, 305, 315, 325, 335, 350, 400].map { conformal.spreadArea(1.0, iterations = it) }
val fits = maps.map { basis.surface(basis.fit(it), sphere).mesh }

:::fold Blend two neighbours in the row, and colour the sphere by height on the scan
fun blend(row: List<TriMesh>, at: Double, unit: Boolean): TriMesh {
    val i = at.toInt().coerceAtMost(row.size - 2)
    val t = (at - i).toFloat()
    val mixed = TriMesh(FloatArray(row[0].positions.size) { row[i].positions[it] * (1 - t) + row[i + 1].positions[it] * t }, row[0].indices)
    if (!unit) return mixed.withVertexNormals()
    val round = mixed.transformed { Vec3(it).normalize() }
    return round.withNormals(round.positions)
}
val bounds = scan.bounds()
val byHeight = scan.coloredBy { p ->
    val color = Colormaps.sample("viridis", ((p.y - bounds.min.y) / (bounds.max.y - bounds.min.y)).toDouble())
    vec(color.r, color.g, color.b)
}.colors!!
:::endfold

fun draw(at: Double) = three(name = "ears-return", width = 920, height = 440) {
    background("#080808")
    helpers(false)
    columns(2)
    panel(title = "Where the scan lands on the sphere", camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 40.0, padding = 1.1))
    mesh(blend(maps.map { it.sphereMesh }, at, unit = true).withColors(byHeight), wireframe = false, id = "sphere")
    panel(title = "Degree 32", camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 10.0, padding = 1.02))
    fitTo(bounds.min, bounds.max, panel = 1)
    mesh(blend(fits, at, unit = false), wireframe = false, id = "bunny")
}
draw(0.0)
displayOpen("main")

val start = AnimationClock.nowSeconds()
animate {
    val now = AnimationClock.nowSeconds()
    val time = if (AnimationClock.isFrameIndexed()) now else now - start
    // Out and back in ten seconds, resting a moment at each end.
    draw((0.5 - 0.62 * cos(2 * PI * time / 10.0)).coerceIn(0.0, 1.0) * (maps.size - 1))
}
```

#### Curvature shows the difference

`basis.surface` returns the fitted mesh with its curvatures, taken from the derivatives of the harmonics
themselves. Red bulges outward and blue curves inward. All three Bunnies below have degree 32 and
come from the same scan. Only the map differs.

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/bunny-maps.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="3.0" timeout="240" padding="10" embed=true name="bunny-maps" alt="Three spheres coloured by height on the scan, above the three degree 32 Bunnies fitted through them, painted with mean curvature. Keeping angles leaves almost no yellow on the sphere and a Bunny with no ears. Weight 1 gives smooth ears. Weight 30 gives the ears the most room and streaks them with red and blue."}
:::static
import afield.geometry.spectral.SphericalHarmonics
import afield.geometry.spectral.sphereMap
import afield.graphics.color.Colormaps

val scan = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
    .repaired().normalized(2.0).decimate(6000).repaired().fillHoles().mesh.withVertexNormals()
val basis = SphericalHarmonics(maxDegree = 32)
val sphere = icosphereMesh(subdivisions = 6)
val conformal = scan.sphereMap()

:::fold Colour the scan by height, so the ears are yellow wherever they land
val bounds = scan.bounds()
val byHeight = scan.coloredBy { p ->
    val color = Colormaps.sample("viridis", ((p.y - bounds.min.y) / (bounds.max.y - bounds.min.y)).toDouble())
    vec(color.r, color.g, color.b)
}
:::endfold

three(name = "bunny-maps", width = 960, height = 720) {
    background("#080808")
    helpers(false)
    columns(3)
    val weights = [0.0, 1.0, 30.0]
    for ((i, weight) in weights.withIndex()) {
        panel(title = ["Keep angles", "Between", "Keep areas"][i], caption = "area weight $weight",
            camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 40.0, padding = 1.1))
        mesh(conformal.spreadArea(weight).sphereMesh.withColors(byHeight.colors!!), wireframe = false, id = "sphere-$i")
    }
    for ((i, weight) in weights.withIndex()) {
        val fitted = basis.surface(basis.fit(conformal.spreadArea(weight)), sphere)
        val painted = fitted.mesh.withColors(
            fitted.points.flatMap { point ->
                val color = Colormaps.sample("coolwarm", 0.5 + point.meanCurvature / 16)
                [color.r.toFloat(), color.g.toFloat(), color.b.toFloat()]
            }.toFloatArray(),
        )
        panel(title = "Degree 32", caption = "mean curvature", camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 10.0, padding = 1.02))
        fitTo(bounds.min, bounds.max, panel = 3 + i)
        mesh(painted, wireframe = false, id = "fit-$i")
    }
}
displayOpen("main")
```

Without ears to describe, the first Bunny spends its harmonics on the fur of the chest. The last one
gives the ears their full share of the sphere and gets the shape of their tips right, but streaks run
down them. Close up, beside the curvature of the scan itself, the streaks turn out to belong to the fit:

```diffstatic_runner {data-lang=kotlin screenshot="assets/spectral_geometry/bunny-ears.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="3.0" timeout="240" padding="10" embed=true name="bunny-ears" alt="The Bunny's ears close up, painted with mean curvature. At area weight 1 they are mostly smooth. At area weight 30 red and blue ridges run along them. The scan has a rim and a hollow but no such ridges."}
:::static
import afield.geometry.spectral.SphericalHarmonics
import afield.geometry.spectral.sphereMap
import afield.graphics.color.Colormaps

val scan = meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
    .repaired().normalized(2.0).decimate(6000).repaired().fillHoles().mesh.withVertexNormals()
val basis = SphericalHarmonics(maxDegree = 32)
val sphere = icosphereMesh(subdivisions = 6)
val conformal = scan.sphereMap()

fun paint(mesh: TriMesh, curvature: List<Double>) = mesh.withColors(
    curvature.flatMap {
        val color = Colormaps.sample("coolwarm", 0.5 + it / 24)
        [color.r.toFloat(), color.g.toFloat(), color.b.toFloat()]
    }.toFloatArray(),
)
val fits = [1.0, 30.0].map { weight ->
    val fitted = basis.surface(basis.fit(conformal.spreadArea(weight)), sphere)
    paint(fitted.mesh, fitted.points.map { it.meanCurvature })
}
three(name = "bunny-ears", width = 960, height = 400) {
    background("#080808")
    helpers(false)
    columns(3)
    for ((i, shape) in [fits[0], fits[1], paint(scan, scan.meanCurvature().toList())].withIndex()) {
        panel(title = ["Area weight 1", "Area weight 30", "Scan"][i], caption = "mean curvature", camera = ThreeCameraSpec(yawDegrees = -60.0, pitchDegrees = 15.0),
            bounds = ThreeBounds([-0.95f, 0.15f, -0.6f], [0.2f, 1.1f, 0.4f]), fitBounds = true)
        mesh(shape, wireframe = false, id = "ears-$i")
    }
}
displayOpen("main")
```

An ear is a tube, and the map opens it into a disc. Around the base of the disc there is far more
room than the tube needs, so ripples that are round on the sphere come back as narrow ridges along the
ear. The outline stays close to the scan, while the curvature, which depends on second derivatives, swings
between red and blue.

Zixi Yi and Gary P. T. Choi study a related question in
[Conditioning-Aware Surface Parameterization for Finite Spectral Geometry](https://arxiv.org/abs/2612.22991):
how much the curvatures of a finite harmonic surface, and its Laplace–Beltrami vector, change when the
input is nudged. They show that angle and area distortion do not in general settle the answer. Their
method picks a degree that is accurate enough, then slides the points over the sphere at that degree to
lower the sensitivity. In their tests that last step helped in 114 of 117 cases on nudges it had not been
tuned on. The gain is small: on the nudges it was tuned on, the median is under 1% for each kind of
starting map. `areaWeight` is a different and much coarser control: it only trades angle for area.

To try other settings, launch **Whole Bunny** in the **spectral-geometry** template. Lower **Degree** to 8 to see
what survives, then move **Area step** from one end to the other.

## Shared coefficients and Vulkan evaluation

All three domains use `Spectrum` for channel coefficients, mode frequencies, energy,
band filtering, coefficient edits, and seeded synthesis. Plane-wave energies are
phase-averaged for each component. In a bounded spatial domain, waves can interfere,
so their individual energies need not sum to the field's mean-square value.

`SpectralGpuEvaluator` takes a Field Vulkan renderer. Use `phase` for a batch of phase angles,
`spatial` for points, `spatialValueGradient` for gradient xyz plus value w, or `manifold`
for a fixed eigenbasis. `update` uploads coefficients while keeping the basis and query buffers
on the GPU. Its `output` is one vec4 per query for the first four channels, then the next group
of vec4s for additional channels. To extract a mesh from the GPU result, pass
`PlaneWaveGrid.points` to the scalar evaluator, then pass the completed readback to
`grid.extract`. Close the evaluator when its owner stops. For a box beneath
a renderer, pass its inherited `renderer`. The GPU parity smoke is
`tools/run_field_tests.py --id four.spectral-geometry.gpu`.

For a small spectrum, `field.toStackSL()` emits a program that takes the world position
in `input.xyz` and returns the scalar field in all four lanes. That form works with
[StackSL differentiation](stacksl_cheatsheet.md) and bakes in the coefficients. Use the
buffer evaluator for larger spectra or live coefficient animation.

## API reference

- Spectral geometry implementations: [`EpicycleGeometry`](reference/graphics.md#epicycles-kt-epicyclegeometry), [`EpicycleGeometry.torus`](reference/graphics.md#epicycles-kt--epicyclegeometry-companion--torus), [`EpicycleGeometry.fit`](reference/graphics.md#epicycles-kt--epicyclegeometry-companion--fit), [`PhaseClock`](reference/graphics.md#epicycles-kt-phaseclock), [`PhaseClock.phase`](reference/graphics.md#epicycles-kt--phaseclock--phase), [`SphereMap`](reference/graphics.md#spheremap-kt-spheremap), [`SphericalHarmonics`](reference/graphics.md#sphericalharmonics-kt-sphericalharmonics), [`CotangentLaplacian`](reference/graphics.md#manifoldharmonics-kt-cotangentlaplacian), [`CotangentLaplacian.basis`](reference/graphics.md#manifoldharmonics-kt--cotangentlaplacian--basis), [`PlaneWaveField`](reference/graphics.md#planewaves-kt-planewavefield), [`PlaneWaveField.fitDirectional`](reference/graphics.md#planewaves-kt--planewavefield-companion--fitdirectional).

## Where to go next

- [Teichmüller maps](explainer_teichmuller.md): the cotangent Laplacian of a planar mesh as the
  linear Beltrami solver with μ = 0, and the maps of least distortion built on it.
- [Eigendrum](eigendrum.md): the modes of a flat shape held still at its rim, played as a drum.
