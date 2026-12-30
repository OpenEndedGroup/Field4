package afield.graphics.lighting

import afield.app.protocol.Rect
import afield.document.graph.Box
import afield.geometry.path.FLine
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.math.linalg.vec
import afield.ui.notation.Mark
import afield.ui.notation.Notation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DrawnLightTest {

    private fun line(x0: Double, y0: Double, x1: Double, y1: Double) = FLine().moveTo(x0, y0).lineTo(x1, y1)

    /** A lamp, two walls and a filter, drawn at any size. */
    private fun room(n: Int): LightScene {
        val s = LightScene(n, n, Rect(0.0, 0.0, 100.0, 100.0))
        s.lamp(25, 40, radius = 5, brightness = 20)
        s.lamp(line(70.0, 85.0, 90.0, 85.0), vec(0.4, 0.6, 1.0), brightness = 8, thickness = 3)
        s.wall(line(50.0, 10.0, 50.0, 45.0), thickness = 4)
        s.wall(line(60.0, 70.0, 40.0, 90.0), thickness = 4)
        s.filter(line(50.0, 48.0, 50.0, 66.0), vec(1.0, 0.3, 0.2), thickness = 4)
        return s
    }

    private class Errors(val rms: Double, val worst: Double, val mean: Double)

    /** Over the clear cells of a coarse lattice, the red channel's error, and its true mean. */
    private fun errors(scene: LightScene, field: LightField, step: Int, reference: Map<Int, Float>): Errors {
        var sum = 0.0; var worst = 0.0; var mean = 0.0
        for ((i, truth) in reference) {
            val e = abs(field.mean[i * 3] - truth).toDouble()
            sum += e * e; worst = max(worst, e); mean += truth
        }
        return Errors(sqrt(sum / reference.size), worst, mean / reference.size)
    }

    private fun reference(scene: LightScene, step: Int): Map<Int, Float> {
        val packed = scene.packed()
        val cells = (step / 2 until scene.height step step).flatMap { y -> (step / 2 until scene.width step step).map { x -> y * scene.width + x } }
            .filter { packed[it] ushr 27 == 0 }
        return cells.parallelStream().map { it to referenceLight(scene, packed, it % scene.width, it / scene.width, 4096).x }.toList().toMap()
    }

    @Test
    fun packedColoursComeBack() {
        for (v in listOf(0f, 1e-4f, 0.02f, 0.5f, 1f, 1.999f, 12f, 511f, 40000f)) {
            val p = packLight(v, v / 3, 0f)
            assertEquals(v, unpackLight(p, 0), max(v / 256f, 1e-6f), "red $v")
            assertEquals(v / 3, unpackLight(p, 1), max(v / 256f, 1e-6f), "green of $v")
            assertEquals(0f, unpackLight(p, 2))
        }
    }

    @Test
    fun directionsCoverTheBin() {
        for (refinement in listOf(0.0, 0.5, 1.0)) for (k in listOf(1, 3, 8, 16)) {
            val d = SweepDirections(k, refinement)
            assertEquals(1f, d.weights.sum(), 1e-5f)
            assertTrue(d.angles.toList() == d.angles.sorted() && d.angles.first() > 0 && d.angles.last() < PI / 4)
        }
        // the frames share out the finer directions, each taking every one of its own
        for (n in 1..MAX_LIGHT_FRAMES) {
            val dealt = List(n) { SweepDirections(3, 0.5, it, n) }
            val whole = SweepDirections(3 * min(n, 5), 0.5)
            for (d in dealt) assertEquals(1f, d.weights.sum(), 1e-5f)
            val all = dealt.flatMap { it.angles.toList() }.sorted()
            assertEquals(3 * n, all.toSet().size, "$n frames")
            if (n <= 5) for ((a, b) in all.zip(whole.angles.toList())) assertEquals(b, a, 1e-12)
        }
        // the eight bins point eight ways
        val d = SweepDirections(1)
        assertEquals(8, (0 until 8).map { ((d.angle(it, 0) + 2 * PI) % (2 * PI) * 1000).toInt() }.toSet().size)
    }

    @Test
    fun evenLightStaysEven() {
        val s = LightScene(70, 50)
        s.ambient = vec(1.0, 0.5, 0.25)
        val f = sweepLight(s)
        for (i in 0 until 70 * 50) {
            assertEquals(1f, f.mean[i * 3], 1e-3f)
            assertEquals(0.25f, f.mean[i * 3 + 2], 1e-3f)
        }
        assertEquals(1f, referenceLight(s, 20, 20, 64).x, 1e-4f)
    }

    @Test
    fun theReferenceIsTheGeometry() {
        val s = LightScene(400, 400)
        s.lamp(200, 200, radius = 20, brightness = 10)
        for (d in listOf(40, 80, 160)) {
            // from the middle of a cell; the lamp's soft edge makes it a little wider than drawn
            val truth = 10 * asin(20.0 / (d - 0.5)) / PI
            assertEquals(truth, referenceLight(s, 199 + d, 199, 20000).x.toDouble(), truth * 0.035, "at $d cells")
        }
    }

    @Test
    fun theSweepApproachesTheReference() {
        println("size  directions  refinement  softness   rms/mean  worst/mean")
        val rms = HashMap<Int, Double>()
        for (n in listOf(128, 256, 512)) {
            val s = room(n)
            val truth = reference(s, n / 32)
            for (k in listOf(3, 8, 16)) for (refinement in listOf(0.0, 0.5, 1.0)) for (softness in listOf(0.0, 0.5, 1.0, 2.0)) {
                val e = errors(s, sweepLight(s, SweepDirections(k, refinement), softness), n / 32, truth)
                println("%4d  %10d  %10.1f  %8.1f  %9.4f  %10.4f".format(n, k, refinement, softness, e.rms / e.mean, e.worst / e.mean))
                if (k == 8 && refinement == 0.5 && softness == 2.0) rms[n] = e.rms / e.mean
            }
            for (k in listOf(3, 4, 8)) {
                val e = errors(s, sweepLight(s, SweepDirections(k, 0.0), softness = 0.0, frames = 4), n / 32, truth)
                println("%4d  %10d  averaged over 4 frames, unblurred  %9.4f  %10.4f".format(n, k, e.rms / e.mean, e.worst / e.mean))
                assertTrue(e.rms / e.mean < 0.05, "$k directions over 4 frames at $n cells")
            }
        }
        for ((n, e) in rms) assertTrue(e < 0.05, "at $n cells the rms error is $e of the mean light")
    }

    /**
     * What averaging frames does to the picture, in 8-bit levels as shown, against light in 128 directions
     * to the bin: with the drawing still, and with its lamp moving two cells a frame. Averaged, the directions
     * are evenly spaced, as [LitDrawing] has them; a single frame has them packed to the edge, as it needs.
     */
    @Test
    fun averagedFramesHaveFewerStreaks() {
        val exposure = 2.2f
        fun scene(x: Double) = LightScene(300, 200).also { s ->
            s.lamp(x, 73, radius = 6, brightness = 14)
            for (i in 0..3) s.wall(line(166.0, 20.0 + i * 37, 166.0, 38.0 + i * 37), thickness = 5)
        }
        fun shown(v: Float) = 255 * (1 - exp(-exposure * v)).pow(1 / 2.2f)
        fun apart(a: LightField, b: LightField): Double {
            var sum = 0.0
            for (i in 0 until 300 * 200) (shown(a.mean[i * 3]) - shown(b.mean[i * 3])).let { sum += it * it }
            return sqrt(sum / (300 * 200))
        }
        fun truth(s: LightScene) = sweepLight(s, SweepDirections(16), softness = 0.0, frames = 8)
        val still = scene(73.0)
        val stillTruth = truth(still)
        val moving = List(12) { scene(60.0 + 2 * it) }
        val movingTruth = truth(moving.last())
        println("directions  frames  softness   still  moving   (8-bit levels, rms)")
        val found = HashMap<Triple<Int, Int, Double>, Pair<Double, Double>>()
        for (k in listOf(3, 4, 8)) for (n in listOf(1, 2, 4, 8)) for (softness in listOf(0.0, 0.5, 1.0, 2.0)) {
            val refinement = if (n == 1) 0.5 else 0.0
            val s = apart(sweepLight(still, SweepDirections(k, refinement), softness, frames = n), stillTruth)
            val trail = averageLight(List(n) { back -> sweepLight(moving[11 - back], SweepDirections(k, refinement, back, n), softness) })
            val m = apart(trail, movingTruth)
            println("%10d  %6d  %8.1f  %6.2f  %6.2f".format(k, n, softness, s, m))
            found[Triple(k, n, softness)] = s to m
        }
        val (still1, moving1) = found.getValue(Triple(8, 1, 2.0))
        val (still4, moving4) = found.getValue(Triple(8, 4, 0.0))
        assertTrue(still4 < still1 / 3 && moving4 < moving1, "averaged: $still4 still, $moving4 moving; one blurred frame: $still1, $moving1")
    }

    /**
     * A strip lamp, a wall with one edge, and a line of eyes behind it. What each eye sees of the
     * lamp is an angle found with a ruler: full light, a ramp, then dark.
     */
    private fun penumbra(directions: SweepDirections): Pair<Double, String> {
        val s = LightScene(300, 300)
        s.lamp(line(40.0, 130.0, 40.0, 170.0), brightness = 10, thickness = 4)
        s.wall(line(120.0, 150.0, 120.0, 320.0), thickness = 4)
        val f = sweepLight(s, directions)
        var sum = 0.0; var peak = 0.0
        val rows = StringBuilder()
        for (y in 60 until 280 step 10) {
            val ey = y + 0.5
            // the lamp's face, x = 42, spans 128..172 with its round ends
            fun angle(to: Double) = atan2(to - ey, 250.5 - 42.0)
            val edge = atan2(148.0 - ey, 250.5 - 118.0)
            val seen = max(0.0, min(angle(172.0), edge) - angle(128.0))
            val truth = 10 * seen / (2 * PI)
            val got = f.at(250.5, ey).red.toDouble()
            sum += (got - truth) * (got - truth); peak = max(peak, truth)
            rows.append("%4d %.4f %.4f\n".format(y, truth, got))
        }
        return sqrt(sum / 22) / peak to rows.toString()
    }

    @Test
    fun aPenumbraFallsWhereARulerPutsIt() {
        val (error, rows) = penumbra(SweepDirections(8))
        println("penumbra, rms error $error of the full light\n   y  ruler  swept\n$rows")
        assertTrue(error < 0.08, "rms error $error")
        // the same check with the two interpolation weights the wrong way round has to fail
        val wrong = SweepDirections(8).also { d -> for (k in d.slopes.indices) d.slopes[k] = 1 - d.slopes[k] }
        val (bad, _) = penumbra(wrong)
        println("with the weights swapped: $bad")
        assertTrue(bad > 0.12, "swapped weights went unnoticed: $bad")
    }

    /** What an animal steers by: from anywhere round it, the light points back at the lamp. */
    @Test
    fun towardPointsAtTheLamp() {
        val s = LightScene(300, 300)
        s.lamp(150, 150, radius = 14, brightness = 10)
        val f = sweepLight(s)
        val off = (0 until 48).map { i ->
            val a = 2 * PI * i / 48
            val x = 150 + 90 * cos(a)
            val y = 150 + 90 * sin(a)
            val t = f.at(x, y).toward
            // the cell's centre, as seen from the lamp's
            val truth = atan2(150 - (floor(y) + 0.5), 150 - (floor(x) + 0.5))
            abs(Math.toDegrees(Math.IEEEremainder(atan2(t.y.toDouble(), t.x.toDouble()) - truth, 2 * PI)))
        }
        println("toward, degrees off the lamp: mean ${off.average()}, worst ${off.max()}")
        // the middles of the eight bins alone would be up to 22 degrees out
        assertTrue(off.max() < 6.0, "worst ${off.max()} degrees")
    }

    @Test
    fun aFilterColoursTheLightBehindIt() {
        val s = LightScene(200, 100)
        s.lamp(20, 50, radius = 8, brightness = 20)
        s.filter(line(100.0, 0.0, 100.0, 100.0), vec(1.0, 0.25, 0.0), thickness = 6)
        val l = sweepLight(s).at(150, 50)
        assertEquals(0.25f, l.green / l.red, 0.03f)
        assertTrue(l.blue < l.red * 0.02f)
        assertTrue(l.toward.x < 0 && abs(l.toward.y) < 0.05f * abs(l.toward.x), "the light comes from the left: $l")
    }

    @Test
    fun aFilledShapeIsSolidAndHolesAreOpen() {
        val s = LightScene(100, 100)
        val ring = FLine().moveTo(20, 20).lineTo(80, 20).lineTo(80, 80).lineTo(20, 80).close()
            .moveTo(35, 35).lineTo(65, 35).lineTo(65, 65).lineTo(35, 65).close()
        ring.filled = true
        ring.stroked = false
        s.wall(ring)
        val p = s.packed()
        assertTrue(p[27 * 100 + 27] != 0 && p[50 * 100 + 72] != 0)
        assertEquals(0, p[50 * 100 + 50])
        assertEquals(0, p[10 * 100 + 10])
        assertTrue(s.isClear(50, 50) && !s.isClear(27, 27) && !s.isClear(-3, 50))
        s.clear()
        assertTrue(s.isClear(27, 27) && s.packed().take(100 * 100).all { it == 0 }, "clear() empties what was drawn")
    }

    @Test
    fun aBounceLightsWhatTheLampCannotSee() {
        val s = LightScene(160, 160)
        s.lamp(40, 40, radius = 8, brightness = 30)
        s.wall(line(80.0, 0.0, 80.0, 100.0), thickness = 6)
        s.wall(line(0.0, 156.0, 160.0, 156.0), thickness = 8, color = vec(0.9, 0.9, 0.9))
        val direct = sweepLight(s).at(140, 30).level
        val bounced = sweepLight(s, bounces = 1).at(140, 30).level
        println("behind the wall: direct $direct, one bounce $bounced")
        assertTrue(bounced > direct * 1.5f && bounced > 1e-3f)
    }

    @Test
    fun marksAreLampsWallsAndFilters() {
        val view = Notation(Box("root"))
        fun mark(json: String) = Mark(Json.parseToJsonElement(json).jsonObject, view)
        val s = LightScene(200, 100)
        s.marks([
            mark("""{"id":"l","type":"freedraw","x":20,"y":20,"points":[[0,0],[0,60]],"strokeColor":"#ffc078","strokeWidth":2,"opacity":100}"""),
            mark("""{"id":"w","type":"line","x":100,"y":0,"points":[[0,0],[0,40]],"strokeColor":"#1e1e1e","strokeWidth":2,"opacity":100}"""),
            mark("""{"id":"f","type":"rectangle","x":95,"y":50,"width":10,"height":50,"strokeColor":"#1e1e1e","backgroundColor":"#2f9e44","opacity":40}"""),
            mark("""{"id":"t","type":"text","x":150,"y":50,"width":40,"height":20,"text":"note","strokeColor":"#e03131","opacity":100}"""),
        ], brightness = 20)
        val p = s.packed()
        val n = 200 * 100
        fun emits(x: Int, y: Int) = p[n + y * 200 + x] != 0
        fun density(x: Int, y: Int, c: Int) = unpackLight(p[y * 200 + x], c)
        assertTrue(emits(20, 50), "a coloured stroke is a lamp")
        assertTrue(!emits(100, 20) && density(100, 20, 1) > 8f, "a black one is a wall")
        assertTrue(!emits(100, 70) && density(100, 70, 0) > density(100, 70, 1) && density(100, 70, 1) < 1f, "a faint colour is a filter")
        assertEquals(0, p[60 * 200 + 160], "text is left out")
        s.clear()
        s.marks([mark("""{"id":"l","type":"freedraw","x":1010,"y":510,"points":[[0,0],[0,30]],"strokeColor":"#ffc078","strokeWidth":2,"opacity":100}""")], within = Rect(1000.0, 500.0, 100.0, 50.0))
        assertTrue(!s.isClear(20, 30), "a part of the layer is stretched over the grid")
    }
}
