package afield.geometry.path.java2d

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

/** The zero-root finders of the 2D and 3D cubic segments, one axis and derivative order each. */
class CubicZeroRootsTest {
    /** Control values of t - 0.25, and of the arch 3t(1 - t) - 0.5, whose derivative is zero at 0.5. */
    private val line = floatArrayOf(-0.25f, 1f / 12f, 5f / 12f, 0.75f)
    private val arch = floatArrayOf(-0.5f, 0.5f, 0.5f, -0.5f)

    private fun assertRoots(expected: List<Double>, found: List<Float>) {
        assertEquals(expected.size, found.size, "roots $found, expected $expected")
        expected.zip(found).forEach { (e, f) -> assertEquals(e, f.toDouble(), 1e-4) }
    }

    @Test
    fun eachFinderReadsItsOwnAxisAndOrder() {
        val archRoots = listOf(0.5 - Math.sqrt(1.0 / 12), 0.5 + Math.sqrt(1.0 / 12))
        val s = FLinesAndJavaShapes.CubicSegment3(
            Vec3(line[0], arch[0], arch[0]), Vec3(line[1], arch[1], arch[1]),
            Vec3(line[2], arch[2], arch[2]), Vec3(line[3], arch[3], arch[3]),
        )
        assertRoots(listOf(0.25), s.findXZeroRoots())
        assertRoots(archRoots, s.findYZeroRoots())
        assertRoots(emptyList(), s.findDXZeroRoots())
        assertRoots(listOf(0.5), s.findDYZeroRoots())
        assertRoots(listOf(0.5), s.findDZZeroRoots())

        val flat = FLinesAndJavaShapes().CubicSegment2(
            Vec2(arch[0], line[0]), Vec2(arch[1], line[1]), Vec2(arch[2], line[2]), Vec2(arch[3], line[3]),
        )
        assertRoots(archRoots, flat.findXZeroRoots())
        assertRoots(listOf(0.25), flat.findYZeroRoots())
        assertRoots(listOf(0.5), flat.findDXZeroRoots())
        assertRoots(emptyList(), flat.findDYZeroRoots())
    }

    @Test
    fun slowNewtonStepsFindTheSameRootOnBothSidesOfZero() {
        // (50t - 1)^3 and its negative. Ten Newton steps leave a residual of about ±5e-6.
        val segment = FLinesAndJavaShapes().CubicSegment2(
            Vec2(-1f, 1f), Vec2(49f, -49f), Vec2(-2401f, 2401f), Vec2(117649f, -117649f)
        )
        assertRoots(listOf(0.02), segment.findXZeroRoots())
        assertRoots(listOf(0.02), segment.findYZeroRoots())
    }

    @Test
    fun scalarSecondDerivativeIsTranslationInvariant() {
        val frame = FLinesAndJavaShapes.evaluateDCubicFrame(3f, 4f, 4f, 3f, 0.25f)
        assertEquals(1.5f, frame.x)
        assertEquals(-6f, frame.y)
    }
}
