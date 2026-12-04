import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val directions = icosphereMesh(subdivisions = 5)
val topology = directions.topology()
val neighbors = Array(directions.vertexCount) { topology.neighbors(it) }
fun edgeKey(a: Int, b: Int): Int = minOf(a, b) * directions.vertexCount + maxOf(a, b)
val edgeRays = topology.edges.map { (a, b) -> directions.position(a).add(directions.position(b)).mul(0.5f) }
val faceEdges = IntArray(directions.indices.size)
val edgesByKey = topology.edges.withIndex().associate { (i, edge) -> edgeKey(edge.first, edge.second) to i }
for (i in faceEdges.indices) {
    val next = if (i % 3 == 2) i - 2 else i + 1
    faceEdges[i] = edgesByKey.getValue(edgeKey(directions.indices[i], directions.indices[next]))
}
val steps = 1800
val saveEvery = 100

fun seedRadius(x: Float, y: Float, z: Float): Double =
    1.0 + 0.15 * sin(3.8 * x + 2.0 * z) * cos(3.4 * y - z) + 0.10 * sin(4.6 * z + y) * cos(2.7 * x - y) + 0.13 * y

data class CoralFrame(val fold: FloatArray, val material: FloatArray)

val seedRadii =
    DoubleArray(directions.vertexCount) { i ->
        seedRadius(directions.x(i), directions.y(i), directions.z(i))
    }
val outward = directions.positions
val foldWarmup = 320

fun physicalSurface(material: FloatArray): TriMesh = TriMesh(
    FloatArray(outward.size) { i -> (outward[i] * (seedRadii[i / 3] + material[i / 3])).toFloat() },
    directions.indices,
)

fun growCoral(
    pressure: Float,
    curvatureBias: Float,
    growthDepth: Float,
    seed: Int,
    lipSpread: Double? = null,
): List<CoralFrame> {
    val random = Random(seed)
    var fold = FloatArray(directions.vertexCount) { (random.nextFloat() - 0.5f) * 0.13f }
    var next = fold.copyOf()
    val material = FloatArray(fold.size)
    val laplacian = FloatArray(fold.size)
    val activity = FloatArray(fold.size)
    val curvature = FloatArray(fold.size)
    val scale = FloatArray(fold.size) { 4f / neighbors[it].size }
    val snapshots = mutableListOf(CoralFrame(fold.copyOf(), material.copyOf()))
    repeat(steps) { step ->
        if (step % 60 == 0) {
            // Observe the grown 3D surface. Average the cotangent curvature over
            // one neighborhood so a single sharp triangle cannot run away.
            val measured = if (lipSpread == null || material.max() < 0.01f) {
                physicalSurface(material).meanCurvature()
            } else {
                    curvatureAtWalls(material, lipSpread)
                }
            for (i in curvature.indices) {
                var bending = abs(measured[i])
                for (j in neighbors[i]) bending += abs(measured[j])
                curvature[i] = (bending / (neighbors[i].size + 1) / 7.0).coerceIn(0.0, 1.0).toFloat()
            }
        }
        for (i in fold.indices) {
            var bend = 0f
            for (j in neighbors[i]) bend += fold[j] - fold[i]
            laplacian[i] = bend * scale[i]
            activity[i] = pressure + curvatureBias * curvature[i]
        }
        val feed = growthDepth / (steps - foldWarmup) * ((step - foldWarmup) / 240f).coerceIn(0f, 1f)
        for (i in fold.indices) {
            val h = fold[i]
            var areaForce = 0f
            var bendForce = 0f
            // Negative tension drives buckling. Bending limits the wavelength
            // while positive folds act as the sites where new material attaches.
            for (j in neighbors[i]) {
                areaForce += 0.5f * (activity[i] + activity[j]) * (h - fold[j])
                bendForce += laplacian[j] - laplacian[i]
            }
            next[i] = h + 0.025f * ((areaForce - bendForce) * scale[i] - 0.12f * h - h * h * h)
            val t = ((h - 0.025f) / 0.14f).coerceIn(0f, 1f)
            val growing = t * t * (3f - 2f * t)
            material[i] += feed * growing * (0.72f + curvatureBias * curvature[i] * 1.4f)
        }
        val previous = fold
        fold = next
        next = previous
        if ((step + 1) % saveEvery == 0) snapshots.add(CoralFrame(fold.copyOf(), material.copyOf()))
    }
    return snapshots
}

fun relief(snapshots: List<CoralFrame>, growth: Double, ribs: Double, tolerance: Double): TriMesh {
    val frame = growth.coerceIn(0.0, 1.0) * snapshots.lastIndex
    val left = frame.toInt().coerceAtMost(snapshots.lastIndex - 1)
    val fraction = (frame - left).toFloat()
    val before = snapshots[left]
    val after = snapshots[left + 1]
    val folds = FloatArray(directions.vertexCount) { i -> before.fold[i] + fraction * (after.fold[i] - before.fold[i]) }
    val material =
        FloatArray(directions.vertexCount) { i ->
            before.material[i] + fraction * (after.material[i] - before.material[i])
        }
    fun radius(point: Vec3, field: Float, deposit: Float): Double {
        val x = point.x
        val y = point.y
        val z = point.z
        val crest = (field * 2.0).coerceIn(0.0, 1.0)
        val ribsAcross = maxOf(cos(66.0 * x + 21.0 * z), cos(61.0 * z - 27.0 * y)).coerceAtLeast(0.0).pow(4)
        val ribHeight = ribs * 0.016 * crest * ribsAcross * (deposit * 5f).coerceAtMost(1f)
        return seedRadius(x, y, z) + deposit + ribHeight
    }

    val builder = TriMeshBuilder()
    val radii = DoubleArray(directions.vertexCount)
    for (i in radii.indices) {
        val ray = directions.position(i)
        val r = radius(ray, folds[i], material[i])
        radii[i] = r
        builder.vertex(ray.x * r, ray.y * r, ray.z * r)
    }
    val midpoints = IntArray(topology.edgeCount) { -1 }
    for ((edge, ends) in topology.edges.withIndex()) {
        val (a, b) = ends
        val averageRay = edgeRays[edge]
        val ray = vec(averageRay).normalize()
        val field = (folds[a] + folds[b]) * 0.5f
        val deposit = (material[a] + material[b]) * 0.5f
        val target = radius(ray, field, deposit)
        // This ray crosses the old straight edge at the harmonic mean radius,
        // scaled by the length of the unnormalized ray.
        val chord = averageRay.length() * (2.0 * radii[a] * radii[b] / (radii[a] + radii[b]))
        val error = target - chord
        val deviation = abs(error)
        if (deviation > tolerance) {
            val blend = ((deviation - tolerance) / tolerance).coerceAtMost(1.0)
            val r = chord + error * blend
            midpoints[edge] = builder.vertex(ray.x * r, ray.y * r, ray.z * r)
        }
    }
    for (face in 0 until directions.triangleCount) {
        val start = face * 3
        val corners = intArrayOf(directions.ia(face), directions.ib(face), directions.ic(face))
        val cuts = IntArray(3) { midpoints[faceEdges[start + it]] }
        when (cuts.count { it >= 0 }) {
            0 -> builder.triangle(corners[0], corners[1], corners[2])
            3 -> {
                for (i in corners.indices) builder.triangle(corners[i], cuts[i], cuts[i.plus(2).mod(3)])
                builder.triangle(cuts[0], cuts[1], cuts[2])
            }
            else -> {
                // Rotate so the first split follows an unsplit edge.
                val firstEdge = when {
                    cuts[0] >= 0 && cuts[2] < 0 -> 0
                    cuts[1] >= 0 && cuts[0] < 0 -> 1
                    else -> 2
                }
                val secondEdge = firstEdge.inc().mod(3)
                val a = corners[firstEdge]
                val b = corners[secondEdge]
                val c = corners[firstEdge.plus(2).mod(3)]
                val ab = cuts[firstEdge]
                val bc = cuts[secondEdge]
                if (bc < 0) {
                    builder.triangle(a, ab, c)
                    builder.triangle(ab, b, c)
                } else {
                    builder.triangle(ab, b, bc)
                    builder.quad(a, ab, bc, c)
                }
            }
        }
    }
    return builder.build().withVertexNormals()
}

/*
A contour wall lives in the cone over one seed triangle. Its cross section
between scale levels joins opposite sides of that cone. The upper levels
can widen the lip into the channel without crossing the neighboring wall.
*/
fun undercutWalls(snapshots: List<CoralFrame>, growth: Double, lip: Double): TriMesh {
    val frame = growth.coerceIn(0.0, 1.0) * snapshots.lastIndex
    val left = frame.toInt().coerceAtMost(snapshots.lastIndex - 1)
    val fraction = (frame - left).toFloat()
    val before = snapshots[left].material
    val after = snapshots[left + 1].material
    val deposit = FloatArray(before.size) { i -> before[i] + fraction * (after[i] - before[i]) }
    return contourWalls(deposit, lip)
}

fun curvatureAtWalls(deposit: FloatArray, lip: Double): DoubleArray {
    val samples = IntArray(topology.edgeCount) { -1 }
    val surface = contourWalls(deposit, lip, samples)
    val measured = surface.meanCurvature()
    val totals = DoubleArray(deposit.size) { abs(measured[it]) }
    val counts = IntArray(deposit.size) { 1 }
    for (edge in samples.indices) {
        val sample = samples[edge]
        if (sample < 0) continue
        val (a, b) = topology.edges[edge]
        val bending = abs(measured[sample])
        totals[a] += bending
        totals[b] += bending
        counts[a]++
        counts[b]++
    }
    return DoubleArray(deposit.size) { totals[it] / counts[it] }
}

fun contourWalls(deposit: FloatArray, lip: Double, lipSamples: IntArray? = null): TriMesh {
    val height = deposit.max()
    val seedMesh = physicalSurface(FloatArray(directions.vertexCount))
    if (height < 0.0001f) return seedMesh.withVertexNormals()

    val cutoff = 0.40f * height
    val high = BooleanArray(deposit.size) { deposit[it] > cutoff }
    val scales = doubleArrayOf(1.0, 1.0 + 0.14 * height, 1.0 + 0.72 * height, 1.0 + 0.93 * height, 1.0 + height)
    val flare = doubleArrayOf(0.0, 0.08, 0.28, 1.0, 0.70)
    val builder = TriMeshBuilder()
    for (i in high.indices) {
        val p = seedMesh.position(i)
        builder.vertex(p.mul(if (high[i]) scales.last().toFloat() else 1f))
    }

    val crossings = arrayOfNulls<IntArray>(topology.edgeCount)
    for ((edge, ends) in topology.edges.withIndex()) {
        val (a, b) = ends
        if (high[a] == high[b]) continue
        val low = if (high[a]) b else a
        val upper = if (high[a]) a else b
        val lowPoint = seedMesh.position(low)
        val highPoint = seedMesh.position(upper)
        val boundary = ((cutoff - deposit[low]) / (deposit[upper] - deposit[low])).coerceIn(0.005f, 0.995f)
        crossings[edge] =
            IntArray(scales.size) { band ->
                // Both sides of a channel can move their boundary toward the same
                // low vertex. This bound keeps the channel open at all levels.
                val t = (boundary * (1.0 - 0.72 * lip * flare[band])).toFloat()
                builder.vertex(vec(lowPoint).lerp(highPoint, t).mul(scales[band].toFloat()))
            }
        if (lipSamples != null) lipSamples[edge] = checkNotNull(crossings[edge])[3]
    }

    for (face in 0 until directions.triangleCount) {
        val start = face * 3
        val ground = mutableListOf<Int>()
        val roof = mutableListOf<Int>()
        var entering: IntArray? = null
        var leaving: IntArray? = null
        for (side in 0..2) {
            val a = directions.indices[start + side]
            if (high[a]) roof.add(a) else ground.add(a)
            val cut = crossings[faceEdges[start + side]] ?: continue
            ground.add(cut.first())
            roof.add(cut.last())
            if (high[a]) leaving = cut else entering = cut
        }
        if (ground.isNotEmpty()) builder.polygon(ground)
        if (roof.isNotEmpty()) builder.polygon(roof)
        val entry = entering ?: continue
        val exit = checkNotNull(leaving)
        for (band in 0 until scales.lastIndex) {
            builder.quad(exit[band], entry[band], entry[band + 1], exit[band + 1])
        }
    }
    return builder.build().withVertexNormals()
}

val seedArea = physicalSurface(FloatArray(directions.vertexCount)).surfaceArea()

var growth = 1.0
var pressure = 1.08
var bias = 0.44
var depth = 0.78
var ribs = 0.72
var seed = 11
var tolerance = 0.002
var lip = 0.80
var undercut = true
var wireframe = false
controlGroup(columns = 2) {
    slider("Growth stage", 0.0, 1.0, 0.001, growth) { growth = it }
    slider("Area pressure", 0.60, 1.48, 0.01, pressure) { pressure = it }
    slider("Curvature bias", 0.0, 0.55, 0.01, bias) { bias = it }
    slider("Growth depth", 0.0, 1.25, 0.01, depth) { depth = it }
    slider("Crest ribs", 0.0, 1.0, 0.01, ribs) { ribs = it }
    slider("Refinement tolerance", 0.001, 0.012, 0.001, tolerance) { tolerance = it }
    slider("Seed", 1.0, 99.0, 1.0, seed.toDouble()) { seed = it.toInt() }
    slider("Lip spread", 0.0, 1.0, 0.01, lip) { lip = it }
    checkbox("Undercut walls", initialValue = undercut) { undercut = it }
    checkbox("Show triangulation") { wireframe = it }
}
displayOpen("controls")

frames {
    var parameters = [pressure, bias, depth, seed.toDouble(), if (undercut) lip else -1.0]
    var history = withContext(Dispatchers.Default) {
        growCoral(
            parameters[0].toFloat(),
            parameters[1].toFloat(),
            parameters[2].toFloat(),
            parameters[3].toInt(),
            parameters[4].takeIf { it >= 0.0 },
        )
    }
    var previous: List<Double> = emptyList()
    while (true) {
        val requested = [pressure, bias, depth, seed.toDouble(), if (undercut) lip else -1.0]
        val changed = requested != parameters
        if (changed) {
            history = withContext(Dispatchers.Default) {
                growCoral(
                    requested[0].toFloat(),
                    requested[1].toFloat(),
                    requested[2].toFloat(),
                    requested[3].toInt(),
                    requested[4].takeIf { it >= 0.0 },
                )
            }
            parameters = requested
        }
        val view = [growth, ribs, tolerance, if (wireframe) 1.0 else 0.0, lip, if (undercut) 1.0 else 0.0]
        if (changed || view != previous) {
            val mesh = withContext(Dispatchers.Default) {
                if (view[5] == 1.0) undercutWalls(history, view[0], view[4])
                else relief(history, view[0], view[1], view[2])
            }
            three(name = "brain-coral", width = 860, height = 650) {
                background("#080808")
                helpers(false)
                studio(ground = false, grid = false, shadows = false)
                camera(yaw = -16.0, pitch = 18.0, padding = 1.04)
                val areaRatio = mesh.surfaceArea() / seedArea
                panel(
                    title = "Brain coral",
                    caption = "${areaRatio.f3}× seed surface area · ${mesh.triangleCount} triangles",
                )
                mesh(mesh, wireframe = view[3] == 1.0, id = "coral")
            }
            if (previous.isEmpty()) displayOpen("main")
            previous = view
        }
        delay(100)
    }
}
