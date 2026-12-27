package afield.geometry.kinematics

import afield.geometry.mesh.triMeshFromStl
import afield.geometry.path.FLine
import afield.geometry.path.tightBounds2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The solids of a [LinkageAssembly], measured with [ClearanceBody], which knows nothing about how the layers were chosen. */
class LinkageAssemblyTest {
    private val built = mapOf(
        "four-bar" to { Machines.fourBar().assemble() },
        "four-bar with its pen" to { Machines.fourBar().assemble(pens = true) },
        "Watt" to { Machines.watt().assemble() },
        "Peaucellier" to { Machines.peaucellier().assemble(swing = -1.1..1.1) },
        "Jansen" to { Machines.jansen().assemble() },
        "two legs on one crank" to { Machines.twoLegs().assemble() },
        "drag link" to { Machines.dragLink().assemble(frame = LinkageFrame.BOTH) },
    )

    private fun angles(a: LinkageAssembly, count: Int) = (0..count).map { a.range.start + (a.range.endInclusive - a.range.start) * it / count }

    @Test
    fun noTwoSolidsTouchAnywhereInTheTurn() {
        for ((name, make) in built) {
            val a = make()
            val t = System.nanoTime()
            val worst = angles(a, if (name == "Peaucellier") 40 else 120).map { a.gapAt(it) to it }.minBy { it.first.gap }
            println("$name: ${a.layers} layers, ${a.pieces.size} solids, nearest ${worst.first} at ${worst.second}, ${(System.nanoTime() - t) / 1e6} ms")
            assertTrue(a.isFewest)
            assertTrue(worst.first.gap > 0.05, "$name: ${worst.first} at ${worst.second}")
        }
    }

    /** A plate and the pins through it overlap in nothing: the holes are where the pins are, at every angle. */
    @Test
    fun everyPinIsInItsHoles() {
        for ((name, make) in built) {
            val a = make()
            for (angle in angles(a, 12)) {
                val pose = a.machine.at(angle)
                val placed = a.pieces.associateWith { p -> p.matrix(pose).let { m -> p.solid.transformed(m.m00(), m.m01(), m.m02(), m.m10(), m.m11(), m.m12(), m.m20(), m.m21(), m.m22(), m.m30(), m.m31(), m.m32()) } }
                for (p in a.pieces) for (q in p.pinned) if (q in a.plates.map { it.name }) {
                    val overlap = placed.getValue(p) and placed.getValue(a.pieces.first { it.name == q })
                    assertTrue(overlap.volume < 1e-3, "$name: ${p.name} and $q overlap by ${overlap.volume} at $angle")
                }
            }
        }
    }

    /**
     * Put every plate in every other layer. Each time the order is said to run into something, solids meet or come closer than the clearance, and
     * each time it is not, they never do.
     */
    @Test
    fun theSolidsAgreeAboutEveryOneMoveOrder() {
        var good = 0
        var bad = 0
        for ((name, a) in mapOf(
            "four-bar" to Machines.fourBar().assemble(gap = 3), "Watt" to Machines.watt().assemble(gap = 3),
            "Jansen" to Machines.jansen().assemble(gap = 3),
        )) for (p in a.plates) for (l in 1..a.layers + 1) if (l != p.layer) {
            val b = a.withLayers(mapOf(p.name to l))
            val nearest = angles(b, 90).asSequence().map { b.gapAt(it).gap }.let { all -> var m = Double.POSITIVE_INFINITY; for (g in all) { m = minOf(m, g); if (m == 0.0) break }; m }
            // Heads clear the next layer by 1.2 and things in one layer by 0.6.
            if (b.problems.isEmpty()) { good++; assertTrue(nearest > 0.6 - 1e-6, "$name with ${p.name} in $l: said to be clear, and solids are $nearest apart") }
            else { bad++; assertTrue(nearest < 0.75, "$name with ${p.name} in $l: ${b.problems}, but solids are $nearest apart") }
        }
        println("$bad bad orders and $good good ones, all agreed")
        assertTrue(bad > 15 && good > 5)
    }

    @Test
    fun aBadOrderIsCaughtByBoth() {
        val a = Machines.fourBar().assemble()
        assertEquals(emptyList(), a.problems)
        // The coupler goes behind the crank, where the crank's own post stands.
        val bad = a.withLayers(mapOf("A-B" to 1, "O-A" to 2, "C-B" to 2))
        println(bad)
        assertTrue(bad.problems.any { "A–B" in it && "post at O" in it }, bad.problems.toString())
        assertTrue(!bad.isFewest)
        assertEquals(0.0, angles(bad, 90).minOf { bad.gapAt(it).gap })
    }

    @Test
    fun twoCranksThatBothGoRoundNeedTwoBoards() {
        val no = assertFailsWith<LinkageUnbuildable> { Machines.dragLink().assemble() }
        println(no.message)
        assertEquals(setOf("O–A", "C–B"), no.parts.toSet())
        assertTrue("post at O" in no.message!! && "post at C" in no.message!! && "LinkageFrame.BOTH" in no.message!!)
        assertEquals(3, Machines.dragLink().assemble(frame = LinkageFrame.BOTH).layers)
    }

    @Test
    fun aMachineThatFoldsFlatIsRefusedAndToldHowFarItCanGo() {
        val no = assertFailsWith<LinkageUnbuildable> { Machines.peaucellier().assemble(frame = LinkageFrame.BOTH) }
        val (from, to) = Regex("swing = (-?[0-9.]+)\\.\\.([0-9.]+)\\.").find(no.message!!)!!.destructured
        val a = Machines.peaucellier().assemble(frame = LinkageFrame.BOTH, swing = from.toDouble()..to.toDouble())
        assertTrue(a.isFewest && to.toDouble() > 1.0, a.toString())
    }

    private fun size(l: FLine): Pair<Double, Double> { val b = l.tightBounds2D(); return b.w.toDouble() to b.h.toDouble() }

    @Test
    fun theCutSheetHasEveryPieceApartAndTheRightSize() {
        val a = Machines.jansen().assemble()
        val cuts = a.cutSheet(labels = false)
        val holes = a.plates.sumOf { it.pivots.size }
        val rings = a.pins.sumOf { it.spacers }
        assertEquals(a.plates.size + holes + 2 * rings, cuts.size)
        val wide = a.cutSheet(labels = false, kerf = 0.4)
        for ((c, k) in cuts zip wide) {
            val hole = size(c).first < a.washer * 0.99
            assertEquals(size(c).first + if (hole) -0.4 else 0.4, size(k).first, 0.02)
        }
        val outlines = cuts.filter { size(it).first >= a.washer * 0.99 }.map { it.tightBounds2D() }
        for (i in outlines.indices) for (j in i + 1 until outlines.size) assertTrue(!outlines[i].intersects(outlines[j]), "two pieces overlap on the sheet")
        assertTrue(a.cutSheet(boards = true).size > cuts.size)
        assertFailsWith<IllegalArgumentException> { a.cutSheet(across = 50) }
    }

    @Test
    fun theFilesReadBack() {
        val folder = kotlin.io.path.createTempDirectory("linkage").toFile()
        try {
            val a = Machines.fourBar().assemble()
            val files = a.saveStl(folder)
            assertEquals(a.pieces.size, files.size)
            assertTrue("A-B.stl" in files.map { it.name })
            for ((f, p) in files zip a.pieces) assertEquals(p.mesh.indices.size, triMeshFromStl(f).indices.size)
        } finally { folder.deleteRecursively() }
    }

    @Test
    fun sizesThatMakeNoSenseAreRefused() {
        val m = Machines.fourBar()
        assertFailsWith<IllegalArgumentException> { m.assemble(width = 0) }
        assertFailsWith<IllegalArgumentException> { m.assemble(pin = 20) }
        assertFailsWith<IllegalArgumentException> { m.assemble(washer = 1) }
        assertFailsWith<IllegalArgumentException> { m.assemble(swing = 1.0..1.0) }
        assertFailsWith<IllegalArgumentException> { Machines.watt().assemble(swing = -3.0..3.0) }
    }
}
