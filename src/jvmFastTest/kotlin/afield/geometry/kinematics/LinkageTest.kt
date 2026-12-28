package afield.geometry.kinematics

import afield.geometry.path.FLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkageTest {
    private fun Pose.apart(a: String, b: String) = hypot(x(a) - x(b), y(a) - y(b))

    /** Each bar of the machine holds the length it has in the first pose, at every pose across the range. */
    private fun holdsItsBars(m: Linkage, tolerance: Double = 1e-9) {
        val first = m.at((m.range.start + m.range.endInclusive) / 2)
        for (pose in m.poses(1000)) for ((a, b) in first.bars)
            assertEquals(first.apart(a, b), pose.apart(a, b), tolerance, "$a–$b at ${pose.angle}")
    }

    /** No pivot moves further between neighbouring poses than [most]. */
    private fun neverJumps(m: Linkage, most: Double, rounds: Double = 2.0) {
        var before = m.at(m.angleAt(0.0))
        for (i in 1..4000) {
            val now = m.at(m.angleAt(rounds * i / 4000))
            for (n in m.names) {
                val d = hypot(now.x(n) - before.x(n), now.y(n) - before.y(n))
                assertTrue(d < most, "$n jumped $d at ${now.angle}")
            }
            before = now
        }
    }

    private fun fourBar(ground: Double = 200.0, crank: Double = 60.0, coupler: Double = 180.0, follower: Double = 130.0, side: Side = Side.LEFT) = linkage {
        ground("O", 0, 0)
        ground("C", ground, 0)
        crank("A", about = "O", length = crank, start = 0.3)
        joint("B", "A" to coupler, "C" to follower, side)
        pen("P", on = "A" to "B", along = 0.5, off = 0.4)
    }

    @Test
    fun aFourBarTurnsFullyAndHoldsItsBars() {
        for (side in Side.entries) {
            val m = fourBar(side = side)
            assertTrue(m.turnsFully)
            assertNull(m.lock)
            assertEquals(1, m.turns)
            holdsItsBars(m)
            neverJumps(m, 1.5)
        }
        // LEFT is above the bar on the page, where y runs down.
        assertTrue(fourBar().at(0.3).y("B") < 0)
        assertTrue(fourBar(side = Side.RIGHT).at(0.3).y("B") > 0)
    }

    @Test
    fun aPenIsFixedToItsBar() {
        for (pose in fourBar().poses(50)) {
            assertEquals(180 * hypot(0.5, 0.4), pose.apart("A", "P"), 1e-9)
            assertEquals(180 * hypot(0.5, 0.4), pose.apart("B", "P"), 1e-9)
        }
    }

    @Test
    fun randomFourBarsTurnExactlyWhenGrashofSaysTheyCan() {
        val random = Random(4)
        var full = 0
        repeat(400) {
            val (g, r, c, f) = List(4) { 20 + 180 * random.nextDouble() }
            val bars = listOf(g, r, c, f).sorted()
            if (abs(bars[0] + bars[3] - bars[1] - bars[2]) < 0.5) return@repeat
            val turns = bars[0] + bars[3] < bars[1] + bars[2] && (bars[0] == r || bars[0] == g)
            // Start where the bars reach, if anywhere on a grid of angles they do.
            val start = (0 until 90).map { it * PI / 45 }.firstOrNull { a ->
                val d = hypot(g - r * cos(a), r * sin(a)); d < c + f - 0.1 && d > abs(c - f) + 0.1
            } ?: return@repeat
            val m = linkage {
                ground("O", 0, 0); ground("C", g, 0)
                crank("A", about = "O", length = r, start = start)
                joint("B", "A" to c, "C" to f)
            }
            assertEquals(turns, m.turnsFully, "ground $g crank $r coupler $c follower $f")
            holdsItsBars(m, 1e-8)
            if (turns) full++
        }
        assertTrue(full > 40, "only $full turned fully")
    }

    @Test
    fun aLockedMachineSaysWhereAndWhy() {
        val m = linkage {
            ground("O", 0, 0); ground("C", 200, 0)
            crank("A", about = "O", length = 100)
            joint("B", "A" to 80, "C" to 70)
        }
        assertFalse(m.turnsFully)
        // The bars reach 150: 100² + 200² − 2·100·200·cos θ = 150².
        val limit = kotlin.math.acos((100.0 * 100 + 200 * 200 - 150 * 150) / (2 * 100 * 200))
        assertEquals(limit, m.range.endInclusive, 1e-9)
        assertEquals(-limit, m.range.start, 1e-9)
        assertNotNull(m.at(limit))
        assertNull(m.atOrNull(limit + 1e-3))
        val e = assertFailsWith<LinkageLocked> { m.at(2.0) }
        assertEquals("B", e.joint)
        assertEquals("The machine locks before 114.6°: the crank swings from -46.6° to 46.6°. At 46.6° A and C are 150.0 apart, " +
            "and the bars A–B (80.0) and C–B (70.0) reach no further than 150.0.", e.message)
        assertTrue(m.lock!!.startsWith("The crank swings from -46.6° to 46.6°. At 46.6°"), m.lock)
        neverJumps(m, 3.0)
    }

    @Test
    fun aMachineThatCannotBeBuiltSaysSo() {
        val m = linkage {
            ground("O", 0, 0); ground("C", 200, 0)
            crank("A", about = "O", length = 50)
            joint("B", "A" to 40, "C" to 60)
        }
        assertFalse(m.turnsFully)
        assertNull(m.atOrNull(0.0))
        val e = assertFailsWith<LinkageLocked> { m.at(0.0) }
        assertTrue(e.message!!.startsWith("This machine cannot be put together. At 0.0° A and C are 150.0 apart"), e.message)
        assertTrue(m.lock!!.contains("reach no further than 100.0"), m.lock)
    }

    @Test
    fun aFoldedLockIsDescribedAsOne() {
        // The follower and coupler differ by 100, and the crank pin comes nearer to C than that.
        val m = linkage {
            ground("O", 0, 0); ground("C", 100, 0)
            crank("A", about = "O", length = 60, start = PI)
            joint("B", "A" to 180, "C" to 80)
        }
        assertFalse(m.turnsFully)
        assertTrue(m.lock!!.contains("cannot fold closer than 100.0"), m.lock)
        holdsItsBars(m)
    }

    @Test
    fun namesMustExistAndBeUnique() {
        assertTrue(assertFailsWith<IllegalArgumentException> { linkage { crank("A", about = "O", length = 1) } }.message!!.contains("no pivot 'O'"))
        assertFailsWith<IllegalArgumentException> { linkage { ground("O", 0, 0); ground("O", 1, 0) } }
        assertFailsWith<IllegalArgumentException> { linkage { ground("O", 0, 0) } }
        assertTrue(assertFailsWith<IllegalArgumentException> { fourBar().at(0.3)["Q"] }.message!!.contains("O, C, A, B, P"))
    }

    @Test
    fun aParallelogramStaysOneThroughItsChangePoints() {
        val m = linkage {
            ground("O", 0, 0); ground("C", 200, 0)
            crank("A", about = "O", length = 60, start = 0.5)
            joint("B", "A" to 200, "C" to 60, side = Side.RIGHT)
        }
        assertTrue(m.turnsFully)
        assertEquals(1, m.turns)
        val way = if (abs(m.at(0.5).x("B") - m.at(0.5).x("A") - 200) < 1e-9) 1 else -1
        assertEquals(1, way, "RIGHT is the parallelogram at this start")
        for (i in -900..900) {
            val pose = m.at(i * PI / 180 * 1.0001)
            assertEquals(200.0, pose.x("B") - pose.x("A"), 1e-5, "at ${pose.angle}")
            assertEquals(0.0, pose.y("B") - pose.y("A"), 1e-5, "at ${pose.angle}")
        }
    }

    /** The places a pivot is dragged to are floats, so a parallelogram cut to fit them is one only to about seven figures. */
    @Test
    fun aParallelogramCutToFitStaysOneToo() {
        val random = Random(2)
        repeat(50) {
            fun place() = afield.math.linalg.Vec2(400 * random.nextFloat(), 400 * random.nextFloat())
            val o = place()
            val a = place()
            val c = place()
            if (o.distance(a) < 20 || o.distance(c) < o.distance(a) + 20) return@repeat
            val m = linkage {
                ground("O", o); ground("C", c)
                crank("A", about = "O", at = a)
                joint("B", "A", "C", at = afield.math.linalg.Vec2(a.x + c.x - o.x, a.y + c.y - o.y))
            }
            assertTrue(m.turnsFully, m.lock)
            for (i in 0..200) {
                val pose = m.at(m.start + i * 0.07)
                assertEquals((c.x - o.x).toDouble(), pose.x("B") - pose.x("A"), 0.8, "at ${pose.angle}")
                assertEquals((c.y - o.y).toDouble(), pose.y("B") - pose.y("A"), 0.8, "at ${pose.angle}")
            }
        }
    }

    @Test
    fun aKiteTakesTwoTurnsToComeRound() {
        // Crank as long as the ground, coupler as long as the follower: the pin A passes through C once a turn.
        val m = linkage {
            ground("O", 0, 0); ground("C", 100, 0)
            crank("A", about = "O", length = 100, start = 0.5)
            joint("B", "A" to 140, "C" to 140)
        }
        assertTrue(m.turnsFully)
        assertEquals(2, m.turns)
        neverJumps(m, 1.0, rounds = 4.0)
        val a = m.at(0.5)
        val once = m.at(0.5 + 2 * PI)
        val twice = m.at(0.5 + 4 * PI)
        assertTrue(hypot(a.x("B") - once.x("B"), a.y("B") - once.y("B")) > 100)
        assertEquals(a.x("B"), twice.x("B"), 1e-6)
        assertEquals(a.y("B"), twice.y("B"), 1e-6)
    }

    private val long = 260.0
    private val short = 100.0
    private fun peaucellier(radius: Double, centre: Double = radius) = linkage {
        ground("F", 0, 0)
        ground("C", centre, 0)
        crank("Q", about = "C", length = radius)
        joint("A", "F" to long, "Q" to short)
        joint("B", "F" to long, "Q" to short, side = Side.RIGHT)
        joint("P", "A" to short, "B" to short, side = if (2 * radius < sqrt(long * long - short * short)) Side.LEFT else Side.RIGHT)
    }

    @Test
    fun peaucelliersPenStaysOnItsLineToRounding() {
        // The second machine's pins Q and P pass through each other, where a joint kept to one side would turn back.
        for (radius in listOf(95.0, 150.0)) {
            val m = peaucellier(radius)
            assertFalse(m.turnsFully)
            val line = (long * long - short * short) / (2 * radius)
            var lowest = Double.MAX_VALUE
            var highest = -Double.MAX_VALUE
            for (pose in m.poses(5000)) {
                assertEquals(line, pose.x("P"), 1e-6, "radius $radius at ${pose.angle}")
                val fq = hypot(pose.x("Q"), pose.y("Q"))
                val fp = hypot(pose.x("P"), pose.y("P"))
                assertEquals(long * long - short * short, fq * fp, 1e-4, "inversion at ${pose.angle}")
                assertEquals(0.0, pose.x("Q") * pose.y("P") - pose.y("Q") * pose.x("P"), 1e-4, "F, Q and P are in line")
                lowest = minOf(lowest, pose.y("P"))
                highest = max(highest, pose.y("P"))
            }
            assertTrue(highest - lowest > 300, "$radius: ${highest - lowest}")
            holdsItsBars(m, 1e-7)
        }
        // Move the fixed pivot off the circle and the line becomes an arc.
        val bent = peaucellier(95.0, centre = 105.0).poses(200).map { it.x("P") }
        assertTrue(bent.max() - bent.min() > 5)
    }

    private fun watt() = linkage {
        ground("O", 0, 0); ground("C", 240, 80)
        crank("A", about = "O", length = 120)
        joint("B", "A" to 80, "C" to 120, side = Side.RIGHT)
        pen("P", on = "A" to "B")
    }

    @Test
    fun wattsPenDrawsAFigureOfEightWhole() {
        val m = watt()
        assertFalse(m.turnsFully)
        val mid = m.at(0.0)
        assertEquals(120.0, mid.x("P"), 1e-9)
        assertEquals(40.0, mid.y("P"), 1e-9)
        val part = m.trace("P")
        val whole = m.trace("P", whole = true)
        // The machine is the same turned half way round, and so is the complete curve.
        val b = whole.fast2DBounds()
        assertEquals(240.0, 2 * b.x + b.w, 0.5)
        assertEquals(80.0, 2 * b.y + b.h, 0.5)
        assertTrue(whole.nodes.size > 1.9 * part.nodes.size)
        // Every point of the complete curve is still half way along a bar of 80 between two circles of 120.
        val pts = whole.sampleByNumber(500)
        for (i in 1 until pts.size) assertTrue(hypot((pts[i].x - pts[i - 1].x).toDouble(), (pts[i].y - pts[i - 1].y).toDouble()) < 5, "gap at $i")
        assertTrue(whole.nodes.last() is FLine.Close)
    }

    @Test
    fun barsCutToFitGiveTheSameMachine() {
        val m = fourBar()
        val places = m.at(1.1).places
        val again = linkage {
            ground("O", places.getValue("O"))
            ground("C", places.getValue("C"))
            crank("A", about = "O", at = places.getValue("A"))
            joint("B", "A", "C", at = places.getValue("B"))
            pen("P", on = "A" to "B", at = places.getValue("P"))
        }
        assertEquals(1.1, again.start, 1e-6)
        for (i in 0..50) for (n in m.names) {
            assertEquals(m.at(0.2 * i).x(n), again.at(0.2 * i).x(n), 1e-3)
            assertEquals(m.at(0.2 * i).y(n), again.at(0.2 * i).y(n), 1e-3)
        }
    }

    @Test
    fun runningStartsWhereTheMachineIs() {
        for (m in listOf(fourBar(), watt(), peaucellier(95.0))) assertEquals(m.start, m.angleAt(0.0), 1e-9)
        val w = watt()
        assertTrue((0..300).all { w.atOrNull(w.angleAt(it * 0.01)) != null })
    }

    /** Roberts' theorem, as the page builds it: two more machines hung from the pen by parallelograms end on a point that stays put. */
    @Test
    fun threeMachinesShareOnePen() {
        val along = 0.45
        val off = 0.55
        val m = linkage {
            ground("O", 0, 0); ground("C", 130, 0)
            crank("A", about = "O", length = 45, start = 0.7)
            joint("B", "A" to 120, "C" to 95)
            pen("P", on = "A" to "B", along, off)
            val ap = 120 * hypot(along, off)
            val bp = 120 * hypot(1 - along, off)
            val pose = linkage { ground("O", 0, 0); ground("C", 130, 0); crank("A", about = "O", length = 45, start = 0.7)
                joint("B", "A" to 120, "C" to 95); pen("P", on = "A" to "B", along, off) }.at(0.7)
            fun side(ox: Double, oy: Double, qx: Double, qy: Double) =
                if ((qx - ox) * (pose.y("P") - oy) - (qy - oy) * (pose.x("P") - ox) >= 0) Side.LEFT else Side.RIGHT
            joint("A2", "O" to ap, "P" to 45, side(0.0, 0.0, pose.x("P") - pose.x("A"), pose.y("P") - pose.y("A")))
            pen("B2", on = "A2" to "P", along, off)
            joint("A3", "C" to bp, "P" to 95, side(130.0, 0.0, 130 + pose.x("P") - pose.x("B"), pose.y("P") - pose.y("B")))
            pen("B3", on = "A3" to "P", 1 - along, -off)
        }
        assertTrue(m.turnsFully)
        val gx = 130 * along
        val gy = -130 * off
        val turn = hypot(along, off)
        val other = hypot(1 - along, off)
        for (pose in m.poses(720)) {
            assertEquals(95 * turn, hypot(pose.x("B2") - gx, pose.y("B2") - gy), 1e-4, "at ${pose.angle}")
            assertEquals(45 * other, hypot(pose.x("B3") - gx, pose.y("B3") - gy), 1e-4, "at ${pose.angle}")
        }
    }

    @Test
    fun aTraceGoesThroughThePoses() {
        for ((m, name) in listOf(fourBar() to "P", watt() to "P", peaucellier(95.0) to "P")) {
            val pts = m.trace(name).sampleByNumber(3000)
            for (pose in m.poses(37)) {
                val p = pose[name]
                val d = pts.minOf { hypot((it.x - p.x).toDouble(), (it.y - p.y).toDouble()) }
                assertTrue(d < 0.3, "$name is $d from its trace at ${pose.angle}")
            }
        }
    }

    @Test
    fun aDrawingHasALineForEveryPart() {
        val m = fourBar()
        // Two mounts, the pen's plate, three bars, two discs for each of four pivots, one for the pen.
        assertEquals(2 + 1 + 3 + 8 + 1, m.at(1.0).drawing().size)
        assertEquals(listOf("O" to "A", "A" to "B", "C" to "B"), m.at(1.0).bars)
        val b = bar(afield.math.linalg.vec(0, 0), afield.math.linalg.vec(30, 0), 10.0, afield.math.linalg.vec(1, 1, 1, 1)).fast2DBounds()
        assertEquals(40.0, b.w, 0.01)
        assertEquals(10.0, b.h, 0.01)
    }
}
