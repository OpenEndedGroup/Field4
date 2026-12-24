package afield.lang.solidsl

import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import afield.lang.solidsl.study.SolidScene
import afield.lang.solidsl.study.SolidStudyShader
import afield.lang.solidsl.study.SolidView
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * How far a ray may step through a solid's field: [slope] is a bound no pair of points exceeds,
 * [toStepField] never says there is more room than there is, and a march that uses them passes no surface that a very
 * fine one finds.
 */
class SolidSLSlopeTest {

    private val star = Profile.star(6, 0.85, 0.42)

    /** One or more solids for each node that has a rule in [slope], with a proved bound. */
    private val proved: List<Pair<String, SolidExpr>> = listOf(
        "sphere" to sphere(1.0),
        "cuboid" to cuboid(2.0, 1.0, 0.5),
        "cone" to cone(1.5, 0.7),
        "gyroid" to gyroid(4.0, 0.2),
        "gyroid, below 1" to gyroid(0.4, 0.2),
        "gyroid, scaled down" to gyroid(3.0, 0.2).sized(0.25),
        "union" to (sphere(0.8) + cuboid(1.4, 0.4, 0.4)),
        "intersect" to (sphere(1.0) and sphere(1.0).at(1.0, 0.0, 0.0)),
        "difference" to (cuboid(2.0, 2.0, 1.0) - cylinder(3.0, 0.4)),
        "smooth union" to smoothUnion(sphere(0.6), cuboid(1.8, 0.5, 0.5), 0.2),
        "smooth difference" to smoothDifference(cuboid(1.6, 1.6, 0.6), sphere(0.8).at(0.6, 0.0, 0.4), k = 0.25),
        "round" to cuboid(1.4, 1.0, 0.6).rounded(0.2),
        "shell" to sphere(1.0).shelled(0.1),
        "uneven scale" to cuboid(1.0, 1.0, 1.0).sized(2.0, 1.0, 0.5),
        "fold" to cuboid(1.0, 0.6, 0.6).at(-0.6, 0.2, 0.0).folded(1.0, 0.5, 0.2, 0.1),
        "revolve" to torus(0.8, 0.25),
        "revolve, a wedge" to Profile.rect(0.6, 0.6).translated(1.2, 0.0).revolved(270.0),
        "extrude" to star.extruded(0.8),
        "twist, rectangle" to Profile.rect(2.0, 0.6).extruded(2.0, twistDegrees = 90.0),
        "twist, star" to star.extruded(2.4, twistDegrees = 140.0),
        "twist, hard" to Profile.rect(2.0, 0.2).extruded(2.0, twistDegrees = 720.0),
        "twist, a circle on the axis" to Profile.circle(0.6).extruded(1.0, twistDegrees = 400.0),
        "twist, off centre" to Profile.circle(0.3).translated(0.7, 0.0).extruded(2.0, twistDegrees = 360.0),
        "twist, boolean profile" to (Profile.rect(1.6, 1.6) - Profile.circle(0.5).translated(0.4, 0.2)).offset(0.1).extruded(1.5, twistDegrees = 200.0),
        "twist, folded profile" to Profile.rect(0.5, 0.2).translated(0.6, 0.1).hexFolded().extruded(1.0, twistDegrees = 120.0),
        "taper, narrowing" to Profile.rect(2.0, 1.0).extruded(1.0, scaleTop = 0.3),
        "taper, widening" to star.extruded(0.6, scaleTop = 2.2),
        "taper, to a point" to Profile.rect(1.6, 1.6).extruded(1.2, scaleTop = 0.0),
        "taper, uneven profile" to Profile.circle(0.5).sized(2.0, 0.7).extruded(1.0, scaleTop = 0.4),
        "twist and taper" to star.extruded(1.4, twistDegrees = 150.0, scaleTop = 1.7),
        "repeat" to sphere(0.3).repeated(0.9, 0.9, 0.0, 1),
        "repeat, past its cell" to cuboid(1.4, 0.3, 0.3).repeated(1.0, 1.0, 0.0, 2),
        "repeat, unbounded gyroid's neighbour" to cuboid(0.4, 0.5, 0.2).repeated(1.0, 0.8, 0.7),
        "profile repeat, twisted" to Profile.rect(0.2, 0.3).repeated(0.5, 0.5, 1, 1).extruded(1.2, twistDegrees = 100.0),
        "menger" to mengerSponge(3),
        "sierpinski" to sierpinskiTetrahedron(4),
    )

    private fun direction(r: Random): DoubleArray {
        while (true) {
            val d = DoubleArray(3) { r.nextDouble() * 2 - 1 }
            val l = sqrt(d.sumOf { it * it })
            if (l in 1e-3..1.0) return DoubleArray(3) { d[it] / l }
        }
    }

    /**
     * The steepest difference quotient of [f] over [count] pairs. Half are close together. A third start near the walls of
     * [solid]'s twisted or tapered parts: their ends, their own cylinder, and twice its radius, where the rules change.
     */
    private fun steepest(solid: SolidExpr, f: Field3, count: Int = 120_000, seed: Int = 3): Double {
        val r = Random(seed)
        val e = solid as? SolidExpr.Extrude
        val height = e?.height ?: 1.0
        val reach = e?.reach() ?: 1.0
        var most = 0.0
        repeat(count) {
            val p = when (it % 3) {
                0 -> DoubleArray(3) { r.nextDouble() * 4 - 2 }
                1 -> DoubleArray(3) { (r.nextDouble() * 4 - 2) * 4 }
                else -> {
                    val a = r.nextDouble() * 2 * Math.PI
                    val radius = reach * (1 + r.nextInt(2)) + (r.nextDouble() - 0.5) * 0.02
                    val z = if (r.nextBoolean()) r.nextDouble() * height else height * r.nextInt(2) + (r.nextDouble() - 0.5) * 0.02
                    doubleArrayOf(radius * cos(a), radius * sin(a), z)
                }
            }
            val d = direction(r)
            val l = if (it % 2 == 0) 1e-4 else r.nextDouble()
            most = max(most, abs(f.at(p[0] + d[0] * l, p[1] + d[1] * l, p[2] + d[2] * l) - f.at(p[0], p[1], p[2])) / l)
        }
        return most
    }

    @Test
    fun `no field is steeper than its slope`() {
        println("%-38s %8s %8s".format("solid", "bound", "seen"))
        for ((name, solid) in proved) {
            val slope = solid.slope()
            assertTrue(slope.isProved, "$name: ${slope.reasons}")
            assertEquals(slope.bound, solid.lipschitz())
            val seen = steepest(solid, solid.toField3())
            println("%-38s %8.3f %8.3f".format(name, slope.bound, seen))
            assertTrue(seen <= slope.bound * (1 + 1e-6), "$name: a slope of $seen against a bound of ${slope.bound}")
            assertTrue(seen > 0.55 * slope.bound, "$name: a bound of ${slope.bound} is far above anything seen, $seen")
            assertEquals(slope.bound > 1.0, slope.reasons.isNotEmpty(), "$name: ${slope.reasons}")
        }
    }

    /** The control for the test above: a bound that takes the profile's reach to be 15% shorter is caught. */
    @Test
    fun `a bound that is too small is caught`() {
        for (name in listOf("twist, rectangle", "twist, star", "twist, hard", "twist, off centre", "taper, narrowing", "twist and taper")) {
            val solid = proved.first { it.first == name }.second as SolidExpr.Extrude
            val along = sqrt(solid.slope().bound.let { it * it } - 1.0)
            val short = hypot(1.0, along * 0.85)
            assertTrue(steepest(solid, solid.toField3()) > short, "$name: nothing seen above $short, so the bound is untested")
        }
    }

    @Test
    fun `what cannot be proved says so`() {
        val lopsided = sphere(0.1).at(0.35, 0.0, 0.0).repeated(1.0, 0.0, 0.0)
        assertFalse(lopsided.slope().isProved)
        assertNull(lopsided.lipschitz())
        assertTrue(lopsided.slope().reasons.single().contains("a guess"), "${lopsided.slope().reasons}")
        assertTrue(lopsided.fieldNotes().any { it.contains("not symmetric") }, "${lopsided.fieldNotes()}")

        val ellipse = Profile.circle(0.5).sized(2.0, 0.7).extruded(1.0, twistDegrees = 180.0)
        assertNull(ellipse.lipschitz())
        // The field really does get steeper without limit, so null is the right answer for all of space.
        val f = ellipse.toField3()
        fun at(radius: Double) = (0 until 360).maxOf { a ->
            val x = radius * cos(Math.toRadians(a.toDouble())); val y = radius * sin(Math.toRadians(a.toDouble()))
            abs(f.at(x, y, 0.50005) - f.at(x, y, 0.49995)) / 1e-4
        }
        assertTrue(at(100.0) > 9 * at(10.0), "${at(100.0)} against ${at(10.0)}")
        // The two lopsided parts still have proved local steps.
        assertTrue(lopsided.isStepProved() && ellipse.isStepProved())
        assertFalse(lopsided.rounded(0.05).isStepProved())
        assertFalse(Profile.rect(1.0, 1.0).extruded(1.0, scaleTop = -0.5).slope().isProved)
    }

    @Test
    fun `symmetry is read off the tree`() {
        assertEquals(0.0, (cuboid(1, 2, 3) - cylinder(4, 0.2)).mirrorCentre(0))
        assertEquals(0.4, Profile.rect(1.0, 1.0).extruded(0.8).mirrorCentre(2))
        assertEquals(0.0, Profile.rect(1.0, 1.0).extruded(0.8).at(0.0, 0.0, -0.4).mirrorCentre(2))
        assertEquals(0.0, Profile.star(5, 1.0, 0.4).mirrorCentre(1))
        assertNull(Profile.star(5, 1.0, 0.4).mirrorCentre(0))
        assertEquals(0.0, Profile.star(5, 1.0, 0.4).turned(90.0).mirrorCentre(0))
        assertNull(cone(1.0, 0.5).mirrorCentre(2))
        assertEquals(0.0, cone(1.0, 0.5).turned(y = 90.0).mirrorCentre(2))
        assertNull(cone(1.0, 0.5).turned(y = 90.0).mirrorCentre(0))
        assertEquals(0.3, sphere(0.2).at(0.7, 0.1, 0.0).folded(1.0, 0.0, 0.0, 0.3).mirrorCentre(0))
        // Every answer the tree gives is one the field agrees with.
        val r = Random(8)
        for ((name, solid) in proved) for (axis in 0..2) {
            val c = solid.mirrorCentre(axis) ?: continue
            val f = solid.toField3()
            repeat(300) {
                val p = DoubleArray(3) { r.nextDouble() * 4 - 2 }
                val q = p.copyOf().also { q -> q[axis] = 2 * c - p[axis] }
                assertEquals(f.at(p[0], p[1], p[2]), f.at(q[0], q[1], q[2]), 1e-9, "$name, axis $axis about $c")
            }
        }
    }

    /** Solids whose parts are not all equally steep, or that only have a local proof. */
    private val mixed: List<Pair<String, SolidExpr>> = listOf(
        "gyroid ball" to (sphere(1.0) and gyroid(6.0, 0.12)),
        "gyroid plate" to (gyroid(9.0, 0.2) and cuboid(2.0, 2.0, 0.6)),
        "twisted column on a plate" to (star.extruded(2.4, twistDegrees = 140.0).at(0.0, 0.0, -1.2) + cuboid(3.6, 3.6, 0.5).at(0.0, 0.0, -1.35)),
        "ribbon" to Profile.rect(2.0, 0.12).extruded(2.0, twistDegrees = 540.0),
        "twisted hole" to (cuboid(2.0, 2.0, 1.0) - Profile.rect(1.2, 0.3).extruded(2.0, twistDegrees = 180.0).at(0.0, 0.0, -1.0)),
        "twisted ellipse" to Profile.circle(0.5).sized(2.0, 0.5).extruded(2.0, twistDegrees = 270.0),
        "lopsided row" to sphere(0.1).at(0.35, 0.0, 0.0).repeated(1.0, 0.0, 0.0, 2),
        "lopsided holes" to (cuboid(3.0, 3.0, 0.6) - cylinder(1.0, 0.12).at(0.2, -0.15, 0.0).repeated(0.8, 0.7, 0.0, 1)),
        "lopsided twisted row" to Profile.rect(0.4, 0.1).extruded(1.0, twistDegrees = 180.0).at(0.1, 0.05, 0.0).sized(0.9).repeated(0.8, 0.6, 0.0, 2),
        "pyramid" to Profile.rect(1.6, 1.6).extruded(1.2, scaleTop = 0.0),
        "assembly" to ((cuboid(3.0, 2.0, 0.3) - cylinder(1.0, 0.2).at(1.1, 0.6, 0.0)) +
            Profile.rect(0.5, 0.1).extruded(1.2, twistDegrees = 540.0).at(-0.8, 0.0, 0.1) +
            (gyroid(12.0, 0.2) and sphere(0.6)).at(0.7, -0.2, 0.7)),
    )

    /** Every copy of the lopsided solids written out, since their own fields are what is in question. */
    private fun truth(name: String, solid: SolidExpr): Field3 = when (name) {
        "lopsided row" -> unionOf((-2..2).map { sphere(0.1).at(0.35 + it, 0.0, 0.0) }).toField3()
        else -> solid.toField3()
    }

    /**
     * From a point where the step function says `r`, nothing within `r` is inside the solid. The two controls step by the
     * field itself, and by the 0.4 it used to be scaled by; both claim room that is not there.
     */
    @Test
    fun `a step never reaches the surface`() {
        val field = mutableSetOf<String>(); val habit = mutableSetOf<String>()
        for ((name, solid) in mixed + proved) {
            val f = truth(name, solid); val step = solid.toStepField(); val own = solid.toField3()
            assertTrue(solid.isStepProved(), name)
            val r = Random(name.hashCode())
            val far = if (name in setOf("gyroid", "gyroid, below 1", "gyroid, scaled down")) 1.0 else 2.2
            var probes = 0; var past = 0
            repeat(6_000) {
                val p = DoubleArray(3) { (r.nextDouble() * 2 - 1) * far }
                val clear = step.at(p[0], p[1], p[2])
                if (clear <= 1e-4) return@repeat
                probes++
                val d = own.at(p[0], p[1], p[2])
                repeat(80) {
                    val u = direction(r)
                    fun inside(l: Double) = f.at(p[0] + u[0] * l, p[1] + u[1] * l, p[2] + u[2] * l) < 0
                    val at = 0.2 + 0.8 * r.nextDouble()
                    if (inside(clear * at * 0.9999)) past++
                    if (inside(d * at * 0.9999)) field += name
                    if (inside(d * at * 0.4 * 0.9999)) habit += name
                }
            }
            assertEquals(0, past, "$name: the surface was within the step at $past of $probes points")
        }
        println("stepping by the field itself passes a surface in: $field")
        println("stepping by 0.4 of the field passes a surface in: $habit")
        assertTrue("lopsided row" in field && "ribbon" in field && "gyroid ball" in field, "$field")
        assertTrue("lopsided row" in habit && "ribbon" in habit, "$habit")
        // The old belief: booleans of true distances are not among them.
        for (name in listOf("union", "intersect", "difference", "smooth difference", "menger", "sierpinski")) assertFalse(name in field, name)
    }

    @Test
    fun `the step function is the same number in GLSL`() {
        val r = Random(12)
        for ((name, solid) in mixed + proved) {
            val emitted = solid.toGlslStep()
            assertEquals(solid.isStepProved(), emitted.isProved)
            val program = GlslInterpreter.parse(emitted.glsl, emitted.functionName)
            val step = solid.toStepField()
            repeat(1500) {
                val x = r.nextDouble() * 6 - 3; val y = r.nextDouble() * 6 - 3; val z = r.nextDouble() * 6 - 3
                val a = step.at(x, y, z); val b = program.eval(x, y, z)
                assertTrue(abs(a - b) <= 1e-9 * max(1.0, abs(a)), "$name at ($x, $y, $z): Kotlin $a, GLSL $b")
            }
            if (emitted.isUniform) {
                val f = solid.toField3(); val s = solid.toGlsl().stepScale
                assertEquals(f.at(0.3, 1.2, -0.4) * s, step.at(0.3, 1.2, -0.4), 1e-12, name)
            }
            for ((kind, source) in listOf("raymarch" to solid.toRaymarchFragment(), "study" to SolidStudyShader.fragment(SolidScene(solid)))) {
                val spirv = ShaderSPIRVUtils.compileShader("slope-$kind.frag", source, ShaderKind.FRAGMENT_SHADER)
                assertTrue((spirv.bytecode()?.remaining() ?: 0) > 0, "$name: no SPIR-V for $kind")
            }
        }
        assertTrue(mixed.none { it.second.toGlslStep().isUniform })
        assertTrue((cuboid(2.0, 2.0, 1.0) - cylinder(3.0, 0.4)).toGlslStep().isUniform)
    }

    /** The tip of a pyramid, and everything above it, used to be NaN. */
    @Test
    fun `a pyramid has a field above its tip`() {
        val pyramid = Profile.rect(1.6, 1.6).extruded(1.2, scaleTop = 0.0)
        val f = pyramid.toField3()
        assertEquals(1.0, f.at(0.0, 0.0, 2.2), 1e-5)
        assertEquals(0.5, f.at(0.5, 0.0, 1.2), 1e-5)
        assertTrue(f.at(0.0, 0.0, 0.6) < 0)
        assertNotNull(march(pyramid, pyramid.toStepField(), 0.0, 0.0, 4.0, 0.0, 0.0, -1.0).hit)
    }

    /** A thin wall met by a ray that a full step would carry through it. */
    @Test
    fun `a thin wall stops the ray`() {
        // The ray runs just outside the axis of a twisted ribbon, where the wall sweeps across it.
        val ribbon = Profile.rect(2.0, 0.02).extruded(2.0, twistDegrees = 720.0)
        val row = cuboid(0.02, 1.0, 1.0).at(0.4, 0.0, 0.0).repeated(1.0, 0.0, 0.0, 2)
        val r = Random(6)
        var rays = 0; var passedByField = 0
        for (solid in listOf(ribbon, row)) {
            val f = solid.toField3(); val step = solid.toStepField()
            repeat(3_000) {
                val from = direction(r).let { d -> DoubleArray(3) { a -> d[a] * 3.5 } }
                val to = DoubleArray(3) { a -> (r.nextDouble() - 0.5) * (if (solid === ribbon) 1.6 else 0.9) + if (a == 2 && solid === ribbon) 1.0 else 0.0 }
                val d = DoubleArray(3) { a -> to[a] - from[a] }
                val l = sqrt(d.sumOf { it * it }); for (a in 0..2) d[a] /= l
                var first: Double? = null
                var t = 0.0
                while (t < 7.0) { if (f.at(from[0] + d[0] * t, from[1] + d[1] * t, from[2] + d[2] * t) < 0) { first = t; break }; t += 1e-3 }
                if (first == null) return@repeat
                rays++
                val m = march(solid, step, from[0], from[1], from[2], d[0], d[1], d[2], maxSteps = 4000)
                assertTrue(m.hit != null && m.hit <= first + 1e-3, "marched to ${m.hit}, past the wall at $first")
                val naive = march(solid, f, from[0], from[1], from[2], d[0], d[1], d[2], maxSteps = 4000)
                if (naive.hit == null || naive.hit > first + 1e-2) passedByField++
            }
        }
        println("thin walls: $rays rays, the field alone passed the first wall on $passedByField")
        assertTrue(rays > 2_000 && passedByField > 100, "$rays rays, $passedByField passed")
    }

    // ---- the study's own march, counted -------------------------------------------------------

    private class March(val hit: Double?, val steps: Int, val ranOut: Boolean)

    /** One ray by the rule in [SolidStudyShader]: the same threshold, smallest step and limit. */
    private fun march(
        solid: SolidExpr, step: Field3, ox: Double, oy: Double, oz: Double, dx: Double, dy: Double, dz: Double,
        start: Double = 0.0, far: Double = 12.0, maxSteps: Int = 160,
        radius: Double = SolidStudyShader.frame(solid).second, field: Field3 = solid.toField3(),
    ): March {
        var t = start
        for (i in 1..maxSteps) {
            val x = ox + dx * t; val y = oy + dy * t; val z = oz + dz * t
            val clear = step.at(x, y, z)
            val near = radius * 2e-4 * (1 + t / radius)
            if (clear < near && field.at(x, y, z) < near) return March(t, i, false)
            t += max(clear, radius * 1e-4)
            if (t > far) return March(null, i, false)
        }
        return March(null, maxSteps, true)
    }

    /** What [SolidExpr.toGlsl] used to scale a step by, matched on the kinds of node in the tree. */
    private fun habit(e: SolidExpr): Double {
        var slow = 1.0
        fun profile(p: Profile) { when (p) {
            is Profile.Intersect -> { slow = min(slow, 0.7); p.children.forEach(::profile) }
            is Profile.Difference -> { slow = min(slow, 0.7); p.children.forEach(::profile) }
            is Profile.Scale -> { if (p.x != p.y) slow = min(slow, 0.7); profile(p.child) }
            is Profile.Union -> p.children.forEach(::profile)
            is Profile.Offset -> profile(p.child); is Profile.Translate -> profile(p.child); is Profile.Rotate -> profile(p.child)
            is Profile.Fold -> profile(p.child); is Profile.Repeat -> profile(p.child)
            is Profile.Circle, is Profile.Rect, is Profile.Polygon, Profile.Empty -> {}
        } }
        fun visit(s: SolidExpr) { when (s) {
            is SolidExpr.Gyroid -> slow = 0.4
            is SolidExpr.Extrude -> {
                profile(s.profile)
                if (s.twistDegrees != 0.0) slow = 0.4 else if (s.scaleTop != 1.0) slow = min(slow, 0.7)
            }
            is SolidExpr.Revolve -> { profile(s.profile); if (s.degrees != 360.0) slow = min(slow, 0.7) }
            is SolidExpr.Intersect -> { slow = min(slow, 0.7); s.children.forEach(::visit) }
            is SolidExpr.Difference -> { slow = min(slow, 0.7); s.children.forEach(::visit) }
            is SolidExpr.SmoothDifference -> { slow = min(slow, 0.7); visit(s.a); visit(s.b) }
            is SolidExpr.SmoothUnion -> { visit(s.a); visit(s.b) }
            is SolidExpr.Union -> s.children.forEach(::visit)
            is SolidExpr.Scale -> { if (s.x != s.y || s.y != s.z) slow = min(slow, 0.7); visit(s.child) }
            is SolidExpr.Translate -> visit(s.child); is SolidExpr.Rotate -> visit(s.child); is SolidExpr.Mirror -> visit(s.child)
            is SolidExpr.Fold -> visit(s.child); is SolidExpr.Repeat -> visit(s.child)
            is SolidExpr.Round -> visit(s.child); is SolidExpr.Shell -> visit(s.child)
            is SolidExpr.Sphere, is SolidExpr.Cuboid, is SolidExpr.Cylinder, SolidExpr.Empty -> {}
        } }
        visit(e)
        return slow
    }

    private class Tally(val steps: Double, val worst: Int, val missed: Int, val ranOut: Int)

    @Test
    fun `the study's rays take fewer steps and miss nothing`() {
        val plate = cuboid(3.2, 2.2, 0.42) - unionOf(
            listOf(-1.1 to -0.7, 1.1 to -0.7, -1.1 to 0.7, 1.1 to 0.7).map { (x, y) -> cylinder(2.0, 0.30).at(x, y, 0.0) })
        val boss = smoothUnion(sphere(0.42).at(0.0, 0.0, 0.62), cylinder(1.1, 0.26).at(0.0, 0.0, 0.30), k = 0.22)
        val drilled = differenceOf(listOf(cuboid(2.4, 2.4, 1.2), cuboid(1.6, 1.6, 0.8).at(0.0, 0.0, 0.5)) +
            List(5) { i -> cylinder(4.0, 0.12).turned(x = 90.0).at(-0.9 + 0.45 * i, 0.0, -0.1) } +
            List(5) { i -> cylinder(4.0, 0.12).turned(y = 90.0).at(0.0, -0.9 + 0.45 * i, -0.35) }) and sphere(1.55)
        val column = star.extruded(2.4, twistDegrees = 140.0).at(0.0, 0.0, -1.2)
        val scenes = listOf(
            "page: plate and boss" to (plate + boss),
            "page: menger 3" to mengerSponge(3),
            "page: sierpinski 5" to sierpinskiTetrahedron(5),
            "gallery: twisted column" to (smoothUnion(column, cuboid(3.6, 3.6, 0.5).at(0.0, 0.0, -1.35), k = 0.18) - cylinder(4.0, 0.28)),
            "drilled block" to drilled,
        ) + mixed
        val width = 128; val height = 96
        println("$width x $height rays; missed: the reference meets a surface the march passed; out: stopped at 160 steps before the surface")
        println("%-26s %6s | %7s %6s %6s | %7s %6s %6s | %7s".format("solid", "scale", "steps", "missed", "out", "steps", "missed", "out", "hits"))
        var oldMissed = 0
        for ((name, solid) in scenes) {
            val (c, radius) = SolidStudyShader.frame(solid)
            val f = solid.toField3(); val step = solid.toStepField(); val s = habit(solid)
            val view = SolidView()
            val yaw = Math.toRadians(view.yawDegrees); val pitch = Math.toRadians(view.pitchDegrees)
            val away = doubleArrayOf(sin(yaw) * cos(pitch), -cos(yaw) * cos(pitch), sin(pitch))
            val eye = DoubleArray(3) { c[it] + radius * view.distance * away[it] }
            val right = doubleArrayOf(cos(yaw), sin(yaw), 0.0)
            val up = doubleArrayOf(-sin(yaw) * sin(pitch), cos(yaw) * sin(pitch), cos(pitch))
            val near = max(0.0, radius * (view.distance - 1.05)); val far = radius * (view.distance + 1.5)
            fun ray(i: Int): DoubleArray {
                val u = ((i % width + 0.5) * 2 - width) / height; val v = -((i / width + 0.5) * 2 - height) / height
                val d = DoubleArray(3) { -away[it] * 1.7 + right[it] * u + up[it] * v }
                val l = sqrt(d.sumOf { it * it })
                return DoubleArray(3) { d[it] / l }
            }
            val first = DoubleArray(width * height)
            IntStream.range(0, first.size).parallel().forEach { i ->
                val d = ray(i)
                first[i] = Double.NaN
                var t = near
                while (t < far) {
                    if (f.at(eye[0] + d[0] * t, eye[1] + d[1] * t, eye[2] + d[2] * t) < 0) { first[i] = t; break }
                    t += radius / 4000
                }
            }
            fun tally(by: Field3): Tally {
                val all = arrayOfNulls<March>(first.size)
                IntStream.range(0, first.size).parallel().forEach { i ->
                    val d = ray(i)
                    all[i] = march(solid, by, eye[0], eye[1], eye[2], d[0], d[1], d[2], near, far, radius = radius, field = f)
                }
                var missed = 0; var out = 0
                for (i in first.indices) if (!first[i].isNaN()) {
                    val m = all[i]!!
                    if (m.ranOut) out++ else if (m.hit == null || m.hit > first[i] + radius * 2e-3) missed++
                }
                return Tally(all.sumOf { it!!.steps }.toDouble() / all.size, all.maxOf { it!!.steps }, missed, out)
            }
            val old = tally { x, y, z -> f.at(x, y, z) * s }
            val new = tally(step)
            println("%-26s %6.2f | %7.2f %6d %6d | %7.2f %6d %6d | %7d".format(name, s, old.steps, old.missed, old.ranOut, new.steps, new.missed, new.ranOut, first.count { !it.isNaN() }))
            oldMissed += old.missed
            assertEquals(0, new.missed, "$name: rays passed a surface")
        }
        assertTrue(oldMissed > 0, "the old scale missed nothing here, so this shows only speed")
    }
}
