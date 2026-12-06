// Two looks for one shape, each a function of x. restless's offset also decays, which is not a number.
val scope = KeyframeScope()
val calm = scope.Key("shape" to sourceBlock { x: Double -> 0.6 * sin(2.0 * x) + 0.1 })
val restless = scope.Key("shape" to sourceBlock { x: Double -> 0.9 * sin(3.0 * x) + 0.3 * exp(-0.4 * x) })

// Draw a function of x across one turn, shifted down by row.
fun curve(f: (Double) -> Any?, row: Int, shade: List<Double>, width: Double) = FLine().apply {
    (0..200).forEach { i ->
        val x = i * 2 * PI / 200
        val p = vec(i * 3.0, row * 220.0 - (f(x) as Number).toDouble() * 90)
        if (i == 0) moveTo(p) else lineTo(p)
    }
    thickness = width
    color = vec(shade[0], shade[1], shade[2], shade[3])
}

val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val drawn = mutableListOf<FLine>()
val rows = modes.mapIndexed { row, mode ->
    scope.codeBlend = CodeBlendOptions(mode = mode)
    // The key half way between the two, in this mode: a function either way.
    val half = scope.interpolate(calm, restless, 0.5).values["shape"] as SourceBackedFunction<Double, Any?>
    drawn += curve(calm.values["shape"] as SourceBackedFunction<Double, Any?>, row, [0.3, 0.6, 1.0, 0.6], 1.5)
    drawn += curve(restless.values["shape"] as SourceBackedFunction<Double, Any?>, row, [1.0, 0.6, 0.3, 0.6], 1.5)
    drawn += curve(half, row, [0.85, 0.85, 0.85, 1.0], 2.5)
    val plan = scope.codeBlendPlans(calm, restless).getValue("shape")
    "| ${row + 1} | `$mode` | ${plan.effectiveMode} | ${plan.forks.size} | ${"%.3f".format((half(1.0) as Number).toDouble())} |"
}
lines(drawn, w = 640.0, h = 620.0, fitToSize = true)
markdown(
    "modes",
    "faint blue: calm · faint orange: restless · grey: the key at t = 0.5\n\n" +
        "| row | asked | delivered | forks | value at x = 1 |\n|---|---|---|---|---|\n" +
        rows.joinToString("\n"),
)
