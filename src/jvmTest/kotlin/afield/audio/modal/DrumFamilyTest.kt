package afield.audio.modal

import kotlin.math.abs
import kotlin.test.Test

class DrumFamilyTest {
    @Test
    fun explore() {
        val t0 = System.nanoTime()
        val f = DrumFamily(-0.3..0.3, -0.3..0.3, 9, 9, count = 12, guard = 8) { u, v -> PolarShape.of(u, v) }
        println("build ${(System.nanoTime() - t0) / 1e6} ms, nodes ${f.base.nodeCount}, alignment ${f.alignment}")
        repeat(200) { f.at(0.1, 0.05) }
        val t1 = System.nanoTime(); repeat(100) { f.at(0.1 + it * 1e-4, 0.05) }
        println("query ${(System.nanoTime() - t1) / 1e8} ms")
        val t2 = System.nanoTime(); repeat(5) { f.exact(0.1 + it * 1e-4, 0.05) }
        println("exact ${(System.nanoTime() - t2) / 5e6} ms")
        val rnd = java.util.Random(4)
        for (n in listOf(5, 7, 9, 13)) for (g in listOf(0, 4, 8, 12)) {
            val fam = DrumFamily(-0.3..0.3, -0.3..0.3, n, n, count = 12, guard = g) { u, v -> PolarShape.of(u, v) }
            var worst = 0.0; var sum = 0.0; val r = java.util.Random(4)
            repeat(30) {
                val u = r.nextDouble() * 0.6 - 0.3; val v = r.nextDouble() * 0.6 - 0.3
                val a = fam.at(u, v).lambda; val e = fam.exact(u, v).lambda
                val c = (0 until 12).maxOf { 600 * Math.log(a[it] / e[it]) / Math.log(2.0) }
                worst = maxOf(worst, c); sum += c
            }
            println("samples $n guard $g align ${"%.3f".format(fam.alignment)}: worst cents $worst, mean of worst ${sum / 30}")
        }
        // curves along u at v = 0.12, tracked
        val path = f.path(-0.3, 0.3, 0.12, steps = 25)
        for (p in path) println("%.3f ".format(p.u) + p.ratios().take(12).joinToString(" ") { "%.3f".format(it) } + "  | " + p.byPitch().take(12))
    }
}
