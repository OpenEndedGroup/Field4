package afield.graphics.render

import afield.math.linalg.Vector3f
import kotlin.math.abs
import kotlin.math.sqrt

/*
FIELD_TEST
id: four.topo-splats.smoke
runner: jvm-main
entrypoint: afield.graphics.render.TopoSplatsTestKt
tags: [smoke, four, splat, data]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains:
    - "topo splats tests PASSED"
*/
/**
 * Tests [TopoSplats]: the eigen-solver, the layout metrics on known cases, that the Procrustes centre
 * refinement improves a ragged layout, that the two regimes produce needles and discs aligned with
 * the data, and that fitted splats cover the image where points leave gaps.
 */
object TopoSplatsTest {

    fun runTests(): Boolean {
        var passed = true
        passed = check("Jacobi eigen-decomposition reproduces a known symmetric matrix") { eigen() } && passed
        passed = check("trustworthiness and continuity are 1 for an exact copy, lower for a shuffle") { metricsKnown() } && passed
        passed = check("Procrustes refinement improves a jittered Swiss roll layout") { refinement(TopoSplats.swissRoll(700), 0.06) } && passed
        passed = check("Procrustes refinement improves a jittered Lorenz layout") { refinement(TopoSplats.lorenz(700), 0.03) } && passed
        passed = check("trajectory regime gives needles along the path, surface regime gives discs") { regimes() } && passed
        passed = check("fitted surface splats cover the roll where points leave gaps") { coverage() } && passed
        return passed
    }

    private fun eigen(): String {
        val m = arrayOf(doubleArrayOf(4.0, 1.0, 0.5), doubleArrayOf(1.0, 3.0, 0.2), doubleArrayOf(0.5, 0.2, 1.0))
        val (values, vectors) = TopoSplats.symmetricEigen(m)
        var worst = 0.0
        for (a in 0 until 3) for (b in 0 until 3) {
            var s = 0.0
            for (c in 0 until 3) s += vectors[a][c] * values[c] * vectors[b][c]
            worst = maxOf(worst, abs(s - m[a][b]))
        }
        require(worst < 1e-10) { "reconstruction error $worst" }
        require(values[0] >= values[1] && values[1] >= values[2]) { "not sorted: ${values.toList()}" }
        return "max error $worst, values ${values.joinToString { "%.4f".format(it) }}"
    }

    private fun metricsKnown(): String {
        val data = TopoSplats.swissRoll(300)
        val copy = data.high.map { it.copyOf() }.toTypedArray()
        val t = TopoSplats.trustworthiness(data.high, copy, 10)
        val c = TopoSplats.continuity(data.high, copy, 10)
        require(abs(t - 1) < 1e-12 && abs(c - 1) < 1e-12) { "identity gave T $t C $c" }
        val shuffled = copy.reversedArray()
        val ts = TopoSplats.trustworthiness(data.high, shuffled, 10)
        require(ts < 0.7) { "a shuffled layout kept T $ts" }
        return "identity T $t C $c; shuffled T ${"%.3f".format(ts)}"
    }

    private fun refinement(data: TopoSplats.Data, jitter: Double): String {
        val layout = TopoSplats.jitteredPca(data, jitter)
        val neighbours = TopoSplats.knn(data.high, 12)
        val fit = TopoSplats.fit(data.high, layout, neighbours)
        val t0 = TopoSplats.trustworthiness(data.high, layout); val t1 = TopoSplats.trustworthiness(data.high, fit.centres)
        val c0 = TopoSplats.continuity(data.high, layout); val c1 = TopoSplats.continuity(data.high, fit.centres)
        require(t1 > t0 && c1 > c0) { "T $t0 -> $t1, C $c0 -> $c1" }
        return "T %.3f -> %.3f, C %.3f -> %.3f".format(t0, t1, c0, c1)
    }

    private fun regimes(): String {
        val data = TopoSplats.lorenz(1500)
        val layout = TopoSplats.pca(data.high)
        val neighbours = TopoSplats.knn(data.high, 8)
        val needles = TopoSplats.fit(data.high, layout, neighbours, surface = 0.0, procrustesSteps = 0)
        val discs = TopoSplats.fit(data.high, layout, neighbours, surface = 1.0, procrustesSteps = 0)
        val alignment = mutableListOf<Double>()
        var needleRatio = 0.0
        var discRatio = 0.0
        // The path's direction, over four samples either side so the noise does not swamp it.
        for (i in 4 until data.size - 4) {
            val tangent = DoubleArray(3) { layout[i + 4][it] - layout[i - 4][it] }
            val (nv, nvec) = TopoSplats.symmetricEigen(full(needles.covariance[i]))
            val l = sqrt(tangent.sumOf { it * it })
            alignment += abs((0 until 3).sumOf { nvec[it][0] * tangent[it] }) / l
            needleRatio += sqrt(nv[1] / nv[0])
            val (dv, _) = TopoSplats.symmetricEigen(full(discs.covariance[i]))
            discRatio += sqrt(dv[1] / dv[0])
        }
        val m = alignment.size.toDouble()
        needleRatio /= m; discRatio /= m
        val sorted = alignment.sorted()
        val median = sorted[sorted.size / 2]
        val mean = alignment.average()
        // Where loops pass close in the original space a neighbourhood spans two strands; the median
        // is the typical splat, the mean shows how many such crossings there are.
        require(median > 0.95) { "needle axes not along the path: median |cos| $median (mean $mean)" }
        require(needleRatio < 0.2) { "needles not thin: second/first axis $needleRatio" }
        require(discRatio > 0.95) { "discs not round: second/first axis $discRatio" }
        return "needle |cos| to tangent median %.3f mean %.3f, needle axis ratio %.3f, disc axis ratio %.3f".format(median, mean, needleRatio, discRatio)
    }

    private fun coverage(): String {
        val data = TopoSplats.swissRoll(900)
        val layout = TopoSplats.pca(data.high)
        val neighbours = TopoSplats.knn(data.high, 12)
        val fit = TopoSplats.fit(data.high, layout, neighbours, surface = 1.0)
        val eye = Vector3f(0.4f, 2.2f, 3.4f)
        val background = 0xff000000.toInt()
        val points = TopoSplats.render(TopoSplats.packPoints(layout, data.t), data.size, eye, background = background)
        val splats = TopoSplats.render(TopoSplats.pack(fit, data.t), data.size, eye, background = background)
        val pointCover = points.count { (it and 0xffffff) != 0 } / points.size.toDouble()
        val splatCover = splats.count { (it and 0xffffff) != 0 } / splats.size.toDouble()
        require(splatCover > 2 * pointCover) { "splats cover $splatCover, points $pointCover" }
        return "lit pixels: points %.3f, fitted splats %.3f".format(pointCover, splatCover)
    }

    private fun full(c: DoubleArray) = arrayOf(
        doubleArrayOf(c[0], c[1], c[2]), doubleArrayOf(c[1], c[3], c[4]), doubleArrayOf(c[2], c[4], c[5])
    )

    private inline fun check(name: String, body: () -> String): Boolean {
        print("$name... ")
        return try {
            println("OK  ${body()}")
            true
        } catch (e: Throwable) {
            println("FAIL: ${e.message}")
            false
        }
    }
}

fun main() {
    val ok = TopoSplatsTest.runTests()
    println(if (ok) "topo splats tests PASSED" else "topo splats tests FAILED")
    kotlin.system.exitProcess(if (ok) 0 else 1)
}
