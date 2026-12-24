package afield.lang.solidsl

import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import afield.lang.solidsl.study.RoughSolidTracer
import afield.math.gp.GpKernels
import afield.math.gp.GpRbfFeatures
import afield.math.linalg.Vec3
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [RoughSolid]: that a draw has the covariance it claims, that the bounds a march steps by are never
 * exceeded, and that the march therefore never steps past a surface a brute-force one finds.
 */
class RoughSolidTest {

    private val part = (cuboid(1.6, 1.2, 0.5) - cylinder(2.0, 0.3)) + sphere(0.4).at(0.5, 0.2, 0.4)

    /** Smooth-ish, rough, and past the point where pieces come loose. */
    private val subjects = listOf(
        "clay" to sphere(1.0).rough(0.03, 0.4),
        "stone" to part.rough(0.05, 0.12),
        "grains" to sphere(0.8).rough(0.2, 0.12),
        "blend" to smoothUnion(sphere(0.6), cuboid(1.8, 0.5, 0.5), 0.2).rough(0.06, 0.1),
        "held and fine" to part.rough(0.05, 0.2).copy(coherence = 0.9, fineLengthScale = 0.08),
    )

    private fun direction(random: Random): DoubleArray {
        val v = DoubleArray(3) { random.nextGaussian() }
        val l = sqrt(v.sumOf { it * it })
        return DoubleArray(3) { v[it] / l }
    }

    @Test
    fun `a seed fixes the surface`() {
        val rough = part.rough(0.05, 0.12)
        val a = rough.realization(7, 48); val b = rough.realization(7, 48); val c = rough.realization(8, 48)
        assertContentEquals(a.nodes, b.nodes)
        assertContentEquals(a.tiles, b.tiles)
        assertTrue(a.nodes.indices.any { a.nodes[it] != c.nodes[it] })
    }

    @Test
    fun `draws have the kernel's variance and correlation`() {
        val rough = sphere(1.0).rough(0.2, 0.3)
        val kernel = GpKernels.rbf(0.3, 0.04)
        val at = Vec3(0.7f, -0.4f, 0.5f)
        val offsets = listOf(0.0, 0.1, 0.2, 0.3, 0.45, 0.7)
        val direction = Vec3(0.6f, 0.0f, 0.8f)
        val draws = 6000
        val sums = DoubleArray(offsets.size)
        var mean = 0.0; var fourth = 0.0
        for (seed in 0L until draws) {
            val noise = rough.noise(seed)
            val here = noise.evaluate(at)
            mean += here
            fourth += here * here * here * here
            offsets.forEachIndexed { i, r -> sums[i] += here * noise.evaluate(Vec3(at).add(Vec3(direction).mul(r.toFloat()))) }
        }
        // Standard errors: sigma / sqrt(n) for the mean, about sigma^2 sqrt(2 / n) for the products.
        assertTrue(abs(mean / draws) < 4 * 0.2 / sqrt(draws.toDouble()), "mean ${mean / draws}")
        val tolerance = 4 * 0.04 * sqrt(2.0 / draws)
        offsets.forEachIndexed { i, r ->
            val expected = kernel.covariance(doubleArrayOf(0.0), doubleArrayOf(r))
            assertEquals(expected, sums[i] / draws, tolerance, "covariance at distance $r")
        }
        // A Gaussian's fourth moment is three times its variance squared.
        assertEquals(3.0, fourth / draws / (0.04 * 0.04), 0.4)
    }

    @Test
    fun `coherence keeps the variance and correlates draws by its square`() {
        val at = Vec3(0.7f, -0.4f, 0.5f)
        val draws = 6000
        val tolerance = 4 * 0.04 * sqrt(2.0 / draws)
        for (coherence in listOf(0.3, 0.7, 0.95)) for (fine in listOf(null, 0.1)) {
            val rough = sphere(1.0).rough(0.2, 0.3).copy(coherence = coherence, fineLengthScale = fine)
            var alone = 0.0; var first = 0.0; var both = 0.0
            for (shared in 0L until draws) {
                // The default, where one seed serves both parts, must not make the two parts alike.
                val own = rough.noise(shared).evaluate(at)
                val a = rough.noise(shared * 2 + 100_000, shared).evaluate(at)
                val b = rough.noise(shared * 2 + 100_001, shared).evaluate(at)
                alone += own * own; first += a * a; both += a * b
            }
            assertEquals(0.04, alone / draws, tolerance, "variance at $coherence, $fine, one seed for both")
            assertEquals(0.04, first / draws, tolerance, "variance at $coherence, $fine")
            assertEquals(0.04 * coherence * coherence, both / draws, tolerance, "covariance of two draws at $coherence, $fine")
        }
    }

    @Test
    fun `no coherence is a new surface each time and full coherence is a single one`() {
        val plain = part.rough(0.05, 0.12)
        fun waves(rough: RoughSolid, seed: Long, shared: Long) = rough.noise(seed, shared).waves.map { listOf(it.kx, it.ky, it.kz, it.a, it.b) }
        // What a draw was before there was a coherence to set.
        val expected = GpRbfFeatures(DoubleArray(3) { 0.12 }, 128, 0.05 * 0.05, 14).prior().samplePath(15).coefficients()
        assertEquals(expected.map { it[3] to it[4] }, plain.noise(7).waves.map { it.a to it.b })
        assertEquals(waves(plain, 7, 7), waves(plain, 7, 1))
        for (seed in 1L..4L) assertEquals(waves(plain, 1, 1), waves(plain.copy(coherence = 1.0), seed, 1))
        assertContentEquals(plain.realization(1, 48).nodes, plain.copy(coherence = 1.0).realization(9, 48, shared = 1).nodes)
        assertFailsWith<IllegalArgumentException> { plain.copy(coherence = 1.1) }
        assertFailsWith<IllegalArgumentException> { plain.copy(fineLengthScale = 0.0) }
    }

    @Test
    fun `no solid's field is steeper than its Lipschitz bound`() {
        val catalogue = listOf(
            part, sphere(1.0), cone(1.5, 0.7), torus(0.8, 0.25), gyroid(4.0, 0.2) and cuboid(2.0, 2.0, 2.0),
            smoothUnion(sphere(0.6), cuboid(1.8, 0.5, 0.5), 0.2), cuboid(1.4, 1.0, 0.6).rounded(0.2).turned(20.0, 30.0, 40.0),
            sphere(1.0).sized(2.0, 1.0, 0.5), sphere(1.0).shelled(0.1), Profile.star(5, 1.0, 0.45).extruded(0.8),
            cuboid(1.0, 0.6, 0.6).at(-0.6, 0.2, 0.0).folded(1.0, 0.5, 0.2, 0.1),
            Profile.rect(2.0, 0.6).extruded(2.0, twistDegrees = 90.0).at(0.0, 0.0, -1.0), sphere(0.3).repeated(0.9, 0.9, 0.0, 1),
        )
        val random = Random(3)
        for (solid in catalogue) {
            val bound = solid.lipschitz()!!
            val field = solid.toField3()
            var steepest = 0.0
            repeat(60_000) {
                val p = DoubleArray(3) { random.nextDouble() * 4 - 2 }
                val d = direction(random)
                val r = if (it % 2 == 0) 1e-3 else random.nextDouble()
                steepest = max(steepest, abs(field.at(p[0] + d[0] * r, p[1] + d[1] * r, p[2] + d[2] * r) - field.at(p[0], p[1], p[2])) / r)
            }
            assertTrue(steepest <= bound * (1 + 1e-6), "$solid: slope $steepest against a bound of $bound")
            assertTrue(steepest > 0.4 * bound, "$solid: a bound of $bound is far above the steepest slope seen, $steepest")
        }
        assertNull(sphere(0.3).at(0.1, 0.0, 0.0).repeated(0.9, 0.9, 0.0, 1).lipschitz())
    }

    @Test
    fun `the noise never leaves its tile's bounds`() {
        for ((name, rough) in subjects) {
            val draw = rough.realization(11, 48)
            val g = draw.grid
            val side = RoughGrid.TILE * g.spacing
            val random = Random(5)
            var tightest = 0.0
            repeat(200_000) {
                val t = IntArray(3) { a -> random.nextInt(listOf(g.cellsX, g.cellsY, g.cellsZ)[a] / RoughGrid.TILE) }
                val at = g.tile(t[0], t[1], t[2]) * 3
                fun point() = doubleArrayOf(
                    g.x + (t[0] + random.nextDouble()) * side, g.y + (t[1] + random.nextDouble()) * side, g.z + (t[2] + random.nextDouble()) * side)
                val p = point()
                val q = if (it % 2 == 0) point() else DoubleArray(3) { a -> p[a] + (point()[a] - p[a]) * 1e-3 }
                val a = draw.noiseAt(p[0], p[1], p[2]); val b = draw.noiseAt(q[0], q[1], q[2])
                assertTrue(a >= draw.tiles[at] - 1e-6 && a <= draw.tiles[at + 1] + 1e-6, "$name: $a outside its tile's range")
                assertTrue(abs(a) <= rough.reach + 1e-6)
                val run = sqrt((0..2).sumOf { i -> (p[i] - q[i]) * (p[i] - q[i]) })
                assertTrue(abs(a - b) <= draw.tiles[at + 2] * run + 1e-6, "$name: slope ${abs(a - b) / run} over ${draw.tiles[at + 2]}")
                if (draw.tiles[at + 2] > 0f) tightest = max(tightest, abs(a - b) / run / draw.tiles[at + 2])
            }
            assertTrue(tightest > 0.4, "$name: the slope bound is never approached ($tightest), so this test shows little")
        }
    }

    @Test
    fun `nodes left out of the band cannot change the surface`() {
        for ((name, rough) in subjects) {
            val draw = rough.realization(2, 48)
            val g = draw.grid
            val mean = rough.solid.toField3()
            var left = 0
            for (k in 0..g.cellsZ) for (j in 0..g.cellsY) for (i in 0..g.cellsX) if (draw.nodes[g.node(i, j, k)] == 0f) left++
            assertTrue(left > 0, "$name: every node was sampled")
            val random = Random(9)
            repeat(20_000) {
                val i = random.nextInt(g.cellsX); val j = random.nextInt(g.cellsY); val k = random.nextInt(g.cellsZ)
                val x = g.x + (i + random.nextDouble()) * g.spacing; val y = g.y + (j + random.nextDouble()) * g.spacing; val z = g.z + (k + random.nextDouble()) * g.spacing
                if (abs(mean.at(x, y, z)) <= rough.reach) for (c in 0..7) {
                    val a = i + (c and 1); val b = j + (c shr 1 and 1); val d = k + (c shr 2)
                    val p = Vec3((g.x + a * g.spacing).toFloat(), (g.y + b * g.spacing).toFloat(), (g.z + d * g.spacing).toFloat())
                    assertEquals(draw.noise.evaluate(p).coerceIn(-rough.reach, rough.reach), draw.nodes[g.node(a, b, d)].toDouble(), 2e-5, name)
                }
            }
        }
    }

    @Test
    fun `the march stops at the first surface a very fine one finds`() {
        for ((name, rough) in subjects) {
            var hits = 0; var misses = 0; var naivePast = 0
            for (seed in 1L..3L) {
                val draw = rough.realization(seed, 48)
                val h = draw.grid.spacing
                val fine = h / 200
                val random = Random(seed)
                repeat(400) {
                    val from = direction(random).map { it * 3.0 }
                    val target = DoubleArray(3) { (random.nextDouble() - 0.5) * 1.8 }
                    val d = DoubleArray(3) { target[it] - from[it] }
                    val l = sqrt(d.sumOf { it * it })
                    for (a in 0..2) d[a] /= l
                    fun field(t: Double) = draw.at(from[0] + d[0] * t, from[1] + d[1] * t, from[2] + d[2] * t)
                    var brute: Double? = null
                    var t = 0.0
                    while (t < 6.0) { if (field(t) < 0) { brute = t; break }; t += fine }
                    val marched = draw.trace(from[0], from[1], from[2], d[0], d[1], d[2], 6.0)
                    if (brute != null) {
                        hits++
                        assertTrue(marched != null && marched <= brute + 1e-9, "$name seed $seed ray $it: marched to $marched, past the surface at $brute")
                    } else misses++
                    // Stopping early is allowed only within epsilon of a surface.
                    if (marched != null) assertTrue(field(marched) < h * 0.01, "$name: stopped where the field is ${field(marched)}")
                    // The step an unbounded sphere tracer takes, for comparison.
                    var s = 0.0; var steps = 0
                    while (s < 6.0 && field(s) >= h * 0.01 && steps++ < 4096) s += field(s)
                    if (brute != null && s > brute + 1e-9) naivePast++
                }
            }
            assertTrue(hits > 200 && misses > 20, "$name: $hits hits and $misses misses are too few to mean much")
            if (name == "grains") assertTrue(naivePast > 0, "stepping by the field alone passed no surface, so the bounds are untested")
        }
    }

    @Test
    fun `no noise gives the smooth solid`() {
        val draw = sphere(1.0).rough(0.0, 0.2).realization(1, 32)
        assertEquals(2.0, draw.trace(3.0, 0.0, 0.0, -1.0, 0.0, 0.0)!!, 1e-3)
        assertFailsWith<IllegalArgumentException> { gyroid(3.0, 0.1).rough(0.1, 0.1) }
    }

    @Test
    fun `every pass compiles`() {
        for ((_, rough) in subjects) for (pass in listOf("nodes", "tiles", "trace")) {
            val compiled = ShaderSPIRVUtils.compileShader("rough_$pass", RoughSolidTracer.shader(pass, rough), ShaderKind.COMPUTE_SHADER)
            assertTrue((compiled.bytecode()?.remaining() ?: 0) > 0)
        }
    }
}
