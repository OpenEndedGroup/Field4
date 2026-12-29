import afield.graphics.shader.*

// Halve an even number, triple an odd one and add one, until it is 1. How often does each happen?
val numbers = 65536
val counts = shaderLineCountsHere()

val module = computeModuleHere {}
val everyNumber = ComputeMesh()
module += "every number" to everyNumber
everyNumber.x = numbers / 64
everyNumber.y = 1
everyNumber.z = 1
renderer += "collatz" to module

// the same, one number at a time
var halved = 0L
var tripled = 0L
for (start in 1..numbers) {
    var n = start.toLong()
    while (n != 1L) {
        if (n % 2L == 0L) {
            n /= 2L
            halved++
        } else {
            n = 3L * n + 1L
            tripled++
        }
    }
}

fun reached(text: String) = counts.count(compute!!.lines().indexOfFirst { text in it } + 1, "compute")

loop {
    if (renderer.frameCounter % 30 == 0L) {
        markdown(
            "counts",
            """
            | line | in the shader, each frame | in Kotlin |
            |---|---|---|
            | `n = n / 2u` | ${reached("n = n / 2u")} | $halved |
            | `n = 3u * n + 1u` | ${reached("n = 3u * n")} | $tripled |
            """,
        )
    }
}
