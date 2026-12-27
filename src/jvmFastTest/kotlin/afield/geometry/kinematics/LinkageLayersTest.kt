package afield.geometry.kinematics

import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The machines the assembly tests build. */
internal object Machines {
    /** Two of Jansen's legs, one the mirror image of the other, on one crank pin. */
    fun twoLegs(s: Double = 3.0) = linkage {
        ground("O", 400, 130)
        crank("Z", about = "O", length = 15 * s)
        for ((n, way) in listOf("" to 1, "'" to -1)) {
            val left = if (way == 1) Side.LEFT else Side.RIGHT
            ground("Y$n", 400 - way * 38 * s, 130 + 7.8 * s)
            joint("X$n", "Z" to 50 * s, "Y$n" to 41.5 * s, side = left.other)
            joint("W$n", "Z" to 61.9 * s, "Y$n" to 39.3 * s, side = left)
            joint("V$n", "Y$n" to 40.1 * s, "X$n" to 55.8 * s, side = left)
            joint("U$n", "V$n" to 39.4 * s, "W$n" to 36.7 * s, side = left.other)
            joint("foot$n", "U$n" to 65.7 * s, "W$n" to 49 * s, side = left.other)
        }
    }

    fun fourBar() = linkage {
        ground("O", 0, 0)
        ground("C", 200, 0)
        crank("A", about = "O", length = 60)
        joint("B", "A" to 180, "C" to 130)
        pen("P", on = "A" to "B", along = 0.5, off = 0.4)
    }
    fun watt() = linkage {
        ground("O", 60, 150)
        ground("C", 400, 250)
        crank("A", about = "O", length = 170)
        joint("B", "A" to 100, "C" to 170)
        pen("P", on = "A" to "B")
    }
    fun peaucellier() = linkage {
        ground("F", 96, 190)
        ground("C", 170, 190)
        crank("Q", about = "C", length = 74)
        joint("A", "F" to 200, "Q" to 80)
        joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
        joint("P", "A" to 80, "B" to 80)
    }
    fun jansen(s: Double = 3.0) = linkage {
        ground("O", 400, 130)
        ground("Y", 400 - 38 * s, 130 + 7.8 * s)
        crank("Z", about = "O", length = 15 * s)
        joint("X", "Z" to 50 * s, "Y" to 41.5 * s, side = Side.RIGHT)
        joint("W", "Z" to 61.9 * s, "Y" to 39.3 * s)
        joint("V", "Y" to 40.1 * s, "X" to 55.8 * s)
        joint("U", "V" to 39.4 * s, "W" to 36.7 * s, side = Side.RIGHT)
        joint("foot", "U" to 65.7 * s, "W" to 49 * s, side = Side.RIGHT)
    }
    /** Both cranks go right round: the fixed pivots are closer together than any bar is long. */
    fun dragLink() = linkage {
        ground("O", 0, 0)
        ground("C", 50, 0)
        crank("A", about = "O", length = 110)
        joint("B", "A" to 100, "C" to 120)
    }
}

class LinkageLayersTest {
    private fun random(r: Random): Linkage? {
        fun bar() = 40 + 160 * r.nextDouble()
        val m = linkage {
            ground("O", 0, 0)
            ground("C", bar(), 0)
            crank("A", about = "O", length = 20 + 100 * r.nextDouble(), start = 6 * r.nextDouble())
            joint("B", "A" to bar(), "C" to bar(), if (r.nextBoolean()) Side.LEFT else Side.RIGHT)
            pen("P", on = "A" to "B", along = r.nextDouble(-0.5, 1.5), off = if (r.nextBoolean()) 0.0 else r.nextDouble(-0.7, 0.7))
            if (r.nextBoolean()) {
                ground("D", r.nextDouble(-200.0, 200.0), r.nextDouble(-200.0, 200.0))
                joint("E", "P" to bar(), "D" to bar(), if (r.nextBoolean()) Side.LEFT else Side.RIGHT)
            }
        }
        return m.takeIf { runCatching { it.range.endInclusive - it.range.start > 0.05 }.getOrDefault(false) }
    }

    private fun randoms(count: Int, seed: Int): List<Linkage> { val r = Random(seed); return generateSequence { random(r) ?: 0 }.filterIsInstance<Linkage>().take(count).toList() }

    @Test
    fun barsInARigidTriangleAreOnePlate() {
        assertEquals(listOf("O–Z", "Z–X", "Y–X–V", "Z–W", "Y–W", "V–U", "W–U–foot"), rigidParts(Machines.jansen()).map { it.name })
        assertEquals(listOf("O–A", "A–B", "C–B"), rigidParts(Machines.fourBar()).map { it.name })
        assertEquals(3, rigidParts(Machines.fourBar())[1].corners.size, "a pen off the bar makes a wider plate")
        assertEquals(2, rigidParts(Machines.watt())[1].corners.size, "a pen on the bar does not")
    }

    @Test
    fun aPenOnNoBarIsRefused() {
        val m = linkage {
            ground("O", 0, 0); ground("C", 200, 0)
            crank("A", about = "O", length = 60)
            joint("B", "A" to 180, "C" to 130)
            pen("P", on = "O" to "B")
        }
        assertTrue("no one bar joins" in assertFailsWith<LinkageUnbuildable> { m.assemble() }.message!!)
    }

    /** No pivot is ever further from the middle of an interval than [travel] says, at change points and locks too. */
    @Test
    fun nothingMovesFurtherThanItsBound() {
        val parallelogram = linkage {
            ground("O", 0, 0); ground("C", 200, 0)
            crank("A", about = "O", length = 60)
            joint("B", "A" to 200, "C" to 60)
        }
        val kite = linkage {
            ground("O", 0, 0); ground("C", 60, 0)
            crank("A", about = "O", length = 60, start = 1.0)
            joint("B", "A" to 150, "C" to 150)
        }
        val r = Random(3)
        var tight = 0
        var all = 0
        for (m in randoms(60, 1) + listOf(parallelogram, kite, Machines.peaucellier(), Machines.jansen(), Machines.watt())) {
            val n = m.names.size
            val here = DoubleArray(2 * n)
            val there = DoubleArray(2 * n)
            val moved = DoubleArray(n)
            val range = m.range
            repeat(200) {
                val half = minOf(0.3, (range.endInclusive - range.start) / 2.1) * r.nextDouble() * r.nextDouble()
                val middle = range.start + half + (range.endInclusive - range.start - 2 * half) * r.nextDouble()
                m.place(middle, here)
                m.travel(here, half, moved)
                val far = DoubleArray(n)
                for (k in -20..20) {
                    m.place(middle + half * k / 20, there)
                    for (i in 0 until n) far[i] = maxOf(far[i], hypot(there[2 * i] - here[2 * i], there[2 * i + 1] - here[2 * i + 1]))
                }
                for (i in 0 until n) {
                    assertTrue(far[i] <= moved[i] + 1e-7, "${m.names[i]} moved ${far[i]} and was bounded by ${moved[i]} at $middle ± $half")
                    if (far[i] > 0) { all++; if (moved[i] < 4 * far[i]) tight++ }
                }
            }
        }
        println("bound within four times the truth for $tight of $all")
        assertTrue(tight > all * 0.6, "the bound is far too loose: $tight of $all")
    }

    /** What is said never to meet does not at 20000 angles, and what is said to meet does, or misses by a hair. */
    @Test
    fun whatMeetsAgreesWithLookingEverywhere() {
        val sizes = Clearances(10.0, 7.0, 0.5)
        var meet = 0
        var clear = 0
        var hair = 0
        for (m in randoms(40, 2) + Machines.jansen()) {
            val parts = rigidParts(m)
            val pins = layerPins(m, parts, false)
            val found = clashes(m, parts, pins, sizes, m.range)
            val xy = DoubleArray(2 * m.names.size)
            val seen = HashMap<Triple<ClashKind, Int, Int>, Double>()
            for (k in 0..20000) {
                m.place(m.range.start + (m.range.endInclusive - m.range.start) * k / 20000, xy)
                fun see(kind: ClashKind, a: Int, b: Int, d: Double) = seen.merge(Triple(kind, a, b), d, ::minOf)
                for (a in parts.indices) for (b in a + 1 until parts.size) see(ClashKind.PARTS, a, b, outlineToOutline(parts[a].corners, parts[b].corners, xy) - sizes.partPart)
                for (a in pins.indices) for (b in parts.indices) if (b !in pins[a].parts) see(ClashKind.PIN_PART, a, b, pointToOutline(pins[a].pivot, parts[b].corners, xy) - sizes.pinPart)
                for (a in pins.indices) for (b in a + 1 until pins.size) see(ClashKind.PINS, a, b,
                    hypot(xy[2 * pins[a].pivot] - xy[2 * pins[b].pivot], xy[2 * pins[a].pivot + 1] - xy[2 * pins[b].pivot + 1]) - sizes.pinPin)
            }
            val said = found.map { Triple(it.kind, it.a, it.b) }.toSet()
            for ((pair, room) in seen) if (pair in said) { meet++; if (room >= 0) { hair++; assertTrue(room < 0.03, "$pair misses by $room and was called a clash") } }
            else { clear++; assertTrue(room >= 0, "$pair comes ${-room} too close and was called clear") }
        }
        println("$meet meet ($hair by less than a hair), $clear do not")
        assertTrue(meet > 200 && clear > 100)
    }

    private fun everyOrder(parts: Int, pins: List<LayerPin>, clashes: List<Clash>, frame: LinkageFrame, most: Int): Int? {
        val posts = pins.indices.filter { pins[it].post }
        val fronts = if (frame == LinkageFrame.BACK) listOf(0L) else (0 until (1 shl posts.size)).map { s -> posts.indices.sumOf { if (s shr it and 1 == 1) 1L shl posts[it] else 0L } }
        for (n in 1..most) {
            val level = IntArray(parts) { 1 }
            while (true) {
                if (fronts.any { Layering(level, it, n).runsInto(pins, clashes).isEmpty() }) return n
                var i = 0
                while (i < parts && level[i] == n) level[i++] = 1
                if (i == parts) break
                level[i]++
            }
        }
        return null
    }

    /** On made-up problems small enough to try every order, the search gives the same count, or finds none when there is none. */
    @Test
    fun theFewestIsWhatTryingEveryOrderFinds() {
        val r = Random(5)
        val counts = HashMap<Int?, Int>()
        repeat(1500) {
            val n = r.nextInt(2, 5)
            val pins = List(r.nextInt(1, 5)) { k -> LayerPin(k, (0 until n).shuffled(r).take(r.nextInt(1, minOf(n, 3) + 1)).toIntArray(), r.nextInt(3) == 0, r.nextInt(8) == 0) }
            val hit = ArrayList<Clash>()
            fun add(kind: ClashKind, a: Int, b: Int) { hit += Clash(kind, a, b, 0.0, 1.0, 0.0) }
            for (a in 0 until n) for (b in a + 1 until n) if (pins.any { a in it.parts && b in it.parts } || r.nextInt(4) == 0) add(ClashKind.PARTS, a, b)
            for (k in pins.indices) for (b in 0 until n) if (b !in pins[k].parts && r.nextInt(2) == 0) add(ClashKind.PIN_PART, k, b)
            for (k in pins.indices) for (q in k + 1 until pins.size) if (r.nextInt(5) == 0) add(ClashKind.PINS, k, q)
            for (frame in LinkageFrame.entries) {
                val search = LayerSearch(n, pins, hit)
                val answer = search.fewest(frame)
                val truth = everyOrder(n, pins, hit, frame, search.most + 1)
                assertEquals(truth, answer.best?.layers)
                assertEquals(truth == null, answer.impossible)
                if (truth != null) {
                    assertEquals(truth, answer.atLeast)
                    assertEquals(emptyList(), answer.best!!.runsInto(pins, hit))
                } else {
                    val why = reasons(n, pins, hit, frame)
                    assertTrue(why.isNotEmpty())
                    for (c in why) assertTrue(everyOrder(n, pins, why - c, frame, search.most) != null, "a reason that is not needed")
                }
                counts.merge(truth, 1, Int::plus)
            }
        }
        println("layers: $counts")
        assertTrue((counts[null] ?: 0) > 100 && counts.keys.filterNotNull().max() >= 5)
    }

    /** Twelve posts have every choice of board tried. With thirteen some are left out, so finding nothing proves nothing. */
    @Test
    fun aSearchThatSkipsChoicesDoesNotSayImpossible() {
        fun search(others: Int): LayerSearch {
            // The pen holds plate 0 above plate 1, so the last post, on plate 0, can only reach the front board.
            val pins = List(others) { LayerPin(it, intArrayOf(0), true, false) } + LayerPin(others, intArrayOf(1), false, true) + LayerPin(others + 1, intArrayOf(0), true, false)
            val clashes = listOf(Clash(ClashKind.PARTS, 0, 1, 0.0, 1.0, 0.0), Clash(ClashKind.PIN_PART, others, 0, 0.0, 1.0, 0.0), Clash(ClashKind.PIN_PART, others + 1, 1, 0.0, 1.0, 0.0))
            return LayerSearch(2, pins, clashes)
        }
        assertEquals(false, search(11).possible(LinkageFrame.BACK))
        assertEquals(2, search(11).fewest(LinkageFrame.BOTH).best?.layers)
        assertEquals(null, search(12).possible(LinkageFrame.BOTH))
        assertEquals(false, search(12).fewest(LinkageFrame.BOTH).impossible)
    }

    // The obvious way: each plate in the order it was built, in the lowest layer that is free.
    private fun greedy(parts: Int, pins: List<LayerPin>, clashes: List<Clash>): Int? {
        val level = IntArray(parts)
        for (a in 0 until parts) {
            level[a] = (1..2 * parts).firstOrNull { l ->
                level[a] = l
                val placed = pins.map { p -> LayerPin(p.pivot, p.parts.filter { it <= a }.toIntArray(), p.post, p.pen) }
                val alive = clashes.filter { c ->
                    when (c.kind) {
                        ClashKind.PARTS -> c.a <= a && c.b <= a
                        ClashKind.PIN_PART -> c.b <= a && placed[c.a].parts.isNotEmpty()
                        ClashKind.PINS -> placed[c.a].parts.isNotEmpty() && placed[c.b].parts.isNotEmpty()
                    }
                }
                Layering(level, 0L, 2 * parts).runsInto(placed, alive).isEmpty()
            } ?: return null
        }
        return level.max()
    }

    @Test
    fun theSearchIsNeverWorseThanTakingTheFirstFreeLayer() {
        var worse = 0
        var stuck = 0
        var built = 0
        var refused = 0
        for (m in randoms(400, 7)) {
            val parts = rigidParts(m)
            val pins = layerPins(m, parts, false)
            val hit = clashes(m, parts, pins, Clearances(10.0, 7.0, 0.5), m.range)
            val best = LayerSearch(parts.size, pins, hit).fewest(LinkageFrame.BACK).best?.layers
            val first = greedy(parts.size, pins, hit)
            if (best == null) { refused++; assertEquals(null, first); continue }
            built++
            if (first == null) stuck++ else { assertTrue(best <= first); if (best < first) worse++ }
        }
        println("$built built, $refused refused; first-free is stuck on $stuck and needs more layers for $worse")
        for (m in listOf(Machines.jansen(), Machines.twoLegs())) {
            val parts = rigidParts(m)
            val pins = layerPins(m, parts, false)
            println("legs, first free: " + greedy(parts.size, pins, clashes(m, parts, pins, Clearances(12.0, 8.16, 0.6), m.range)))
        }
        assertTrue(built > 100 && refused > 20)
    }
}
