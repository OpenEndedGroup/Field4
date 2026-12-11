import afield.math.statistics.QuantileMethod
import afield.math.statistics.median

// Four values, so the median falls between two samples and every method shows its rule
val xs = listOf(4.0, 1.0, 3.0, 2.0)
for (m in QuantileMethod.entries) {
    println("median %-13s %.2f".format(m, xs.median(m)))
}
