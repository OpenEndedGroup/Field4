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
 * Tests [TopoSplats]: the eigen-solver and the layout metrics on known cases; t-SNE layouts measured
 * before and after the fit; on the page's crossing Lorenz butterfly, time-gated neighbourhoods give
 * needles along the path, with spatial-only ones as the negative control; and fitted splats cover the
 * image where points leave gaps.
 */
object TopoSplatsTest {

    fun runTests(): Boolean {
        var passed = true
        passed = check("Jacobi eigen-decomposition reproduces a known symmetric matrix") { eigen() } && passed
        passed = check("trustworthiness and continuity are 1 for an exact copy, lower for a shuffle") { metricsKnown() } && passed
        passed = check("t-SNE layouts measured before and after the fit (reported, not required to improve)") { tsneMetrics() } && passed
        passed = check("on the crossing Lorenz butterfly, time-gated neighbourhoods give needles along the path") { regimes() } && passed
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

    // The numbers the page's aside quotes. t-SNE is a real nonlinear projection; whether the fit helps
    // it is the question, so this only requires the metrics to be in range.
    private fun tsneMetrics(): String {
        val out = StringBuilder()
        for ((name, data, window) in listOf(Triple("Swiss roll", TopoSplats.swissRoll(1000), 0), Triple("Lorenz", TopoSplats.lorenz(), 4))) {
            val before = TopoSplats.tsne(data)
            val after = TopoSplats.fit(data.high, before, TopoSplats.knn(data.high, 12, window)).centres
            for ((label, layout) in listOf("t-SNE" to before, "after fit" to after)) {
                val t = TopoSplats.trustworthiness(data.high, layout, 12)
                val c = TopoSplats.continuity(data.high, layout, 12)
                val st = TopoSplats.stress1(data.high, layout)
                require(t in 0.0..1.0 && c in 0.0..1.0 && st.isFinite()) { "$name $label out of range: T $t C $c S $st" }
                out.append("\n  | $name | $label | %.3f | %.3f | %.3f |".format(t, c, st))
            }
        }
        return out.toString()
    }

    // The page's butterfly: TopoSplats.lorenz() defaults (about 30 crossing loops), PCA layout,
    // k 6, sequence window 4. Plain spatial neighbourhoods are the negative control: at crossings they
    // span two strands and the needle swings off the path.
    private fun regimes(): String {
        val data = TopoSplats.lorenz()
        val layout = TopoSplats.normalized(TopoSplats.pca(data.high))
        val gated = alignment(data, layout, TopoSplats.knn(data.high, 6, window = 4))
        val spatial = alignment(data, layout, TopoSplats.knn(data.high, 6))
        val discs = TopoSplats.fit(data.high, layout, TopoSplats.knn(data.high, 6, window = 4), surface = 1.0, procrustesSteps = 0)
        var discRatio = 0.0
        for (i in 0 until data.size) {
            val (dv, _) = TopoSplats.symmetricEigen(full(discs.covariance[i]))
            discRatio += sqrt(dv[1] / dv[0]) / data.size
        }
        require(gated.first > 0.95 && gated.second > 0.95) { "time-gated needles off the path: mean ${gated.first}, median ${gated.second}" }
        require(spatial.first < gated.first) { "negative control: spatial mean ${spatial.first} not below gated ${gated.first}" }
        require(gated.third < 0.2) { "needles not thin: ${gated.third}" }
        require(discRatio > 0.95) { "discs not round: $discRatio" }
        return "needle |cos| to tangent: time-gated mean %.3f median %.3f; spatial-only mean %.3f median %.3f; needle axis ratio %.3f; disc ratio %.3f"
            .format(gated.first, gated.second, spatial.first, spatial.second, gated.third, discRatio)
    }

    // Mean and median |cos| between each needle's long axis and the path tangent (over four samples
    // either side), and the mean thin/long axis ratio.
    private fun alignment(data: TopoSplats.Data, layout: Array<DoubleArray>, neighbours: Array<IntArray>): Triple<Double, Double, Double> {
        val needles = TopoSplats.fit(data.high, layout, neighbours, surface = 0.0, procrustesSteps = 0)
        val cosines = mutableListOf<Double>()
        var ratio = 0.0
        for (i in 4 until data.size - 4) {
            val tangent = DoubleArray(3) { layout[i + 4][it] - layout[i - 4][it] }
            val (nv, nvec) = TopoSplats.symmetricEigen(full(needles.covariance[i]))
            cosines += abs((0 until 3).sumOf { nvec[it][0] * tangent[it] }) / sqrt(tangent.sumOf { it * it })
            ratio += sqrt(nv[1] / nv[0])
        }
        val sorted = cosines.sorted()
        return Triple(cosines.average(), sorted[sorted.size / 2], ratio / cosines.size)
    }

    // The page's Swiss roll: a t-SNE layout, drawn as dots and as fitted discs from the same eye.
    private fun coverage(): String {
        val data = TopoSplats.swissRoll(1500)
        val layout = TopoSplats.tsne(data)
        val fit = TopoSplats.fit(data.high, layout, TopoSplats.knn(data.high, 12), surface = 1.0, scale = 0.7)
        val eye = Vector3f(0f, 0f, 3f)
        val background = 0xff000000.toInt()
        val points = TopoSplats.render(TopoSplats.packPoints(layout, data.t), data.size, eye, background = background)
        val splats = TopoSplats.render(TopoSplats.pack(fit, data.t), data.size, eye, background = background)
        val pointCover = points.count { (it and 0xffffff) != 0 } / points.size.toDouble()
        val splatCover = splats.count { (it and 0xffffff) != 0 } / splats.size.toDouble()
        require(splatCover > 1.5 * pointCover) { "splats cover $splatCover, points $pointCover" }
        // The size clamp: no splat may light most of the frame on its own.
        require(splatCover < 0.6) { "splats light $splatCover of the frame: an outsized splat" }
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
