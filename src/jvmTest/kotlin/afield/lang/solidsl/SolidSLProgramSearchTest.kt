package afield.lang.solidsl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [searchProgram] against four CAD-like parts built in SolidSL. The search sees only a
 * [sampleSurfaceField] of each; the generating expression is used afterwards, to score the answer.
 *
 * Each part pins the *structure* the search recovers, exactly: how many features, of which kind,
 * joined or cut, and how many profile vertices where that matters. Every number is printed whether
 * or not it is asserted on. The turned part is pinned at one feature, not the generator's two: the
 * search folds the bore into the revolve profile (inner radius 0.2), an exact and shorter program.
 *
 * Generations are per part: the bracket's hole and the plate's second boss arrive between
 * generations 5 and 10 on seeds 1 to 3, the turned part and the nut are right at generation zero.
 * No assertion reads the wall clock.
 */
class SolidSLProgramSearchTest {

    /** A part, how long to search it, and what must come back. */
    class Part(
        val name: String,
        val truth: SolidExpr,
        val generations: Int,
        val iouFloor: Double,
        /** The recovered structure as [structureOf] spells it. */
        val structure: String,
    )

    companion object {
        private val runs = java.util.concurrent.ConcurrentHashMap<String, SolidSearchResult>()

        val PARTS: List<Part> = listOf(
            Part(
                "L-bracket with a hole",
                cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
                    cylinder(0.8, 0.22).at(0.4, 0.0, 0.15),
                generations = 14, iouFloor = 0.99,
                structure = "+BLOCK +BLOCK -CYLINDER",
            ),
            Part(
                "plate with two bosses",
                cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) + cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
                    cylinder(0.6, 0.25).at(0.6, 0.0, 0.55),
                generations = 14, iouFloor = 0.95,
                structure = "+BLOCK +CYLINDER +CYLINDER",
            ),
            Part(
                "flanged turned part",
                Profile.polygon([P2(0.0, 0.0), P2(1.0, 0.0), P2(1.0, 0.25), P2(0.45, 0.25), P2(0.45, 1.2), P2(0.0, 1.2)])
                    .revolved() - cylinder(1.6, 0.2).at(0.0, 0.0, 0.6),
                generations = 4, iouFloor = 0.99,
                structure = "+REVOLVE6",
            ),
            Part(
                "hexagonal nut",
                Profile.ngon(6, 0.8).extruded(0.5) - cylinder(0.8, 0.35).at(0.0, 0.0, 0.25),
                generations = 4, iouFloor = 0.99,
                structure = "+PRISM6 -CYLINDER",
            ),
        )
    }

    /** One search per part per test run: the structure tests and the improvement test read the same run. */
    private fun search(part: Part): SolidSearchResult = runs.getOrPut(part.name) {
        part.truth.sampleSurfaceField(count = 900, seed = 3).searchProgram(SolidSearchOptions(generations = part.generations))
    }

    private fun check(part: Part) {
        val result = search(part)
        val got = result.best.toExpr()
        val iou = solidIoU(part.truth, got)
        val dev = solidSurfaceDeviation(part.truth, got)
        println("=== ${part.name}: IoU %.3f, surface deviation %.4f, structure [%s]".format(iou, dev, structureOf(result.best)))
        println("    fitness by generation: " + result.history.joinToString(" ") { "%.4f".format(it.bestFitness) })
        println(result.report().prependIndent("    "))
        assertTrue(iou >= part.iouFloor, "${part.name}: IoU $iou below ${part.iouFloor}")
        assertEquals(part.structure, structureOf(result.best), "${part.name}: recovered structure")
    }

    @Test fun bracket() = check(PARTS[0])

    @Test fun plate() = check(PARTS[1])

    @Test fun turnedPart() = check(PARTS[2])

    @Test fun nut() = check(PARTS[3])

    /**
     * The search improves *after* generation zero on the two parts that need more than one feature:
     * the discrete half earns its keep instead of the detectors' first fit doing all the work.
     */
    @Test
    fun structureKeepsImprovingAfterTheFirstFit() {
        for (part in PARTS.take(2)) {
            val h = search(part).history
            val firstFit = h[1].bestFitness
            val last = h.last().bestFitness
            println("${part.name}: generation 1 %.4f, last %.4f".format(firstFit, last))
            assertTrue(last > firstFit + 0.005, "${part.name}: no improvement after generation 1 ($firstFit -> $last)")
        }
    }

    @Test
    fun templateBindsEveryNumberAndTiesCylinderRadii() {
        val p = SolidProgram(listOf(
            SolidFeature(SolidFeatureKind.BLOCK, false, doubleArrayOf(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)),
            SolidFeature(SolidFeatureKind.CYLINDER, true, doubleArrayOf(0.0, 0.0, 0.0, 2.0, 0.3)),
        ))
        val t = p.template()
        assertEquals(11, t.size)
        assertEquals(2, t.slotsOf.getValue("f1_4").size, "a cylinder's radius drives both radius slots")
        assertTrue(t.names.all { t.slotsOf.getValue(it).isNotEmpty() })
        assertEquals(p.toExpr(), t.withValues(t.seed))
    }

    /** IoU must not flip a whole layer of cells for a face 5e-7 off a plane of grid centres. */
    @Test
    fun iouIsNotFooledByAFaceOnTheGrid() {
        val truth = PARTS[2].truth
        val nudged = Profile.polygon([P2(0.2, 0.0), P2(1.0, 0.0), P2(1.0, 0.2500005), P2(0.45, 0.2500005), P2(0.45, 1.2), P2(0.2, 1.2)]).revolved()
        assertTrue(solidIoU(truth, nudged) > 0.99)
    }

    /** The feature builders lay their numbers out the way [SolidFeature]'s per-kind table says, and `cut()` only flips the sign. */
    @Test
    fun featureBuilders() {
        val hole = SolidFeature.cylinder(0.8, 0.22, cx = 0.4, cz = 0.15).cut()
        assertEquals(SolidFeatureKind.CYLINDER, hole.kind)
        assertTrue(hole.subtract)
        assertEquals([0.4, 0.0, 0.15, 0.8, 0.22], hole.params.toList())
        assertEquals([0.0, 0.0, 0.6, 2.0, 1.0, 1.2], SolidFeature.block(2.0, 1.0, 1.2, cz = 0.6).params.toList())
        assertEquals([0.1, 0.5, 1.0, 0.0, 0.0, 1.0], SolidFeature.prism([P2(1.0, 0.0), P2(0.0, 1.0)], h = 0.5, z0 = 0.1).params.toList())
        assertEquals([0.0, 0.0, 0.2, 0.0, 1.0, 0.5], SolidFeature.revolve([P2(0.2, 0.0), P2(1.0, 0.5)]).params.toList())
        assertEquals("+CYLINDER -CYLINDER", [SolidFeature.cylinder(1.0, 0.5), hole].joinToString(" ") { (if (it.subtract) "-" else "+") + it.kind })
    }
}
