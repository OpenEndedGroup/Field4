import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A coral head grows one ring at a time. Every ring has its own height, so
// neighboring faces occupy disjoint height slabs even when a lip curls outward.
data class CoralSettings(
    val height: Double,
    val feed: Double,
    val curvature: Double,
    val fluting: Double,
    val wave: Double,
    val edgeLength: Double,
)

data class CoralRing(val y: Double, val radius: Double)

fun profile(settings: CoralSettings): List<CoralRing> {
    val rings = mutableListOf(CoralRing(0.0, 0.34), CoralRing(0.11, 0.42), CoralRing(0.22, 0.47))
    val steps = 45
    for (step in 0 until steps) {
        val last = rings.last()
        val before = rings[rings.lastIndex - 1]
        val back = rings[rings.lastIndex - 2]
        val slope = (last.radius - before.radius) / (last.y - before.y)
        val previousSlope = (before.radius - back.radius) / (before.y - back.y)
        // Signed meridian bending and azimuthal curvature of a surface of revolution.
        val second = (slope - previousSlope) / (last.y - back.y) * 2.0
        val mean = (1.0 / (last.radius * sqrt(1.0 + slope * slope)) - second / (1.0 + slope * slope).pow(1.5)) * 0.5
        val progress = (step + 1.0) / steps
        val pulse = 0.25 + 0.75 * sin(2.5 * PI * progress).pow(4.0)
        val nutrient = settings.feed * sin(PI * progress).pow(2.0) * pulse
        val response = tanh(settings.curvature * mean.coerceIn(-4.0, 4.0))
        val nextRadius = (last.radius + 0.035 * (0.22 + nutrient + 0.7 * response)).coerceAtLeast(0.12)
        rings.add(CoralRing(last.y + settings.height / steps, nextRadius))
    }
    return rings
}

fun subdivideProfile(profile: List<CoralRing>, maxEdge: Double): List<CoralRing> {
    val result = mutableListOf(profile.first())
    for (i in 1 until profile.size) {
        val a = profile[i - 1]
        val b = profile[i]
        val length = hypot(b.radius - a.radius, b.y - a.y)
        val parts = ceil(length / maxEdge).toInt().coerceAtLeast(1)
        for (part in 1..parts) {
            val t = part.toDouble() / parts
            result.add(CoralRing(a.y + t * (b.y - a.y), a.radius + t * (b.radius - a.radius)))
        }
    }
    return result
}

fun coralMesh(rings: List<CoralRing>, settings: CoralSettings, stage: Double = 1.0): TriMesh {
    val builder = TriMeshBuilder()
    val seedHeight = 0.22
    val fullHeight = rings.last().y
    val tipHeight = (seedHeight + stage.coerceIn(0.0, 1.0) * (fullHeight - seedHeight)).toFloat()
    val positions = mutableListOf<Vec3>()
    fun vertex(point: Vec3): Int {
        positions.add(point)
        return builder.vertex(point)
    }

    fun ringVertices(ring: CoralRing, count: Int): IntArray {
        val phase = settings.wave * 2.0 * PI * ring.y / fullHeight
        val maturity = (ring.y / fullHeight).coerceIn(0.0, 1.0)
        return IntArray(count) { side ->
            val angle = 2.0 * PI * side / count
            val ruffle = 0.68 * sin(7.0 * angle + phase) + 0.32 * cos(11.0 * angle - 0.7 * phase)
            val radius = ring.radius * (1.0 + settings.fluting * maturity * ruffle)
            vertex(vec(radius * cos(angle), ring.y, radius * sin(angle)))
        }
    }

    var sides = 24
    var lower = ringVertices(rings.first(), sides)
    val bottom = vertex(vec(0, rings.first().y, 0))
    for (side in lower.indices) builder.triangle(bottom, lower[side], lower[(side + 1) % sides])

    for (ring in rings.drop(1)) {
        // Split the front when its circumference outgrows the requested spacing.
        val desired = 2.0 * PI * ring.radius * (1.0 + settings.fluting) / settings.edgeLength
        val split = sides < 384 && desired > sides
        val upper = ringVertices(ring, if (split) sides * 2 else sides)
        val clipped = ring.y.toFloat() > tipHeight
        val cuts = mutableMapOf<Pair<Int, Int>, Int>()
        val tip = if (clipped) vertex(vec(0, tipHeight, 0)) else -1

        fun cut(a: Int, b: Int): Int = cuts.getOrPut(minOf(a, b) to maxOf(a, b)) {
            val p = positions[a]
            val q = positions[b]
            val t = (tipHeight - p.y).toDouble() / (q.y - p.y)
            vertex(vec(p.x + t * (q.x - p.x), tipHeight, p.z + t * (q.z - p.z)))
        }

        fun face(a: Int, b: Int, c: Int) {
            if (!clipped) {
                builder.triangle(a, b, c)
                return
            }
            val corners = [a, b, c]
            val polygon = mutableListOf<Int>()
            var entering = -1
            var leaving = -1
            for (i in corners.indices) {
                val from = corners[i]
                val to = corners[(i + 1) % 3]
                val fromInside = positions[from].y < tipHeight
                val toInside = positions[to].y < tipHeight
                if (fromInside) polygon.add(from)
                if (fromInside != toInside) {
                    val crossing = cut(from, to)
                    polygon.add(crossing)
                    if (fromInside) leaving = crossing else entering = crossing
                }
            }
            builder.polygon(polygon)
            // The cap reverses the cut edge of the side face.
            builder.triangle(tip, entering, leaving)
        }

        for (side in lower.indices) {
            val next = (side + 1) % sides
            if (split) {
                val middle = upper[2 * side + 1]
                face(lower[side], upper[2 * side], middle)
                face(lower[side], middle, lower[next])
                face(lower[next], middle, upper[2 * next])
            } else {
                face(lower[side], upper[side], lower[next])
                face(lower[next], upper[side], upper[next])
            }
        }
        if (clipped) {
            // Upper ring vertices lie outside the visible surface.
            val mesh = builder.build()
            return mesh.removeUnusedVertices().withVertexNormals()
        }
        lower = upper
        sides = upper.size
        if (ring.y.toFloat() == tipHeight) break
    }
    val top = builder.vertex(0, tipHeight, 0)
    for (side in lower.indices) builder.triangle(lower[side], top, lower[(side + 1) % sides])
    return builder.build().withVertexNormals()
}

var stage = 0.88
var settings = CoralSettings(height = 2.8, feed = 1.5, curvature = 0.22, fluting = 0.29, wave = 0.15, edgeLength = 0.22)
var wireframe = false
controlGroup(columns = 2) {
    slider("Growth stage", 0.0, 1.0, 0.001, stage) { stage = it }
    slider("Height", 1.0, 4.0, 0.01, settings.height) { settings = settings.copy(height = it) }
    slider("Tip feeding", 0.0, 4.0, 0.01, settings.feed) { settings = settings.copy(feed = it) }
    slider("Curvature response", -0.7, 0.7, 0.01, settings.curvature) { settings = settings.copy(curvature = it) }
    slider("Fluting", 0.0, 0.35, 0.01, settings.fluting) { settings = settings.copy(fluting = it) }
    slider("Flute drift", -2.0, 2.0, 0.01, settings.wave) { settings = settings.copy(wave = it) }
    slider("Target edge length", 0.08, 0.5, 0.01, settings.edgeLength) { settings = settings.copy(edgeLength = it) }
    checkbox("Show triangulation") { wireframe = it }
}
displayOpen("controls")

frames {
    var active = settings
    var rings = withContext(Dispatchers.Default) { subdivideProfile(profile(active), active.edgeLength) }
    var oldStage = -1.0
    var oldWireframe = false
    while (true) {
        val requested = settings
        val changed = requested != active
        if (changed) {
            rings = withContext(Dispatchers.Default) { subdivideProfile(profile(requested), requested.edgeLength) }
            active = requested
        }
        val playhead = stage
        if (changed || playhead != oldStage || wireframe != oldWireframe) {
            val surface = coralMesh(rings, active, playhead)
            three(name = "coral-growth", width = 850, height = 450) {
                background("#080808")
                helpers(false)
                studio(ground = false, grid = false, shadows = false)
                panel(
                    title = "Coral growth",
                    caption = "${(100 * playhead).toInt()}% grown · ${surface.triangleCount} triangles",
                )
                mesh(surface, wireframe = wireframe, id = "coral")
            }
            if (oldStage < 0.0) displayOpen("main")
            oldStage = playhead
            oldWireframe = wireframe
        }
        delay(70)
    }
}
