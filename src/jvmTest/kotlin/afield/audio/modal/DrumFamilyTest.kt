package afield.audio.modal

import afield.audio.synth.SynthContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [DrumFamily] against full eigensolves of the same meshes at shapes that are not samples, the
 * identity of modes through crossings, and [ModalDrum] carrying a ring across them.
 *
 * The shapes are r = 1 + u cos 2θ + v cos 3θ. All are mirror-symmetric about the x axis, so an even
 * mode and an odd one really do cross, while two of the same kind veer apart.
 */
class DrumFamilyTest {
    private fun cents(a: Double, b: Double) = 600 * ln(a / b) / ln(2.0)

    /** |cosine| between two modes on corresponding nodes, weighted by the mass of [mesh]. */
    private fun likeness(mesh: DrumMesh, a: DoubleArray, b: DoubleArray): Double {
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (t in 0 until mesh.triangleCount) for (i in 0..2) {
            val n = mesh.tris[3 * t + i]; val w = mesh.triArea(t)
            ab += w * a[n] * b[n]; aa += w * a[n] * a[n]; bb += w * b[n] * b[n]
        }
        return abs(ab) / Math.sqrt(aa * bb)
    }

    /** Pitches of the twelve modes at 60 held-out shapes agree with a full solve. */
    @Test
    fun heldOutPitchesMatchFullSolves() {
        val random = java.util.Random(4)
        val errors = ArrayList<Double>()
        repeat(60) {
            val u = random.nextDouble() * 0.6 - 0.3; val v = random.nextDouble() * 0.6 - 0.3
            val a = square.at(u, v).lambda; val e = square.exact(u, v).lambda
            for (k in 0 until 12) errors += cents(a[k], e[k])
        }
        errors.sort()
        println("held-out cents: min ${errors.first()} median ${errors[errors.size / 2]} p95 ${errors[errors.size * 95 / 100]} max ${errors.last()}; alignment ${square.alignment}")
        // A projection can only raise an eigenvalue.
        assertTrue(errors.first() > -0.01, "no reduced pitch below the full solve: ${errors.first()}")
        assertTrue(errors[errors.size * 95 / 100] < 2.0, "95% within 2 cents")
        assertTrue(errors.last() < 15.0, "all within 15 cents: ${errors.last()}")
        assertTrue(square.alignment > 0.98, "neighbouring samples agree: ${square.alignment}")
    }

    /**
     * Along v = 0.12 the sixth and seventh modes cross near u = −0.21. On both sides the reduced modes
     * are the full solve's, and mode 5 of the path is one vibration although its rank changes.
     */
    @Test
    fun aModeKeepsItsShapeThroughACrossing() {
        val path = square.path(-0.24, -0.17, v0 = 0.12, steps = 15)
        for (pose in listOf(path.first(), path.last())) {
            val exact = square.exact(pose.u, pose.v)
            val order = pose.byPitch()
            for (rank in 0 until 12) {
                assertTrue(abs(cents(pose.lambda[order[rank]], exact.lambda[rank])) < 5, "pitch of rank $rank at ${pose.u}")
                val same = likeness(pose.modes.mesh, pose.modes.shapes[order[rank]], exact.shapes[rank])
                assertTrue(same > 0.99, "shape of rank $rank at ${pose.u}: $same")
            }
        }
        val before = path.first(); val after = path.last()
        assertEquals(5, before.byPitch().indexOf(5)); assertEquals(6, after.byPitch().indexOf(5))
        assertEquals(6, before.byPitch().indexOf(6)); assertEquals(5, after.byPitch().indexOf(6))
        val tracked = likeness(before.modes.mesh, before.modes.shapes[5], after.modes.shapes[5])
        val ranked = likeness(before.modes.mesh, square.exact(-0.24, 0.12).shapes[5], square.exact(-0.17, 0.12).shapes[5])
        println("sixth mode before and after the crossing: tracked $tracked, by rank $ranked")
        assertTrue(tracked > 0.95 && ranked < 0.1)
    }

    /** Through the disk, where modes come in exact pairs, a path stays continuous: every mode keeps its shape. */
    @Test
    fun aPathThroughTheDiskKeepsPairsApart() {
        val path = square.path(-0.1, 0.1, v0 = 0.0, steps = 21)
        for ((a, b) in path.zipWithNext()) for (k in 0 until 6) {
            assertTrue(a.overlap(k, b, k) > 0.95, "mode $k from ${a.u} to ${b.u}: ${a.overlap(k, b, k)}")
        }
        assertEquals(listOf(1, 2), path.first().byPitch().subList(1, 3))
        assertEquals(listOf(2, 1), path.last().byPitch().subList(1, 3))
    }

    /** A deep flower stretched from the disk has sound triangles and the pitches of a freshly made fine mesh. */
    @Test
    fun aDeepFlowerKeepsItsPitches() {
        val flowers = DrumFamily(0.0..0.4, h = 0.07) { a, _ -> PolarShape.of(0.0, 0.0, 0.0, a) }
        val fine = polarDrumMesh(0.05) { 1 + 0.37 * kotlin.math.cos(5 * it) }.modes(12).lambda
        val errors = (0 until 12).map { cents(flowers.at(0.37).lambda[it], fine[it]) }
        println("deep flower against a fine fresh mesh: $errors")
        assertTrue(errors.all { abs(it) < 25 }, "$errors")
    }

    /** Sweep a struck drum along [poses] in [seconds], one new pose a block, and hold the last. */
    private fun sweep(drum: ModalDrum, poses: List<DrumPose>, tail: Int = 0): FloatArray {
        val ctx = SynthContext(SR, BLOCK)
        val out = FloatArray((poses.size + tail) * BLOCK)
        val block = FloatArray(BLOCK)
        for (i in 0 until poses.size + tail) {
            if (i < poses.size) drum.retune(poses[i])
            drum.render(block, BLOCK, ctx); ctx.cycleId++
            block.copyInto(out, i * BLOCK)
        }
        return out
    }

    private fun line(seconds: Double, u0: Double, u1: Double, v: Double) =
        square.path(u0, u1, v0 = v, steps = max(2, (seconds * SR / BLOCK).toInt()))

    /**
     * The sound does not depend on how modes are labelled or signed: a sweep through crossings and the
     * disk's pairs sounds the same from pitch-ordered poses as from tracked ones.
     */
    @Test
    fun theSoundDoesNotDependOnLabels() {
        val tracked = line(1.0, -0.25, 0.15, 0.12)
        val sorted = tracked.map { square.at(it.u, it.v) }
        val renders = listOf(tracked, sorted).map { poses ->
            val drum = ModalDrum(poses[0], fundamental = 180.0)
            drum.strike(0.3, 0.2)
            sweep(drum, poses)
        }
        val peak = renders[0].maxOf { abs(it) }
        val difference = renders[0].indices.maxOf { abs(renders[0][it] - renders[1][it]) }
        println("peak $peak, largest difference $difference")
        assertTrue(peak > 0.05 && difference < 0.05 * peak)
    }

    /**
     * Two modes of the same symmetry come within 33 cents near (0.215, 0.2) and part. Started in the
     * lower one, a slow sweep past stays on the lower pitch and a fast one ends on the upper: the
     * head's motion is carried over, so how much changes pitch depends on speed, as on a real head.
     */
    @Test
    fun aNearMissSplitsByHowFastYouPass() {
        fun upperShare(seconds: Double): Double {
            val poses = line(seconds, 0.15, 0.28, 0.2)
            val drum = ModalDrum(poses[0], fundamental = 220.0, alpha = 0.0, beta = 0.0)
            drum.ring(poses[0].byPitch()[5])
            sweep(drum, poses, tail = 2)
            val order = poses.last().byPitch(); val e = drum.ringing!!.levels.map { it * it }
            println("sweep of $seconds s: energy at rank 5 ${e[order[5]]}, rank 6 ${e[order[6]]}, total ${e.sum()}")
            return e[order[6]] / e.sum()
        }
        val slow = upperShare(2.0); val fast = upperShare(0.03)
        assertTrue(slow < 0.1 && fast > 0.6, "upper share: slow $slow, fast $fast")
    }

    /** One mode ringing through a slow morph stays that mode: the poses of a path do not shake others awake. */
    @Test
    fun aSlowMorphKeepsOneModeRinging() {
        val path = square.path(-0.3, 0.0, v0 = 0.12, steps = 33)
        val drum = ModalDrum(path[0], fundamental = 220.0, alpha = 0.0, beta = 0.0, morph = path, morphPeriod = 3.0)
        drum.ring(5)
        drum.record(2.9)
        val e = drum.ringing!!.levels.map { it * it }
        println("after the morph: mode 5 holds ${e[5]} of ${e.sum()}, next ${e.sortedDescending()[1]}")
        assertTrue(abs(e.sum() - 1) < 1e-6 && e[5] > 0.99)
    }

    /** Changing shape adds no clicks: the output bends no more sharply than a still drum's. */
    @Test
    fun morphingAddsNoClicks() {
        fun sharpest(a: FloatArray) = (BLOCK * 4 until a.size - 1).maxOf { abs(a[it + 1] - 2 * a[it] + a[it - 1]) }
        val moving = line(1.0, -0.25, 0.25, 0.12)
        val (still, swept) = listOf(moving.map { moving[0] }, moving).map { poses ->
            val drum = ModalDrum(poses[0], fundamental = 180.0)
            drum.strike(0.3, 0.2)
            sharpest(sweep(drum, poses))
        }
        // A leap across the plane in one retune, spread over 20 ms.
        val leaping = ModalDrum(square.at(-0.25, -0.2), fundamental = 180.0, glide = 0.02)
        leaping.strike(0.3, 0.2)
        val leap = sharpest(sweep(leaping, List(20) { square.at(-0.25, -0.2) } + square.at(0.25, 0.25), tail = 40))
        println("sharpest bend: still $still, morphing $swept, one leap $leap")
        assertTrue(swept < 1.5 * still && leap < 3 * still)
    }

    /** Chasing a far shape, retuned every block, leaves no steps. Fourth differences ignore the ringing and show a step six times over. */
    @Test
    fun aQuickBendAddsNoSteps() {
        fun roughest(a: FloatArray) = (BLOCK * 4 until a.size - 4).maxOf {
            abs(a[it] - 4.0 * a[it + 1] + 6.0 * a[it + 2] - 4.0 * a[it + 3] + a[it + 4])
        }
        val poses = ArrayList(listOf(square.at(-0.25, 0.25)))
        repeat(60) { val p = poses.last(); poses += square.follow(p, p.u + 0.11 * (0.25 - p.u), p.v + 0.11 * (-0.25 - p.v)) }
        val drum = ModalDrum(poses[0], fundamental = 98.0, glide = 0.03)
        drum.strike(0.35, 0.2, 0.05)
        val sound = sweep(drum, poses)
        val (rough, peak) = roughest(sound) to sound.maxOf { abs(it) }
        println("roughest $rough of a peak of $peak")
        assertTrue(rough < 0.002 * peak)
    }

    /** Long steps, as a slow frame rate takes them, keep the labels short steps give the lowest modes. */
    @Test
    fun longStepsDoNotSwapModes() {
        val goals = listOf(0.3 to 0.0, 0.0 to 0.3, 0.0 to 0.0, 0.3 to 0.0, -0.25 to 0.25)
        fun ends(dt: Double): List<List<Int>> {
            var pose = square.at(0.0, 0.0)
            return goals.map { (u, v) ->
                repeat((0.66 / dt).roundToInt()) {
                    val ease = 1 - exp(-10 * dt)
                    pose = square.follow(pose, pose.u + ease * (u - pose.u), pose.v + ease * (v - pose.v))
                }
                pose.byPitch().take(6)
            }
        }
        val (short, long) = ends(0.0055) to ends(0.066)
        println("lowest modes after each bend: short steps $short, long steps $long")
        assertEquals(short, long)
    }

    /** Every crossing curve of a symmetric family passes through shapes whose full solve has the pair at one pitch. */
    @Test
    fun crossingCurvesAreWherePairsMeet() {
        val crossings = square.crossings(modes = 8, resolution = 30)
        assertTrue(crossings.size >= 5, "found ${crossings.size} curves")
        for (c in crossings) {
            val p = c.line.nodes[c.line.nodes.size / 2].storage.last()
            val exact = square.exact(p.x.toDouble(), p.y.toDouble())
            val gap = cents(exact.lambda[c.rank + 1], exact.lambda[c.rank])
            println("ranks ${c.rank}/${c.rank + 1} at (${p.x}, ${p.y}): $gap cents")
            assertTrue(gap < 6, "ranks ${c.rank}/${c.rank + 1} are $gap cents apart at (${p.x}, ${p.y})")
        }
    }

    companion object {
        private const val SR = 48_000f
        private const val BLOCK = 256

        /** u and v in ±0.3, shared by the tests: about a second of eigensolves. */
        private val square by lazy {
            DrumFamily(-0.3..0.3, -0.3..0.3, 13, 13, count = 12, guard = 8) { u, v -> PolarShape.of(u, v) }
        }
    }
}
