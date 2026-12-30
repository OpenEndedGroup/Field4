import afield.geometry.terrain.*
import afield.graphics.scene.fabricated.PathTracingRenderer

prop<PathTracingRenderer>(reliefTracer)
prop<Relief>(checkedRelief)

val samplesPerSun = 256
val base = checkedRelief
val cols = base.map.width
val rowsOfMap = base.map.height
val tracer = reliefTracer
val top = (base.map.data.max() - base.map.seaLevel) * base.style.zScale + 10.0

frames {
    // the transcript launches this box while the first is still tracing: let it finish
    while (tracer.samples < 1024) frame()
    repeat(3) { frame() }
    val rows = mutableListOf(
        "| sun altitude | sun width | shadow mean abs diff | bias | same side of 0.5 |",
        "|---|---|---|---|---|",
    )
    var last: ReliefTracedLight? = null
    for ((altitude, width) in listOf(10.0 to 2.0, 25.0 to 0.0, 25.0 to 2.0, 25.0 to 8.0, 45.0 to 2.0)) {
        val relief = Relief(base.map, base.style.copy(sunAltitude = altitude, sunSize = width), base.ambientOcclusion)
        tracer.reloadIntegrator(reliefLightIntegrator(tracer.integratorSource(), relief, top))
        frame()
        while (tracer.samples < samplesPerSun) frame()
        val traced = relief.tracedLight(tracer.readLinear())
        last = traced
        val a = compareLight(relief.shadows, traced.sun, cols, rowsOfMap, margin = 2, hit = traced.hit)
        rows +=
            "| $altitude° | $width° | %.4f | %+.4f | %.1f%% |".format(a.meanAbsolute, a.bias, a.classAgreement * 100)
    }
    markdown(channel = "sun sweep", text = rows.joinToString("\n"))
    val traced = last!!
    val aoRows = mutableListOf("| directions | radius | mean abs diff | bias | within 0.05 |", "|---|---|---|---|---|")
    for ((directions, radius) in listOf(16 to 30.0, 16 to 80.0, 16 to 400.0, 64 to 400.0)) {
        val ao = Relief(base.map, base.style.copy(aoDirections = directions, aoRadius = radius)).ambientOcclusion
        val a = compareLight(ao, traced.sky, cols, rowsOfMap, tolerance = 0.05, margin = 2, hit = traced.hit)
        aoRows += "| $directions | $radius | %.4f | %+.4f | %.1f%% |".format(a.meanAbsolute, a.bias, a.within * 100)
    }
    markdown(channel = "sky sweep", text = aoRows.joinToString("\n"))
    println("relief sweep done")
}
