package afield.lang.solidsl

import java.util.Collections
import java.util.TreeMap
import java.util.stream.IntStream
import kotlin.math.PI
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
import kotlin.test.assertTrue

/**
 * [slope] and [toStepField] on expressions nobody chose. `SolidSLSlopeTest` has one solid for each rule, and its only
 * tapered twist was a star, for which a wrong rule gave the right bound.
 *
 * Every failure names the seed of its tree. Change [bases] to move the run to other trees.
 */
class SolidSLRandomSlopeTest {

    /** Two blocks of seeds. The second found a fault in `bounds()` that the first did not. */
    private val bases = listOf(20261224L, 987654321000L)

    // ---- random expressions ------------------------------------------------------------------

    private class Dice(seed: Long) {
        val r = Random(seed)
        fun within(a: Double, b: Double) = a + (b - a) * r.nextDouble()
        fun either(chance: Double) = r.nextDouble() < chance
        fun sign() = if (r.nextBoolean()) 1.0 else -1.0
    }

    private fun Dice.profile(depth: Int): Profile {
        if (depth == 0) return when (r.nextInt(5)) {
            0 -> Profile.circle(within(0.1, 0.9))
            1, 2 -> Profile.rect(within(0.1, 2.0), within(0.1, 2.0))
            3 -> Profile.star(3 + r.nextInt(5), within(0.5, 1.0), within(0.15, 0.5))
            else -> (3 + r.nextInt(4)).let { n ->
                Profile.Polygon(List(n) { i -> (2 * PI * (i + within(0.0, 0.8)) / n).let { a -> within(0.2, 1.1).let { P2(it * cos(a), it * sin(a)) } } })
            }
        }
        fun child() = profile(depth - 1)
        return when (r.nextInt(10)) {
            0 -> Profile.Offset(child(), within(-0.1, 0.3))
            1, 2 -> Profile.Translate(child(), within(-0.8, 0.8), within(-0.8, 0.8))
            3 -> Profile.Rotate(child(), within(0.0, 360.0))
            4 -> if (either(0.5)) within(0.4, 1.6).let { Profile.Scale(child(), it, it * sign()) } else Profile.Scale(child(), within(0.4, 1.8), within(0.4, 1.8))
            5 -> Profile.Fold(child(), if (either(0.5)) 90.0 * r.nextInt(4) else within(0.0, 360.0))
            6 -> Profile.Repeat(child(), within(0.8, 2.5), if (either(0.3)) 0.0 else within(0.8, 2.5), r.nextInt(3), r.nextInt(3))
            7 -> Profile.Union(listOf(child(), if (either(0.1)) Profile.Empty else child()))
            8 -> Profile.Intersect(listOf(child(), child()))
            else -> Profile.Difference(listOf(child(), child()))
        }
    }

    /** Twisted and tapered at once, half of the time by a lot. */
    private fun Dice.sweep(profile: Profile): SolidExpr.Extrude {
        val height = within(0.3, 2.5)
        val top = when (r.nextInt(6)) { 0 -> 0.0; 1 -> within(0.0, 0.3); 2, 3 -> within(0.3, 1.0); else -> within(1.0, 4.0) }
        return SolidExpr.Extrude(profile, height, twistDegrees = sign() * if (either(0.5)) within(5.0, 90.0) else within(90.0, 540.0), scaleTop = top)
    }

    private fun Dice.solid(depth: Int): SolidExpr {
        if (depth == 0) return when (r.nextInt(8)) {
            0 -> sphere(within(0.2, 1.0))
            1 -> cuboid(within(0.2, 2.0), within(0.2, 2.0), within(0.2, 2.0))
            2 -> cylinder(within(0.2, 2.0), within(0.1, 0.9), if (either(0.5)) within(0.0, 0.9) else 0.4)
            3 -> gyroid(within(0.4, 7.0), within(0.05, 0.4))
            4 -> if (either(0.3)) profile(r.nextInt(3)).revolved(within(30.0, 330.0)) else profile(r.nextInt(3)).revolved()
            5 -> profile(r.nextInt(3)).let { p -> if (either(0.5)) p.extruded(within(0.3, 2.0)) else p.extruded(within(0.3, 2.0), twistDegrees = within(-400.0, 400.0)) }
            else -> sweep(profile(r.nextInt(3)))
        }
        fun child() = solid(depth - 1)
        fun part() = if (either(0.08)) SolidExpr.Empty else child()
        return when (r.nextInt(14)) {
            0 -> SolidExpr.Translate(child(), within(-0.8, 0.8), within(-0.8, 0.8), within(-0.8, 0.8))
            1 -> SolidExpr.Rotate(child(), within(0.0, 360.0), within(0.0, 360.0), within(0.0, 360.0))
            2 -> SolidExpr.Rotate(child(), 90.0 * r.nextInt(4), 90.0 * r.nextInt(4), 90.0 * r.nextInt(4))
            3 -> SolidExpr.Scale(child(), sign() * within(0.4, 1.7), within(0.4, 1.7), within(0.4, 1.7))
            4 -> SolidExpr.Mirror(child(), within(-1.0, 1.0), within(-1.0, 1.0), within(0.1, 1.0))
            5 -> SolidExpr.Fold(child(), within(-1.0, 1.0), within(-1.0, 1.0), within(0.1, 1.0), within(-0.3, 0.3))
            6, 7 -> SolidExpr.Repeat(
                child(), within(0.8, 3.0), if (either(0.3)) 0.0 else within(0.8, 3.0), if (either(0.5)) 0.0 else within(0.8, 3.0),
                r.nextInt(3) - 1, r.nextInt(3) - 1, r.nextInt(3) - 1,
            )
            8 -> SolidExpr.Round(child(), within(0.0, 0.2))
            9 -> SolidExpr.Shell(child(), within(0.02, 0.2))
            10 -> SolidExpr.Union(listOf(child(), part(), child()))
            11 -> SolidExpr.Intersect(listOf(child(), child()))
            12 -> SolidExpr.Difference(listOf(child(), part()))
            else -> if (either(0.5)) smoothUnion(child(), child(), within(0.05, 0.4)) else smoothDifference(child(), child(), within(0.05, 0.4))
        }
    }

    private fun kinds(e: Any): Set<String> {
        val out = mutableSetOf<String>()
        fun visit(x: Any) {
            when (x) {
                is SolidExpr -> out += "SolidExpr." + x::class.simpleName
                is Profile -> out += "Profile." + x::class.simpleName
            }
            when (x) {
                is SolidExpr.Extrude -> visit(x.profile); is SolidExpr.Revolve -> visit(x.profile)
                is SolidExpr.Translate -> visit(x.child); is SolidExpr.Rotate -> visit(x.child); is SolidExpr.Scale -> visit(x.child)
                is SolidExpr.Mirror -> visit(x.child); is SolidExpr.Fold -> visit(x.child); is SolidExpr.Repeat -> visit(x.child)
                is SolidExpr.Round -> visit(x.child); is SolidExpr.Shell -> visit(x.child)
                is SolidExpr.Union -> x.children.forEach(::visit); is SolidExpr.Intersect -> x.children.forEach(::visit)
                is SolidExpr.Difference -> x.children.forEach(::visit)
                is SolidExpr.SmoothUnion -> { visit(x.a); visit(x.b) }
                is SolidExpr.SmoothDifference -> { visit(x.a); visit(x.b) }
                is Profile.Offset -> visit(x.child); is Profile.Translate -> visit(x.child); is Profile.Rotate -> visit(x.child)
                is Profile.Scale -> visit(x.child); is Profile.Fold -> visit(x.child); is Profile.Repeat -> visit(x.child)
                is Profile.Union -> x.children.forEach(::visit); is Profile.Intersect -> x.children.forEach(::visit)
                is Profile.Difference -> x.children.forEach(::visit)
            }
        }
        visit(e)
        return out
    }

    // ---- measuring ---------------------------------------------------------------------------

    private fun ball(r: Random): DoubleArray {
        while (true) {
            val d = DoubleArray(3) { r.nextDouble() * 2 - 1 }
            if (d.sumOf { it * it } in 1e-6..1.0) return d
        }
    }

    private fun unit(r: Random) = ball(r).let { d -> val l = sqrt(d.sumOf { it * it }); DoubleArray(3) { d[it] / l } }

    /**
     * The steepest difference quotient of [f] found among points [place] gives: the quotient along the gradient at each,
     * then a climb from the best few. It is a true quotient of two values, so a kink cannot inflate it.
     */
    private fun steepest(f: Field3, r: Random, count: Int, climb: Int = 150, keep: Int = 5, place: (Random) -> DoubleArray): Double {
        val h = 1e-5
        fun at(p: DoubleArray): Double {
            val g = DoubleArray(3) { a ->
                val q = p.copyOf(); q[a] = p[a] + h; val up = f.at(q[0], q[1], q[2]); q[a] = p[a] - h
                (up - f.at(q[0], q[1], q[2])) / (2 * h)
            }
            val l = sqrt(g.sumOf { it * it })
            if (l < 1e-9 || l.isNaN()) return 0.0
            for (a in 0..2) g[a] *= h / l
            return abs(f.at(p[0] + g[0], p[1] + g[1], p[2] + g[2]) - f.at(p[0] - g[0], p[1] - g[1], p[2] - g[2])) / (2 * h)
        }
        val best = List(count) { place(r).let { it to at(it) } }.sortedByDescending { it.second }.take(keep)
        return best.maxOf { (start, value) ->
            var p = start; var v = value; var reach = 0.2
            repeat(climb) {
                val u = ball(r); val q = DoubleArray(3) { a -> p[a] + u[a] * reach }
                val w = at(q)
                if (w > v) { p = q; v = w } else reach = max(reach * 0.94, 1e-4)
            }
            v
        }
    }

    /** Points in and around a sweep, half of them near its two ends, where a taper is widest and narrowest. */
    private fun around(e: SolidExpr.Extrude): (Random) -> DoubleArray {
        val reach = e.reach()!!
        return { r ->
            val a = r.nextDouble() * 2 * PI; val far = reach * (if (r.nextInt(4) == 0) 6.0 else 1.6) * sqrt(r.nextDouble())
            val z = when (r.nextInt(4)) { 0 -> e.height * 0.02 * r.nextDouble(); 1 -> e.height * (1 - 0.02 * r.nextDouble()); else -> e.height * r.nextDouble() }
            doubleArrayOf(far * cos(a), far * sin(a), z)
        }
    }

    private fun <T : Any> eachSeed(count: Int, offset: Long, of: (Long) -> T): List<T> {
        val out = Collections.synchronizedMap(TreeMap<Int, T>())
        IntStream.range(0, count).parallel().forEach { i -> out[i] = of(bases[i % bases.size] + offset + i / bases.size) }
        return out.values.toList()
    }

    // ---- tests -------------------------------------------------------------------------------

    /** Four parts for which the taper's and the twist's steepest places are different points of the outline, so the two add. */
    @Test
    fun `a taper and a twist add up`() {
        val parts = listOf(
            Profile.rect(1.0, 1.0).extruded(1.0, twistDegrees = 90.0, scaleTop = 3.0),
            Profile.rect(2.0, 2.0).extruded(1.0, twistDegrees = 45.0, scaleTop = 2.0),
            Profile.rect(1.0, 1.0).extruded(1.0, twistDegrees = 60.0, scaleTop = 0.0),
            Profile.rect(1.0, 0.4).extruded(1.0, twistDegrees = 90.0, scaleTop = 3.0),
        ).map { it as SolidExpr.Extrude }
        val over = parts.count { e ->
            val seen = steepest(e.toField3(), Random(bases[0]), 20_000, place = around(e))
            println("%-70s bound %.3f, seen %.3f".format("${e.profile} by ${e.twistDegrees} degrees to ${e.scaleTop}", e.slope().bound, seen))
            seen > e.slope().bound * (1 + 1e-5)
        }
        assertEquals(0, over, "steeper than the bound")
    }

    private class Sweep(val seed: Long, val e: SolidExpr.Extrude, val bound: Double, val seen: Double, val rooted: Double?)

    /** The control is the rule this used to have, the root of the squares of two numbers that add: it has to be caught. */
    @Test
    fun `no random sweep is steeper than its slope`() {
        val sweeps = eachSeed(20_000, 0) { seed ->
            val dice = Dice(seed)
            val e = dice.sweep(dice.profile(dice.r.nextInt(3)))
            val s = e.slope(); val arm = e.profile.arm(); val across = arm?.across
            // Without a bound for all of space the claim is about twice the solid's radius, so only look there.
            val near = across == null && arm != null
            val reach = e.reach()
            if (reach == null || reach <= 0.0 || !(s.isProved || near && e.profile.slope().isProved)) Sweep(seed, e, 0.0, 0.0, null)
            else {
                val place = around(e)
                val f = e.toField3()
                // Outside the region a proof covers the field is held at 0, which can only hide steepness there.
                val g = if (near) Field3 { x, y, z -> if (hypot(x, y) > 2 * reach) Double.NaN else f.at(x, y, z) } else f
                val seen = steepest(g, dice.r, 400, place = place)
                val taper = abs(e.scaleTop - 1) / e.height; val twist = abs(Math.toRadians(e.twistDegrees)) / e.height * max(1.0, e.scaleTop)
                val rooted = if (across == null) null else hypot(e.profile.slope().bound, min(hypot(taper * arm.along, twist * across), arm.both * hypot(taper, twist)))
                Sweep(seed, e, s.bound, seen, rooted)
            }
        }
        val checked = sweeps.filter { it.bound > 0 }
        val over = checked.filter { it.seen > it.bound * (1 + 1e-5) }
        val caught = checked.filter { it.rooted != null && it.seen > it.rooted * (1 + 1e-5) }
        val tight = checked.map { it.seen / it.bound }.sorted()
        println("random sweeps, seeds from $bases: ${checked.size} of ${sweeps.size} checked, ${over.size} steeper than their bound, ${checked.count { it.rooted == null }} with a bound only near the solid")
        println("seen / bound: median %.3f, highest %.6f; the old rule is exceeded by ${caught.size}, by up to %.1f%%".format(
            tight[tight.size / 2], tight.last(), 100 * ((caught.maxOfOrNull { it.seen / it.rooted!! } ?: 1.0) - 1)))
        over.sortedByDescending { it.seen / it.bound }.take(8).forEach { println("  seed ${it.seed}: bound ${it.bound}, seen ${it.seen}: ${it.e}") }
        assertTrue(checked.size > 15_000)
        assertEquals(0, over.size, "steeper than their bound: seeds ${over.take(20).map { it.seed }}")
        assertTrue(caught.size > 1000, "the old rule was caught ${caught.size} times, so this test would not have seen the mistake")
    }

    /** Offsetting a field that reads less than the distance covers more than its bounds grown by as much. */
    @Test
    fun `bounds hold an offset of an uneven scale, and an unbounded shape stays unbounded when cut`() {
        val squashed = Profile.circle(0.5).sized(0.5, 2.0).offset(0.2)
        val f = squashed.toField2()
        assertTrue(f.at(0.0, 1.7) < 0 && squashed.bounds()!!.maxY >= 1.7, "${squashed.bounds()}")
        val solid = sphere(0.5).sized(0.5, 2.0, 1.0).rounded(0.2)
        assertTrue(solid.toField3().at(0.0, 1.35, 0.0) < 0 && solid.bounds()!!.max.y >= 1.35f, "${solid.bounds()}")
        assertEquals(null, (gyroid() - sphere(1.0)).bounds())
        // Where the field is the distance, the bounds stay as tight as they were.
        assertEquals(1.2f, sphere(1.0).turned(20.0, 30.0, 40.0).rounded(0.2).let { it.bounds()!!.max.x } - (sphere(1.0).turned(20.0, 30.0, 40.0).bounds()!!.max.x - 1f), 1e-6f)
    }

    private class Tree(
        val seed: Long, val e: SolidExpr, val slopeProved: Boolean, val stepProved: Boolean, val ratio: Double,
        val probes: Int, val past: Int, val rays: Int, val jumped: Int, val fieldPast: Int, val glsl: Double,
    )

    /**
     * Whole trees: the steepest place against [slope], points inside the ball a step claims is empty, rays marched against a fine
     * sampling, and the emitted step function against [toStepField]. The control steps by the field itself.
     */
    @Test
    fun `no random tree is steeper than its slope, and no step passes its surface`() {
        val trees = eachSeed(12_000, 1_000_000) { seed ->
            val dice = Dice(seed); val r = dice.r
            val e = dice.solid(r.nextInt(4))
            val f = e.toField3(); val step = e.toStepField(); val s = e.slope(); val stepProved = e.isStepProved()
            val ratio = if (s.isProved && s.bound > 0) steepest(f, r, 500, climb = 100) { q -> DoubleArray(3) { (q.nextDouble() * 2 - 1) * if (q.nextInt(4) == 0) 6.0 else 2.0 } } / s.bound else 0.0

            var probes = 0; var past = 0; var fieldPast = 0
            if (stepProved) repeat(400) {
                val p = DoubleArray(3) { (r.nextDouble() * 2 - 1) * 2.5 }
                val clear = step.at(p[0], p[1], p[2]); val d = f.at(p[0], p[1], p[2])
                if (clear <= 1e-4) return@repeat
                probes++
                fun inside(l: Double, u: DoubleArray) = f.at(p[0] + u[0] * l, p[1] + u[1] * l, p[2] + u[2] * l) < 0
                var a = false; var b = false
                repeat(40) {
                    val u = unit(r); val part = (0.2 + 0.8 * r.nextDouble()) * 0.99999
                    if (inside(clear * part, u)) a = true
                    if (inside(d * part, u)) b = true
                }
                if (a) past++
                if (b) fieldPast++
            }

            var rays = 0; var jumped = 0
            if (stepProved) repeat(40) {
                val from = unit(r).let { d -> DoubleArray(3) { a -> d[a] * 5 } }
                val to = DoubleArray(3) { r.nextDouble() * 2 - 1 }
                val d = DoubleArray(3) { to[it] - from[it] }; val l = sqrt(d.sumOf { it * it }); for (a in 0..2) d[a] /= l
                fun along(g: Field3, t: Double) = g.at(from[0] + d[0] * t, from[1] + d[1] * t, from[2] + d[2] * t)
                if (along(f, 0.0) < 0) return@repeat
                var first = 0.0
                while (first < 9 && along(f, first) >= 0) first += 4e-3
                if (first >= 9) return@repeat
                rays++
                // A real step that ends beyond a point inside the solid has passed its surface.
                var t = 0.0; var n = 0
                while (t < first && n++ < 3000) {
                    val clear = along(step, t)
                    if (clear >= 1e-4 && t + clear > first + 1e-9) { jumped++; break }
                    t += max(clear, 1e-4)
                }
            }

            val emitted = e.toGlslStep(); val program = GlslInterpreter.parse(emitted.glsl, emitted.functionName)
            var worst = 0.0
            repeat(25) {
                val p = DoubleArray(3) { (r.nextDouble() * 2 - 1) * 3 }
                val a = step.at(p[0], p[1], p[2]); val b = program.eval(p[0], p[1], p[2])
                if (a != b) worst = max(worst, abs(a - b) / max(1.0, abs(a)))
            }
            Tree(seed, e, s.isProved, stepProved, ratio, probes, past, rays, jumped, fieldPast, worst)
        }
        val seen = trees.flatMap { kinds(it.e) }.toSet()
        val steep = trees.filter { it.ratio > 1 + 1e-5 }; val passed = trees.filter { it.past > 0 || it.jumped > 0 }; val apart = trees.filter { it.glsl > 1e-9 }
        println("random trees, seeds from ${bases.map { it + 1_000_000 }}: ${trees.size}, with ${seen.size} kinds of node; ${trees.count { it.slopeProved }} have a proved slope, ${trees.count { it.stepProved }} proved steps")
        println("steeper than their bound ${steep.size}; ${trees.sumOf { it.probes }} points, ${trees.sumOf { it.past }} with the surface inside the step (${trees.sumOf { it.fieldPast }} inside the field's own value); ${trees.sumOf { it.rays }} rays, ${trees.sumOf { it.jumped }} passed a surface; GLSL apart in ${apart.size}")
        steep.sortedByDescending { it.ratio }.take(8).forEach { println("  steep, seed ${it.seed}: ${it.ratio} of the bound: ${it.e}") }
        passed.take(8).forEach { println("  passed, seed ${it.seed}: ${it.past} points, ${it.jumped} rays: ${it.e}") }
        apart.take(8).forEach { println("  GLSL, seed ${it.seed}: ${it.glsl}: ${it.e}") }
        val all = SolidExpr::class.sealedSubclasses.map { "SolidExpr." + it.simpleName } + Profile::class.sealedSubclasses.map { "Profile." + it.simpleName }
        assertEquals(setOf(), all.toSet() - seen, "kinds of node no tree has")
        assertTrue(trees.sumOf { it.fieldPast } > 1000, "stepping by the field itself passed too little for this to show anything")
        assertEquals(0, steep.size, "steeper than their bound: seeds ${steep.map { it.seed }}")
        assertEquals(0, passed.size, "a step passed the surface: seeds ${passed.map { it.seed }}")
        assertEquals(0, apart.size, "GLSL and Kotlin differ: seeds ${apart.map { it.seed }}")
    }
}
