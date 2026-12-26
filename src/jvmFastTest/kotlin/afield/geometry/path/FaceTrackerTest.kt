package afield.geometry.path

import afield.geometry.path.LineArrangementTest.Companion.circle
import afield.geometry.path.LineArrangementTest.Companion.rect
import afield.geometry.path.LineArrangementTest.Companion.segment
import afield.geometry.path.LineArrangementTest.Companion.tangle
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [FaceTracker]: faces keep their numbers through motion, splits and joins, measured on moving random drawings. */
class FaceTrackerTest {
    /** a closed curve whose points each circle slowly round their own centre. */
    private fun drifting(seed: Int, points: Int, time: Double): FLine {
        val rnd = Random(seed)
        val p = List(points) {
            val x = rnd.nextDouble(-100.0, 100.0); val y = rnd.nextDouble(-100.0, 100.0); val r = rnd.nextDouble(10.0, 40.0); val phase = rnd.nextDouble(2 * PI)
            doubleArrayOf(x + r * cos(time + phase), y + r * sin(time + phase))
        }
        val f = FLine().moveTo(p[0][0], p[0][1])
        for (i in p.indices) {
            val a = p[(i + points - 1) % points]; val b = p[i]; val c = p[(i + 1) % points]; val d = p[(i + 2) % points]
            f.cubicTo(b[0] + (c[0] - a[0]) / 6, b[1] + (c[1] - a[1]) / 6, c[0] - (d[0] - b[0]) / 6, c[1] - (d[1] - b[1]) / 6, c[0], c[1])
        }
        return f.close()
    }

    @Test
    fun aRigidMoveKeepsEveryFace() {
        for (seed in 1..50) {
            val rnd = Random(seed)
            val lines = List(3) { tangle(rnd, 7, 100.0) } + segment(-90.0, -80.0, 80.0, 90.0)
            val tracker = FaceTracker()
            val before = tracker.follow(lines.arrangement())
            val centre = tracker.drawing!!.faces.map { it.inside }
            fun moved(p: Vec3) = Vec3(500 + p.x * 0.8f - p.y * 0.6f, -300 + p.x * 0.6f + p.y * 0.8f, 0f)
            val after = tracker.follow(lines.map { it.transform(::moved) }.arrangement())
            assertEquals(before.toSet(), after.toSet(), "seed $seed"); assertTrue(tracker.born.isEmpty() && tracker.died.isEmpty())
            for ((i, c) in centre.withIndex()) {
                val f = tracker.drawing!!.faces[i]
                if (f.area < 1) continue
                val p = moved(Vec3(c.x, c.y, 0f))
                assertEquals(before[i], tracker.id(tracker.drawing!!.faceAt(afield.math.linalg.Vec2(p.x, p.y))), "seed $seed, face $i")
            }
        }
    }

    @Test
    fun birthsSplitsAndDeaths() {
        val tracker = FaceTracker()
        fun at(x: Double) = listOf(circle(0.0, 0.0, 50.0), circle(x, 0.0, 30.0)).arrangement()
        val apart = tracker.follow(at(100.0)); assertEquals(2, apart.size)
        val meeting = tracker.follow(at(75.0)); assertEquals(1, tracker.born.size); assertTrue(meeting.toList().containsAll(apart.toList()))
        assertContentEquals(intArrayOf(1, 1), tracker.born[0].winding)
        tracker.follow(at(100.0)); assertEquals(1, tracker.died.size); assertEquals(apart.toSet(), tracker.drawing!!.faces.map { tracker.id(it) }.toSet())
        // cut a square off-centre: the bigger part is still the square
        val cut = FaceTracker()
        val whole = cut.follow(listOf(rect(0.0, 0.0, 100.0, 100.0), segment(-50.0, 30.0, -10.0, 30.0)).arrangement()).single()
        cut.follow(listOf(rect(0.0, 0.0, 100.0, 100.0), segment(-50.0, 30.0, 150.0, 30.0)).arrangement())
        assertEquals(whole, cut.id(cut.drawing!!.faces.maxBy { it.area })); assertEquals(1, cut.born.size)
    }

    /**
     * How often does a face lose its number while it is still there? Take each frame's faces at an inside point and look at
     * the same place one small step later: when the point has the same face round it, by windings and by area, it should
     * have the same id. This is judged by position, which the tracker does not use.
     */
    @Test
    fun facesKeepTheirNumbersAsADrawingDrifts() {
        var kept = 0; var lost = 0; var births = 0; var faces = 0; var recoloured = 0; var frames = 0
        for (seed in 1..12) {
            val tracker = FaceTracker()
            var last: Map<Int, LineArrangement.Face> = emptyMap(); var lastDrawing: LineArrangement? = null
            for (frame in 0 until 150) {
                val time = frame * 0.02
                val d = listOf(drifting(seed, 9, time), drifting(seed + 100, 6, -time), segment(-90.0, 20.0, 90.0, 20.0 + 30 * sin(time))).arrangement()
                assertTrue(d.isConsistent, "seed $seed frame $frame $d")
                tracker.follow(d); val colour = tracker.colours(5)
                for (f in d.faces) for (g in f.neighbours) assertTrue(colour[f.index] != colour[g.index])
                recoloured += tracker.recoloured.size; faces += d.faces.size; frames++
                if (lastDrawing != null) births += tracker.born.size
                for ((id, f) in last) {
                    if (f.area < 30) continue
                    val now = d.faceAt(f.inside)
                    if (now.isOutside || !now.winding.contentEquals(f.winding) || now.area !in f.area * 0.8..f.area * 1.25) continue
                    if (tracker.id(now) == id) kept++ else lost++
                }
                last = d.faces.associateBy { tracker.id(it) }; lastDrawing = d
            }
        }
        println("TRACKING $frames frames, ${faces / frames} faces each: $kept kept, $lost lost, $births born, $recoloured recoloured")
        assertTrue(lost <= kept / 2000, "$lost faces of ${kept + lost} changed number")
    }
}
