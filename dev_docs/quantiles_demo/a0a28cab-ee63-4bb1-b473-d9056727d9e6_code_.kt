import afield.math.statistics.QuantileMethod
import afield.math.statistics.median
import afield.math.statistics.quantile

// 200 real timings: how long Thread.sleep(1) actually takes on this machine, in ms
val ms = DoubleArray(200) {
    val t0 = System.nanoTime()
    Thread.sleep(1)
    (System.nanoTime() - t0) / 1e6
}

println("median (linear)   %.3f ms".format(ms.median()))
for (m in QuantileMethod.entries) {
    println("p99 %-13s %.3f ms".format(m, ms.quantile(0.99, m)))
}
