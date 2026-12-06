package afield.lang.solidsl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [searchProgram] against four CAD-like parts built in SolidSL. The search sees only a
 * [SolidSamples] of each; the generating expression is used afterwards, to score the answer.
 *
 * Every number is printed whether or not it is asserted on, including the parts the search does
 * not recover. The assertion is the mission's criterion: at least two of the four recovered to
 * IoU >= [IOU_FLOOR] with a feature count within one of the generator's.
 */
class SolidSLProgramSearchTest {

    companion object {
        const val IOU_FLOOR = 0.85

        /** name, generating expression, the generator's own feature count. */
        val TARGETS: List<Triple<String, SolidExpr, Int>> = listOf(
            Triple(
                "L-bracket with a hole",
                cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
                    cylinder(0.8, 0.22).at(0.4, 0.0, 0.15),
                3,
            ),
            Triple(
                "plate with two bosses",
                cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) + cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
                    cylinder(0.6, 0.25).at(0.6, 0.0, 0.55),
                3,
            ),
            Triple(
                "flanged turned part",
                Profile.polygon(listOf(P2(0.0, 0.0), P2(1.0, 0.0), P2(1.0, 0.25), P2(0.45, 0.25), P2(0.45, 1.2), P2(0.0, 1.2)))
                    .revolved() - cylinder(1.6, 0.2).at(0.0, 0.0, 0.6),
                2,
            ),
            Triple(
                "hexagonal nut",
                Profile.ngon(6, 0.8).extruded(0.5) - cylinder(0.8, 0.35).at(0.0, 0.0, 0.25),
                2,
            ),
        )
    }

    @Test
    fun recoversAtLeastTwoOfFourParts() {
        var recovered = 0
        for ((name, truth, generatorFeatures) in TARGETS) {
            val samples = truth.sampleField(count = 1200, seed = 3)
            val result = samples.searchProgram()
            val got = result.best.toExpr()
            val iou = solidIoU(truth, got)
            val dev = solidSurfaceDeviation(truth, got)
            val size = truth.bounds()!!.size.let { maxOf(it.x, it.y, it.z).toDouble() }
            val ok = iou >= IOU_FLOOR && kotlin.math.abs(result.best.features.size - generatorFeatures) <= 1
            if (ok) recovered++
            println("=== $name: IoU %.3f, surface deviation %.4f (%.2f%% of size), features %d vs generator %d -> %s".format(
                iou, dev, 100 * dev / size, result.best.features.size, generatorFeatures, if (ok) "RECOVERED" else "not recovered"))
            println("    fitness by generation: " + result.history.joinToString(" ") { "%.3f".format(it.bestFitness) })
            println(result.report().prependIndent("    "))
        }
        println("recovered $recovered of ${TARGETS.size}")
        assertTrue(recovered >= 2, "recovered $recovered of ${TARGETS.size} parts")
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
}
