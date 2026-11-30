package afield.lang.solidsl

import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The 3D fold and repeat operators ([SolidExpr.Fold], [SolidExpr.Repeat], [Profile.Repeat]) and
 * the two fractals built from them ([mengerSponge], [sierpinskiTetrahedron]), each against a
 * naive twin that writes every copy out: size linear vs exponential in the level, the same region,
 * the same numbers out of the emitted GLSL, and what happens to the distance bound.
 */
class SolidSLSpaceFoldTest {

    private fun box(r: Random, half: Double) = Triple(
        (r.nextDouble() * 2 - 1) * half, (r.nextDouble() * 2 - 1) * half, (r.nextDouble() * 2 - 1) * half,
    )

    // ==========================================================================================
    // The operators, one at a time
    // ==========================================================================================

    @Test
    fun `a fold is the child's kept part unioned with its mirror image`() {
        // A ball wholly on the kept side of x = 0.1, folded: two balls, mirror images in that plane.
        val folded = sphere(0.3).at(-0.4, 0.2, 0.1).folded(1, 0, 0, 0.1).toField3()
        val union = (sphere(0.3).at(-0.4, 0.2, 0.1) + sphere(0.3).at(0.6, 0.2, 0.1)).toField3()
        val r = Random(1)
        var worst = 0.0
        repeat(20_000) {
            val (x, y, z) = box(r, 1.5)
            worst = max(worst, abs(folded.at(x, y, z) - union.at(x, y, z)))
        }
        println("fold vs explicit union of the two balls: worst |difference| $worst")
        assertTrue(worst < 1e-12, "fold differs from the two-ball union by $worst")
    }

    @Test
    fun `octantFolded is the absolute value of each coordinate`() {
        val child = cuboid(0.5, 0.3, 0.2).at(0.4, 0.3, 0.2).toField3()
        val folded = cuboid(0.5, 0.3, 0.2).at(0.4, 0.3, 0.2).octantFolded().toField3()
        val r = Random(2)
        repeat(5_000) {
            val (x, y, z) = box(r, 1.2)
            assertEquals(child.at(abs(x), abs(y), abs(z)), folded.at(x, y, z), 1e-12)
        }
    }

    @Test
    fun `a bounded repeat is the union of its copies, an unbounded one has no bound`() {
        val rep = sphere(0.3).repeated(1.0, 0.8, 0.0, 2)
        val copies = unionOf(
            (-2..2).flatMap { i -> (-2..2).map { j -> sphere(0.3).at(i * 1.0, j * 0.8, 0.0) } },
        )
        val a = rep.toField3(); val b = copies.toField3()
        val r = Random(3)
        var worst = 0.0
        repeat(20_000) {
            val (x, y, z) = box(r, 3.5)
            worst = max(worst, abs(a.at(x, y, z) - b.at(x, y, z)))
        }
        println("bounded repeat vs 25-ball union: worst |difference| $worst")
        assertTrue(worst < 1e-12, "bounded repeat differs from its explicit copies by $worst")
        assertTrue(rep.fieldNotes().isEmpty(), "a ball inside its cell is exact: ${rep.fieldNotes()}")
        val bounds = assertNotNull(rep.bounds())
        assertEquals(-2.3f, bounds.min.x, 1e-5f); assertEquals(1.9f, bounds.max.y, 1e-5f)

        val infinite = sphere(0.3).repeated(1.0, 1.0, 1.0)
        assertNull(infinite.bounds())
        assertEquals(infinite.toField3().at(0.0, 0.0, 0.0), infinite.toField3().at(17.0, -4.0, 1000.0), 1e-9)
        assertNotNull(infinite.exactRefusal(), "an unbounded repeat has no exact form")
        assertNull(rep.exactRefusal(), "a bounded repeat lowers as the union of its copies")
        // A child wider than its cell is flagged.
        assertTrue(sphere(0.7).repeated(1.0, 0.0, 0.0).fieldNotes().any { it.startsWith("Repeat") })
    }

    @Test
    fun `a profile repeat is the union of its copies`() {
        val rep = Profile.circle(0.2).repeated(0.6, 0.5, 2, 1)
        val copies = Profile.Union((-2..2).flatMap { i -> (-1..1).map { j -> Profile.circle(0.2).translated(i * 0.6, j * 0.5) } })
        val a = rep.toField2(); val b = copies.toField2()
        val r = Random(4)
        repeat(10_000) {
            val x = (r.nextDouble() * 2 - 1) * 2.0; val y = (r.nextDouble() * 2 - 1) * 1.5
            assertEquals(b.at(x, y), a.at(x, y), 1e-12)
        }
        assertEquals(Rect2(-1.4, -0.7, 1.4, 0.7).toString(), rep.bounds().toString())
    }

    @Test
    fun `the simplifier drops idle repeats and folds of nothing`() {
        assertEquals(sphere(1.0), sphere(1.0).repeated(2.0, 2.0, 2.0, 0).simplified())
        assertEquals(sphere(1.0), sphere(1.0).repeated(0.0, 0.0, 0.0).simplified())
        assertEquals(SolidExpr.Empty, SolidExpr.Empty.folded(1, 0, 0).simplified())
        assertEquals(Profile.circle(1.0), Profile.circle(1.0).repeated(1.0, 1.0, 0, 0).let { p ->
            (p.extruded(1.0).simplified() as SolidExpr.Extrude).profile
        })
    }

    @Test
    fun `halfSpace puts the plane where it says`() {
        val r = Random(5)
        repeat(50) {
            val (nx, ny, nz) = box(r, 1.0)
            val l = sqrt(nx * nx + ny * ny + nz * nz)
            if (l < 0.1) return@repeat
            val f = halfSpace(nx, ny, nz, 0.3).toField3()
            repeat(40) {
                val (x, y, z) = box(r, 1.0)
                val expected = (nx * x + ny * y + nz * z) / l - 0.3
                assertEquals(expected, f.at(x, y, z), 1e-9, "n = ($nx, $ny, $nz) at ($x, $y, $z)")
            }
        }
        val t = tetrahedron().toField3()
        assertEquals(-1.0 / sqrt(3.0), t.at(0.0, 0.0, 0.0), 1e-9)
        for ((x, y, z) in listOf(Triple(1.0, 1.0, 1.0), Triple(1.0, -1.0, -1.0), Triple(-1.0, 1.0, -1.0), Triple(-1.0, -1.0, 1.0))) {
            assertEquals(0.0, t.at(x, y, z), 1e-9, "vertex ($x, $y, $z)")
        }
    }

    // ==========================================================================================
    // The fractals: size, region, distance
    // ==========================================================================================

    @Test
    fun `fold and repeat fractals grow linearly in the level, the naive ones exponentially`() {
        println("%5s %12s %12s %12s %12s".format("level", "menger", "menger naive", "sierpinski", "sierp naive"))
        for (n in 0..5) {
            val m = mengerSponge(n).nodeCount()
            val mn = if (n <= 3) mengerSpongeNaive(n).nodeCount() else -1
            val s = sierpinskiTetrahedron(n).nodeCount()
            val sn = if (n <= 5) sierpinskiTetrahedronNaive(n).nodeCount() else -1
            println("%5d %12d %12d %12d %12d".format(n, m, mn, s, sn))
            if (n >= 1) assertEquals(2 + 5 * n, m, "menger nodes at level $n")
            assertEquals(13 + 5 * n, s, "sierpinski nodes at level $n")
        }
        val glsl = (1..5).map { mengerSponge(it).toGlsl().statementCount }
        val steps = glsl.zipWithNext { a, b -> b - a }.toSet()
        println("menger GLSL statements by level: $glsl")
        assertEquals(1, steps.size, "menger GLSL grows by a constant per level: $steps")
        val sg = (0..6).map { sierpinskiTetrahedron(it).toGlsl().statementCount }
        println("sierpinski GLSL statements by level: $sg")
        assertEquals(1, sg.zipWithNext { a, b -> b - a }.toSet().size)
    }

    /** Sign disagreements and the largest amount the first field exceeds the second, outside both. */
    private fun compare(a: Field3, b: Field3, half: Double, samples: Int, seed: Int): Pair<Int, Double> {
        val r = Random(seed)
        var signs = 0; var over = 0.0
        repeat(samples) {
            val (x, y, z) = box(r, half)
            val u = a.at(x, y, z); val v = b.at(x, y, z)
            if (abs(u) > 1e-9 && abs(v) > 1e-9 && (u < 0) != (v < 0)) signs++
            if (v > 0) over = max(over, u - v)
        }
        return signs to over
    }

    @Test
    fun `the repeated Menger sponge is the naive one`() {
        for (n in 1..3) {
            val (signs, over) = compare(mengerSponge(n).toField3(), mengerSpongeNaive(n).toField3(), 1.3, 20_000, n)
            println("menger level $n: sign disagreements $signs, worst repeat − naive outside $over")
            assertEquals(0, signs, "menger level $n inside/outside")
            assertTrue(over < 1e-9, "menger level $n: the repeat over-estimates the naive field by $over")
        }
    }

    @Test
    fun `the folded Sierpinski tetrahedron is the naive one`() {
        for (n in 1..4) {
            val (signs, over) = compare(sierpinskiTetrahedron(n).toField3(), sierpinskiTetrahedronNaive(n).toField3(), 1.3, 20_000, 10 + n)
            println("sierpinski level $n: sign disagreements $signs, worst fold − naive outside $over")
            assertEquals(0, signs, "sierpinski level $n inside/outside")
            assertTrue(over < 1e-9, "sierpinski level $n: the fold over-estimates the naive field by $over")
        }
    }

    /**
     * The sphere-tracing promise, measured directly: from a point with field value `d > 0`, no point
     * within `d` may be inside. Inside is decided by the naive field, which shares no fold or repeat.
     * Also the Lipschitz constant over close pairs, which is the stronger form of the same promise.
     */
    @Test
    fun `fold and repeat fields stay lower bounds on the distance`() {
        val cases = listOf(
            "menger 3" to (mengerSponge(3) to mengerSpongeNaive(3)),
            "sierpinski 4" to (sierpinskiTetrahedron(4) to sierpinskiTetrahedronNaive(4)),
        )
        for ((name, pair) in cases) {
            val f = pair.first.toField3(); val truth = pair.second.toField3()
            val r = Random(name.hashCode())
            var violations = 0; var probes = 0; var lipschitz = 0.0; var tightest = 0.0
            repeat(4_000) {
                val (x, y, z) = box(r, 1.4)
                val d = f.at(x, y, z)
                if (d <= 1e-4) return@repeat
                probes++
                // A shell just inside the claimed-empty ball, where an over-estimate would show first.
                var nearestInside = Double.MAX_VALUE
                repeat(60) {
                    val (ux, uy, uz) = box(r, 1.0)
                    val l = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-9)
                    val t = d * (0.98 + 0.5 * r.nextDouble())
                    val qx = x + ux / l * t; val qy = y + uy / l * t; val qz = z + uz / l * t
                    if (truth.at(qx, qy, qz) < 0) nearestInside = minOf(nearestInside, t)
                }
                if (nearestInside < d * 0.999) violations++
                if (nearestInside < Double.MAX_VALUE) tightest = max(tightest, d / nearestInside)
                val h = 1e-3
                val (ex, ey, ez) = box(r, 1.0)
                val el = sqrt(ex * ex + ey * ey + ez * ez).coerceAtLeast(1e-9)
                lipschitz = max(lipschitz, abs(f.at(x + ex / el * h, y + ey / el * h, z + ez / el * h) - d) / h)
            }
            println("$name: $probes probes, $violations inside the claimed-empty ball, largest d / (hit distance) $tightest, Lipschitz ≤ $lipschitz")
            assertEquals(0, violations, "$name: the field over-estimated the distance at $violations probes")
            assertTrue(lipschitz <= 1.0 + 1e-6, "$name: Lipschitz constant $lipschitz")
        }
    }

    // ==========================================================================================
    // The same numbers on the GPU's text
    // ==========================================================================================

    @Test
    fun `the emitted GLSL computes the Kotlin field and compiles`() {
        val subjects = (1..4).map { "menger $it" to mengerSponge(it) } +
            (1..5).map { "sierpinski $it" to sierpinskiTetrahedron(it) } +
            listOf(
                "infinite repeat" to (sphere(0.3).repeated(1.0, 1.0, 1.0) and cuboid(6.0, 6.0, 6.0)),
                "profile repeat" to Profile.rect(0.3, 0.2).repeated(0.5, 0.5, 3, 2).extruded(0.4),
            )
        val r = Random(9)
        for ((name, e) in subjects) {
            val emitted = e.toGlsl()
            val program = GlslInterpreter.parse(emitted.glsl, emitted.functionName)
            val field = e.toField3()
            var worst = 0.0
            repeat(3000) {
                val (x, y, z) = box(r, 1.5)
                worst = max(worst, abs(field.at(x, y, z) - program.eval(x, y, z)))
            }
            println("$name: ${emitted.statementCount} statements, worst |kotlin − glsl| $worst, stepScale ${emitted.stepScale}")
            assertTrue(worst < 1e-12, "$name: GLSL differs by $worst")
            val spirv = ShaderSPIRVUtils.compileShader("fold-${name.replace(' ', '-')}.frag", e.toRaymarchFragment(), ShaderKind.FRAGMENT_SHADER)
            assertTrue((spirv.bytecode()?.remaining() ?: 0) > 0, "$name: no SPIR-V")
        }
    }

    @Test
    fun `exact lowering refuses a fold with a reason and keeps bounded repeats`() {
        val refusal = assertNotNull(sierpinskiTetrahedron(1).exactRefusal())
        assertTrue(refusal.closable, "the fold refusal is closable: ${refusal.why}")
        assertNull(mengerSponge(2).exactRefusal(), "a bounded-repeat Menger sponge has an exact form")
    }
}
