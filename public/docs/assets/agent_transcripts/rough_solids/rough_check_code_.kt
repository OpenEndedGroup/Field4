import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val block = (cuboid(1.6, 1.2, 0.5) - cylinder(2.0, 0.3)) + sphere(0.4).at(0.5, 0.2, 0.4)
val cases = [sphere(1.0).rough(0.03, 0.4), block.rough(0.05, 0.12), sphere(0.8).rough(0.2, 0.12)]

frames {
    val rows = mutableListOf<String>()
    for (rough in cases) {
        val tracer = RoughSolidTracer(renderer, rough, 320, 240, resolution = 96, name = "check")
        tracer.maxSamples = 1
        tracer.install()
        while (tracer.samples < 1) frame()
        frame()
        val a = tracer.compareWithCpu()
        rows +=
            "| ${rough.amplitude} | ${rough.lengthScale} | ${"%.1e".format(a.worstNode)} | " +
                "${a.hitOnBoth} | ${a.hitOnOne} | ${"%.1e".format(a.medianDistance)} | ${"%.1e".format(a.worstDistance)} |"
        tracer.close()
    }
    markdown(
        """
        Noise at the grid's nodes, and where the camera's rays first hit, GPU against CPU.

        | amplitude | length scale | noise, worst | hit on both | on one only | distance, median | worst |
        | --: | --: | --: | --: | --: | --: | --: |""".trimIndent() + "\n" + rows.joinToString("\n"),
    )
    println("check finished")
}
