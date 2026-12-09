package afield.geometry.solid.manifold

import afield.geometry.spatial.AxisAlignedBoundingBox3D
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.*

/**
 * The support-free trim on three shapes, each of which overhangs well past the limit before
 * trimming: a flaring cone shell, a T-shaped solid with a cantilever, and a gyroid sheet. Each
 * trimmed layer's overhang over the layer below is measured, not taken from the construction.
 */
class SupportFreeTest {
    private fun assume() =
        org.junit.Assume.assumeTrue("SKIPPED support-free test: ${ManifoldLibrary.describe()}", ManifoldLibrary.isAvailable)

    private val tolerance = 1e-6

    private fun check(name: String, stack: SupportFreeLayers) {
        println(
            "support-free $name: ${stack.layers.size} layers, limit ${stack.overhangLimit}, " +
                "max overhang sliced ${stack.maxSlicedOverhang} trimmed ${stack.maxOverhang}, kept ${stack.keptFraction}",
        )
        assertTrue(stack.layers.size > 5, "$name: ${stack.layers.size} layers")
        assertTrue(
            stack.maxSlicedOverhang > 2.0 * stack.overhangLimit,
            "$name: untrimmed overhang ${stack.maxSlicedOverhang} should exceed the limit, or the test proves nothing",
        )
        stack.layers.forEachIndexed { i, layer ->
            assertTrue(
                layer.overhang <= stack.overhangLimit + tolerance,
                "$name layer $i at z=${layer.z}: overhang ${layer.overhang} > limit ${stack.overhangLimit}",
            )
            assertTrue(layer.isConsistentlyOriented, "$name layer $i: contours not closed and consistently wound")
            assertTrue(layer.trimmedArea <= layer.slicedArea + 1e-9, "$name layer $i: trimming added area")
        }
        assertTrue(stack.layers.first().trimmedArea > 0.0, "$name: empty first layer")
        assertTrue(stack.keptFraction in 0.01..0.9999, "$name: kept ${stack.keptFraction}")
        // The trimmed contours really are closed loops: the toolpath returns to each loop's start.
        val jumps = stack.toolpathJumps()
        assertEquals(stack.layers.sumOf { it.trimmed.count { r -> r.size >= 3 } } - 1, jumps.size, "$name: one jump per loop")
    }

    @Test fun flaringConeShellStaysUnderTheLimit() {
        assume()
        // A cone shell flaring outward at 60 degrees from vertical, 1.2 mm wall: each 0.5 mm layer
        // steps out 0.87 mm, against a 0.3 mm limit.
        val shell = Solid.scope {
            val outer = Solid.cylinder(10.0, 5.0, 5.0 + 10.0 * 1.732, segments = 96)
            val inner = Solid.cylinder(10.02, 3.8, 3.8 + 10.02 * 1.732, segments = 96)
            (outer - inner).copy()
        }
        shell.use {
            val stack = it.supportFreeLayers(layerHeight = 0.5, overhangLimit = 0.3)
            check("cone shell", stack)
            // The radius the printed wall reaches grows by at most the limit per layer.
            val radii = stack.layers.map { l -> l.trimmed.flatten().maxOfOrNull { p -> hypot(p.first, p.second) } ?: 0.0 }
            radii.zipWithNext().forEach { (a, b) -> if (b > 0.0) assertTrue(b - a <= 0.3 + 1e-3, "radius step ${b - a}") }
        }
    }

    @Test fun flaredShellLeansBackInsteadOfVanishing() {
        assume()
        // The same 60 degree cone, 1.2 mm wall. Plain trimming keeps a few percent of it; as a
        // shell, every layer keeps a full-thickness wall that climbs at the limit instead.
        val shell = Solid.scope {
            val outer = Solid.cylinder(10.0, 5.0, 5.0 + 10.0 * 1.732, segments = 96)
            val inner = Solid.cylinder(10.02, 3.8, 3.8 + 10.02 * 1.732, segments = 96)
            (outer - inner).copy()
        }
        shell.use {
            val plain = it.supportFreeLayers(layerHeight = 0.5, overhangLimit = 0.3)
            val leaned = it.supportFreeLayers(layerHeight = 0.5, overhangLimit = 0.3, shellThickness = 1.2)
            println("support-free shell: plain kept ${plain.keptFraction}, shell kept ${leaned.keptFraction}, max overhang ${leaned.maxOverhang}")
            assertTrue(plain.keptFraction < 0.1, "plain trimming kept ${plain.keptFraction}; the test needs a shell that vanishes")
            assertTrue(leaned.keptFraction > 0.4, "shell kept ${leaned.keptFraction}")
            leaned.layers.forEachIndexed { i, layer ->
                assertTrue(layer.overhang <= leaned.overhangLimit + tolerance, "layer $i: overhang ${layer.overhang}")
                assertTrue(layer.isConsistentlyOriented, "layer $i: contours not consistently wound")
                val radii = layer.trimmed.flatten().map { p -> hypot(p.first, p.second) }
                assertTrue(radii.isNotEmpty(), "layer $i is empty")
                val wall = radii.max() - radii.min()
                assertTrue(abs(wall - 1.2) < 0.15, "layer $i at z=${layer.z}: wall ${wall}, not 1.2")
                // One annulus per layer: an outline and its hole.
                assertEquals(2, layer.trimmed.size, "layer $i: ${layer.trimmed.size} contours")
            }
            // The outer radius climbs by the limit per layer, not by the cone's 0.87 mm.
            val outer = leaned.layers.map { l -> l.trimmed.flatten().maxOf { p -> hypot(p.first, p.second) } }
            outer.zipWithNext().drop(1).forEach { (a, b) -> assertEquals(0.3, b - a, 0.05, "outer radius step") }
        }
    }

    @Test fun cantileverIsTrimmedToA45DegreeRamp() {
        assume()
        val limit = overhangLimitForAngle(0.4, 45.0)
        assertEquals(0.4, limit, 1e-12)
        val tee = Solid.scope {
            (Solid.cube(4.0, 4.0, 10.0).translated(-2.0, -2.0, 0.0) +
                Solid.cube(14.0, 4.0, 2.9).translated(-2.0, -2.0, 7.1)).copy()
        }
        tee.use {
            val stack = it.supportFreeLayers(layerHeight = 0.4, overhangLimit = limit)
            check("tee", stack)
            // Inside the cantilever, layer k above its underside reaches x = 2 + 0.4 * (k + 1) or so.
            val top = stack.layers.last()
            val reach = top.trimmed.flatten().maxOf { p -> p.first }
            val layersInArm = stack.layers.count { l -> l.z > 7.1 }
            assertTrue(abs(reach - (2.0 + limit * layersInArm)) < 0.5, "reach $reach after $layersInArm layers")
        }
    }

    @Test fun gyroidSheetStaysUnderTheLimit() {
        assume()
        val bounds = AxisAlignedBoundingBox3D(Vec3(-6f, -6f, 0f), Vec3(6f, 6f, 8f))
        val s = 2.0 * Math.PI / 6.0
        val sheet = Solid.levelSet(bounds, edgeLength = 0.25) { x, y, z ->
            val g = sin(s * x) * cos(s * y) + sin(s * y) * cos(s * z) + sin(s * z) * cos(s * x)
            val box = minOf(5.5 - abs(x), 5.5 - abs(y), minOf(z - 0.2, 7.8 - z))
            minOf(0.3 - abs(g), box)
        }
        sheet.use {
            val stack = it.supportFreeLayers(layerHeight = 0.3, overhangLimit = 0.15, minFeature = 0.05)
            check("gyroid", stack)
            assertTrue(stack.layers.all { l -> l.isConsistentlyOriented })
        }
    }

    @Test fun overhangMeasurementMatchesASteppedSquare() {
        val square = { h: Double -> listOf(-h to -h, h to -h, h to h, -h to h) }
        assertEquals(0.5, overhangOf(listOf(listOf(-1.5 to -1.0, 1.5 to -1.0, 1.5 to 1.0, -1.5 to 1.0)), listOf(square(1.0)), 0.01), 1e-9)
        assertEquals(0.0, overhangOf(listOf(square(1.0)), listOf(square(1.5)), 0.01), 0.0)
        // Corner of a 1.5 square over a 1.0 square is sqrt(2) * 0.5 away.
        assertEquals(hypot(0.5, 0.5), overhangOf(listOf(listOf(-1.5 to -1.5, 1.5 to -1.5, 1.5 to 1.5, -1.5 to 1.5)), listOf(square(1.0)), 0.01), 1e-9)
        // A hole in the layer below counts as no material.
        val ring = listOf(square(2.0), square(1.0).reversed())
        assertEquals(1.0, overhangOf(listOf(listOf(-0.0 to 0.0, 0.01 to 0.0, 0.0 to 0.01)), ring, 0.001), 0.02)
        assertTrue(contoursConsistentlyOriented(ring))
        assertFalse(contoursConsistentlyOriented(listOf(square(2.0), square(1.0))))
    }
}
